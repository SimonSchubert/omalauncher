# Changelog

The most important changes in each release. The Play Store notes for a release
are in `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.
Dates are when the build was uploaded to Play.

## 2.5.0 (versionCode 64) – 2026-12-31

- The store shows every entry's source code before you install it. Tapping an author lists everything they made, and
  entries and author pages have a share button whose link opens them in the launcher.
- Linux, agents, widgets and Files can reach every file on the phone at /sdcard, once "all files" is on in settings ›
  permissions (GitHub and F-Droid builds only).
- Sliding on Gboard's space bar moves the cursor in terminals and Linux apps (#101), and a hardware keyboard's number
  pad and Caps Lock work there.
- Eleven more coding agents, such as Copilot, Pi and Amp, know the phone in any folder.
- Wallpapers are sharp at the screen's full size (#603).
- Widgets: clocks and polled sources catch up after the phone slept, and changes made while a connected device was
  unreachable sync once it's back. New in owl 37: grid.0.1 reads two levels, and parseTime takes a month without a day.
- Fix: a crash on an arrow key right after typing, the Home button that stopped working after a touch (#639), widgets
  and folders that lost their page or covered each other when the column count changed, edits lost when text changed
  while the editor saved (#612), hard-linked files lost when moved to a phone folder, Voice not hearing Japanese,
  Korean, Chinese and Vietnamese, Motorola's lock screen stretching the logo over live wallpapers (#631), and a
  built-in terminal that lost its card in recent apps (#638). About one in 200 of Arch Linux ARM's images was refused
  by Linux's setup.

## 2.4.0 (versionCode 63) – 2026-12-29

- Swiping down on home and double tap can open Android's notifications, its quick settings or any app, and the left and
  right half of the screen can each do their own (#371, #520). Widgets can open the notifications and quick settings too.
- The launcher comes in Catalan (#277), Croatian, Bulgarian and Slovenian, and the other translations read better.
- Community themes are a tab in the store, and animated wallpapers play in the store and in settings › style.
- Linux's setup checks Arch Linux ARM's signature on the system it downloads (#617), and setup and updates recover when
  Android stops the launcher while packages are being installed.
- Linux runs on proot 5.1.107.106, which starts programs faster, and OpenGL apps on the GPU on Mesa 26.2.8.
- Fix: crashes from a sensor that sends NaN, too many open files while typing, a style.toml or export the launcher can't
  read, a full disk, a folder linked to itself, widgets with far too much text, and closing Voice right after opening it
  on Android 13. Linux apps didn't open again once their card was gone from recent apps (#638). Large folders on home
  ran under the bottom bar (#627), apps opened from home were missing from the recent apps (#637), and calendar icons
  kept the day they were first drawn (#615). The key bar's copy and paste typed 5~ and 2~ in the built-in terminal, and
  Gboard corrected what was typed there.

## 2.3.0 (versionCode 62) – 2026-12-25

- Omalauncher can be the phone's assistant: hold the power button or swipe in from a corner, and the voice orb pops up
  over any app, already listening. It unlocks the phone first, and the texts and call log Android gives its assistant
  stay off for widgets until you allow them.
- Removing an app, folder or widget from home can be undone for a few seconds, with its place and its saved data.
- The editor keeps unsaved text when Android closes it, and asks before saving over a file that something else changed.
- The launcher comes in Swedish, Greek, Danish, Finnish, Norwegian and Slovak.
- A widget that works for over two seconds in one update is stopped, with a retry on its tile, instead of freezing the
  launcher until Android closes it (#532). Many large widgets no longer run it out of memory at start.
- GPU acceleration works on phones with a Mali-G715, such as the Pixel 8 and 9 (#510).
- Two-finger scrolling on a touchpad scrolls Linux windows and terminals (#423).
- The launcher's accent, red and green stay readable in themes where they are too faint; widgets keep the theme's own.
- Fix: community themes had no pictures since their site moved. Sound from Linux stuttered on some phones (#395). Enter
  ran an empty line with keyboards that hold on to the word, such as Yandex (#308). Edits from Linux to style.toml could
  take 30 seconds to show (#499). Switching Voice to typing threw away what it had heard (#606). The microphone buttons
  did nothing once Android stopped asking for the permission. Hard-linked files looked empty in the editor and Files,
  and Linux apps with a linked desktop entry were missing from the drawer. Media widgets could keep the last track's
  cover (#553), 3D models without a texture were black on some phones (#445), and app names on one home page didn't
  agree on showing (#343). Pressing Home or opening Voice again during a backup crashed the launcher.

## 2.2.0 (versionCode 61) – 2026-12-22

- The store has animated wallpapers for home and the lock screen: installing one asks which screen shows it (#586).
- Store entries that go together, such as a face and its app drawer, install in one tap (#587).
- The launcher comes in Romanian and Dutch, and every translation is reviewed against the English.
- A panel can dress the prompt bar under it with its own colors, font and corners (`bar`, owl 35) (#588).
- Voice runs a command only when the whole reply is a yes: "OK stop" used to approve it. "Always" covers only what the
  agent said it would do, agents' questions show their choices, and Grok takes a follow-up while it works.
- The keyboard opens for a terminal inside an app, with the row of extra keys (#537).
- Themes over 200 MB install (#544). Text in the launcher stays readable in themes with a faint muted color.
- Fix: a program waiting for typing froze everything else in its Linux window, such as `cat` in foot. A widget command
  that leaves a process in the background held up the next ones, and a stream could lose its last lines. Widgets under
  20 fps ran about 2.5 times as often on a 120 Hz screen (#526). Frosted glass had nothing to blur in the drawer and the
  swipe-down panel (#591). Widget edits could stay out until the launcher restarted (#563). A loop's item named x or y
  came out empty in `onTap` (#567). Long presses in a widget's popup counted as taps. Voice's settings didn't scroll, so
  the last ones were cut off in longer languages.

## 2.1.0 (versionCode 60) – 2026-12-20

- Home, widgets, style and settings can be exported to a file and imported in another install, such as when switching
  from Google Play to GitHub: settings › backup. Your other widgets stay, and passwords and keys saved in widgets can
  come along, locked with a password (#57).
- An export can list the Linux apps you installed, and settings › packages installs everything that's missing at once,
  after an import or when widgets need it.
- The prompt bar's agent menu shows each agent's icon.
- A long press in a face, app or panel goes to the nearest node with `onLongPress`, also from a child with only
  `onTap`, instead of opening the home menu.
- Fix: adding a widget crashed the launcher when the widgets folder was missing. A widget that keeps rebuilding a
  colored 3D model filled the memory until the launcher crashed. Themes and wallpapers stayed missing after a failed
  download until the next start.

## 2.0.0 (versionCode 59) – 2026-12-18

- Only in the version from GitHub and F-Droid, once its accessibility service is turned on: agents in Linux can see
  and use the phone's screen with `omalauncher screen`, asking before they tap or type in an app, and the voice bubble
  floats over other apps (#569).
- Agents know what they can do on the phone, such as using its screen where the launcher can, and say so when asked.
- The launcher's icons can be drawn in pixels (`icons.style = "pixel"`, or settings › style › launcher icons), and
  widgets can follow with `pixelIcons` and `"pixel:gear"` (owl 34).
- The voice orb is drawn as dithered pixel art, and turns into a green ring while it listens.
- The terminal's key bar has a shift key, for Shift+Tab and Shift+Enter.
- A new example widget, trail, shows a walk in pixel art.
- Play: steps aren't counted for now; `android.steps` reads available false.
- Fix: downloading Parakeet, the offline speech model, could never finish (#561). App search stayed empty when Android
  listed no apps as the launcher started (#565). The animated wallpaper crashed on Galaxy Z Folds and some Vivo
  phones. The screen outline was drawn too small on phones that report a wrong screen shape (#573).

## 1.22.0 (versionCode 58) – 2026-12-16

- Widgets read the phone's sensors (owl 33): which way it points (`android.compass`), the steps walked today
  (`android.steps`, once allowed), the barometer, light, temperature and humidity (`android.environment`), and how it's
  moved, shaken and turned (`android.acceleration`, `on a.shakes`, spin in `android.motion`). Agents in Linux read
  the same with `omalauncher environment` and `omalauncher steps`, and get compass, pedometer, shake-dice and
  barometer examples (#516, #481, #392).
- Smoother: home, its menu, settings › style, the widget store's search, files, voice and the editor no longer do
  their disk and layout work on the main thread, and animated widgets draw their text and moving paths with less
  work each frame.
- Linux apps on a 90 Hz screen run at 60 fps instead of 45.
- The first terminal after a launcher start no longer waits for fontconfig, and a burst of program output no longer
  holds up typing.
- Fix: the launcher crashed at start on a Galaxy S22 Ultra; a 3D widget that runs out of memory shows an error
  instead of taking the launcher down.

## 1.21.0 (versionCode 57) – 2026-12-15

- Animated wallpapers for home and the lock screen: four come with the launcher (northern lights, pixel mountains, a
  jellyfish and daniil43ru's digital eye), settings › style › wallpaper gives each screen an image or an animated one,
  and agents can write more (`wallpaper "name" { }`, owl 32). They hold still with battery saver on.
- The launcher comes in Traditional Chinese, Thai, Czech and Hungarian, with their own store listings.
- Linux apps can be uninstalled from the drawer with a long press. Popular terminal apps are in the drawer as soon as
  they're installed, with icons drawn in ASCII, and omaterminal is there too.
- The app store can go on home like any other app (launcher:store, owl 32).
- Terminals open faster: the launch animation ends as soon as the app has something to show.
- Settings and the stores open without a stutter when their frame fills the screen.
- Typing in home's terminal with the phone on its side shows the line being typed.
- Fix: a widget with a long Shader froze the launcher as it opened (#527), and one whose Shader crashes the graphics
  driver no longer takes the launcher down at every start; scrolling through the installed packages could crash
  (#528); opening voice settings could freeze (#529).
- Linux: setup no longer downloads cliamp; phones that have it keep it. The built-in terminal runs on
  libghostty-vt 1.1.0.

## 1.20.0 (versionCode 56) – 2026-12-12

- Home's pages can turn like paper: style › home screen › page turn › curl bends the sheet over as you swipe
  (home.page-turn, flat by default) (#505, #518).
- The launcher comes in Korean and Polish, with their own store listings.
- Full-screen panels can fill the whole screen, their frame running along its rounded corners (style › screens ›
  frame, screens.wrap).
- Widgets: animated GIFs and WebPs play (#504), photo = pickImage() shows photos picked on the phone, and
  radius: screen follows the screen's corners (owl 31). photo-panels is a new example face.
- The built-in terminal has a third launch animation, a warp-speed starfield, and style › terminal picks which ones
  play (terminal.splash).
- Swiping between home's pages and the app drawer's first opening are smoother.
- The store takes widgets, faces and apps up to 1.5 MB instead of 1 MB, and so does the computer link's put.
- Pressing Home while typing on home hides the keyboard (#470), and so does scrolling the app drawer (#485).
- Fix: a widget could stay on "too much work in one update" until its file changed (#482); a Grid in a Row that
  scrolls sideways crashed the launcher; OpenCode couldn't update on installs that got it from npm.
- Linux: proot 5.1.107.105, with about 1.7x faster tar.

## 1.19.0 (versionCode 55) – 2026-12-08

- New terminal windows open in omaterminal, the launcher's own terminal, on new and existing installs;
  style › terminal (terminal.built-in = false in style.toml) goes back to foot.
- While an app starts in the built-in terminal, a spinning ASCII torus or ripples fill the screen in the theme's
  colours and morph into the app's first screen. Typing, or 30 seconds with nothing on screen, ends it.
- Fix: an animation started from a tap while a widget idled at fps: 0 started up to a second late and jumped to
  its end (#452); a long press on a widget's text field opened the home menu (#454).
- Linux: proot's fast lane only skips tracing for its own syscalls (#349).

- App search ignores what separates words in a name: "clink" finds and opens C-Link, "steamlink"
  Steam Link.

## 1.18.0 (versionCode 54) – 2026-12-08

- The store has a panel section, with a drawer category for app drawers: installing a panel asks which gesture
  opens it (swipe up, swipe down or double tap), and removing it puts that gesture back. Panels can be shared
  from settings › gestures with the same link and QR code as widgets.
- Android apps can open with an animation, in style › home screen (home.app-animation, off by default) (#420),
  and the wallpaper's parallax can be turned off (home.parallax) (#433).
- Owl widgets see each app's icon colour in android.drawer and android.strip (color, hue, light), and a lazy
  Column scrolls to an item with scroll: n.
- Search fields in the store, the theme catalog, Linux packages and the home bar have a clear button.
- Voice keeps the screen on while it listens, speaks or the agent works, and its text can be selected and copied.
- Pulling down in the hall of fame reloads it.
- Fix: swiping back while a menu was open could crash the launcher; a widget idling at fps: 0 froze for up to a
  second when it started moving again; the weather widget's month was in the wrong case in Russian and Ukrainian.

## 1.17.0 (versionCode 53) – 2026-12-05

- A double tap on home can lock the screen or open a panel, set in settings › gestures, and widgets can lock
  it with launcher("lock") (owl 30). Locking uses an accessibility service that sees no events and reads
  nothing, in the launcher from GitHub and F-Droid only (#247, #419).
- The store shows widgets', apps' and faces' names and descriptions in the launcher's language where the
  store translates them (Chinese, German, Indonesian, Portuguese, Russian, Spanish and Turkish), and its
  English catalog otherwise.
- Omarchy 4.6: themes and configs come from v4.6.0, with the themes' new wallpapers.
- Linux setup recovers when pacman's database sync fails on a broken signature file (GPGME error: No data).
- Fix: punctuation typed from a physical keyboard with a non-US layout came out wrong in the terminal (#418).
- Fix: a widget's text field could crash the launcher when its lines changed while out of view (#437), and a
  widget showing the volume could make the launcher stop responding on a busy phone (#428).

## 1.16.0 (versionCode 52) – 2026-12-03

- Settings end with chips for @simonschubert on X, the GitHub repo with its star count, and a hall of
  fame of community home screens and setups as X posts. Its list comes from GitHub, so new posts show
  up without an app update.
- GPU acceleration works again on Mali GPUs like the Mali-G57: PanVK moves to Mesa 26.3.1 (#404).
- Linux setup orders Arch Linux ARM's mirrors by the phone's country and region, and a failed pacman
  download retries on another mirror (#400, #374, #382).
- Turning on text messages also allows sending them (#383), and on Android 15+ every install that
  didn't come from a store gets the hint to allow restricted settings (#377).
- The home screen shows its widgets sooner after the launcher restarts.
- Fix: the built-in terminal and SVG icons could come back blank from Recents (#403, #412).
- Fix: a widget with a complex SVG could make the launcher stop responding, and a long press on a
  widget right after a restart opened the home menu instead of selecting it.

## 1.15.0 (versionCode 51) – 2026-12-01

- Widgets can read the phone's text messages by conversation and send a text on a tap (android.sms,
  sms(...), owl 29, examples/messages.owl), in the launcher from GitHub and F-Droid. The launcher from
  Google Play, which Play doesn't let read texts, opens the messaging app with the text filled in, and
  agents there are told so before they build a messages app or a call history.
- A phone app (examples/phone.owl) lists calls by day, the phone's own with WhatsApp's and
  Messenger's, searches contacts and has a keypad; a long press on its number pastes a copied one
  (android.calls, calls(...), paste(), owl 29). The Play build keeps the phone's calls from its call
  notifications, since Play allows the call log only to the phone app (#321, #366).
- The launcher can be built by F-Droid: talloc, libandroid-shmem and sherpa-onnx are built from
  source, and a release builds to the same bytes on any machine.
- The app store has a "new" tab, a widget's store page shows its screen beside its tile, and an
  Input takes a font like a Text (owl 29, #367).
- Fix: a widget showing the phone's modes or location could make the launcher stop responding on a
  busy phone.

## 1.14.0 (versionCode 50) – 2026-11-29

- The today widget can take its weather from Open-Meteo instead of wttr.in, for when wttr is down or
  off for a place: a source row on its screen picks one (SimonSchubert/omarchy-widgets#620).
- The store shows each widget's and app's AI rating as stars, the average of every model that ranked
  it (Claude's and Grok's); tapping them shows each model's own.
- Agents in Linux get the launcher's guide from ~/.config/omalauncher/AGENTS.md, which stays up to
  date even after ~/AGENTS.md is edited, and Codex, OpenCode and Qwen Code find it from any project.
  The widget docs on the phone match the launcher again.
- Fix: the launcher crashed with "LayoutNode should be attached to an owner" when a face took away a
  Browser tile that was tapped.

## 1.13.0 (versionCode 49) – 2026-11-28

- Chromium and VS Code open from their icons in Linux, and an app whose command only starts it and
  exits keeps its window. Linux has a D-Bus session bus and a machine id, and comes with hostname
  and sudo.
- Linux runs on proot 5.1.107.102: cp -al of a folder with symlinks works, and Claude Code keeps
  cross-session messaging without a warning.
- The community themes store sorts by newest and stars as soon as the list shows (#358).
- The ⌨ button in the corner of terminals and Linux apps can be hidden (style › terminal).
- A Canvas draws 4000 calls per frame and a widget shows 64 images at once (owl 28).
- A release's log no longer holds dictated text, agent output, a Linux app's command line and
  output, or the full URLs opened from Linux (#355).
- Fix: checking widgets crashed Android 17 after some 700 previews; the built-in terminal didn't
  start programs on Android 10 to 12; a shared widget with a megabyte-long faulty line could run
  the launcher out of memory; the today widget showed -0° just below freezing; fastfetch printed
  "command not found" and an OS age of 20785 days.

## 1.12.0 (versionCode 48) – 2026-11-26

- The launcher comes in Arabic and Persian, its first right-to-left languages: its screens, menus
  and the stock widgets run right to left (owl 27), with home's pages, Linux windows and code left
  to right as before.
- omaterminal, the launcher's own terminal, can open terminals instead of foot (style › terminal):
  typing goes through the phone's keyboard as in any app, and it uses about half the CPU.
- A Linux window that keeps changing, such as an agent at work, takes about half the CPU to draw;
  frosted widgets, monochrome icons, 3D scenes and btop/top in Linux cost less, worked out in C.
- Fix: home could freeze building the drawer or the recent apps strip with a voice agent installed;
  a widget's http source didn't fetch again when its headers changed.

## 1.11.0 (versionCode 47) – 2026-11-25

- Voice reads replies aloud with Supertonic, natural voices that run on the phone itself: a 145 MB
  download under reading aloud in the voice settings, ten voices, 31 languages, offline.
- Voice takes pictures and the clipboard: the paperclip adds a photo or what's copied, and the
  keyboard's pictures and pasted ones go in while typing, with the next message, said or typed.
- A Galaxy Z Fold8's inner screen shows two pages (#281).
- Linux setup no longer stops at pacman-key with "needs to be run as root" on phones whose kernel
  clears ptrace event messages, such as crDroid 4.14 (#179).
- Less battery: connected devices share one SSH connection and wait for changes, and Linux's /proc
  stand-ins are scanned only while something reads them.
- Fix: a text field on a home tile or full-screen widget could raise the keyboard again after it
  closed (#237); top in Linux showed 0.0% CPU; a widget that compiled a moment after a failed save
  stayed invisible.

## 1.10.0 (versionCode 46) – 2026-11-22

- Connected devices: other phones with Omalauncher and Omarchy computers (the Omalauncher plugin)
  keep widgets, their values, the theme and the background in sync with this phone, over SSH to its
  Linux on the same network. A device is connected by scanning a code that is good for two minutes;
  settings › connected devices lists them with what syncs, their latest activity and a pause.
- The launcher comes in Vietnamese, with a Vietnamese store listing.
- Fix: crashes from another app's notification with unreadable extras, copying a lot of text in a
  Linux app, a screen started while a backup or device transfer runs, and widgets with a negative
  Grid gap, a Shader missing a bracket, a post() header Android won't send or a list nested
  thousands deep.
## 1.9.2 (versionCode 45) – 2026-11-22

- Fix: 1.9.0 and 1.9.1 still crashed at each start once a Voice setting (language, voice, speed,
  send after a pause) had been changed.
## 1.9.1 (versionCode 44) – 2026-11-22

- Fix: 1.9.0 crashed at each start on phones with Linux and an agent Voice can talk to, in the
  languages Parakeet knows (English, Portuguese, German and more).
## 1.9.0 (versionCode 43) – 2026-11-21

- Widgets and owl apps can be changed by voice: a selected tile has Voice's icon next to edit, and
  the drawer's and recent apps strip's long-press menus have "edit by voice", which opens Voice
  with the agent told which file to change (appAction("voice"), owl 26).
- Agents on the phone build an owl app when you ask for an app, a game or a tool, instead of a web page.
- Fix: searching the store for "now playing" finds now-playing (- and _ count as spaces).
## 1.8.1 (versionCode 42) – 2026-11-21

- The launcher comes in Turkish and Italian, with Turkish and Italian store listings.
- Fix: Linux commands no longer keep running at full CPU after Android kills a Linux process under
  them in the background (its phantom process killer); proot now takes every Linux process with it (#317).
- Fix: the update check no longer says "couldn't reach the mirrors" until a restart after Android
  killed a check in the middle of its sync (#322).

## 1.8.0 (versionCode 41) – 2026-11-19

- The app drawer starts with an app store tile: the store is now a widget store and an app store,
  with the top five apps you haven't installed as big screenshots (launcher("store:apps"), owl 25).
- Voice can listen with Parakeet, speech recognition running on the phone itself (670 MB download
  in the voice settings, 25 European languages). It sends on a tap on the orb by default, shows
  what you say as a draft you can erase, takes "always" as an approval answer, shows Hermes'
  questions with their choices, and stops saying "one moment" while the agent works. The orb is the
  theme's accent in every state and tells them apart by how it moves.
- The launcher comes in French, with a French store listing.
- A tap on a community theme opens its preview: its terminal colors, light or dark, its wallpapers
  large and zoomable (#319), and about how much it downloads.
- Widgets can show the battery of the Bluetooth headphones or speaker media plays on (#318, owl 25).
- Fix: a widget with a scrolling Row inside another scrolling Row no longer takes the launcher down.

## 1.7.0 (versionCode 40) – 2026-11-17

- Linux can be stopped and started again in settings › linux (#73): stopping ends every Linux app,
  terminal and agent and the foreground service without deleting anything, and it stays stopped
  across restarts until you start it there.
- Files, text and links can be shared to Linux from other Android apps: the share sheet lists it
  while Linux is installed, and what's shared is saved in ~/Downloads.
- The recent apps strip above the prompt bar is strip.owl (owl 24), yours to change like the drawer
  and the key bar: pinned apps, bigger icons, apps left out. Swiping up from it opens the drawer.
- The launcher comes in Japanese and Ukrainian (#311), each with a store listing.
- Voice: what you say or type while the agent is still writing stays below what it wrote so far,
  and Hermes without a provider gets a log in button.
- Hermes reviewing a shared widget has only its file tools, and installing or updating it no longer
  leaves 140 to 600 MB of downloads behind.
- The key bars tick lightly under a finger.

## 1.6.0 (versionCode 39) – 2026-11-15

- Hermes is in the coding agents list (#244): it installs with its own installer (about 2.5 GB),
  starts with --yolo like on Omarchy, updates with the system update, and can be talked to on the
  Voice screen.
- Linux: programs that hard link files work (uv, pnpm, cp -al, git clone --local failed with
  "Operation not permitted"), replacing a hard-linked file no longer destroys its other copies,
  and a program in one window can talk to its own background process started from another.
- The Omarchy themes download is 79 MB instead of 180, and an interrupted download picks up where
  it stopped.
- Our widgets animate at half their rate while battery saver is on; a tap or a game in play stays
  smooth.
- Fix: a widget with a scrolling Column inside another scrolling Column no longer takes the
  launcher down (the most reported crash on Play since 1.2.0).

## 1.5.0 (versionCode 38) – 2026-11-14

- The launcher comes in Russian, with the words Russian Android uses, and a Russian store listing.
- Android apps can take their icons from an installed icon pack such as Arcticons: style › icon
  pack; monochrome tints the pack's icons in the theme's accent (#120).
- Settings tells you when a newer Omalauncher is out: from Google Play, with an update button that
  opens Play's update screen (#190), or for the GitHub build, from GitHub releases, with a link to
  the release.
- Settings can show a message from us once, like a contest with a countdown, from
  announcements.json in the store repo; "don't show news again" turns them off.
- Owl 23: widgets pick how strong a haptic is (`haptic("light")`, `"medium"`, `"strong"`), seek
  what's playing (`media("seek", s)`), change its speed and press its notification buttons
  (#287, #291). now playing's progress bar is a slider where the player allows seeking.
- Fixes: 3D models no longer flicker where their parts overlap, and one with a long thin sliver no
  longer runs the launcher out of memory; pacman works again after the app was killed mid-install
  (#273); the GitHub build's update button no longer crashes on a phone without a browser.

## 1.4.0 (versionCode 37) – 2026-11-12

- Linux commands that look at many files run 2-8x faster with "fast system calls" on (pacman -Qk
  8x, ls -lR 6x, du 5x, grep -r 3x, git status 2x): a small library inside Linux answers stat,
  access, readlink, read-only open and similar calls itself instead of stopping for proot each
  time.
- Sunset heist: a brake button under the right thumb, and cars bump instead of passing through
  each other: police, race rivals, the takedown car and parked cars are solid like traffic.
- Agents building widgets lose fewer turns: owl-check draws a new preview after owl-send changed a
  state and says which cells the tile has on home. The bundled game examples drop boomtown, sky
  forge and last outpost.
- Home no longer redraws for every line a Linux install logs, and typing and drawing do less work.
- Fixes: AirPods no longer crash the launcher when their link stops.

## 1.3.0 (versionCode 36) – 2026-11-11

- Owl 22 brings 3D: a Canvas `scene(camera)` draws lit, fogged and textured models from cubes,
  spheres, cylinders, cones, planes, terrain, your own meshes or OBJ files, with vector math for
  games. `onTouch` sees every finger at once, and a Shader can sample images and take array
  uniforms. New example apps: sunset heist, a 3D city to drive, run missions in and escape the
  police, and canyon run, a low-poly flight down an endless canyon; plus boomtown, a city builder,
  sky forge, a shooter with a hangar of upgrades, and last outpost, tower defense.
- The store has two sections, widgets and apps; faces are now called full-screen widgets, with a
  tab of their own in the store.
- Apps that ask for 60 frames a second keep them however long they take to draw, and widgets that
  read fixed values draw faster.
- today, what's new, ntfy and github inbox refresh when their list is pulled down.

## 1.2.0 (versionCode 35) – 2026-11-10

- Owl 21: `android.motion` gives the phone's tilt from the gyroscope and accelerometer, and
  `every frame { }` runs each frame with `dt`. New example apps: space bounce, a tilt-to-fly
  arena shooter, and sky raid, a pixel-art plane shooter over five stages.
- Voice: the orb is a glossy blob in shades of its colour whose edge moves while it listens,
  speaks or works, more as you talk louder. Replies use the text-to-speech engine picked in
  Android's settings without a launcher restart, and voice settings say which voice the default
  is, like "default (Germany)".
- Linux no longer looks uninstalled after the launcher restarts: the old /tmp is deleted in the
  background, and while Linux starts, settings and the Linux screen say checking.
- Fixes: a widget Shader whose loops take over 1000 turns a pixel isn't drawn (the store review
  turns it away), so it can't freeze the screen; past 256 Wayland clients at once new ones are
  turned away, so a runaway Linux program can't run the launcher out of memory.

## 1.1.0 (versionCode 34) – 2026-11-10

- Linux commands under proot run 2-30x faster: proot keeps itself and processes making many
  syscalls on one fast CPU. The Linux screen has a switch for it, on by default, for phones or
  programs that do better without it.
- Apps with notifications show a dot on their icon, on home, on folders and in the drawer;
  Android's own dot settings decide, and it needs notification access. Owl 20: `dot` on the
  apps of `android.drawer` (#239).
- The terminal's input can be a normal text field, on by default, so the keyboard's suggestions,
  glide typing, dictation and clipboard work there: `terminal.keyboard-suggestions`, also in
  style › terminal (#271). Tapping a suggestion that changes letters already typed corrects the
  word (#251).
- Foldables: home stays upright on a cover screen, and the cover and unfolded inner screens can
  have layouts of their own, as `[cover]` and `[unfolded]` sections in layout.toml (#256, #257,
  #259).
- Fixes: turning a phone sideways no longer sends home back to page 1; a notification whose
  extras can't be read and a layout.toml tile placed past its own columns no longer crash the
  launcher.

## 1.0.0 (versionCode 33) – 2026-11-08

- Phone folders: folders picked in Android's folder picker at the top of the permissions
  screen show in Files, where their files can be opened, shared, renamed,
  deleted and copied or moved to and from Linux; agents reach them with `omalauncher folders`,
  `ls`, `get` and `put`, and `omalauncher pick` opens Android's file picker. No storage
  permission: on Android 11+ Linux also has /sdcard, with the files it saved there itself, so
  what it puts in Download or Documents other apps see.
- Settings has a permissions screen listing each permission, whether it's on and what uses it.
- The `phone` command is `omalauncher` now (`phone` still works), with exit codes that say why
  there is no answer, and more commands: `notify` (a phone notification on its own
  "agents and scripts" channel), `share` (Android's share sheet for Linux files), `battery`,
  `version`, and the phone folder commands. It answers in about 35 ms rather than 170.
- Linux follows the phone's DNS servers, a VPN's included, so tailnet and LAN names resolve;
  8.8.8.8 and 1.1.1.1 stay the fallback. An edited resolv.conf is left alone.
- Owl 19: `fps:` says how many frames a second a widget's animation needs; koi, the owl and the
  controls panel run at 10 to 30 rather than 60, which saves battery while home shows.
- Home can open on any page, a face too: `home.home-page` in style.toml (#270, #225).
- Claude Code no longer warns about cross-session messaging on every start in Linux.
- Fixes: an exited terminal tile stays stopped until tapped (#130); a widget's notification no
  longer replaces one from before the launcher restarted; an agent whose install finishes
  after the agents screen closed shows up right away; Voice keeps its log in ~/.cache.

## 0.20.0 (versionCode 31) – 2026-11-05

- Omarchy 4.5: themes and configs come from v4.5.0. Jade Horse and Starship join the themes
  and Osaka Jade leaves them; whoever has it picked keeps it. The boot intro videos stay out
  of the download.
- Coding agents: Qwen Code, MiniMax Code, Kiro CLI, Kilo, Devin CLI, Amp and Command Code, as
  in Omarchy 4.5's agent list. Voice talks to all of them but Amp (which has no ACP) over ACP,
  and to Antigravity (`agy acp`) too.
- Agents install one at a time, as two at once failed on mise's lock; a second one waits
  ("waiting…"). Removing an agent that's running stops Voice's copy first, or says to close
  it, instead of seeming to do nothing.
- Agents and scripts in Linux can ask for the phone's location, calendar and AirPods with
  `phone location`, `phone calendar [days]` and `phone airpods [control [value]]`, as far as
  the launcher was already allowed them; nothing asks for a permission. AGENTS.md tells
  agents what system they're in (Arch under proot, no systemd, pacman/yay and mise, what
  opens where). `x-www-browser` opens links in Android's browser.
- Voice does less work while it talks: only the conversation redraws, and the orb animates
  only while it shows.
- Fixes: an agent queued to install no longer stays "waiting…" after the Agents screen closes.

## 0.19.0 (versionCode 30) – 2026-11-04

- Browser tiles: a widget or face can show a web page in a tile of its own, drawn by
  Android's System WebView, https only and only at hosts written in the file, script off
  unless `js: true`. `onNavigate`, `onTitle` and `onProgress` follow the page and
  `web("back" | "forward" | "reload" | "stop")` steers it; a page's script waits while
  the launcher is behind another app or the screen is off (#255).
- A widget or face can hold the home screen still with `lock: mode == "play"`: while it's
  true the page turn, the swipe up and the long press stop, and a chip, Back or the widget
  stopping always give the screen back (#254).
- An `Input` takes `lines: 6`: what's typed wraps, the field grows up to that many lines and
  then scrolls, as a chat's message box. With `onSubmit`, Enter sends and Shift+Enter starts
  a new line (#248).
- Widgets can show and change AirPods: owl 18's `android.airpods` has each bud's and
  the case's battery, which buds are in, the listening mode and the settings, read
  over the AirPods' own link as Apple's devices do, and `airpods(...)` switches
  noise cancellation, transparency and adaptive and turns Conversation Awareness
  and the rest on and off; `examples/airpods.owl` shows them. `airpods("request")`
  from a tap asks for the Bluetooth permission, and only on Android 17 (16 QPR3 on a
  Pixel), which it needs; elsewhere `supported` is false and nothing asks.
- Widgets can know roughly where the phone is: owl 18's `android.location` gives an
  approximate place (a kilometre or two), only once `location("request")` from a tap
  has allowed it, and only while the widget shows. The bundled today widget has "use my
  location" for its weather; a typed city still wins.
- Widgets can show the phone's calendars: owl 18's `android.calendar` lists the next 14
  days of events, local and synced, each time of a repeating one on its own, without
  cancelled ones or those you declined, once `calendar("request")` from a tap has
  allowed it. All-day events run midnight to midnight wherever the phone is, each event
  has its color, and `calendar("open", e)` opens one in the calendar app.
  `examples/calendar.owl` shows the next events.
- Voice talks to Oh My Pi (over ACP) and Pi (over its RPC mode) too.
- Fixes: a widget command printing hundreds of megabytes no longer runs the launcher out of
  memory (its output stops at 4 MB); many regex matches in one widget update can't add up to
  a freeze; Voice no longer crashes in landscape with the keyboard up; a widget's preview is
  saved off the main thread.

## 0.18.0 (versionCode 29) – 2026-11-01

- Voice talks to Codex (over `codex app-server`), GitHub Copilot, Kimi and Cursor (over ACP)
  too, besides Claude Code, Grok and OpenCode. Its agent list has every one of them, and
  picking one that isn't installed installs it, with the install's log and a retry in place of
  the conversation.
- Voice has its own settings, from a gear in its top row: the language it listens and reads
  replies in, the voice for that language and how fast replies are read (1.25x by default).
  What Voice says itself is in that language too.
- When the agent says it isn't signed in, Voice offers [ log in ], which opens the agent in a
  terminal of its own.
- Voice's orb is a lit disc in the theme's accent, rings leaving it as you speak and a comet
  circling it while the agent works. On a tablet the conversation is centred and no wider
  than 560dp.
- Speech goes online for a language with no offline model, uses a recognizer picked over
  Google's (such as Transcribro), skips a stand-in one (FUTO Voice Input) for the speech app's
  own speak-now screen, and understands the three-letter languages Samsung's text-to-speech
  names.
- A job's log offers the whole log with a [ whole log ] button.
- Fixes: a widget preview whose window the system refused to remove and listing apps when a
  system call fails partway no longer crash the launcher; Voice brought back in a new process
  finds the agents again.

## 0.17.0 (versionCode 28) – 2026-10-31

- Voice: a spoken conversation with Claude Code, Grok or OpenCode as a launcher screen of its
  own, opened from the drawer, the AI bar's mic (holding it still dictates) or `omarchy-voice`.
  Each open starts a new conversation and the last one can be resumed; a type button switches
  to typing and reading, with nothing said aloud. It speaks and understands the launcher's six
  languages.
- The launcher comes in German and Simplified Chinese.
- Settings offers to make Omalauncher the default home app while it isn't one.
- today and fetch shrink to 2x2, and on a short or squeezed tile today's date takes one line so
  the forecast isn't cut off.
- On a slow tablet the drawer opens without a pause and swiping past a face with shaders runs
  smoothly.
- The store side by side opens on the grid's first entry rather than an empty pane.

## 0.16.0 (versionCode 27) – 2026-10-29

- Settings has a language: the phone's, or one the launcher has its text in. A pick brings
  every open screen back in it, and widgets' `strings { }` and `lang()` follow it too.
- The launcher comes in Spanish and Brazilian Portuguese (also for phones set to Portugal's),
  with the drawer, today, fetch, owl and key bar widgets translated. Play installs carry every
  language, not just the phone's. Indonesian uses the words Android itself does.
- A Linux job's log keeps up with progress bars instead of piling them up, holds 200 lines,
  and opens whole when tapped, red only where something went wrong, with [ copy ] for a bug
  report (#240).
- pacman installs bubblewrap again, so glycin and the GTK apps needing it upgrade (#243).
- With frosted glass, the recent apps and the prompt bar frost too, on home, in the landscape
  rail and over the open drawer.
- Owl 17: `ws(url)` listens to a WebSocket server, `send()` talks back and `on x each { }`
  runs for every message; `pin:` on `http`, `post` and `ws` trusts a LAN server's own
  certificate by its SHA-256; a scrolling Column or Grid takes `onPull` for pull to refresh.
- Fixes: picking a language no longer opens a terminal; home's long-press menu wraps its
  buttons instead of cutting the last one off; rendering a theme no longer empties a folder
  Omarchy's `current/theme` links to.

## 0.15.0 (versionCode 26) – 2026-10-28

- The launcher speaks Indonesian: with the phone set to Indonesian, all of its text, the
  drawer, the today, fetch and owl widgets and the terminal key bar's spoken key names are
  in Indonesian.
- Widgets can carry their text in more than one language: owl 16's
  `strings { en { ... } id { ... } }`, read as `str.name`, show the phone's language's with
  English where it has none, and texts can take values. `lang()` is the phone's language for
  APIs. Widgets recompile when the phone's language changes, and agents publishing a
  one-language widget are asked whether to add English.
- Coding agents take the theme as on Omarchy: Claude Code has an Omarchy theme to pick in
  /theme, Pi starts in it, and OpenCode follows the terminal's colors; running sessions
  recolor when the theme changes.
- A widget, face or app added from the store can be removed from its page in the store, and
  each store always has its installed tab.
- The empty page right of home's last invites a widget, with create with the agent and browse
  store, instead of a one-line hint.
- The store's built-in widgets, a terminal and a tile per coding agent, are one row that
  scrolls sideways.
- At a large Android font size, buttons that would squeeze a label to a letter a line go under
  it, in settings, the style screen and Files' selection bar, and settings' updates scroll with
  its rows.

## 0.14.0 (versionCode 25) – 2026-10-27

- Tapping a now-playing widget brings up the player's own screen, like a web app's
  window when one installed from a browser plays, rather than a new browser tab.
- A drawer can leave the keyboard down as it opens, for scrolling the apps rather
  than searching them: owl 15's `keyboard: false` in `drawer.owl`. Tapping the
  bar brings it up.
- Images go into a terminal as the path they're saved to in Linux's /tmp, which
  opencode and Claude Code attach: tap a screenshot or copied image in Gboard's
  clipboard suggestions, or paste an image copied on Android (Chrome's Copy image).
  Copied text pastes as before. The terminal key bar's new photos key, beside paste, opens Android's
  photo picker and pastes the photos picked the same way, several at once; above it, a `|` key. Owl 15's
  `pickImages()` does it in a key bar of your own.
- The today widget's weather screen switches between °C and °F when you tap the
  temperature's °C or °F, and keeps the scale picked; until then it follows the country.
- A widget can turn home to another page: `launcher("page:0")` shows the face left of
  page 1, as Super+1…9 does for pages 1 to 9, so a tile can lead to the face that shows more of it.
- Widgets can take dictation: owl 15's `speech("toggle")` turns the microphone on and off from a
  tap, and `source said = android.speech` has what's heard, as you speak and once you're done, so a
  widget can show it, run a command with it, or type it into a terminal with `on said.final`. The
  phone recognizes the speech, as for the prompt bar, and only the text reaches the widget (#84).
- Widgets can show how fast the phone charges: owl 15's `source p = android.power every 2s` has the
  battery's current in mA, its watts, the mAh it holds, Android's time to full and what the charger
  offers, the same units and sign on every phone (#226).
- Home's empty pages at either end can be turned off in style.toml or the Style screen:
  `home.empty-page-left = false` drops the one left of the leftmost page, and
  `home.empty-page-right = false` the one after the last page of tiles (#202, #205).
- GTK3 and wxWidgets apps (PrusaSlicer) leave out their own title bar and window buttons,
  which only took space on a phone; apps with their own header bar keep it (#215).
- A Linux window too big for the screen is drawn shrunk to fit, keeping its shape, instead of
  running off the right and bottom edges, and touches map back to it (#218).
- Fixes: a widget node with `clip: true` and a negative radius crashed home; a widget home
  placed on another page, or one moved there, stopped updating two pages away until the
  launcher restarted; a GTK app with a header bar kept asking how to decorate its window.

## 0.13.0 (versionCode 24) – 2026-10-25

- Faces can draw to the screen's edge: owl 14's `edge: true` runs a face under the
  status bar, and in landscape under a camera cutout or navigation bar at the side;
  `screenTop`, `screenLeft` and `screenRight` say how much those cover. Other faces
  now keep clear of a navigation bar at the side, which they ran under.
- A store face can have several pages, installed side by side. Each page stays
  yours to remove; an update replaces only the pages still on home, and the face's
  store page adds a removed one back. Publishing a face lets your agent add your
  other faces as its pages.
- Owl 14's `ripple: false` leaves out the ripple on a node that shows its press
  itself.
- Fixes: a face's bottom jumped after every reload or data update; the store's
  widgets/faces/apps toggle stayed round with square corners.

## 0.12.2 (versionCode 23) – 2026-10-25

- A store update no longer throws away changes made to a widget, app or face:
  settings' update leaves an edited one out and lists it as edited, and its store
  page says updating replaces the changes, as "update anyway" (a Play review).
- Home no longer crashes measuring or updating a tile on a page the pager had set
  aside ("measure/Apply is called on deactivated node", Play, 0.12.1).
- Animated Canvases draw about twice as fast.
- AGENTS.md and CLAUDE.md in the Linux home folder link the launcher's source.

## 0.12.1 (versionCode 22) – 2026-10-24

- Owl apps, panels, faces and screens ripple where they're pressed; a widget's tile
  on home and the key bar don't.
- Home's bar on a pinned owl app offers edit and share, as the drawer does (#197),
  and an app in a folder gets home's bar on a long press.
- A tap on a terminal's prompt line brings the soft keyboard back (#100). Pressing
  Home on home with nothing open goes back to page 1 (#201).
- Faster and lighter: home has its widgets in about half the time after start and
  shows complete rather than filling in; pages either side are made ahead; animated
  widgets, terminal tiles and Linux app windows draw at most 60 frames a second, and
  a terminal tile stops drawing while home is out of sight; the drawer's app list,
  owl apps' icons and the media source work off the main thread.
- Linux setup stops with an error naming the kernel fix on custom ROM kernels where
  it hung at "Initializing pacman keyring" (#105), and setup failing at once (too
  little space) no longer crashes the launcher.
- Fixes: Shift on a hardware keyboard with FlorisBoard in terminals and Linux windows;
  the home terminal tile stuck on its red file name after a relaunch; the first home
  after onboarding opened on page 2 on short screens; the today tile labelled cached
  forecast days wrong after midnight; android.battery said "on battery" when plugged
  in but not charging; system updates printed "Directory not empty" removing an old
  agent version (#196).

## 0.12.0 (versionCode 21) – 2026-10-23

- controls.owl, a control center for swiping down on home: the phone's switches,
  brightness, volume and where it plays, Do Not Disturb and the torch with their
  levels, what's playing, the next alarm and the notifications (reply, act, snooze,
  swipe away). Pick it in settings › gestures. Owl 13 adds what it uses:
  `settings(...)`, `dnd(...)` with `dndAllows`, `torch(level)`, the radios and more
  in `android.modes`, `android.sim`, `android.network`, `android.volume`'s output,
  notification actions, replies and snoozing, `drag` and `onDragEnd`.
- Widgets' glass is a setting: an opacity slider and frosted glass in Style
  (widgets.opacity, widgets.frost), terminal widgets included; the drawer and panels
  set how much they cover home. Owl 13's `tileOpacity` and `tileFrost` let a face or
  a widget's own cards match.
- Keyboards and gamepads reach the whole launcher: arrows or the D-pad move between
  tiles, recent apps, the bar, the drawer, panels, settings and what takes taps in a
  widget, with an accent ring; Enter opens, holding it or Menu long-presses, Esc or B
  goes back. Super+D opens the drawer, Super+T a terminal, Super+Down the swipe-down
  panel.
- Codex runs commands again (its sandbox failed on every command under proot).
  Agent updates delete the old versions and npm's cache, which left every upgraded
  agent installed twice.
- The store takes widgets, faces and apps up to 1 MB; an installed app opens from
  its store page; store cards decode their previews at the size they're drawn.
- Fixes: the mic crashed with some voice assistants (ChatGPT's) as the phone's
  speech recognizer; store previews were blank on Android 10 and 11; very large
  widget images ran out of memory; a widget too big for a share link crashed the
  share screen (it's shared by QR code now); a frost that comes out NaN crashed the
  launcher; the first key on setup could change the theme.

## 0.11.0 (versionCode 20) – 2026-10-21

- The terminal key bar is an owl file: keybar.owl, which you or an agent can edit
  like drawer.owl, with .stock-keybar.owl as the fallback. Settings › style shows
  whether it's stock, edited, has errors or removed, and sets its gaps and border
  width. Owl 12 adds `keybar "…" { }` files, `pressKey`, `typeText`, `latch`,
  `android.modifiers`, `onPress`/`onRelease` and `repeats`.
- Owl 12 also: `secret` state, kept encrypted with Android's keystore and sent only
  to the server written out in its request's URL; Input `password`; post's
  `method:` PUT, PATCH and DELETE; `toBase64`/`fromBase64`; `screenTop` for apps
  without a status bar. `requires { pacman: [] }` no longer makes a widget need Linux.
- Widget requests follow redirects themselves and send headers and bodies only to
  the server they name; a response over 1 MB fails rather than being cut; a failed
  post says why in err. A runaway regex or a huge value can't freeze or take down
  the launcher, and a stream's command stops when its widget lets go of it.
- Installing Linux checks for free space before downloading (it needs about 3 GB)
  and can be cancelled. Without Linux, a widget's edit and other agent buttons offer
  to install it instead of failing.
- Fixes: the status bar's icon colour after a fold or rotation; settings' subtitles
  in the White theme; a store widget that doesn't fit shows the page it went to; the
  store's previews use far less memory; Files handles links into /proc or out of
  Linux and opens .owl files in its editor; symbols the launcher's font lacks; the
  edit bar of a widget in home's top row.

## 0.10.1 (versionCode 19) – 2026-10-20

- The store's kind toggle showed a "panels" tab with no store behind it, and tapping
  it crashed the launcher; it lists widgets, faces and apps again.
- Going home while a backup or device transfer ran crashed (the process runs with a
  plain Application then); home now closes until the process restarts.
- Backups and device transfers leave out Linux (the rootfs and its setup records)
  and Omarchy's downloaded release: a restored phone shows Linux as not installed
  instead of a broken rootfs, and the backup fits Android's 25 MB quota. Before,
  a phone with Linux got no backup at all ("Size quota exceeded").

## 0.10.0 (versionCode 18) – 2026-10-20

- The app drawer is an owl file: drawer.owl, which you or an agent can edit, with
  .stock-drawer.owl as the fallback when it's removed or doesn't compile. Owl 11
  adds `panel "…" { }` files that a swipe on home opens (up: the drawer, down: from
  the top), picked in settings › gestures or style.toml, with the prompt bar's
  `query`, `enter`, `onSubmit` and `onKey`; `android.drawer`, `appAction`,
  `workApps`, `shortcuts()`, `rank` and `strongMatch` for the drawer's apps, search
  and menus. The Kotlin drawer is gone.
- Home's layout is a file: ~/.config/omalauncher/home/layout.toml lists home's
  pages in order and where every widget, app and folder sits. Moving things on the
  phone rewrites it, and an agent (or you) can edit it to move, resize, pin or
  reorder; problems show on home and in errors.txt next to it. A widget's `page:`,
  `order:` and `size:` only place it the first time.
- Owl 11 also: Column and Grid `lazy: true` and `reverse`, Image `label` for screen
  readers, Text `minLines`, `chunk(list, n)`, apps without a status bar or title
  row, and a Column in a Row or Flow is as wide as its content.
- owl review warns about widgets that poll more often than they need to.
- Faster: a Shader animates only when it reads time; Canvas text layouts are cached.

## 0.9.0 (versionCode 17) – 2026-10-18

- Faces: an owl file can be a whole home screen (`face "name" { }`, owl 10), left of
  page 1 like a stock launcher's feed, as many as you like, with an empty one
  inviting the next. The store has a faces tab (minimal, pixel, terminal); settings ›
  pages lists faces and tile pages to drag into order, edit or remove. A face can
  hide the status bar, runs under the navigation bar with `screenInset`, and takes
  both halves of an unfolded foldable.
- Owl 10: text `spans`, `fontWeight`, `letterSpacing`, linear and radial gradient
  backgrounds, `frost` (frosted glass over the wallpaper), fonts of a widget's own
  (asset, URL or Linux file), styled Canvas text, `Popup`, Input `underline: false`,
  `onLongPress`, `android.agents`, `android.recent`, `open(key)`, `ask(text)` and
  Image `icon:<key>`. A Text in a Row or Flow is as wide as its text. `android.apps`
  updates as apps change instead of being polled.
- Example widgets: the start page is redesigned; the ai bar rebuilds the prompt bar
  and recent strip in owl.
- Fixes: sharing a face or an app to the store; dragging pages in settings; a NaN
  font size, a damaged font file or `cmd("/")` no longer crash the launcher;
  `round()` of very large numbers.

## 0.8.1 (versionCode 16) – 2026-10-17

- Home's grid has 4 to 9 columns (6 by default); changing it moves every tile onto
  the new grid. A pages row keeps one page where a foldable would show two (#141).
- Style settings preview home and widgets as they change, and the terminal preview
  is drawn in place instead of starting a foot. The terminal font is a dropdown.
- A font for the launcher's text and widgets: Android's monospace, or one of Linux's
  monospace fonts.
- Local network: on Android 17+ a settings row asks for ACCESS_LOCAL_NETWORK, so
  widgets and Linux can reach devices like a printer or Home Assistant.
- Store updates for widgets and apps show in settings' system updates box, with
  pending packages and agents listed one per line.
- The home menu has the settings gear at its top right, like the drawer.
- Owl 9: `parseTime`, `fmtAgo`, `fmtNum`, `fmtTime` with a time zone and language,
  `random`, `shuffle` and `hash`; `set`, `remove`, `merge`, `reduce`, `scan`,
  `groupBy`, `toJson`, `capitalize`, `asin`, `acos`, `flatten` to a depth and
  `on x first`; handlers have `if`/`else` and `let`. Numbers print as JavaScript
  writes them (1792231445.5, not 1.7922314455E9).
- Fixes: a widget's text field lifts its tile above the keyboard like a terminal;
  home no longer stays sideways in portrait after a landscape app (before Android 14);
  a widget filling its page shows its edit bar inside it; Linux setup no longer
  hangs at "Installing cliamp" on phones with a small app heap.

## 0.8.0 (versionCode 15) – 2026-10-17

- Apps: an owl file can be a full-screen app (`app "name" { }`, owl 8) that opens
  from the app drawer, with its own Recents card. Back goes back a level inside it.
  The store lists apps like Braincup's brain games, Yoga and Linux commands; an app's
  page swipes through its screens, drawn in your theme.
- Widgets and apps can show images from the web (SVG drawn as vectors), play sounds,
  send HTTP POSTs and read the installed apps (`android.apps`). Values in URLs go
  through `enc()`, and the store's reviewer sees each URL a widget can reach.
- GPU acceleration for Linux apps on Adreno 6xx and newer (Turnip). The patched Mesa
  now ships in the app for Adreno and Mali, so OpenGL apps run on the GPU through
  zink, and windows with MSAA (PrusaSlicer's G-code viewer) no longer crash.
- Folders can have a name, set in place in their header.
- Home can hide the status bar.
- App search matches names with their accents stripped.
- The store marks widgets added in the last three days with a "new" badge and tab,
  and has more categories (sport, finance, media, games, pets). Its pages and
  settings pages opened from another have a back chevron.
- Themes installed from the catalog show its screenshot in the theme list.
- OpenCode 2 installs and updates again: agent installs and system updates update
  mise first and add node for OpenCode.
- Prompts start Antigravity and GitHub Copilot in interactive mode, and Antigravity
  in plan mode for untrusted prompts.
- Fixes: submitting to the store no longer crashes without a browser, links from
  Linux keep opening after an error, and turning the GPU on waits for package installs.

## 0.7.2 (versionCode 14) – 2026-10-14

- Text files open in the launcher's own touch-first editor, in the Omarchy theme,
  which is also Linux's `$EDITOR`: Android's selection and keyboard, line numbers,
  find, word wrap and a key row above the keyboard. Each file gets its own Recents
  card, and `git commit` waits until you close the message.
- Files is an Omarchy-style panel with its own icon, and can create a new file.
- Settings open in their own window with a Recents card, and come back as you left
  them after going home or to a terminal mid-install. The launcher's own screens
  open and close without animations.
- Terminals no longer flicker when the soft keyboard opens or closes.
- New coding agents from Omarchy's list: Oh My Pi, Ori, Muse Code and Kimi.
- Linux no longer installs lazygit, and fastfetch stays out of the drawer.
- Checking for system updates in settings records the check time again.
- The widget store's refresh button spins while it reloads.

## 0.7.1 (versionCode 13) – 2026-10-13

- Websites installed from a browser (Install app, or Add to home screen) show up
  on the home screen and in the app drawer, like other apps' shortcuts to home.
  Browsers didn't offer to install them before.
- Long-pressing an Android app in the drawer, the recent apps or on home lists its
  shortcuts, such as Maps' "Navigate home", a chat or Chrome's incognito tab. Tap one
  to open it, or its [+] to put it on the home screen.
- Apps that change their own icon, like Duolingo or X, no longer leave a blank
  tile on the home screen that won't open; it shows the new icon and opens the app.
- The now playing widget's play button works again when it seemed dead: after a
  long pause (Spotify) it opens the app so playback resumes, and for a player that
  can't play in the background (YouTube without Premium) it opens the app. Tapping
  the tile opens the app again on Android 14 and later.
- After you change the phone's language, app names, home tiles and widget dates
  follow it.
- Widgets that only animate some of the time, like a backdrop drawn while music
  plays, stop redrawing while they're still.
- The koi in the koi pond widget turn in arcs instead of flipping round.
- Keeping the theme setup suggests (Tokyo Night) no longer loses it, and its wallpaper,
  the next time the launcher starts.

## 0.7.0 (versionCode 12) – 2026-10-13

- The style lives in `~/.config/omalauncher/style/style.toml`, which you or an agent can edit
  from Linux; changes show within a second, and settings it can't read show in a banner.
  `defaults.toml` next to it lists every setting. Your earlier style carries over.
- New style settings, like Hyprland's: gaps between widgets and to the edges, border widths
  and colors, the focused border, and screen panels' gaps and borders.
- The status bar and the gesture bar can sit on the same glass as the widgets
  (style → system bars); they're bare by default.
- Widgets can show the next alarm and the phone's modes (Do Not Disturb, battery saver,
  ringer, torch), turn the torch on, share text, buzz, and draw app icons (owl 7).
- yay in a terminal no longer asks for root's password, and AUR builds no longer print
  "exec: -v: invalid option".

## 0.6.0 (versionCode 11) – 2026-10-12

- Apps from a work profile show up next to your own, marked with a briefcase,
  and dimmed while work apps are paused.
- Cloned apps carry the clone mark instead of the briefcase, from Android 15 on.
- With a work profile, the drawer splits into personal and work tabs; swipe sideways to switch.
- The work tab pauses work apps and turns them back on.
- Widget screens can raise the keyboard as they open, with `Input { focus: true }`.
- Swipe up on home to open the app drawer, like stock Android; settings → gestures
  can turn it off.
- The app list starts at the top, Linux apps first; closing the drawer clears the search.
- Widgets can follow your corner style, from square to round (owl 6).
- The widget store only takes widgets that pass values into commands safely, with `sh()` (owl 6).

## 0.5.0 (versionCode 10) – 2026-10-11

- Add your own themes, like Omarchy's, and your own picture as the background.
- Themes became the style screen, which also sets the terminal's font and text size.
- The terminal shows and types Chinese, Japanese and Korean, and characters like æ or ö.
- Tablets and wide screens get larger text and use the extra room.
- Terminal tiles are in the widget store.
- Coding agents no longer update themselves.

## 0.4.0 (versionCode 9) – 2026-10-10

- Share widgets as a QR code or a link, and open shared widgets in the launcher.
- Before adding a shared widget, see what it installs, every command it runs and
  what looks risky, or hand it to your agent to review.
- Publish your own widgets to the widget store without a GitHub account.

## 0.3.0 (versionCode 8) – 2026-10-09

- Folders on the home screen.
- Two home pages side by side on foldables.
- Linux apps and Android share the clipboard.

## 0.2.0 (versionCode 7) – 2026-10-08

- New app icon.
- GPU acceleration for Linux apps on Mali GPUs, like the Pixel 9a (Settings › linux).
- Publish your own widgets to the widget store with a long press.

## 0.1.3 (versionCode 6) – 2026-10-08

- Fix installing coding agents on some phones, like the Pixel 10.

## 0.1.2 (versionCode 5) – 2026-10-08

- Home works in landscape.
- Linux windows show up in Recents under their own name and icon.

## 0.1.1 (versionCode 4) – 2026-10-07

- The app list moved into the bar, with recently used apps above it.
- Widgets can open full screen.
- Fixes for many crashes from widgets, Linux apps and uninstalled apps.

## 0.1.0 (versionCode 1–3) – 2026-10-01

- First release: Omarchy themes and wallpapers, home screen widgets and the
  widget store, the Android app drawer, and optional Arch Linux with Linux apps,
  terminal widgets and coding agents.
