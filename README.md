# rc247

Start Claude Remote Control servers in any project, from your phone.

Before heading out, run `rc247 on`. That starts a **launcher**, a `claude rc` server in this
folder. From the Claude app, open the `launcher` session and type `/up quartermaster` (or just
"start quartermaster"). A dedicated server starts in that project and shows up in the app a few
seconds later. Only the servers you ask for run, plus any always-on projects (see below).

Every server is a transient systemd user unit, so it doesn't need a terminal. When you're done
with remote work, `rc247 off` stops the launcher and every project server.

## Setup

```bash
ln -sfn "$PWD/bin/rc247" ~/.local/bin/rc247   # put rc247 on PATH
claude                                         # run once here and accept the trust prompt
```

You have to trust this folder itself. Trusting a parent folder is enough to run a server, but
Claude ignores this folder's `.claude/settings.json` until the folder is trusted, and those
settings are what pre-approve the launcher's `rc247` commands. The same goes for each project:
`rc247 up` warns you when a project's own permission rules will be ignored.

### Start the launcher at boot

```bash
systemctl --user enable "$PWD/systemd/autostart-rc247.service"
loginctl enable-linger "$USER"   # start user services at boot, not at login
```

The unit waits for a network connection, then runs `rc247 on`. To turn it off:
`systemctl --user disable autostart-rc247.service`.

## Phone app

An Android app that starts a session in one tap and opens it in the Claude app. It has your
projects, the folders you used recently, and a browser for everything else in your home folder.
Long press a folder to pick its permissions, model and thinking effort, once or for every tap. Running
folders are at the top, in lime, each with a **Stop** button.

It's designed with Material 3 Expressive. Every folder has its own shape, colour and letters, made from
its name (`ui/ProjectMark.kt`), and its shape morphs while a session starts. Lime only ever means running.
The font is [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex), cut down to the Latin
letters and the axes the app uses, under the
[Open Font License](android/app/src/main/res/raw/google_sans_flex_license.txt).

It reaches each computer over [Tailscale](https://tailscale.com), so it works away from home and
nothing is open to the internet. On each computer you want to control:

```bash
bin/rc247 app setup
```

This installs the agent as a user service that starts at boot, and shows a QR code. In the app, tap
**Scan code**. You can pair several computers and switch between them at the top of the app.

- `rc247 app pair` shows the code again, for another phone.
- `rc247 app reset` unpairs every phone and shows a new code. Use it if you lose a phone.

The code holds a token that can start sessions and delete files on your computer, so keep it private. The agent
(`agent/rc247_agent.py`) only listens on the Tailscale address, port 7247. If the app can't connect
and your firewall filters Tailscale traffic, allow that port on the `tailscale0` interface.

Starting in a folder that Claude hasn't been used in asks whether to trust it first.

### Load and storage

The chart button at the top of the app shows the computer's CPU, memory and disks. The numbers are live
only while that screen is open. Tap a disk to see what takes up space, as a map and a list, or switch to
**Large files** for everything over 100 MB and when it was last used. Tick files and folders to delete them.

- Deleting is for good: it skips the trash.
- The agent (`agent/machine.py`) refuses to delete keys and passwords (`.ssh`, `.gnupg`, `.secrets` and
  similar), folders the computer needs, such as `.config` or `Documents` themselves, folders with a session
  running, and anything outside your home folder that isn't on an extra disk.
- Measuring runs at the lowest priority, and goes on when you leave the app. One scan covers every folder
  inside. The results are kept on the computer (`~/.local/state/rc247/storage.db`), and measured again when
  they're over a day old or you tap the refresh button, which measures only the folder you're in.

Every 6 hours the app looks at each paired computer that's on, and sends a notification if a disk has under
10% or 20 GB left, whichever is less.

After updating this repo on a computer, restart its agent:

```bash
systemctl --user restart autostart-rc247-app.service
```

### Updates

The app updates itself from this repo's [releases](https://github.com/hassanaziz0012/rc247/releases). It
checks about once an hour and installs while it's closed; if it's open, it shows an **Update** button
instead. **Settings > Check for updates** does it right away. The first time, Android asks you to allow
rc247 to install apps. Before Android 12, every update needs a tap.

To publish one, raise the version in `android/app/build.gradle.kts`, merge it, and on `master` run:

```bash
android/release.sh "What changed"
```

It needs the release key (see below), because phones only accept updates signed with the same one.

### Build the app

Needs JDK 17 or newer and the Android SDK:

```bash
cd android && ./gradlew assembleRelease
```

The APK ends up in `android/app/build/outputs/apk/release/`. An update only installs over a build
signed with the same key, so put the release key (`rc247-release.jks`) and its
`keystore.properties` in `android/` first. Both are gitignored. Without them, the build uses this
computer's debug key.

### Test the app on a phone

`phone-ci rc247 [PR|branch]` tests a separate copy of the app on a real phone, without GitHub's emulators.
`.phone-ci.json` says how, and `tests/phone.py` is the test. It's a private script, not part of this repo.

## Commands

| At your PC | From the launcher session | |
|---|---|---|
| `rc247 on` / `rc247 off` | | Start the launcher and always-on projects / stop everything |
| `rc247 up <project\|path> [options]` | `/up <project>` | Start a server in a project, or any folder in your home |
| `rc247 down <project\|path>` / `--all` | `/down <project>` | Stop one or all project servers |
| `rc247 ls` | `/ls` | Show what's running |
| `rc247 projects` | | List folders you can start |
| `rc247 link <project\|path>` | | Print the link to a server's newest session |
| `rc247 logs <project\|path\|launcher>` | | Recent output from a server |
| `rc247 app setup` / `pair` / `reset` | | Set up the phone app, show its code, or unpair every phone |

`--mode` sets the permission mode for that server's sessions: `acceptEdits`, `auto`,
`bypassPermissions`, `default`, `dontAsk` or `plan`. Without it, every server rc247 starts
(the launcher included) uses `auto`. `--model` and `--effort` set those for one server.

New launcher sessions start on the newest Haiku at medium effort. New project sessions start on the
newest Opus at medium effort. Which version is newest depends on the installed Claude Code, so
`rc247 on` updates it before starting the launcher, and so does every boot. To change these defaults, edit `LAUNCHER_MODEL`/`LAUNCHER_EFFORT` and
`PROJECT_MODEL`/`PROJECT_EFFORT` at the top of `bin/rc247`. Inside a session you can still switch
with `/model` or `/effort`.

Projects are the folders next to this one (`~/Desktop/programming/*`), plus those inside a group
folder such as `android/` (`PROJECT_GROUPS` in `bin/rc247`), started by plain name. Set
`RC247_PROJECTS_ROOT` to use a different folder.

`home` is a reserved name for your home folder: `rc247 up home` starts a server in `~`. A folder
called `home` in the projects root is hidden by it. Sessions there start with your whole home
folder as their working directory, so be careful with `--mode bypassPermissions`.

Projects outside the projects root go in the `EXTRA_PROJECTS` map at the top of `bin/rc247`
(name -> folder). `study` is set up this way and points at `~/Documents/Study`.

### Always-on projects

Projects listed in `ALWAYS_ON` at the top of `bin/rc247` (currently `study`) start with
`rc247 on`, so also at boot, and restart whenever they exit. `rc247 down <project>`,
`rc247 down --all` and `rc247 off` still stop them, until the next `rc247 on` or boot.

## Tests

```bash
python3 -m unittest discover tests        # rc247 and the agent, against stand-ins for systemd and claude
cd android && ./gradlew testDebugUnitTest # the app
```

`scripts/screenshots.sh` saves pictures of every screen of the app, light and dark, with no phone or
emulator.

Pull requests also run the app on an emulator (`tests/emulator.py`), including a real self-update.

## Author

Built by [Hassan Aziz](https://hassandev.me).
