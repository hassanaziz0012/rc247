#!/usr/bin/env python3
"""HTTP agent the rc247 phone app talks to.

It wraps the `rc247` command, and adds what the phone needs on top: folder browsing, the recent list,
per-folder options, and this computer's load and storage (machine.py). It listens on the Tailscale address, so traffic is encrypted
by Tailscale, and every request needs the token from the pairing code.
"""

import hmac
import json
import os
import re
import secrets
import subprocess
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlencode, urlsplit

import machine

HOME = os.path.normpath(os.environ["HOME"])
RC247 = str(Path(__file__).resolve().parent.parent / "bin" / "rc247")
CONFIG_DIR = Path(os.environ.get("XDG_CONFIG_HOME") or f"{HOME}/.config") / "rc247"
STATE_FILE = Path(os.environ.get("XDG_STATE_HOME") or f"{HOME}/.local/state") / "rc247" / "app.json"
TOKEN_FILE = CONFIG_DIR / "app-token"
PORT = int(os.environ.get("RC247_APP_PORT", "7247"))
MAX_RECENTS = 20
# How long to wait for a new server to print its session's link.
LINK_WAIT = float(os.environ.get("RC247_LINK_WAIT", "20"))

OPTIONS = {
    "mode": ["auto", "acceptEdits", "plan", "default", "dontAsk", "bypassPermissions"],
    "model": ["opus", "sonnet", "haiku", "fable"],
    "effort": ["low", "medium", "high", "xhigh", "max"],
}


class ApiError(Exception):
    def __init__(self, message, status=400, code="error"):
        super().__init__(message)
        self.status = status
        self.code = code


def write_private(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + ".tmp")
    tmp.unlink(missing_ok=True)
    with os.fdopen(os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), "w") as f:
        f.write(text)
    os.replace(tmp, path)


def token():
    if not TOKEN_FILE.exists():
        write_private(TOKEN_FILE, secrets.token_urlsafe(32))
    return TOKEN_FILE.read_text().strip()


def tailscale_ip():
    """This computer's Tailscale IPv4 address, or None while Tailscale is down."""
    if os.environ.get("RC247_APP_BIND"):
        return os.environ["RC247_APP_BIND"]
    try:
        out = subprocess.run(["tailscale", "ip", "-4"], capture_output=True, text=True, timeout=10)
    except (OSError, subprocess.TimeoutExpired):
        return None
    lines = out.stdout.split()
    return lines[0] if out.returncode == 0 and lines else None


def rc247(*args):
    try:
        out = subprocess.run([RC247, *args], capture_output=True, text=True, timeout=60,
                             stdin=subprocess.DEVNULL)
    except subprocess.TimeoutExpired:
        raise ApiError("rc247 took too long to answer", 504)
    if out.returncode != 0:
        message = re.sub(r"\x1b\[[0-9;?]*[A-Za-z]", "", out.stderr).strip()
        message = re.sub(r"^rc247: ", "", message, flags=re.M) or "rc247 failed"
        code = "untrusted" if "not trusted" in message else "error"
        raise ApiError(message, 409 if code == "untrusted" else 500, code)
    return out.stdout.strip()


# --- Recent folders and per-folder options, kept on this computer ---

state_lock = threading.Lock()


def load_state():
    try:
        state = json.loads(STATE_FILE.read_text())
    except (OSError, ValueError):
        state = {}
    return {"recents": state.get("recents", []), "saved": state.get("saved", {})}


def update_state(change):
    with state_lock:
        state = load_state()
        change(state)
        write_private(STATE_FILE, json.dumps(state, indent=2))


def add_recent(path):
    def change(state):
        others = [r for r in state["recents"] if r["path"] != path]
        state["recents"] = [{"path": path, "at": int(time.time())}, *others][:MAX_RECENTS]
    update_state(change)


def save_options(path, options):
    def change(state):
        state["saved"].pop(path, None)
        if options:
            state["saved"][path] = options
    update_state(change)


# --- Requests ---

def home_path(raw):
    """A folder in the home folder. Symlinks are followed: the user put them there."""
    if not isinstance(raw, str) or not raw.startswith("/") or "\0" in raw:
        raise ApiError("path must be absolute")
    path = os.path.normpath(raw)
    if path != HOME and not path.startswith(HOME + "/"):
        raise ApiError("That folder isn't inside your home folder", 403)
    if not os.path.isdir(path):
        raise ApiError(f"No such folder: {path}", 404, "missing")
    return path


def chosen_options(body):
    options = {}
    for key, allowed in OPTIONS.items():
        value = body.get(key)
        if value is None:
            continue
        if value not in allowed:
            raise ApiError(f"Invalid {key}: {value}")
        options[key] = value
    return options


def get_state(_query):
    state = load_state()
    return {
        "host": os.uname().nodename,
        "home": HOME,
        "projects": json.loads(rc247("projects", "--json")),
        "running": json.loads(rc247("ls", "--json")),
        "recents": [r for r in state["recents"] if os.path.isdir(r["path"])],
        "saved": state["saved"],
        "options": OPTIONS,
        "defaults": json.loads(rc247("defaults")),
        "disks": machine.disks(),
    }


def get_folders(query):
    path = home_path(query.get("path", [HOME])[0])
    hidden = query.get("hidden", ["0"])[0] == "1"
    folders = []
    try:
        with os.scandir(path) as entries:
            for entry in entries:
                if entry.name.startswith(".") and not hidden:
                    continue
                try:
                    if entry.is_dir():
                        folders.append(entry.name)
                except OSError:
                    continue
    except PermissionError:
        raise ApiError(f"No permission to open {path}", 403)
    return {"path": path, "folders": sorted(folders, key=str.casefold)}


start_lock = threading.Lock()


def is_running(path):
    return any(server["path"] == path for server in json.loads(rc247("ls", "--json")))


def wait_for_link(path):
    """The new session's link. Falls back to the server's own link, then to None."""
    deadline = time.monotonic() + LINK_WAIT
    while True:
        try:
            link = rc247("link", path)
        except ApiError:
            link = None
        if (link and "?environment=" not in link) or time.monotonic() >= deadline:
            return link
        time.sleep(0.5)


def post_start(body):
    path = home_path(body.get("path"))
    options = chosen_options(body)
    if body.get("remember"):
        save_options(path, options)
    elif not body.get("custom"):
        options = load_state()["saved"].get(path, {})
    with start_lock:
        running = is_running(path)
        if running and body.get("restart"):
            rc247("down", path)
            running = False
        if not running:
            args = ["up", path, "--session"]
            for key, value in options.items():
                args += [f"--{key}", value]
            if body.get("trust"):
                args.append("--trust")
            rc247(*args)
    add_recent(path)
    if running:
        return post_link({"path": path})
    return {"link": wait_for_link(path)}


def post_link(body):
    path = home_path(body.get("path"))
    try:
        return {"link": rc247("link", *(["--new"] if body.get("new") else []), path)}
    except ApiError:
        return {"link": None}


def post_stop(body):
    rc247("down", home_path(body.get("path")))
    return {}


def post_forget(body):
    path = body.get("path")

    def change(state):
        state["recents"] = [r for r in state["recents"] if r["path"] != path]
    update_state(change)
    return {}


def get_stats(_query):
    return {**machine.load(), "disks": machine.disks()}


def get_usage(query):
    def flag(name):
        return query.get(name, ["0"])[0] == "1"
    try:
        return machine.usage(query.get("path", [""])[0], large=flag("large"), fresh=flag("fresh"))
    except machine.Refused as e:
        raise ApiError(str(e), 400, "refused")


def post_delete(body):
    running = [server["path"] for server in json.loads(rc247("ls", "--json"))]
    try:
        result = machine.delete(body.get("paths"), running)
    except machine.Refused as e:
        raise ApiError(str(e), 403, "refused")
    for path in result["deleted"]:
        print(f"Deleted {path!r}", file=sys.stderr, flush=True)
    return result


GET = {"/v1/state": get_state, "/v1/folders": get_folders, "/v1/stats": get_stats, "/v1/usage": get_usage}
POST = {"/v1/start": post_start, "/v1/link": post_link, "/v1/stop": post_stop, "/v1/forget": post_forget,
        "/v1/delete": post_delete}


class Handler(BaseHTTPRequestHandler):
    server_version = "rc247"
    sys_version = ""
    timeout = 30

    def do_GET(self):
        url = urlsplit(self.path)
        self.answer(GET.get(url.path), lambda: parse_qs(url.query))

    def do_POST(self):
        self.answer(POST.get(urlsplit(self.path).path), self.read_body)

    def read_body(self):
        try:
            length = int(self.headers.get("Content-Length") or 0)
            if not 0 <= length <= 65536:
                raise ValueError
            body = json.loads(self.rfile.read(length))
            if not isinstance(body, dict):
                raise ValueError
        except ValueError:
            raise ApiError("Invalid request")
        return body

    def answer(self, handler, read_input):
        status = 200
        try:
            sent = (self.headers.get("Authorization") or "").encode()
            if not hmac.compare_digest(sent, f"Bearer {self.server.token}".encode()):
                raise ApiError("This phone isn't paired with this computer any more", 401, "unpaired")
            if handler is None:
                raise ApiError("Not found", 404)
            result = handler(read_input())
        except ApiError as e:
            status, result = e.status, {"error": str(e), "code": e.code}
        except Exception as e:  # keep the agent up, and tell the phone what broke
            print(f"{self.path}: {e!r}", file=sys.stderr, flush=True)
            status, result = 500, {"error": f"The agent hit an error: {e}", "code": "error"}
        data = json.dumps(result).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        # An unread request body would be parsed as the next request on a kept connection.
        self.send_header("Connection", "close")
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *_args):
        pass


class Agent(ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self, address):
        super().__init__(address, Handler)
        self.token = token()


def serve():
    waiting = False
    while True:
        ip = tailscale_ip()
        if ip:
            try:
                agent = Agent((ip, PORT))
                break
            except OSError as e:
                print(f"Can't listen on {ip}:{PORT} yet: {e}", file=sys.stderr, flush=True)
        elif not waiting:
            print("Waiting for Tailscale...", flush=True)
            waiting = True
        time.sleep(5)
    print(f"Listening on {ip}:{PORT}", flush=True)
    agent.serve_forever()


def pair():
    ip = tailscale_ip()
    if not ip:
        sys.exit("rc247: Tailscale isn't connected. Run `tailscale up`, then `rc247 app pair`.")
    code = "rc247://pair?" + urlencode(
        {"name": os.uname().nodename, "host": ip, "port": PORT, "token": token()})
    from qrcodegen import QrCode
    qr = QrCode.encode_text(code, QrCode.Ecc.LOW)
    size, border = qr.get_size(), 3
    print()
    for y in range(-border, size + border, 2):
        # Two modules per character, black on white whatever the terminal's theme.
        line = "".join(
            " ▀▄█"[qr.get_module(x, y) + 2 * qr.get_module(x, y + 1)] for x in range(-border, size + border))
        print(f"\x1b[30;107m{line}\x1b[0m")
    print("\nIn the rc247 app, tap Scan code. Or paste this in the app instead:\n")
    print(code)
    print("\nAnyone on your tailnet with this code can start sessions here. Unpair with `rc247 app reset`.")


def main():
    command = sys.argv[1] if len(sys.argv) > 1 else ""
    if command == "serve":
        serve()
    elif command == "pair":
        pair()
    elif command == "reset":
        write_private(TOKEN_FILE, secrets.token_urlsafe(32))
        print("Every phone is unpaired. Scan the new code to pair again.")
    else:
        sys.exit("usage: rc247_agent.py serve | pair | reset")


if __name__ == "__main__":
    main()
