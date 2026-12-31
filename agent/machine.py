"""This computer's load and storage, for the phone app: live numbers, what takes up space, and deleting it.

Nothing here runs by itself. Live numbers are a few small reads of /proc. Measuring is a low-priority `du`
or `find` that the phone starts. It finishes even if the phone goes away, and covers every folder inside,
so opening those needs no measuring. The results are kept in STORE, also across restarts.
"""

import os
import re
import shutil
import sqlite3
import stat
import subprocess
import sys
import threading
import time

HOME = os.path.realpath(os.environ["HOME"])
REPO = os.path.dirname(os.path.dirname(os.path.realpath(__file__)))
MOUNTS = os.environ.get("RC247_MOUNTS", "/proc/self/mounts")
GB = 1024 ** 3
# A disk is low with under 10% free, or under 20 GB on a big one.
LOW_SHARE, LOW_BYTES = 0.10, 20 * GB
LARGE_FILE_MB = int(os.environ.get("RC247_LARGE_FILE_MB", "100"))
MAX_ENTRIES = 200
RESCAN_AFTER = 24 * 3600  # older results still show, while new ones are measured
STORE = os.path.join(os.environ.get("XDG_STATE_HOME") or f"{HOME}/.local/state", "rc247", "storage.db")

# Never deleted, nor is anything in them.
SEALED = [f"{HOME}/{name}" for name in (
    ".ssh", ".gnupg", ".secrets", ".password-store", ".local/share/keyrings", ".config/rc247")]
# Can't be deleted whole, but what's in them can.
KEPT = [f"{HOME}/{name}" for name in (
    ".config", ".local", ".local/share", ".local/state", ".local/bin", ".claude", ".claude.json",
    "Desktop", "Documents")] + [REPO, os.path.dirname(STORE)]
SYSTEM = ("/bin", "/boot", "/dev", "/efi", "/etc", "/lib", "/lib64", "/nix", "/opt", "/proc", "/root", "/sbin",
          "/srv", "/sys", "/tmp", "/usr", "/var")


class Refused(Exception):
    pass


def inside(path, folder):
    """Whether path is folder, or somewhere in it."""
    return path == folder or path.startswith(folder.rstrip("/") + "/")


# --- Live numbers ---

def load():
    """CPU time as counters: the phone works out the percentage between two answers."""
    with open("/proc/stat") as f:
        ticks = [int(n) for n in f.readline().split()[1:9]]
    memory = {}
    with open("/proc/meminfo") as f:
        for line in f:
            key, value = line.split(":")
            memory[key] = int(value.split()[0]) * 1024
    return {
        "cpu": {"total": sum(ticks), "idle": ticks[3] + ticks[4], "cores": os.cpu_count()},
        "memory": {"total": memory["MemTotal"], "used": memory["MemTotal"] - memory["MemAvailable"]},
    }


def mounts():
    """(device, mount point) of everything mounted."""
    def decode(text):
        return re.sub(r"\\([0-7]{3})", lambda m: chr(int(m[1], 8)), text)
    with open(MOUNTS) as f:
        rows = [line.split() for line in f]
    return [(decode(row[0]), decode(row[1])) for row in rows if len(row) > 1]


def mount_of(path, table=None):
    """The mount holding a path, going by names alone so a dead network folder can't hang it."""
    holding = [m for m in table or mounts() if inside(path, m[1])]
    # The last of equals is mounted over the others.
    return max(reversed(holding), key=lambda m: len(m[1]), default=None)


def disks():
    """Real disks only. Network folders could hang, and aren't this computer's storage."""
    table = mounts()
    found = {}
    for device, mount in table:
        if not device.startswith("/dev/") or device.startswith("/dev/loop"):
            continue
        if inside(mount, "/boot") or inside(mount, "/efi"):
            continue
        # The same disk can be mounted several times: the shortest path is the whole of it.
        if device not in found or len(mount) < len(found[device]):
            found[device] = mount
    home = mount_of(HOME, table)
    result = []
    for device, mount in found.items():
        try:
            fs = os.statvfs(mount)
        except OSError:
            continue
        used, free = (fs.f_blocks - fs.f_bfree) * fs.f_frsize, fs.f_bavail * fs.f_frsize
        if used + free == 0:
            continue
        has_home = home is not None and home[0] == device
        result.append({
            "device": device, "mount": mount, "total": used + free, "used": used, "free": free,
            "low": free < min(LOW_BYTES, LOW_SHARE * (used + free)),
            "home": has_home, "start": HOME if has_home else mount,
        })
    return sorted(result, key=lambda disk: (not disk["home"], disk["mount"]))


# --- What takes up space ---

# Guards the store and the running scans. Reentrant, because a scan finishes while holding it.
lock = threading.RLock()
running = []
failed = set()  # (path, large) of scans that broke, until the phone has been told
_store = None


def store():
    """The results. A folder scan has a row for every folder, a large-files scan one for every large file."""
    global _store
    if _store is None:
        try:
            _store = open_store(STORE)
        except (OSError, sqlite3.Error):
            try:
                for end in ("", "-wal", "-shm"):  # damaged: it's only measurements
                    if os.path.exists(STORE + end):
                        os.unlink(STORE + end)
                _store = open_store(STORE)
            except (OSError, sqlite3.Error):
                _store = open_store(":memory:")
    return _store


def open_store(path):
    if path != ":memory:":
        os.makedirs(os.path.dirname(path), exist_ok=True)
        os.close(os.open(path, os.O_CREAT | os.O_RDWR, 0o600))
    db = sqlite3.connect(path, check_same_thread=False, isolation_level=None)
    try:
        db.execute("PRAGMA journal_mode=WAL")
        db.execute("PRAGMA synchronous=NORMAL")
        # Paths are bytes, since names on disk can be anything. finished is empty while a scan runs.
        db.execute("CREATE TABLE IF NOT EXISTS scans"
                   " (id INTEGER PRIMARY KEY, path BLOB, large INTEGER, disk TEXT, started REAL, finished REAL)")
        db.execute("CREATE TABLE IF NOT EXISTS sizes (scan INTEGER, path BLOB, size INTEGER, used INTEGER,"
                   " PRIMARY KEY (scan, path)) WITHOUT ROWID")
        # Left over from a restart in the middle of a scan.
        db.execute("DELETE FROM sizes WHERE scan NOT IN (SELECT id FROM scans WHERE finished IS NOT NULL)")
        db.execute("DELETE FROM scans WHERE finished IS NULL")
    except sqlite3.Error:
        db.close()
        raise
    return db


class transaction:
    """Holds the lock, and saves all of the changes made inside or none of them."""

    def __enter__(self):
        lock.acquire()
        try:
            db = store()
            db.execute("BEGIN")
            return db
        except BaseException:
            lock.release()
            raise

    def __exit__(self, kind, _error, _trace):
        try:
            if kind is None:
                _store.execute("COMMIT")
        finally:
            if _store.in_transaction:
                _store.execute("ROLLBACK")
            lock.release()


def within(path):
    """The bounds of every path inside a folder: "0" is the character after "/"."""
    start = os.fsencode(path.rstrip("/"))
    return start + b"/", start + b"0"


def parents(path, top):
    """The folders holding path, up to and including top."""
    while path != top and path != "/":
        path = os.path.dirname(path)
        yield path


def size_in(db, scan, path):
    """(size, used) of a path in a scan, or None."""
    return db.execute("SELECT size, used FROM sizes WHERE scan=? AND path=?", (scan, os.fsencode(path))).fetchone()


def resize(db, scan, path, top, change):
    """Adds to the size of everything that holds path."""
    db.executemany("UPDATE sizes SET size=MAX(0, size+?) WHERE scan=? AND path=?",
                   [(change, scan, os.fsencode(p)) for p in parents(path, top)])


def drop_inside(db, scan, path):
    db.execute("DELETE FROM sizes WHERE scan=? AND path=?", (scan, os.fsencode(path)))
    db.execute("DELETE FROM sizes WHERE scan=? AND path>? AND path<?", (scan, *within(path)))


def finished_scans(db, large, disk):
    """(id, path, started, finished) of the results for a disk, newest first."""
    rows = db.execute("SELECT id, path, started, finished FROM scans WHERE large=? AND disk=? AND finished IS NOT NULL"
                      " ORDER BY started DESC", (large, disk)).fetchall()
    return [(id, os.fsdecode(path), started, finished) for id, path, started, finished in rows]


class Scan:
    """A running measurement of a folder and everything in it."""

    def __init__(self, path, large, disk):
        self.path = path
        self.large = large
        self.disk = disk
        self.started = time.time()
        self.deleted = []  # (path, size) of folders deleted after they were measured
        polite = ["nice", "-n19", "ionice", "-c3"]
        if large:
            command = ["stdbuf", "-o0", "find", path, "-xdev", "-type", "f", "-size", f"+{LARGE_FILE_MB}M",
                       "-printf", r"%b\t%A@\t%T@\t%p\0"]
        else:
            command = ["du", "-x0", "--block-size=1", "--time", "--time-style=+%s", "--", path]
        self.id = time.time_ns()  # never the same as another's, even in a new store
        with transaction() as db:
            db.execute("INSERT INTO scans (id, path, large, disk, started) VALUES (?, ?, ?, ?, ?)",
                       (self.id, os.fsencode(path), large, disk, self.started))
        self.process = subprocess.Popen([*polite, *command], stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                                        stderr=subprocess.DEVNULL)
        running.append(self)
        threading.Thread(target=self.read, daemon=True).start()

    def read(self):
        global _store
        try:
            rest = b""
            with self.process.stdout as out:
                while chunk := out.read1(65536):
                    *rows, rest = (rest + chunk).split(b"\0")
                    with transaction() as db:
                        db.executemany("INSERT OR REPLACE INTO sizes VALUES (?, ?, ?, ?)", map(self.parse, rows))
            self.finish(self.process.wait())
        except Exception as e:
            print(f"Measuring {self.path!r} failed: {e!r}", file=sys.stderr, flush=True)
            self.process.kill()
            self.process.wait()
            with lock:
                running.remove(self)
                failed.add((self.path, self.large))
                if isinstance(e, sqlite3.Error):
                    # Most likely the disk is full, which is when this is needed most: go on without saving.
                    _store = open_store(":memory:")
                else:
                    with transaction() as db:
                        db.execute("DELETE FROM sizes WHERE scan=?", (self.id,))
                        db.execute("DELETE FROM scans WHERE id=?", (self.id,))

    def parse(self, row):
        if self.large:
            blocks, opened, changed, path = row.split(b"\t", 3)
            return self.id, path, int(blocks) * 512, int(max(float(opened), float(changed)))
        size, used, path = row.split(b"\t", 2)
        size = int(size)
        if self.deleted:
            size -= sum(gone for folder, gone in self.deleted if inside(folder, os.fsdecode(path)))
        return self.id, path, max(0, size), int(used)

    def finish(self, code):
        """Makes this the newest result, and brings older ones for the folders around it up to date."""
        with transaction() as db:
            whole = None if self.large else size_in(db, self.id, self.path)
            # Both commands also fail on folders they may not open, which is fine. Being killed isn't.
            if code < 0 or not (self.large or whole):
                raise RuntimeError(f"stopped early ({code})")
            for id, path, started, _finished in finished_scans(db, self.large, self.disk):
                if inside(path, self.path):
                    if started <= self.started:
                        db.execute("DELETE FROM sizes WHERE scan=?", (id,))
                        db.execute("DELETE FROM scans WHERE id=?", (id,))
                elif inside(self.path, path) and started <= self.started:
                    if self.large:
                        drop_inside(db, id, self.path)
                        db.execute("INSERT OR REPLACE INTO sizes SELECT ?, path, size, used FROM sizes WHERE scan=?",
                                   (id, self.id))
                    else:
                        before = size_in(db, id, self.path)
                        resize(db, id, self.path, path, whole[0] - (before[0] if before else 0))
                        db.execute("INSERT OR REPLACE INTO sizes VALUES (?, ?, ?, ?)",
                                   (id, os.fsencode(self.path), *whole))
            db.execute("UPDATE scans SET finished=? WHERE id=?", (time.time(), self.id))
        with lock:
            running.remove(self)


def scan_over(path, large, disk):
    """The running scan that will answer for a path, if there is one."""
    return next((s for s in running if s.large == large and s.disk == disk and inside(path, s.path)), None)


def disk_id(mount):
    """Tells apart two disks that are connected at the same place one after the other."""
    return f"{mount} {os.statvfs(mount).f_fsid}"


def usage(raw, large=False, fresh=False):
    """What's in a folder by size, or its large files. Answers right away with what is known so far."""
    path = check_path(raw)
    table = mounts()
    mount = mount_of(path, table)
    disk = next((d for d in disks() if mount and d["device"] == mount[0]), None)
    if disk is None:
        raise Refused("That isn't on one of this computer's disks")
    if os.path.realpath(path) != path or not os.path.isdir(path):
        raise Refused("That folder isn't there any more")
    here = disk_id(mount[1])
    now = time.time()
    with lock:
        db = store()
        result = next((row for row in finished_scans(db, large, here)
                       if inside(path, row[1]) and (large or size_in(db, row[0], path))), None)
        scan = scan_over(path, large, here)
        if scan is None and (result is None or fresh or now - result[3] > RESCAN_AFTER):
            target = path if result is None or fresh else result[1]
            if fresh:
                failed.discard((target, large))
            if (target, large) in failed:
                failed.remove((target, large))
                if result is None:
                    raise Refused("Couldn't measure that folder. Try again")
            else:
                scan = Scan(target, large, here)
        # Old results stay up until the new ones are in. A running scan already knows the folders it's done with.
        done = scan is None or (not large and size_in(db, scan.id, path) is not None)
        source = scan.id if scan and (done or result is None) else result[0]
        if large:
            entries = [{"path": os.fsdecode(p), "size": size, "used": used, "folder": False} for p, size, used in
                       db.execute("SELECT path, size, used FROM sizes WHERE scan=? AND path>? AND path<?",
                                  (source, *within(path))) if os.path.lexists(p)]
            total = None
        else:
            entries, new = contents(db, source, path)
            total = (size_in(db, source, path) or (None,))[0]
            if done and not scan:
                # Folders made since then. A few at a time: they go into the results as they finish.
                new = [p for p in new if mount_of(p, table) == mount and (p, large) not in failed]
                for folder in new[:3]:
                    if scan_over(folder, large, here) is None:
                        Scan(folder, large, here)
                done = not new
    entries.sort(key=lambda e: -e["size"])
    rest = entries[MAX_ENTRIES:]
    return {
        "path": path, "disk": disk, "done": done,
        # Seconds since these were measured, or null if they're coming in now.
        "age": None if result is None or source != result[0] else max(0, int(now - result[3])),
        "total": total if total is not None else sum(e["size"] for e in entries),
        "parent": None if path == disk["mount"] else os.path.dirname(path),
        "entries": [{**e, "locked": why_not(e["path"], table)} for e in entries[:MAX_ENTRIES]],
        "more": {"count": len(rest), "size": sum(e["size"] for e in rest)},
    }


def contents(db, scan, path):
    """What's in a folder now, with the measured sizes of its folders, and the folders without one."""
    entries, new = [], []
    try:
        device = os.stat(path).st_dev
        items = list(os.scandir(path))
    except OSError:
        return entries, new  # no permission
    for item in items:
        try:
            info = item.stat(follow_symlinks=False)
        except OSError:
            continue
        folder = stat.S_ISDIR(info.st_mode)
        size, used = info.st_blocks * 512, int(info.st_mtime)
        if folder:
            known = size_in(db, scan, item.path)
            if known is None:
                if info.st_dev == device:
                    new.append(item.path)
                continue
            size, used = known
        entries.append({"path": item.path, "size": size, "used": used, "folder": folder})
    return entries, new


def forget(path, size):
    """Takes something that was just deleted out of the results. size is what a file took up."""
    with transaction() as db:
        for id, top, large in db.execute("SELECT id, path, large FROM scans").fetchall():
            top = os.fsdecode(top)
            if inside(top, path):
                drop_inside(db, id, path)  # nothing is left of what it measured
                db.execute("DELETE FROM scans WHERE id=? AND finished IS NOT NULL", (id,))
                continue
            if not inside(path, top):
                continue
            if not large:
                known = size_in(db, id, path)
                gone = known[0] if known else size
                resize(db, id, path, top, -gone)
                for scan in running:
                    if scan.id == id and known:
                        scan.deleted.append((path, gone))
            drop_inside(db, id, path)


# --- Deleting ---

def check_path(raw):
    if (not isinstance(raw, str) or not raw.startswith("/") or raw.startswith("//") or "\0" in raw
            or os.path.normpath(raw) != raw):
        raise Refused("path must be absolute")
    return raw


def why_not(path, table=None):
    """Why a path can't be deleted from the phone, or None if it can. The rules are here, not in the app."""
    table = table or mounts()
    try:
        path.encode()
    except UnicodeEncodeError:
        return "Its name can't be sent to the phone"
    if any(inside(path, folder) for folder in SEALED):
        return "It holds keys or passwords"
    if inside(HOME, path) or any(inside(kept, path) for kept in KEPT + SEALED if os.path.lexists(kept)):
        return "This computer needs it"
    if any(inside(mount, path) for _, mount in table):
        return "Another disk or network folder is connected there"
    mount = mount_of(path, table)
    if mount is None or not mount[0].startswith("/dev/"):
        return "It isn't on one of this computer's disks"
    if not inside(path, HOME):
        # Outside home, only on extra disks.
        if inside(HOME, mount[1]) or any(inside(mount[1], folder) for folder in SYSTEM):
            return "It's part of the system"
    parent = os.path.dirname(path)
    if os.path.realpath(parent) != parent:
        return "It's behind a link"
    if not os.access(parent, os.W_OK | os.X_OK):
        return "You don't have permission"
    return None


def remove(path):
    def unlock(_function, failed, error):
        """Some folders, like Go's module cache, are read-only and refuse to lose their files."""
        if isinstance(error, FileNotFoundError):
            return
        if not isinstance(error, PermissionError):
            raise error
        for folder in (os.path.dirname(failed), failed):
            if inside(folder, path) and os.path.isdir(folder) and not os.path.islink(folder):
                os.chmod(folder, stat.S_IRWXU)
        if os.path.isdir(failed) and not os.path.islink(failed):
            shutil.rmtree(failed)
        else:
            os.unlink(failed)

    if os.path.isdir(path) and not os.path.islink(path):
        shutil.rmtree(path, onexc=unlock)
    else:
        os.unlink(path)


def delete(raw_paths, running=()):
    """Deletes for good. Checks everything before touching anything."""
    if not isinstance(raw_paths, list) or not raw_paths:
        raise Refused("Nothing to delete")
    paths = [check_path(raw) for raw in raw_paths]
    for path in paths:
        reason = why_not(path)
        if reason is None and any(inside(folder, path) for folder in running):
            reason = "A session is running in it. Stop it first"
        if reason:
            raise Refused(f"Can't delete {os.path.basename(path) or path}. {reason}")
    deleted, broken = [], []
    for path in paths:
        try:
            info = os.lstat(path)
            size = 0 if stat.S_ISDIR(info.st_mode) else info.st_blocks * 512
        except OSError:
            size = 0
        try:
            remove(path)
        except FileNotFoundError:
            pass  # already gone
        except OSError as e:
            broken.append({"path": path, "error": e.strerror or str(e)})
            remeasure(path)  # part of it may be gone
            continue
        deleted.append(path)
        try:
            forget(path, size)
        except sqlite3.Error as e:
            print(f"Couldn't update the measurements: {e!r}", file=sys.stderr, flush=True)
    return {"deleted": deleted, "failed": broken}


def remeasure(path):
    try:
        if os.path.isdir(path) and not os.path.islink(path):
            here = disk_id(mount_of(path)[1])
            with lock:
                if scan_over(path, False, here) is None:
                    Scan(path, False, here)
    except (OSError, sqlite3.Error) as e:
        print(f"Couldn't measure {path!r} again: {e!r}", file=sys.stderr, flush=True)
