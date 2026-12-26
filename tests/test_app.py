"""Runs the real rc247 script and phone agent against stand-ins for systemd and claude.

    python3 -m unittest discover tests
"""

import json
import os
import stat
import subprocess
import sys
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent

# Units are folders in $FAKE_UNITS holding what `systemctl show` and journalctl would return.
FAKES = {
    "systemd-run": r"""
unit="" dir="" env=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --unit=*) unit="${1#*=}" ;;
    --working-directory=*) dir="${1#*=}" ;;
    --setenv=*=*) env+="${1#*=} " ;;
    -p) shift ;;
    --*) ;;
    *) break ;;
  esac
  shift
done
u="$FAKE_UNITS/$unit.service"; mkdir -p "$u"
echo "$dir" >"$u/WorkingDirectory"; echo "$env" >"$u/Environment"; echo "$*" >"$u/command"
echo "@1766600000" >"$u/ActiveEnterTimestamp"
if [[ "$dir" == */untrusted* && "$(jq --arg p "$dir" '.projects[$p].hasTrustDialogAccepted' ~/.claude.json)" != true ]]; then
  echo "Error: Workspace not trusted. Please run claude in $dir first" >"$u/log"; touch "$u/dead"
  exit
fi
printf 'Code everywhere or https://claude.ai/code?environment=env_1\n' >"$u/log"
[[ "$*" == *--no-create-session-in-dir* ]] ||
  printf '\e]8;;https://claude.ai/code/session_old\a \e]8;;https://claude.ai/code/session_new?m=0\aTitle\n' >>"$u/log"
""",
    "systemctl": r"""
shift; cmd="$1"; shift
case "$cmd" in
  is-active) u="$FAKE_UNITS/${!#}"; [[ -d "$u" && ! -e "$u/dead" ]] ;;
  stop) rm -r "$FAKE_UNITS/$1" ;;
  list-units) cd "$FAKE_UNITS" && for u in rc247-*.service; do [[ -d "$u" ]] && echo "$u loaded active running"; done; true ;;
  show) while [[ $# -gt 1 ]]; do [[ "$1" == -p ]] && p="$2"; shift; done; cat "$FAKE_UNITS/$1/$p" ;;
esac
""",
    "journalctl": r"""
while [[ $# -gt 0 ]]; do [[ "$1" == -u ]] && u="$2"; shift; done
cat "$FAKE_UNITS/$u/log"
""",
    "claude": 'echo "$*" >>"$FAKE_UNITS/claude-calls"; exit "${FAKE_CLAUDE_EXIT:-0}"',
    "sleep": "exit 0",
}


class AppTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        root = Path(tmp.name).resolve()
        self.home = root / "home"
        self.projects = self.home / "code"
        for folder in ("code/alpha", "code/android/beta", "Documents/My Notes/deep", ".hidden", "untrusted"):
            (self.home / folder).mkdir(parents=True)
        (root / "outside").mkdir()
        (self.home / ".claude.json").write_text('{"keep": 1}')
        (root / "units").mkdir()
        (root / "bin").mkdir()
        for name, body in FAKES.items():
            path = root / "bin" / name
            path.write_text("#!/usr/bin/env bash\n" + body)
            path.chmod(path.stat().st_mode | stat.S_IXUSR)
        self.root = root
        self.env = {
            "PATH": f"{root / 'bin'}:{os.environ['PATH']}", "HOME": str(self.home),
            "FAKE_UNITS": str(root / "units"), "RC247_PROJECTS_ROOT": str(self.projects),
            "RC247_APP_BIND": "127.0.0.1", "RC247_APP_PORT": "17247", "RC247_LINK_WAIT": "0.1",
        }

    def cli(self, *args, check=True):
        out = subprocess.run([REPO / "bin/rc247", *map(str, args)], env=self.env, capture_output=True, text=True)
        if check:
            self.assertEqual(out.returncode, 0, out.stderr)
        return out

    def unit(self, name, field):
        return (self.root / "units" / f"rc247-{name}.service" / field).read_text()

    def start_agent(self):
        agent = subprocess.Popen([sys.executable, REPO / "agent/rc247_agent.py", "serve"], env=self.env,
                                 stdout=subprocess.PIPE, text=True)
        self.addCleanup(agent.stdout.close)
        self.addCleanup(agent.wait)
        self.addCleanup(agent.terminate)
        self.assertIn("Listening", agent.stdout.readline())
        self.token = (self.home / ".config/rc247/app-token").read_text()

    def call(self, path, body=None, token=None):
        request = urllib.request.Request(
            "http://127.0.0.1:17247" + path, data=None if body is None else json.dumps(body).encode(),
            headers={"Authorization": f"Bearer {token or self.token}"})
        try:
            with urllib.request.urlopen(request) as response:
                return response.status, json.load(response)
        except urllib.error.HTTPError as e:
            with e:
                return e.code, json.load(e)

    def test_on_updates_claude_and_starts_even_if_that_fails(self):
        (self.home / "Documents/Study").mkdir()
        for code in ("0", "1"):
            self.env["FAKE_CLAUDE_EXIT"] = code
            out = self.cli("on")
            self.assertEqual("couldn't update" in out.stderr, code == "1")
            environment = (self.root / "units/rc247.service/Environment").read_text()
            self.assertIn("ANTHROPIC_MODEL=haiku ", environment)
            self.assertIn("ANTHROPIC_MODEL=opus ", self.unit("study", "Environment"))
            self.cli("off")
        self.assertEqual((self.root / "units/claude-calls").read_text(), "update\nupdate\n")

    def test_cli_by_name_keeps_defaults(self):
        self.cli("up", "alpha")
        command = self.unit("alpha", "command")
        self.assertIn("--permission-mode auto --chrome --no-create-session-in-dir", command)
        self.assertIn("ANTHROPIC_MODEL=opus CLAUDE_CODE_EFFORT_LEVEL=medium", self.unit("alpha", "Environment"))
        self.assertIn("alpha", self.cli("ls").stdout)
        self.cli("down", "alpha")
        self.assertIn("No project servers", self.cli("ls").stdout)

    def test_cli_by_path(self):
        self.cli("up", self.projects / "android/beta")  # a project: same server as by name
        self.assertIn("already running", self.cli("up", "beta").stdout)
        notes = self.home / "Documents/My Notes"
        self.cli("up", notes, "--model", "haiku", "--effort", "low", "--mode", "plan", "--session")
        servers = {s["path"]: s for s in json.loads(self.cli("ls", "--json").stdout)}
        server = servers[str(notes)]
        self.assertRegex(server["id"], r"^dir-My-Notes-[0-9a-f]{8}$")
        self.assertEqual((server["mode"], server["model"], server["effort"]), ("plan", "haiku", "low"))
        self.assertIn("--name My Notes ", self.unit(server["id"], "command"))
        self.assertNotIn("--no-create", self.unit(server["id"], "command"))
        self.assertEqual(self.cli("link", notes).stdout.strip(), "https://claude.ai/code/session_new")
        self.assertIn("environment=env_1", self.cli("link", "--new", notes).stdout)
        self.cli("down", server["id"])
        self.cli("up", self.home)
        self.assertIn("home", self.cli("ls").stdout)

    def test_cli_rejects(self):
        for args in (("up", self.root / "outside"), ("up", f"{self.home}/../outside"), ("up", self.home / "nope"),
                     ("up", "alpha", "--effort", "huge"), ("up", "alpha", "--model", "a b")):
            self.assertNotEqual(self.cli(*args, check=False).returncode, 0, args)

    def test_agent_needs_token(self):
        self.start_agent()
        self.assertEqual(self.call("/v1/state", token="wrong")[0], 401)
        self.assertEqual(self.call("/v1/start", {"path": str(self.projects)}, token="wrong")[0], 401)
        self.assertEqual(stat.S_IMODE((self.home / ".config/rc247/app-token").stat().st_mode), 0o600)

    def test_projects_with_the_same_name_are_listed_once(self):
        for folder in ("code/beta", "code/study", "Documents/Study"):
            (self.home / folder).mkdir()
        self.assertEqual(sorted(self.cli("projects").stdout.split()), ["alpha", "beta", "home", "study"])
        projects = json.loads(self.cli("projects", "--json").stdout)
        self.assertEqual({p["name"]: p["path"] for p in projects}, {
            "home": str(self.home), "study": str(self.home / "Documents/Study"),
            "alpha": str(self.projects / "alpha"), "beta": str(self.projects / "beta")})
        self.assertEqual(len(projects), 4)

    def test_agent_start_and_recents(self):
        self.start_agent()
        notes = str(self.home / "Documents/My Notes")
        status, result = self.call("/v1/start", {"path": notes})
        self.assertEqual((status, result), (200, {"link": "https://claude.ai/code/session_new"}))
        state = self.call("/v1/state")[1]
        self.assertEqual([r["path"] for r in state["recents"]], [notes])
        self.assertEqual([s["path"] for s in state["running"]], [notes])
        self.assertIn({"name": "beta", "path": str(self.projects / "android/beta")}, state["projects"])
        self.assertNotIn("study", [p["name"] for p in state["projects"]])
        # Restart with other options, and remember them for the next tap.
        self.call("/v1/start", {"path": notes, "model": "sonnet", "remember": True, "restart": True})
        self.assertEqual(self.call("/v1/state")[1]["running"][0]["model"], "sonnet")
        self.call("/v1/stop", {"path": notes})
        self.call("/v1/start", {"path": notes})
        self.assertEqual(self.call("/v1/state")[1]["running"][0]["model"], "sonnet")
        # One-off options leave the remembered ones alone.
        self.call("/v1/start", {"path": notes, "custom": True, "restart": True})
        state = self.call("/v1/state")[1]
        self.assertEqual(state["running"][0]["model"], "opus")
        self.assertEqual(state["saved"], {notes: {"model": "sonnet"}})
        self.assertEqual(self.call("/v1/link", {"path": notes, "new": True})[1]["link"],
                         "https://claude.ai/code?environment=env_1")
        self.call("/v1/forget", {"path": notes})
        self.assertEqual(self.call("/v1/state")[1]["recents"], [])

    def test_agent_trust(self):
        self.start_agent()
        path = str(self.home / "untrusted")
        status, result = self.call("/v1/start", {"path": path})
        self.assertEqual((status, result["code"]), (409, "untrusted"))
        self.assertEqual(self.call("/v1/state")[1]["recents"], [])
        self.assertEqual(self.call("/v1/start", {"path": path, "trust": True})[0], 200)
        config = json.loads((self.home / ".claude.json").read_text())
        self.assertEqual(config, {"keep": 1, "projects": {path: {"hasTrustDialogAccepted": True}}})
        self.assertFalse((self.home / ".claude.json.lock").exists())

    def test_agent_folders(self):
        self.start_agent()
        self.assertEqual(self.call("/v1/folders")[1]["folders"], ["code", "Documents", "untrusted"])
        self.assertIn(".hidden", self.call("/v1/folders?hidden=1")[1]["folders"])
        self.assertEqual(self.call(f"/v1/folders?path={self.home}/../outside")[0], 403)
        self.assertEqual(self.call(f"/v1/folders?path={self.home}/nope")[0], 404)
        self.assertEqual(self.call("/v1/start", {"path": str(self.root / "outside")})[0], 403)
        self.assertEqual(self.call("/v1/start", {"path": str(self.home), "mode": "--chrome"})[0], 400)

    def test_agent_double_tap_starts_one_server(self):
        self.start_agent()
        results = []
        threads = [threading.Thread(target=lambda: results.append(
            self.call("/v1/start", {"path": str(self.projects / "alpha")})[0])) for _ in range(4)]
        [t.start() for t in threads]
        [t.join() for t in threads]
        self.assertEqual(results, [200] * 4)
        self.assertEqual(len(self.call("/v1/state")[1]["running"]), 1)


if __name__ == "__main__":
    unittest.main()
