"""This computer's load and storage, for the phone app: live numbers, what takes up space, and deleting it.

Nothing here runs by itself. Live numbers are a few small reads of /proc, and measuring folders is a
low-priority `du` or `find` that stops soon after the phone stops asking about it.
"""

import os
import re
import shutil
import stat
import subprocess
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
ABANDONED_AFTER = 10  # seconds without the phone asking
KEEP_FOR = 600

# Never deleted, nor is anything in them.
SEALED = [f"{HOME}/{name}" for name in (
    ".ssh", ".gnupg", ".secrets", ".password-store", ".local/share/keyrings", ".config/rc247")]
# Can't be deleted whole, but what's in them can.
KEPT = [f"{HOME}/{name}" for name in (
    ".config", ".local", ".local/share", ".local/state", ".local/bin", ".claude", ".claude.json",
    "Desktop", "Documents")] + [REPO]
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

class Scan:
    """A running or finished measurement of one folder."""

    def __init__(self, path, large):
        self.path = path
        self.large = large
        self.started = self.asked = time.monotonic()
        self.entries = []
        self.total = None
        self.done = self.killed = False
        polite = ["nice", "-n19", "ionice", "-c3", "stdbuf", "-o0"]
        if large:
            command = ["find", path, "-xdev", "-type", "f", "-size", f"+{LARGE_FILE_MB}M",
                       "-printf", r"%b\t%A@\t%T@\t%p\0"]
        else:
            command = ["du", "-xa0", "--max-depth=1", "--block-size=1", "--time", "--time-style=+%s", "--", path]
        self.process = subprocess.Popen([*polite, *command], stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                                        stderr=subprocess.DEVNULL)
        threading.Thread(target=self.read, daemon=True).start()
        threading.Thread(target=self.watch, daemon=True).start()

    def read(self):
        rest = b""
        with self.process.stdout as out:
            while chunk := out.read1(65536):
                *rows, rest = (rest + chunk).split(b"\0")
                for row in rows:
                    self.add(os.fsdecode(row))
        self.process.wait()
        self.done = True

    def add(self, row):
        if self.large:
            blocks, opened, changed, path = row.split("\t", 3)
            size, used = int(blocks) * 512, max(float(opened), float(changed))
        else:
            size, used, path = row.split("\t", 2)
            size = int(size)
            if path == self.path:
                self.total = size
                return
        self.entries.append({
            "path": path, "size": size, "used": int(float(used)),
            "folder": not self.large and os.path.isdir(path) and not os.path.islink(path),
        })

    def watch(self):
        while not self.done:
            if time.monotonic() - self.asked > ABANDONED_AFTER:
                self.killed = True
                self.process.kill()
                return
            time.sleep(1)

    def stale(self, now):
        return self.killed or (self.done and now - self.started > KEEP_FOR)


scans = {}
scans_lock = threading.Lock()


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
    now = time.monotonic()
    with scans_lock:
        for key in [key for key, scan in scans.items() if scan.stale(now)]:
            del scans[key]
        scan = scans.get((path, large))
        if scan is None or (fresh and scan.done):
            scan = scans[(path, large)] = Scan(path, large)
        scan.asked = now
    done = scan.done  # read before the entries, so a finished answer has all of them
    entries = sorted(scan.entries, key=lambda e: -e["size"])
    rest = entries[MAX_ENTRIES:]
    return {
        "path": path, "disk": disk, "done": done,
        "total": scan.total if scan.total is not None else sum(e["size"] for e in entries),
        "parent": None if path == disk["mount"] else os.path.dirname(path),
        "entries": [{**e, "locked": why_not(e["path"], table)} for e in entries[:MAX_ENTRIES]],
        "more": {"count": len(rest), "size": sum(e["size"] for e in rest)},
    }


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
    deleted, failed = [], []
    try:
        for path in paths:
            try:
                remove(path)
            except FileNotFoundError:
                pass  # already gone
            except OSError as e:
                failed.append({"path": path, "error": e.strerror or str(e)})
                continue
            deleted.append(path)
    finally:
        with scans_lock:
            scans.clear()
    return {"deleted": deleted, "failed": failed}
