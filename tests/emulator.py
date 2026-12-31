#!/usr/bin/env python3
"""Drives the real app on an Android emulator. GitHub Actions runs it (.github/workflows/android.yml).

    python3 tests/emulator.py OLD.apk NEW.apk SCREENSHOT_FOLDER

The computer is the real agent with test_app.py's stand-ins, and GitHub is a small local server.
Both APKs need the same key, and `-PupdateUrl=http://100.64.0.1:18000/latest`. The machine needs the
address 100.64.0.1, because the app only pairs with Tailscale addresses.
"""

import functools
import json
import re
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import urllib.parse
import xml.etree.ElementTree as ET
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from test_app import AppTest

APP = "me.hassandev.rc247"
HOST = "100.64.0.1"
OLD = NEW = SHOTS = Path()


def adb(*args):
    return subprocess.run(["adb", *map(str, args)], check=True, capture_output=True, text=True, timeout=120).stdout


def wait(what, check, seconds=30):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        found = check()
        if found:
            return found
        time.sleep(1)
    shot("failed")
    raise AssertionError(f"timed out waiting for {what}. On screen: {[label for label, _ in screen()]}")


def screen():
    """(text or description, bounds) of everything on screen."""
    try:
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        root = ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml"))
    except (subprocess.CalledProcessError, ET.ParseError):
        return []  # the screen was still moving
    nodes = []
    for node in root.iter("node"):
        bounds = tuple(map(int, re.findall(r"-?\d+", node.get("bounds"))))
        nodes += [(node.get(key), bounds) for key in ("text", "content-desc") if node.get(key)]
    return nodes


def find(label, seconds=30, last=False):
    def look():
        matches = [bounds for text, bounds in screen() if re.fullmatch(label, text)]
        return matches and matches[-1 if last else 0]
    return wait(repr(label), look, seconds)


def tap(label, **options):
    left, top, right, bottom = find(label, **options)
    adb("shell", "input", "tap", (left + right) // 2, (top + bottom) // 2)


def type_text(text):
    """Types slowly, since the emulator drops characters typed at full speed, and checks the result."""
    for _ in range(4):
        time.sleep(2)
        for i in range(0, len(text), 8):
            adb("shell", "input", "text", f"'{text[i:i + 8]}'")
            time.sleep(0.2)
        time.sleep(1)
        if text in [label for label, _ in screen()]:
            return
        adb("shell", "input", "keycombination", "KEYCODE_CTRL_LEFT", "KEYCODE_A")
        adb("shell", "input", "keyevent", "KEYCODE_DEL")
    shot("failed")
    raise AssertionError(f"couldn't type the text. On screen: {[label for label, _ in screen()]}")


def shot(name):
    png = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
    (SHOTS / f"{name}.png").write_bytes(png)


def version():
    return re.search(r"versionName=(\S+)", adb("shell", "dumpsys", "package", APP)).group(1)


def launch():
    adb("shell", "am", "start", "-W", "-n", f"{APP}/me.hassandev.rc247.MainActivity")


class GitHub(SimpleHTTPRequestHandler):
    def log_message(self, *_args):
        pass


def publish(folder, tag):
    release = {"tag_name": tag, "assets": [{
        "name": "rc247.apk", "browser_download_url": f"http://{HOST}:18000/rc247.apk",
        "size": NEW.stat().st_size, "digest": None}]}
    (folder / "latest").write_text(json.dumps(release))


def pair(computer, host):
    launch()
    tap("Or paste the code")
    type_text("rc247://pair?" + urllib.parse.urlencode(
        {"name": "desk", "host": host, "port": 17247, "token": computer.token}))
    tap("Pair")
    find("alpha")


def install_old(computer):
    subprocess.run(["adb", "uninstall", APP], capture_output=True)
    adb("install", "-g", OLD)  # -g: allows notifications, so nothing asks
    adb("shell", "appops", "set", APP, "REQUEST_INSTALL_PACKAGES", "allow")
    pair(computer, HOST)


def look_at_storage(computer):
    """From the home screen to the question whether to delete two things."""
    for name, mb in (("Videos/trip.mkv", 90), ("Videos/old.mkv", 30), ("Downloads/linux.iso", 60), ("Music/a.flac", 25),
                     ("Games/save.bin", 18), ("Pictures/raw.dng", 12), ("backup.tar", 40), ("notes.pdf", 3)):
        computer.fill(name, mb)
    tap("Computer stats")
    find(r"\d+%")
    time.sleep(12)
    shot("stats")
    tap("Home disk")
    find("Select Videos")
    find("Measured .*")
    shot("storage")
    # Leaves in the middle of a scan. It's done on the way back, and a folder inside needs no other one.
    computer.fill("Videos/new.mkv", 70)
    hold = computer.root / "units/hold"
    hold.touch()
    before = len(computer.scans())
    tap("Measure again")
    find("Measuring again…")
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(15)
    hold.unlink()
    time.sleep(3)
    launch()
    find("Measured .*")
    tap("Videos", last=True)
    find("Select new.mkv")
    find("Measured .*")
    assert len(computer.scans()) == before + 1, computer.scans()
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    find("Select Videos")
    tap("Large files")
    find("Select trip.mkv")
    shot("large")
    tap("Everything")
    tap("Select backup.tar")  # first, because the Delete button then covers it
    tap("Select Downloads")
    shot("selected")
    tap("Delete 2 .*")
    find("Delete .* for good\\?")
    shot("delete")


def main():
    global OLD, NEW, SHOTS
    OLD, NEW, SHOTS = (Path(a).resolve() for a in sys.argv[1:4])
    SHOTS.mkdir(parents=True, exist_ok=True)
    computer = AppTest()
    computer.setUp()
    computer.env["RC247_APP_BIND"] = HOST
    for name in ("blog", "cold-outreach", "focus-tasks", "landing-page", "quartermaster", "claude-cloud-agents", "stronger"):
        (computer.projects / name).mkdir()
    github = Path(tempfile.mkdtemp())
    shutil.copy(NEW, github / "rc247.apk")
    server = ThreadingHTTPServer((HOST, 18000), functools.partial(GitHub, directory=str(github)))
    threading.Thread(target=server.serve_forever, daemon=True).start()
    try:
        computer.start_agent()
        publish(github, "v0.0.1")
        install_old(computer)
        old = version()

        shot("home")
        names = {text: bounds for text, bounds in screen()}
        row = [n for n in ("home", "alpha", "beta", "blog", "cold-outreach") if n in names and names[n][1] == names["alpha"][1]]
        assert len(row) == 3, f"expected three folders in the first row, got {row}"

        # Starting opens the session elsewhere, so come back for the Stop button.
        tap("alpha")
        wait("alpha to start", lambda: "alpha" in computer.cli("ls").stdout)
        time.sleep(5)
        launch()
        find("Stop alpha")
        shot("running")
        tap("Stop alpha")
        find("Stop alpha\\?")
        shot("stop")
        tap("Stop", last=True)
        wait("alpha to stop", lambda: "No project servers" in computer.cli("ls").stdout)
        find("Stopped alpha")

        # Storage: look around, then really delete something.
        look_at_storage(computer)
        tap("Delete", last=True)
        wait("the files to be deleted", lambda: not (computer.home / "Downloads").exists() and not (computer.home / "backup.tar").exists())
        find("Deleted .* MB")
        assert (computer.home / "Videos/trip.mkv").exists() and (computer.home / "notes.pdf").exists()
        shot("deleted")
        for _ in range(2):
            adb("shell", "input", "keyevent", "KEYCODE_BACK")
            time.sleep(2)
        find("alpha")

        tap("Settings")
        tap("Check for updates")
        find(f"Version {old} is the newest")
        shot("settings")
        publish(github, "v9.0.0")
        tap("Check for updates")
        wait("the update from Settings", lambda: version() != old, 90)
        print("Updated from Settings", flush=True)

        # Automatic: the open app only offers it, then installs it after being left.
        install_old(computer)
        find("Version 9.0.0 is available")
        shot("available")
        assert version() == old, "updated while the app was open"
        adb("shell", "input", "keyevent", "KEYCODE_HOME")
        wait("the automatic update", lambda: version() != old, 300)
        print("Updated by itself", flush=True)
        launch()
        find("alpha")  # still paired
        shot("updated")
    except BaseException:
        shot("failed")
        raise
    finally:
        computer.doCleanups()


if __name__ == "__main__":
    main()
