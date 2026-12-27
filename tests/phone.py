#!/usr/bin/env python3
"""Drives a separate copy of the app on a real phone. `phone-ci rc247` runs it (.phone-ci.json).

A shorter run than tests/emulator.py: it starts no session, since that would open the phone's real Claude
app, installs no updates, and stops at the question before deleting. The computer is the real agent with
test_app.py's stand-ins, reached through adb, so nothing listens on the network.
"""

import os
from pathlib import Path

import emulator
from emulator import adb, find, shot, tap
from test_app import AppTest


def main():
    emulator.APP = os.environ["PHONE_CI_PACKAGE"]
    emulator.SHOTS = Path(os.environ["PHONE_CI_SHOTS"])
    computer = AppTest()
    computer.setUp()
    try:
        computer.start_agent()
        adb("reverse", "tcp:17247", "tcp:17247")
        # Only debug builds pair with an address that isn't Tailscale's.
        emulator.pair(computer, "127.0.0.1")
        shot("home")
        emulator.look_at_storage(computer)
        tap("Cancel")
        find("Select Downloads")
        assert (computer.home / "backup.tar").exists(), "deleted something after Cancel"
    except BaseException:
        shot("failed")
        raise
    finally:
        adb("reverse", "--remove", "tcp:17247")
        computer.doCleanups()


if __name__ == "__main__":
    main()
