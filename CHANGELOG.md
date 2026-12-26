# Changelog

The most important changes in each release. From 1.0.0 on they're OmaLauncher++'s,
dated when they were released on GitHub. The ones before are Omalauncher's, dated
when they were uploaded to Play.

## 2.10.0 (versionCode 52) – 2026-12-26

OmaLauncher++ can be the phone's assistant, removing something from home can be undone, and the
launcher comes in eight more languages, with Omalauncher 2.2.0 and 2.3.0 merged in: everything from
2.10.0-beta.1 below. The same build as 2.10.0-beta.1 apart from its version.

## 2.10.0-beta.1 (versionCode 51) – 2026-12-25

A pre-release with Omalauncher 2.2.0 and 2.3.0 merged in.

- OmaLauncher++'s own text comes in Romanian, Dutch, Swedish, Greek, Danish, Finnish, Norwegian and
  Slovak too, with the launcher. Hungarian and Indonesian now address you informally everywhere, as
  the rest of the launcher does.
- Undo after removing something from home covers Android widgets too.
- The store keeps its official tab, next to Omalauncher's animated wallpapers and entries that go
  together.
- Linux's shut down switch, the gestures and the app icon settings stay OmaLauncher++'s. The
  assistant opens settings › linux when Linux is shut down.
- proot carries Omalauncher's newest pipe fix and OmaLauncher++'s, which keeps Linux from freezing
  when Claude starts an MCP server.
- Fix: the private space stayed hidden after an update to Android 16 or newer when the drawer's old
  "hide while locked" switch had been left on. Only Android's own setting counts there now.

### From Omalauncher 2.1.0 to 2.3.0

- OmaLauncher++ can be the phone's assistant: hold the power button or swipe in from a corner, and
  the voice orb pops up over any app, already listening. It unlocks the phone first, and the texts
  and call log Android gives its assistant stay off for widgets until you allow them.
- Removing an app, folder or widget from home can be undone for a few seconds, with its place and
  its saved data.
- The store has animated wallpapers for home and the lock screen, and entries that go together, such
  as a face and its app drawer, install in one tap.
- A panel can dress the prompt bar under it with its own colors, font and corners (`bar`, owl 35).
- Voice runs a command only when the whole reply is a yes: "OK stop" used to approve it. "Always"
  covers only what the agent said it would do, and agents' questions show their choices.
- The editor keeps unsaved text when Android closes it, and asks before saving over a file that
  something else changed.
- A widget that works for over two seconds in one update is stopped, with a retry on its tile,
  instead of freezing the launcher. Many large widgets no longer run it out of memory at start.
- GPU acceleration works on phones with a Mali-G715, such as the Pixel 8 and 9.
- Two-finger scrolling on a touchpad scrolls Linux windows and terminals. The keyboard opens for a
  terminal inside an app, with the row of extra keys.
- Text, the accent, red and green stay readable in themes where they are too faint, and themes over
  200 MB install.
- Fix: a program waiting for typing froze everything else in its Linux window, a widget command that
  leaves a process in the background held up the next ones, widgets under 20 fps ran too often on a
  120 Hz screen, sound from Linux stuttered on some phones, edits from Linux to style.toml could take
  30 seconds to show, and pressing Home or opening Voice again during a backup crashed the launcher.

## 2.9.1 (versionCode 50) – 2026-12-20

Each home page can have its own background, an image or an animated wallpaper, and Linux no longer
freezes when Claude starts an MCP server: everything from 2.9.1-beta.2 and 2.9.1-beta.3 below. The
same build as 2.9.1-beta.3 apart from its version.

## 2.9.1-beta.3 (versionCode 49) – 2026-12-20

A pre-release: a home page's own background can be an animated wallpaper, and Linux no longer
freezes when Claude starts an MCP server.

- The page background strip in the home menu and Settings › pages offers the animated wallpapers
  after the images, so page 1 can animate while page 2 shows a still image. The launcher draws them
  itself, whether or not it's Android's wallpaper, and fade or slide works between any of them.
- An animated page background runs only while its page is on screen and the launcher is visible,
  and pauses behind the drawer, sharing, the widget picker and full-screen widgets. When the pages'
  own backgrounds cover home's animated wallpaper completely, that one pauses too.
- Pages' own backgrounds now also show while home's common wallpaper is animated.
- Agents set one with `background = "wallpaper-name.owl"` on a page's `[[page]]` in layout.toml.
- Linux no longer freezes when Claude starts an MCP server, which left Voice without an answer,
  `claude -p` hanging and the terminal and ssh stuck (a proot fix).

## 2.9.1-beta.2 (versionCode 48) – 2026-12-20

A pre-release: each home page can have its own background image.

- Long-press an empty spot on a home page and pick its background in the home menu, from the
  theme's images, your own, or a new one from the gallery; "like all pages" goes back to the common
  one. Settings › pages shows each page's background and sets it too, also for full-screen widget
  pages.
- Settings › style › page backgrounds chooses whether the images fade or slide with their pages
  while swiping. Pages showing the same image don't change.
- It works when the launcher is Android's wallpaper too, and frosted tiles, the prompt bar and the
  rails blur the image of the page they're on.
- A page's background is `background = "file"` on its `[[page]]` in layout.toml, so agents can set
  it; it moves with its page when pages are reordered. While home shows an animated wallpaper,
  pages' own images aren't drawn.
- The home menu scrolls when it's taller than the screen, as in landscape or on a cover screen.

## 2.9.0 (versionCode 47) – 2026-12-20

The first stable release since 2.6.0: everything from the 2.7.0, 2.8.0 and 2.9.0 betas below, with
Omalauncher 1.8.1 to 2.1.0 merged in. The same build as 2.9.0-beta.1 apart from its version.

## 2.9.0-beta.1 (versionCode 46) – 2026-12-20

A pre-release with Omalauncher 1.20.0 to 2.1.0 merged in.

- OmaLauncher++'s own text comes in Traditional Chinese, Thai, Czech and Hungarian too, with the
  launcher.
- Settings › backup is Omalauncher's: pick what goes in, and lock widgets' passwords and keys with a
  password. It also takes OmaLauncher++'s renamed and hidden apps, app timers, focus modes and
  scheduled jobs. A zip from OmaLauncher++'s own backup up to 2.8 still comes in with settings ›
  older backup.
- In the GitHub and F-Droid build, Omalauncher's screen agent (`omalauncher screen`) is a second
  accessibility service next to OmaLauncher++'s, which stays the one for gestures and locking the
  screen.
- `android.steps` keeps OmaLauncher++'s fields from owl 17 and reads Omalauncher's `available` and
  `today` too from owl 33; agents in Linux read the steps with `omalauncher steps`.
- Linux's shut down, settings › gestures and the icon settings stay OmaLauncher++'s.

### From Omalauncher 1.20.0 to 2.1.0

- Animated wallpapers for home and the lock screen, four of them with the launcher, and agents can
  write more (`wallpaper "name" { }`, owl 32). Home's pages can turn like paper (style › home screen
  › page turn), and full-screen panels can follow the screen's rounded corners.
- Widgets read the phone's sensors (owl 33): compass, barometer, light, temperature, humidity,
  motion and shakes. They play animated GIFs and WebPs, show photos picked on the phone
  (`pickImage()`), and can use pixel icons (owl 34).
- In the GitHub and F-Droid build, agents in Linux can see and use the phone's screen with
  `omalauncher screen`, asking before they tap or type in an app, and the voice bubble floats over
  other apps. Agents know what they can do on the phone.
- The launcher's icons can be drawn in pixels, and the voice orb is drawn as dithered pixel art.
- Linux apps can be uninstalled from the drawer with a long press, popular terminal apps are in the
  drawer as soon as they're installed, and settings › packages installs everything that's missing at
  once.
- The terminal has a warp-speed launch animation and a shift key on its key bar; terminals open
  faster, and Linux apps on a 90 Hz screen run at 60 fps.
- Smoother home, settings, store, files, voice and editor, with their disk and layout work off the
  main thread.
- Linux: proot 5.1.107.105, with about 1.7x faster tar; the built-in terminal runs on libghostty-vt
  1.1.0; setup no longer downloads cliamp.
- Fix: downloading Parakeet, the offline speech model, could never finish; app search stayed empty
  when Android listed no apps at start; a widget with a long Shader froze the launcher; and more,
  listed in Omalauncher's changelog.

## 2.8.0-beta.3 (versionCode 45) – 2026-12-11

A pre-release on top of 2.8.0-beta.2.

- Linux: GPU acceleration works again on Mali GPUs like the Mali-G715. The pinned PanVK-kbase goes
  back from 26.3.1, which can't create a Vulkan device there, to 0.1.0 RC3, the driver of every
  release up to 2.7.0-beta.1; it also has the VK_EXT_robustness2 that Mesa 26's Zink needs. The cause
  was 26.3.1 itself, not the phones' kernel as 2.8.0-beta.2 said. Older Mali GPUs like the Mali-G52,
  which RC3 doesn't know, stay in software. If the GPU check failed under 2.8.0-beta.1 or -beta.2,
  turn GPU acceleration on again in settings › linux.

## 2.8.0-beta.2 (versionCode 44) – 2026-12-11

A pre-release on top of 2.8.0-beta.1.

- Linux: when the GPU check in settings › linux fails, its log shows the last lines of vulkaninfo's
  output above "the driver did not load", not only that line. On some phones with a Mali-G715 the
  pinned PanVK-kbase can't create a Vulkan device on their current kernel, and the log now says so;
  apps there stay in software.

## 2.8.0-beta.1 (versionCode 43) – 2026-12-10

A pre-release with Omalauncher 1.14.0 to 1.19.0, and what its main branch has since, merged in.

- OmaLauncher++'s own text comes in Korean and Polish too, with the launcher.
- A double tap on home still runs any action settings › gestures offers, and now also counts on a
  face whose touch handlers don't take taps, not only on empty space. Locking the screen, by gesture
  or a widget's `launcher("lock")` (owl 30), goes through OmaLauncher++'s own accessibility service:
  Omalauncher 1.17.0's separate screen lock service isn't taken over.

### From Omalauncher 1.14.0 to 1.19.0 and since

- New terminal windows open in omaterminal, the launcher's own terminal, on new and existing
  installs; style › terminal goes back to foot. While an app starts there, a launch animation in the
  theme's colours fills the screen until the app's first screen shows; style › terminal picks which
  ones play.
- The store has a panel section, with a drawer category for app drawers: installing a panel asks
  which gesture opens it, and removing it puts that gesture back. Panels can be shared from
  settings › gestures with the same link and QR code as widgets.
- Widgets can read the phone's text messages by conversation and send a text on a tap
  (`android.sms`, `sms(...)`), and a phone app (examples/phone.owl) lists calls by day, searches
  contacts and has a keypad (`android.calls`, `calls(...)`, `paste()`, owl 29).
- Android apps can open with an animation (style › home screen, off by default), and the
  wallpaper's parallax can be turned off.
- The store shows names and descriptions in the launcher's language where it translates them, has a
  "new" tab, and a widget's store page shows its screen beside its tile.
- Voice keeps the screen on while it listens, speaks or the agent works, and its text can be
  selected and copied.
- Settings end with chips for Omalauncher's author on X, its GitHub repo and a hall of fame of
  community home screens and setups.
- Linux: GPU acceleration works again on Mali GPUs like the Mali-G57 (PanVK on Mesa 26.3.1); setup
  orders Arch Linux ARM's mirrors by the phone's country and retries a failed download on another
  mirror; proot 5.1.107.105 makes tar about 1.7x faster; OpenCode updates again on installs that
  got it from npm.
- Fix: a widget's step budget could stay spent, failing every expression until the file was
  recompiled; punctuation typed from a physical keyboard with a non-US layout came out wrong in the
  terminal; and more, listed in Omalauncher's changelog.

## 2.7.0-beta.1 (versionCode 42) – 2026-11-29

A pre-release with Omalauncher 1.8.1 to 1.13.0, and what its main branch has since, merged in.

- OmaLauncher++'s own text comes in Arabic, Persian, Italian, Turkish and Vietnamese too, with the
  launcher.
- The today widget keeps its "use my location" switch and the town the phone's geocoder names, next
  to Omalauncher's new choice of wttr.in or Open-Meteo.
- Linux's D-Bus session bus stays the one OmaLauncher++ runs for Linux notifications. Omalauncher's
  own session bus isn't taken over: both would listen on the same socket.

### From Omalauncher 1.8.1 to 1.13.0 and since

- Connected devices: other phones and Omarchy computers (the Omalauncher plugin) keep widgets, their
  values, the theme and the background in sync with this phone, over SSH to its Linux on the same
  network (settings › connected devices). It runs its own sshd on port 8122, beside OmaLauncher++'s
  SSH server.
- omaterminal, the launcher's own terminal, can open terminals instead of foot (style › terminal),
  and the ⌨ button in the corner of terminals and Linux apps can be hidden.
- Voice reads replies aloud with Supertonic, natural voices that run on the phone (145 MB download),
  and takes pictures and the clipboard. Widgets and owl apps can be changed by voice: "edit by
  voice" beside edit (`appAction("voice")`, owl 26).
- The launcher comes in Arabic and Persian, running right to left (owl 27), and in Vietnamese,
  Turkish and Italian.
- Linux runs on proot 5.1.107.102: cp -al of a folder with symlinks works, and Linux commands no
  longer keep running at full CPU after Android's phantom process killer. Chromium and VS Code open
  from their icons, and Linux comes with hostname and sudo.
- A Linux window that keeps changing takes about half the CPU to draw; frosted widgets, monochrome
  icons, 3D scenes and btop/top cost less, worked out in C.
- A Canvas draws 4000 calls per frame and a widget shows 64 images at once (owl 28).
- The community themes store sorts by newest and stars right away, and the store shows each
  widget's and app's AI rating as stars.
- A release's log no longer holds dictated text, agent output, a Linux app's command line and
  output, or the full URLs opened from Linux.
- Fix: checking widgets crashed Android 17 after some 700 previews; the today widget showed -0°
  just below freezing; a Galaxy Z Fold8's inner screen shows two pages; Linux setup no longer
  stops at pacman-key on kernels such as crDroid 4.14; and more, listed in Omalauncher's changelog.

## 2.6.0 (versionCode 41) – 2026-11-20

The first stable release since 2.5.0: everything from the 2.6.0 betas below, and Omalauncher 1.6.0 to
1.8.0.

- OmaLauncher++'s own text comes in French, Japanese and Ukrainian too, with the launcher.
- Widgets that need Linux say so while it's shut down, with their button to start it. Omalauncher
  1.7.0's own way to stop Linux isn't taken over: OmaLauncher++ keeps its shut down in settings ›
  linux and the quick settings tile.

### From Omalauncher 1.8.0

- The app drawer starts with an app store tile: the store is now a widget store and an app store,
  with the top five apps you haven't installed as big screenshots (`launcher("store:apps")`, owl 25).
- Voice can listen with Parakeet, speech recognition running on the phone itself (670 MB download
  in the voice settings, 25 European languages). It sends on a tap on the orb by default, shows
  what you say as a draft you can erase, takes "always" as an approval answer, shows Hermes'
  questions with their choices, and stops saying "one moment" while the agent works. The orb is the
  theme's accent in every state and tells them apart by how it moves.
- The launcher comes in French.
- A tap on a community theme opens its preview: its terminal colors, light or dark, its wallpapers
  large and zoomable, and about how much it downloads.
- Widgets can show the battery of the Bluetooth headphones or speaker media plays on (owl 25).
- Fix: a widget with a scrolling Row inside another scrolling Row no longer takes the launcher down.

### From Omalauncher 1.7.0

- Files, text and links can be shared to Linux from other Android apps: the share sheet lists it
  while Linux is installed, and what's shared is saved in ~/Downloads.
- The recent apps strip above the prompt bar is strip.owl (owl 24), yours to change like the drawer
  and the key bar: pinned apps, bigger icons, apps left out. Swiping up from it opens the drawer.
- The launcher comes in Japanese and Ukrainian.
- Voice: what you say or type while the agent is still writing stays below what it wrote so far,
  and Hermes without a provider gets a log in button.
- Hermes reviewing a shared widget has only its file tools, and installing or updating it no longer
  leaves 140 to 600 MB of downloads behind.
- The key bars tick lightly under a finger.

### From Omalauncher 1.6.0

- Hermes is in the coding agents list: it installs with its own installer (about 2.5 GB), starts
  with --yolo like on Omarchy, updates with the system update, and can be talked to on the Voice
  screen.
- Linux: programs that hard link files work (uv, pnpm, cp -al, git clone --local failed with
  "Operation not permitted"), replacing a hard-linked file no longer destroys its other copies,
  and a program in one window can talk to its own background process started from another.
- The Omarchy themes download is 79 MB instead of 180, and an interrupted download picks up where
  it stopped.
- Our widgets animate at half their rate while battery saver is on; a tap or a game in play stays
  smooth.
- Fix: a widget with a scrolling Column inside another scrolling Column no longer takes the
  launcher down.

## 2.6.0-beta.3 (versionCode 40) – 2026-11-15

- Fixes: omalauncher-mcp no longer stays behind spinning a CPU core after the agent that started it
  is gone.

### From Omalauncher 1.5.0

- Settings tells you when a newer OmaLauncher++ is out on GitHub releases, with a link to the
  release.
- Settings can show a message from Omalauncher's developer once, like a widget contest with a
  countdown, from announcements.json in the store repo; "don't show news again" turns them off.
- The launcher comes in Russian.
- Owl 23: widgets pick how strong a haptic is (`haptic("light")`, `"medium"`, `"strong"`), change
  the speed of what's playing (`media("speed", 1.5)`) and press its notification buttons
  (`media("action", id)`, from `android.media`'s `actions`) (#287, #291).
- Fixes: 3D models no longer flicker where their parts overlap, and one with a long thin sliver no
  longer runs the launcher out of memory; pacman works again after the app was killed mid-install
  (#273).

## 2.6.0-beta.2 (versionCode 39) – 2026-11-13

### From Omalauncher 1.4.0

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

### From Omalauncher 1.3.0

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

### From Omalauncher 1.2.0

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

### From Omalauncher 1.1.0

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

## 2.5.0 (versionCode 37) – 2026-11-13

- Each widget can have its own look: `opacity` (0 clear to 1 solid) and `border = false` on its tile in
  home's layout.toml, over the style's widgets.opacity and outline. Agents change them with the MCP tool
  `set_widget_look`.

### From Omalauncher 1.0.0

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

### From Omalauncher 0.20.0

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

## 2.4.0 (versionCode 35) – 2026-11-05

- The widget store has an official tab: the widgets that come with OmaLauncher++, ssh among them, installed straight
  from the app (offline too) and updated with it.

## 2.3.1 (versionCode 34) – 2026-11-05

- Fixes the launcher crashing on every start in 2.3.0.

## 2.3.0 (versionCode 33) – 2026-11-05

- An ssh widget (in the store's examples): the phone's address and port, a switch for the SSH server of
  settings › linux › ssh, and who's logged in; tap it for every address, sftp and scp commands, and the keys.
  Widgets read the server with `android.ssh` and switch it with `ssh("toggle")`, only from a tap;
  `launcher("ssh")` opens its settings.

## 2.2.0 (versionCode 32) – 2026-11-05

- Omalauncher 0.19.0 is merged in, with owl 18: Browser tiles (a web page in a tile, `web(...)` to steer it), a
  widget's `lock:` that holds the home screen still while it's in use, an `Input` of several lines, and widgets
  that read the phone's calendars (`android.calendar`) and show and change AirPods (`android.airpods`).
- `android.location` is the one this fork had since owl 17, now also as Omalauncher's owl 18 has it: `granted`,
  `available` once there's a place to read, and `location("request")` from a tap, besides `permission("location")`,
  so widgets made for either work. The place's name, region and country stay.
- Voice talks to Oh My Pi and Pi too.
- Home's double taps and two-finger gestures pause while a widget holds the screen, like the swipes.
- Fixes from upstream: a widget command printing hundreds of megabytes no longer runs the launcher out of memory,
  many regex matches in one widget update can't add up to a freeze, Voice no longer crashes in landscape with the
  keyboard up, and a widget's preview is saved off the main thread.

## 2.1.0 (versionCode 31) – 2026-11-02

- Omalauncher 0.17.0 and 0.18.0 are merged in. Voice is a spoken conversation with a coding agent (Claude Code,
  Codex, Grok, OpenCode, GitHub Copilot, Kimi or Cursor), opened from the drawer, the AI bar's mic or
  `omarchy-voice`, with its own language, voice and speed settings.
- The launcher comes in German and Simplified Chinese, OmaLauncher++'s own screens and words included.
- today and fetch shrink to 2x2; today keeps "use my location".
- Settings offers to make OmaLauncher++ the default home app while it isn't one.
- Speech goes online for a language with no offline model and uses a recognizer picked over Google's.
- On a slow tablet the drawer opens without a pause and faces with shaders swipe smoothly.
- Fixes: a widget preview the system refused to remove and listing apps when a system call fails partway no longer
  crash the launcher.

## 2.0.0 (versionCode 30) – 2026-11-02

- The bar searches everything: sums and unit conversions, Android's settings pages, apps' shortcuts, contacts
  (opt-in), files in Linux's home, pacman and AUR packages, and the web, each kind switched in settings › search.
- Any app can be hidden from the drawer, recent apps and search, or renamed everywhere (settings › hidden apps,
  `apps.toml`).
- Home has double tap, two-finger swipes and pinches, and every gesture can open a panel, an app, the shade, quick
  settings or recent apps, lock the screen, run a command or ask the agent.
- Focus mode hides what a profile leaves out and can turn on Do Not Disturb, by hand, by schedule or with
  `focus work` in the bar; app timers give apps a daily limit; widgets get `android.usage` and `android.focus`.
- Quick settings tiles: Linux, Terminal and Ask agent.
- Linux apps' notifications are Android notifications, with their icon, text, images and buttons; the guest has a
  D-Bus session bus for it.
- Snapshots of Linux before each system update, and restoring one to roll back (settings › linux › snapshots).
- An SSH server into Linux on port 8022, keys only by default, and the servers Linux listens on, to open or share
  on the LAN (settings › linux › ssh).
- Claude Code and Codex sessions each have a notification with their status, and Allow and Deny for permission
  requests.
- Scheduled agent jobs: a prompt, an agent and a schedule in `jobs.toml` or settings › agents › jobs, run headless
  on time, with their output in the jobs screen, a notification and the jobs widget.
- `omalauncher-mcp`, an MCP server that lets coding agents change home, widgets, the theme and the style through
  tools that check each change first, added to the agents' configs by itself.
- Widgets reach other apps with `intent(...)` and `broadcast(...)`, hear their broadcasts, and take values they
  set; they also get `android.location`, `android.steps` and `media("seek", seconds)`. These are this fork's owl 17
  additions.

## 1.0.1 (versionCode 28) – 2026-10-30

- OmaLauncher++ has an icon of its own: a terminal window in Hyprland's border with a prompt
  reading `>++`, so it no longer looks like Omalauncher on the same phone. Themed icons get
  the same shape.

## 1.0.0 (versionCode 27) – 2026-10-30

- The fork is OmaLauncher++ now, an app of its own (`dev.omalauncher.pp`) that installs
  next to Omalauncher, on its own versions. Settings › backup carries home, the style,
  widgets, faces, owl apps and themes over from an Omalauncher fork build.
- On top of Omalauncher 0.16.0: Android widgets on home, the private space on a drawer tab,
  swiping between drawer tabs, the drawer's letter rail, icon packs and icon styling, swipe
  down for the notification shade, shutting Linux down, and Mali on the Pixel 6 and 6a.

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
