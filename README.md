# Omalauncher Legacy

An experimental fork of [SimonSchubert/omalauncher](https://github.com/SimonSchubert/omalauncher).
Omalauncher was created by Simon Schubert and upstream contributors. The ARMv7
Alpine port was developed by AmanVerma0047 with assistance from Codex.

An Android home screen with the look of [Omarchy](https://omarchy.org), and an
optional Linux system next to your phone apps. Omalauncher runs the
system under proot, without root, and is its Wayland compositor: every Linux
window opens as its own Android task, with its own card in Recents.

## Experimental Android 10 release

[Download the FOSS APK for v0.1.0-legacy](https://github.com/AmanVerma0047/omalauncher-legacy/releases/download/v0.1.0-legacy/app-foss-debug-merged-audit.apk)

This fork adds an ARMv7 PRoot runtime for 32-bit ARM Android. On those devices,
the launcher sets up Alpine Linux 3.24 with apk and opens a Foot terminal.
On ARM64, it retains the upstream Arch Linux ARM backend.

### Supported devices and installation

- **Tested** on a physical Infinix X680D running Android 10 (API 29) with
  the **armeabi-v7a** Android ABI. Other ARMv7 devices running Android 10 or newer
  may work. The APK also includes the ARM64 runtime. ARM64 Arch boot and
  upgrades have not been regression-tested on hardware.
- Download and open the APK on your phone. Allow installation from the app
  that opened it if Android prompts you. With USB debugging and ADB, you can
  install or update it with `adb install -r app-foss-debug-merged-audit.apk`.
- The APK is a FOSS **debug build** tested from commit `3cec0368`.
  Android requires a matching signing certificate for an in-place update.
  Back up important data before replacing an installation signed with a
  different key. Uninstalling removes the app's private data, including Linux.
- Open Omalauncher, go to **Settings ? Linux**, and install Alpine. Once setup
  finishes, open **Terminal** from the launcher. Use `apk` or **Settings ?
  Packages** to manage Alpine packages.

### Screenshots on Android 10

Captured on the Infinix X680D running 32-bit Android 10. From left to right,
the launcher home screen with its Alpine terminal widget, the full terminal,
and the Packages screen searching for tree.

<p>
  <a href="art/android10/android10-home.png"><img src="art/android10/android10-home.png" width="31%" alt="Omalauncher home screen with an Alpine terminal widget on the Android 10 Infinix X680D"></a>
  <a href="art/android10/android10-alpine-terminal.png"><img src="art/android10/android10-alpine-terminal.png" width="31%" alt="Omalauncher terminal showing Alpine Linux 3.24.4, armv7l, and apk on Android 10"></a>
  <a href="art/android10/android10-alpine-packages.png"><img src="art/android10/android10-alpine-packages.png" width="31%" alt="Omalauncher Packages screen showing Alpine search results for tree on Android 10"></a>
</p>

### Known limitations

- Linux CI, sanitizer checks, and ARM64 Arch regression testing have not been
  fully verified. FOSS and Play lint passed locally. The full Windows unit
  suite had failures also seen on upstream, plus timing-sensitive failures
  that passed on focused reruns.
- Alpine uses Foot for terminal access. The Arch-specific AUR, guided agent
  installation, and GPU acceleration are unavailable on Alpine. Some widgets
  assume Arch package names or use pacman directly.
- The published APK used the checksum-verified official Sherpa ONNX 2.0.3
  AAR for the Windows audit build. The repository's source-build checks still
  apply to regular builds. The experimental tag identifies this distribution.
  The APK retains upstream's Android package ID and version metadata.

![The home screen in twelve Omarchy themes, each with different widgets](art/collage.png)

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/01.png" width="24%" alt="Screenshot">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02.png" width="24%" alt="Screenshot">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/03.png" width="24%" alt="Screenshot">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/04.png" width="24%" alt="Screenshot">
</p>

- **Themes**: all 23 Omarchy themes, with their wallpapers, applied to the
  launcher and to the Linux apps, plus the community themes from
  [omarchy.org/themes](https://omarchy.org/themes/), or your own in
  `~/.config/omarchy/themes`
- **Widgets** written in OWL, a small declarative language you can edit on the
  phone, plus a [widget store](https://github.com/SimonSchubert/omarchy-widgets)
- **Linux, optional**: Arch Linux ARM with pacman and the AUR on ARM64, or Alpine Linux with apk on ARMv7. Linux apps run in their own windows,
  terminal widgets, a file manager, and opt-in GPU acceleration on Mali and Adreno 6xx+ GPUs
- **Coding agents**: the bar at the bottom sends a prompt to Claude Code, Codex,
  Copilot, opencode and others, which open in a terminal
- No account, no ads, no tracking

Needs an ARM64 or ARMv7 phone with Android 10 or newer. Without Linux, the launcher still
has the themes, wallpapers, Android apps and the widgets that don't run commands.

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
agent can rewrite it. Here Grok sorts it into folders:

<img src="art/drawer-folders.webp" width="360" alt="Grok rewrites drawer.owl, and the app drawer opens sorted into folders">

### The `omalauncher` command

Scripts and agents in Linux reach the phone through `omalauncher`:

```sh
omalauncher location          # approximate {lat, lon, accuracy, time}
omalauncher calendar 7        # the events of the next 7 days (14 if not given)
omalauncher battery           # level, charging, temperature, health...
omalauncher airpods anc       # the connected AirPods: read them, or change a mode or setting
omalauncher notify "build done" "all tests passed"
omalauncher share report.pdf  # Android's share sheet, for you to pick an app
omalauncher folders           # the phone folders you let Linux reach
omalauncher ls Camera         # what's in one
omalauncher get Camera/IMG_1.jpg .          # copy from one into Linux
omalauncher put report.pdf Documents        # and back
omalauncher pick              # Android's file picker; what you pick is copied to ~/Downloads
omalauncher devices          # the other phones and Omarchy computers that sync with this one
omalauncher version           # the launcher's version and the commands it has
```

It prints JSON and only uses what the launcher was already allowed: it never
asks for a permission itself. Exit codes: 1 nothing to say (no location fix
yet, no AirPods connected), 2 wrong arguments, 3 the launcher isn't allowed
it, 4 the launcher isn't running or didn't answer. `omalauncher --help` has the details. The
coding agents are told about it, so you can ask one to tell you when a long
task is done. `phone`, its name before 0.20, still works.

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

Use a Linux host for the complete native build. Install the Android SDK
Platform 37.1 and the NDK pinned in `scripts/fetch-proot.sh`. Set up the SDK
via `ANDROID_HOME` or a local, ignored `local.properties` file. Use JDK 25
for the launcher build as in upstream CI and JDK 17 for the pinned Sherpa
build. The native scripts also need Git, Python 3, bsdtar and unzip.

```sh
python3 scripts/fetch-proot-armv7.py  # ARMv7 runtime, also runs on Windows
./scripts/fetch-proot.sh          # Termux's proot, built with patches/proot -> app/src/main/jniLibs (needs bsdtar, python3)
./scripts/fetch-ghostty-vt.sh     # optional built-in terminal on ARM64
JAVA_HOME=<JDK 17> ./scripts/fetch-sherpa.sh  # sherpa-onnx, voice's speech recognition -> app/libs (needs unzip)
./gradlew :app:assembleFossDebug
# With a device connected and a compatible signing key:
adb install -r app/build/outputs/apk/foss/debug/app-foss-debug.apk
# optional: skip the Arch Linux ARM download on an ARM64 device
adb push ArchLinuxARM-aarch64-latest.tar.gz /sdcard/Android/data/dev.omalauncher/files/
```

The ARMv7 PRoot fetch script also runs on Windows with Python. Use the
published APK if you only want to try the fork.

Tests: `./gradlew :owl:test :app:testFossDebugUnitTest`. `./gradlew :owl:owlJar`
builds `owl/build/cli/owl.jar`, the checker the widget store's CI runs.

In debug builds you can launch guest commands with
`adb shell am start -n dev.omalauncher/.MainActivity --es exec foot`.

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): the compositor, rendering, GPU
  acceleration, and how updates reach existing installs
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
- `scripts/`: fetching proot and theme colors, rendering icons, screenshots and widget previews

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
