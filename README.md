# Omalauncher

An Android home screen with the look of [Omarchy](https://omarchy.org), and an
optional Arch Linux ARM system next to your phone apps. Omalauncher runs the
system under proot, without root, and is its Wayland compositor: every Linux
window opens as its own Android task, with its own card in Recents.

<a href="https://play.google.com/store/apps/details?id=dev.omalauncher"><img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" height="80"></a>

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
</p>

- **Themes**: all 23 Omarchy themes, with their wallpapers, applied to the
  launcher and to the Linux apps, plus the community themes from
  [themes.omarchy.org](https://themes.omarchy.org/), or your own in
  `~/.config/omarchy/themes`
- **Widgets** written in OWL, a small declarative language you can edit on the
  phone; so are full-page faces, apps and games, panels, the app drawer and
  animated wallpapers. A [store](https://github.com/SimonSchubert/omarchy-widgets)
  has reviewed ones
- **Linux, optional**: pacman and the AUR, Linux apps in their own windows,
  terminal widgets, a file manager, and opt-in GPU acceleration on Mali and Adreno 6xx+ GPUs
- **Coding agents**: the bar at the bottom sends a prompt to Claude Code, Codex,
  Copilot, OpenCode and others, which open in a terminal. They know the phone
  they run on, and [can change the launcher](#coding-agents-on-the-phone)
- **Voice**: talk to your agent and hear it answer, also over other apps when
  Omalauncher is the phone's assistant
- No account, no ads, no tracking

Needs an arm64 phone with Android 10 or newer. Without Linux, the launcher still
has the themes, wallpapers, Android apps and the widgets that don't run commands.

## Omaracle: only the voice agent

Omaracle is Omalauncher's voice agent as an app of its own, for any home screen:
you talk to a coding agent that runs in Linux on the phone, also from a popup
over other apps when it is the phone's assistant, and it uses your apps when you
let it. It has a repository of its own,
[omaracle-android](https://github.com/SimonSchubert/omaracle-android), with its
releases.

## Using it

The bar: the one input at the bottom of the home screen opens apps and asks
coding agents. Focusing it opens the list of Linux and Android apps; typing
narrows the list, and Enter opens the highlighted app or sends the text to the
agent. Short queries that name an app open it, sentences go to the agent; Tab
and the arrow keys move the highlight. Tap the agent's name to pick another
installed one; the choice is saved in `~/.config/omalauncher/agent`. Tap the
voice button for a spoken conversation with the agent, or hold it to say one
prompt and release to send; with an agent Voice can't talk to, a tap dictates
into the field. Speech is recognized by Android, or by TinyASR or Parakeet on
the phone if you download one in Voice's settings, so only text reaches Linux.

The app drawer is a widget too, `drawer.owl` in the widgets folder, so an
agent can rewrite it. Here Grok sorts it into folders:

<img src="art/drawer-folders.webp" width="360" alt="Grok rewrites drawer.owl, and the app drawer opens sorted into folders">

### Coding agents on the phone

Settings installs the agents (Claude Code, Codex, OpenCode, Grok, Copilot and
more). Each session starts with instructions the launcher writes and keeps up to
date, so you can ask for a widget, a game, a theme or a tidier home without
explaining the phone first. What an agent, or you, works with in Linux:

| Path or command | What it is |
| --- | --- |
| `~/.config/omalauncher/AGENTS.md` | the guide to this Linux, the launcher and the phone; `~/AGENTS.md` and `~/CLAUDE.md` are copies you can edit |
| `~/.config/omalauncher/widgets/` | widgets, faces, apps, panels, the drawer and wallpapers (`.owl`), with the language's docs in `README.md` and `docs/`, and `examples/` |
| `~/.config/omalauncher/style/style.toml` | the look and the gestures; `defaults.toml` lists every setting |
| `~/.config/omalauncher/home/layout.toml` | what's on home, and where |
| `~/.config/omarchy/themes/<name>/` | your own themes |
| `owl-check <file>` | a widget's errors, and a picture of it with live data |
| `owl-send <file> set <state> <value>` | changes a running widget from a script; `refresh` runs its sources |
| `omalauncher` | the phone: see below |

A saved widget, style or layout shows on the phone within a second.

### The `omalauncher` command

Scripts and agents in Linux reach the phone through `omalauncher`:

```sh
omalauncher location          # approximate {lat, lon, accuracy, time}
omalauncher calendar 7        # the events of the next 7 days (14 if not given)
omalauncher battery           # level, charging, temperature, health...
omalauncher environment       # air pressure, altitude, light, temperature, humidity, where the phone has the sensor
omalauncher steps             # the steps walked today
omalauncher airpods anc       # the connected AirPods: read them, or change a mode or setting
omalauncher modes             # Do Not Disturb, ringer, torch, Wi-Fi, brightness...
omalauncher dnd on            # Do Not Disturb; also off, priority, alarms, none
omalauncher torch 50          # the torch: on, off or a brightness
omalauncher volume 30 ring    # a volume (media unless named); without arguments it reads them
omalauncher media next        # what's playing, or play, pause, next, previous, seek...
omalauncher alarm             # the next alarm
omalauncher sms               # the text threads; `sms thread <id>` reads one
omalauncher sms send +4912345 "on my way"   # sends a text, after you said yes on a card
omalauncher calls             # the last calls; `calls call <number>` starts one, after a yes too
omalauncher contacts anna     # the contacts whose name has it, with their numbers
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
you can ask one to tell you when a long task is done. The Play build doesn't
count steps and can't read or send texts. `phone`, its name before 0.20, still works.

Sending a text and starting a call ask you first, on the card `omalauncher
screen` uses for the messaging and the phone app, so they need "screen lock and
agents" on too. Without it, `omalauncher sms write` and `omalauncher calls dial`
open the app filled in for you to send or call.

`omalauncher screen` needs the build from GitHub or F-Droid and "screen lock
and agents" on in settings › permissions, an accessibility service Google Play
doesn't allow. With it an agent reads the screen and takes screenshots, and taps
and types in an app after you allow that app on a card that comes up. While a
voice conversation is going, its bubble then also floats over other apps: tap
to talk, hold to go back to the conversation, drag it onto the × to end it.

### Phone files

Linux has the phone's storage at `/sdcard`. In the build from GitHub or F-Droid,
turn on "all files" in settings, permissions, and it holds every file on it, for
Files, agents, widgets and scripts (Android 11 and newer; not memory cards).
Android keeps `/sdcard/Android/data` closed even then.

Without it, and in the Play build, which can't ask for it, Android shows
`/sdcard` only the files Linux saved there itself: what it puts in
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
| Super+Down | home | what swiping down opens |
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
./scripts/fetch-ghostty-vt.sh     # libghostty-vt, the built-in terminal's engine
JAVA_HOME=<JDK 17> ./scripts/fetch-sherpa.sh  # sherpa-onnx, voice's speech recognition -> app/libs (needs unzip)
./gradlew :app:installFossDebug
# optional: skip the 830 MB download on the device; only the current image passes the signature check
adb push ArchLinuxARM-aarch64-latest.tar.gz /sdcard/Android/data/dev.omalauncher/files/
```

Tests: `./gradlew :owl:test :app:testFossDebugUnitTest`. `./gradlew :owl:owlJar`
builds `owl/build/cli/owl.jar`, the checker the widget store's CI runs.

In debug builds you can launch guest commands with
`adb shell am start -n dev.omalauncher/.MainActivity --es exec foot`.

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): the compositor, rendering, GPU
  acceleration, and how updates reach existing installs
- [docs/wayland-in-kotlin.md](docs/wayland-in-kotlin.md): how the Wayland
  compositor works, in depth
- [docs/translations.md](docs/translations.md): tone and terms of each language
- [docs/RELEASING.md](docs/RELEASING.md): Play releases and store assets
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
- `scripts/`: fetching proot, the other native libraries and theme colors, working a debug build on a device
  (`dev.sh`), rendering icons, screenshots and widget previews
- `patches/`: our changes to proot
- `docs/`: how it works, and design plans of features that have landed

## License

MIT, see [LICENSE](LICENSE), for Omalauncher's own code and artwork. The
coding agents' logos, the symbol font and Omarchy's theme colors are not
covered; [THIRD_PARTY.md](THIRD_PARTY.md) lists them with their sources and
licenses. The app also ships proot (GPL-2.0, built from Termux's source with
`patches/proot`), talloc and libandroid-shmem (LGPL-3.0 and BSD-3-Clause,
built from source the way Termux builds them) and libghostty-vt (MIT) with what it builds in, listed in
the app under settings › licenses.

Omalauncher is an independent project and is not affiliated with or endorsed
by Omarchy, Arch Linux, or the makers of the coding agents it installs.
