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

## Commands

| At your PC | From the launcher session | |
|---|---|---|
| `rc247 on` / `rc247 off` | | Start the launcher and always-on projects / stop everything |
| `rc247 up <project> [--mode M]` | `/up <project>` | Start a server in a project |
| `rc247 down <project>` / `--all` | `/down <project>` | Stop one or all project servers |
| `rc247 ls` | `/ls` | Show what's running |
| `rc247 projects` | | List folders you can start |
| `rc247 logs <project\|launcher>` | | Recent output from a server |

`--mode` sets the permission mode for that server's sessions: `acceptEdits`, `auto`,
`bypassPermissions`, `default`, `dontAsk` or `plan`. Without it, every server rc247 starts
(the launcher included) uses `auto`.

New launcher sessions start on Haiku 5.5 at medium effort. New project sessions start on Opus 5.5
at medium effort. To change these defaults, edit `LAUNCHER_MODEL`/`LAUNCHER_EFFORT` and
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

## Author

Built by [Hassan Aziz](https://hassandev.me).
