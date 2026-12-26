# OmaLauncher++

An Android home screen with the look of [Omarchy](https://omarchy.org), and an
optional Arch Linux ARM system next to your phone apps. OmaLauncher++ runs the
system under proot, without root, and is its Wayland compositor: every Linux
window opens as its own Android task, with its own card in Recents.

OmaLauncher++ is an fork of
[Omalauncher](https://github.com/SimonSchubert/omalauncher) by Simon Schubert,
with the features [below](#what-omalauncher-adds) on top. It's its own app
(`dev.omalauncher.pp`), so it installs next to Omalauncher rather than over it.
Download the APK from the
[releases](https://github.com/johannSo/omalauncher.pp/releases).

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/01.png" width="24%" alt="The manga face">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02.png" width="24%" alt="Arch Linux widgets and a terminal tile in Aetheria">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/03.png" width="24%" alt="A rocket-launch home screen in Redshift">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/04.png" width="24%" alt="Coding agent widgets in Tokyo Night">
</p>

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/05.png" width="24%" alt="Vantablack">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/06.png" width="24%" alt="Voice: talk to your coding agent">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/07.png" width="24%" alt="The terminal">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/08.png" width="24%" alt="The widget store">
  <img src="art/fork/01.png" width="24%" alt="Android widgets next to owl widgets on home">
  <img src="art/fork/02.png" width="24%" alt="The drawer's letter rail showing the apps under C">
  <img src="art/fork/03.png" width="24%" alt="The private space on its own drawer tab">
  <img src="art/fork/04.png" width="24%" alt="Style › app icons with an icon pack and a tint">
</p>

- **Themes**: all 23 Omarchy themes, with their wallpapers, applied to the
  launcher and to the Linux apps, plus the community themes from
  [themes.omarchy.org](https://themes.omarchy.org/), or your own in
  `~/.config/omarchy/themes`
- **Widgets** written in OWL, a small declarative language you can edit on the
  phone, plus a [widget store](https://github.com/SimonSchubert/omarchy-widgets)
- **Linux, optional**: pacman and the AUR, Linux apps in their own windows,
  terminal widgets, a file manager, and opt-in GPU acceleration on Mali and Adreno 6xx+ GPUs
- **Coding agents**: the bar at the bottom sends a prompt to Claude Code, Codex,
  Copilot, opencode and others, which open in a terminal
- No account, no ads, no tracking

Needs an arm64 phone with Android 10 or newer. Without Linux, the launcher still
has the themes, wallpapers, Android apps and the widgets that don't run commands.

## What OmaLauncher++ adds

- **Android widgets on home**: home's long-press menu › android widgets lists
  every widget your apps offer, with a preview and the cells it takes, and an
  app's long-press menu offers its own. They move, resize and swap like any
  tile, and `layout.toml` writes them as `{ android = "pkg/provider", id = n }`
- **Private space** (Android 15+): the drawer lists it on a private tab with a
  lock on its icons, and can lock it, unlock it and install apps into it. While
  it's locked, none of its apps show, in search either, and it can hide
  entirely. Private apps never go on home and aren't counted as recent
- **Drawer tabs by swipe**: swipe sideways to move between the personal, work
  and private tabs
- **Letter rail** in the drawer, Niagara-style: touch or drag along it to show
  only the apps under that letter
- **App icons without limits** (style › app icons, `[icons]` in `style.toml`):
  icon packs made for Nova, ADW, Apex, GO and the like, plus size, circle or
  squircle shape, the logo without its backdrop, grayscale, a tint from the
  theme or a gradient, labels on or off for home and the drawer, and
  silhouettes on home with colored icons in the drawer, or the other way round
- **Swipe down** can pull down Android's notification shade (settings ›
  gestures › swipe down)
- **Shut down Linux** in settings › linux: it ends every guest process and the
  foreground service, keeps files and packages, and stays off after a restart
  until you start it again
- **Mali on the Pixel 6 and 6a**: the pinned PanVK-kbase is RC3, which knows
  the Mali-G78
- **The bar searches everything**: besides apps, it does sums and unit
  conversions ("15% of 80", "5 km in mi"; Enter copies), and finds Android's
  settings pages, apps' shortcuts, contacts (opt-in), files in Linux's home,
  pacman and AUR packages ("install btop") and the web. An app the text names
  still opens on Enter; settings › search, or `[search]` in `style.toml`,
  turns each kind on or off
- **Hidden and renamed apps**: hide any app from the drawer, recent apps and
  search, or give it another name everywhere, from its long-press menu or
  settings › hidden apps. Typing a hidden app's full name still finds it unless
  you turn that off. Both live in `~/.config/omalauncher/apps/apps.toml`
- **More gestures**: double tap, two-finger swipes up and down, and pinches in
  and out, besides swiping up and down. Each opens the drawer, a panel, the
  shade or quick settings, locks the screen, shows recent apps, launches an
  Android or Linux app, runs a command or asks your agent (settings › gestures,
  or `double-tap = "lock"` in `style.toml`). Locking and recents use an opt-in
  accessibility service that reads nothing on screen
- **Focus mode and app timers** (settings › focus): profiles like "work" hide
  the apps they leave out from the drawer, search, recent apps and home, can
  turn on Do Not Disturb, and switch on by schedule or by typing
  `focus work 25m` in the bar. An app timer gives an app a daily limit, after
  which it opens to a "time's up" screen. Widgets get today's screen time
- **Quick settings tiles**: Linux (running or off, a tap starts or shuts it
  down), Terminal and Ask agent, added from settings › quick settings tiles
- **Linux notifications**: `notify-send`, GTK apps and build tools post Android
  notifications with their app's name and icon, formatted text, images and
  buttons; a tap brings the app's window back. The launcher runs the guest's
  D-Bus session bus for this
- **Snapshots of Linux** (settings › linux › snapshots): one is taken before
  every system update, and restoring it rolls back an update that broke
  something. Snapshots share unchanged files, and a restore swaps the whole
  system at once, keeping /root and /home unless you roll them back too
- **SSH into Linux** (settings › linux › ssh): an OpenSSH server on port 8022,
  keys only by default, with the `ssh` command and a QR code for each of the
  phone's addresses. The same page lists the servers Linux listens on, to open
  in the phone's browser or share on the LAN
- **Coding agent status**: Claude Code and Codex sessions each get a
  notification showing whether they're working, waiting for you or asking
  permission; Allow and Deny answer from the notification, and a tap opens the
  session's terminal
- **Scheduled agent jobs** (settings › agents › jobs, or
  `~/.config/omalauncher/jobs/jobs.toml`): a prompt, an agent and a schedule
  (`daily at 07:00`, `weekdays at 9`, a cron line). Jobs run headless on time
  through Doze, Linux starts for them, and their output shows in the jobs
  screen, a notification and the jobs widget
- **MCP server**: `omalauncher-mcp` lets coding agents change home, widgets,
  the theme and the style through tools that check each change first, list
  and open apps, and preview widgets. It's added to Claude Code, Codex,
  OpenCode, Copilot, Crush and Cursor's configs by itself
- **Widgets that talk to other apps**: `intent(...)` and `broadcast(...)` reach
  Tasker, Home Assistant or KDE Connect, a `broadcast("…")` source hears them,
  and with settings › values from other apps on, they can set values a widget
  reads from `source ext = external`
- **Location, steps and seeking for widgets**: `android.location` (rough, with
  the place's name) and `android.steps`, each asked for from a tap on a widget
  that says why, and `media("seek", seconds)`. The today tile can show the
  weather where you are

The icon options, the letter rail and swipe-down come from
[Omalauncher+](https://github.com/adrianratajczak/Omalauncher-Plus) by
adrianratajczak, rebuilt on `style.toml` and `drawer.owl`.

Here a drag along the rail narrows the drawer letter by letter, a swipe moves
to the private tab, and the private space locks and unlocks:

<img src="art/fork/drawer.webp" width="360" alt="Dragging along the drawer's letter rail, swiping to the private tab, and locking and unlocking the private space">

## Coming from Omalauncher

Settings › backup › export to a file in the old launcher (an Omalauncher fork
build from v0.16.0-tos.2 on), then import from a file in OmaLauncher++: home,
the style, your widgets, faces, owl apps and themes come over. Android widgets
come back as tiles to tap and add again, widgets' secrets have to be entered
again, and Linux isn't in a backup, so OmaLauncher++ sets it up again.

## Using it

The bar: the one input at the bottom of the home screen opens apps and asks
coding agents. Focusing it opens the list of Linux and Android apps; typing
narrows the list, and Enter opens the highlighted app or sends the text to the
agent. Short queries that name an app open it, sentences go to the agent; Tab
and the arrow keys move the highlight. Tap the agent's name to pick another
installed one; the choice is saved in `~/.config/omalauncher/agent`. Hold the mic to talk and release to send, or tap it to dictate
into the field. Speech is recognized by Android (on the device when the phone
supports it), so only text reaches Linux.

The app drawer is a widget too, `drawer.owl` in the widgets folder, so an
agent can rewrite it.

### The `omalauncher` command

Scripts and agents in Linux reach the phone through `omalauncher`:

```sh
omalauncher location          # approximate {lat, lon, accuracy, time}
omalauncher calendar 7        # the events of the next 7 days (14 if not given)
omalauncher battery           # level, charging, temperature, health...
omalauncher environment       # air pressure, altitude, light, temperature, humidity, where the phone has the sensor
omalauncher steps             # the steps walked today
omalauncher airpods anc       # the connected AirPods: read them, or change a mode or setting
omalauncher notify "build done" "all tests passed"
omalauncher share report.pdf  # Android's share sheet, for you to pick an app
omalauncher folders           # the phone folders you let Linux reach
omalauncher ls Camera         # what's in one
omalauncher get Camera/IMG_1.jpg .          # copy from one into Linux
omalauncher put report.pdf Documents        # and back
omalauncher pick              # Android's file picker; what you pick is copied to ~/Downloads
omalauncher devices           # the other phones and Omarchy computers that sync with this one
omalauncher devices sync Laptop theme off   # what syncs with one; also connect, disconnect
omalauncher-sync call widgets # a request to a device this phone follows
omalauncher screen            # what's on the screen; shot, open, tap, scroll, type, notifications, wait… (GitHub/F-Droid build)
omalauncher version           # the launcher's version and the commands it has
```

It prints JSON and only uses what the launcher was already allowed: it never
asks for a permission itself. Exit codes: 1 nothing to say (no location fix
yet, no AirPods connected, no such file), 2 wrong arguments, 3 the launcher
isn't allowed it, 4 the launcher isn't running or didn't answer.
`omalauncher --help` has the details. The coding agents are told about it, so
you can ask one to tell you when a long task is done. `phone`, its name before 0.20, still works.

`omalauncher screen` needs the build from GitHub or F-Droid and "screen lock
and agents" on in settings › permissions, an accessibility service Google Play
doesn't allow. With it an agent reads the screen and takes screenshots, and taps
and types in an app after you allow that app on a card that comes up. While a
voice conversation is going, its bubble then also floats over other apps: tap
to talk, hold to go back to the conversation, drag it onto the × to end it.

### Phone files

The launcher asks for no storage permission. Linux has `/sdcard`, but Android
shows it only the files Linux saved there itself: what it puts in
`/sdcard/Download` or `/sdcard/Documents` (pictures in `/sdcard/Pictures`), your
other apps see too (Android 11 and newer). For your own photos, downloads and
documents, add folders at the top of settings, permissions, in Android's folder
picker. Files shows them under "phone folders", where you can open, copy, move,
rename and delete files and copy them to and from Linux; agents reach them
through the `omalauncher` commands above. Android keeps the access until you
remove the folder there.

Files also get into Linux from Android's share sheet: while Linux is installed,
other apps' share sheets list **Linux**, and what you share there is saved in
Linux's `~/Downloads`, where `omalauncher pick` saves what you pick. A link or
text becomes a small `shared-<date>-<time>.txt` file.

Touch input in Linux windows: tap is a left click, long press is a right
click, drag scrolls; apps with touch support (foot, GTK) get real touch.

### Keyboard and gamepad

| Keys | Where | What it does |
| --- | --- | --- |
| Super+D | home | the app drawer |
| Super+T | home | a terminal |
| Super+Down | home | the swipe-down panel |
| Super+1..9 | home | home pages |
| Super+W | Linux window | close it |
| Super+Esc, gamepad B | Linux window, terminal tile | leave it without closing it, since Esc itself is theirs (the gamepad's buttons stay the launcher's) |
| Arrows, Tab, D-pad | home, drawer, panels, widgets | move between tiles and what takes taps, past the first or last tile to the next page |
| Right / Left | widget | into its own buttons / back out to its tile |
| Up | the bar | back to the tiles, or into the open drawer |
| Enter (A) | tile | open it; on a terminal tile, go into it, then type into it or restart it once it has exited |
| Menu, or hold Enter | tile | long-press it, which selects a home tile for editing |
| Esc (B) | drawer, panel, widget screen | close it, like Back |
| Arrows, Page Up/Down | long text (a license, a file being shared) | scroll until it has all been shown, a screenful at a time with Page Up/Down |
| Enter, then arrows | pages screen | pick a page up by its ≡ and move it, until Enter or Esc puts it down |
| Menu | notification in the swipe-down panel | dismiss it |

Android keeps Super on its own, Super+Space, Super+A and Super+Enter for
itself, so Omarchy's Super+Space and Super+Enter can't be used.

## Building

```sh
./scripts/fetch-proot.sh          # Termux's proot, built with patches/proot -> app/src/main/jniLibs (needs bsdtar, python3)
JAVA_HOME=<JDK 17> ./scripts/fetch-sherpa.sh  # sherpa-onnx, voice's speech recognition -> app/libs (needs unzip)
./gradlew :app:installFossDebug
# optional: skip the 830 MB download on the device
adb push ArchLinuxARM-aarch64-latest.tar.gz /sdcard/Android/data/dev.omalauncher.pp/files/
```

Tests: `./gradlew :owl:test :app:testFossDebugUnitTest`. `./gradlew :owl:owlJar`
builds `owl/build/cli/owl.jar`, the checker the widget store's CI runs.

In debug builds you can launch guest commands with
`adb shell am start -n dev.omalauncher.pp/.MainActivity --es exec foot`.

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): the compositor, rendering, GPU
  acceleration, and how updates reach existing installs
- [docs/RELEASING.md](docs/RELEASING.md): OmaLauncher++ releases, and Omalauncher's
  Play releases and store assets
- [app/src/main/assets/widgets/README.md](app/src/main/assets/widgets/README.md):
  the widget language
- [AGENTS.md](AGENTS.md): working on the code, as a person or a coding agent:
  build and test, the rules for changes, commit style

## Layout

- `app/`: the Android app (Kotlin, Jetpack Compose, and the JNI bridge in `src/main/cpp`)
- `owl/`: the widget language and the `owl` command line, plain Kotlin
- `art/`: SVG masters for the app, agent and store icons
- `store/`: Play listing sources (screenshot frames, privacy policy)
- `fastlane/`: the Play listing and the upload lanes
- `scripts/`: fetching proot and theme colors, rendering icons, screenshots and widget previews

## License

MIT, see [LICENSE](LICENSE), for the code and artwork of Omalauncher and
OmaLauncher++. The
coding agents' logos, the symbol font and Omarchy's theme colors are not
covered; [THIRD_PARTY.md](THIRD_PARTY.md) lists them with their sources and
licenses. The app also ships proot (GPL-2.0, built from Termux's source with
`patches/proot`), talloc and libandroid-shmem (LGPL-3.0 and BSD-3-Clause,
built from source the way Termux builds them) and libghostty-vt (MIT) with what it builds in, listed in
the app under settings › licenses.

OmaLauncher++ is an fork, not affiliated with or endorsed by Simon
Schubert's Omalauncher, Omarchy, Arch Linux, or the makers of the coding agents
it installs.
