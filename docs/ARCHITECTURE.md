# Architecture

How Omalauncher is put together, for anyone working on it.

An Android home-screen launcher that runs Arch Linux ARM under proot and acts
as its Wayland compositor. The home screen (widgets, pinned apps, the bar
and its app list) is Jetpack Compose; every Linux window opens as its own Android task,
so it gets a Recents card and behaves like a separate app.

Linux is optional. Without it the launcher still has Omarchy's themes and
wallpapers, Android apps from the bar and the widgets that don't run commands.
Everything else is offered as an install from settings › linux and wherever
it appears: Linux apps, terminal widgets, coding agents, pacman and Files.
Widgets that need Linux (`Program.needsLinux`: cmd, stream and file sources that aren't `optional`, `Terminal`,
run/terminal/app actions, `requires`) show as placeholders in their cells until
it's installed. Removing Linux deletes `files/arch` only.

Launcher data that the guest also uses lives outside the rootfs and is bound
into it by proot (`storage/LauncherData.kt`), so installing or removing Linux
never touches it: `files/omarchy` is `~/.local/share/omarchy` and
`files/widgets` is `~/.config/omalauncher/widgets`.

## Source layout

Paths are under `app/src/main/kotlin/dev/omalauncher/` unless they start with a
module folder; the OWL language is under `owl/src/main/kotlin/dev/omalauncher/widgets/`.

The libraries the `scripts/fetch-*.sh` scripts build are in `app/` too
(`src/main/jniLibs`, `src/main/cpp/ghostty-vt`, `libs`), gitignored.

[Omaracle](https://github.com/SimonSchubert/omaracle-android), the app with
only the voice agent, shares no code with this repository. It started as a copy
of the launcher's, so a bug in Linux, the agents or Voice may be in both, and
each is fixed in its own repository.

- the package root: the `Application`, `Runtime` (the one object that holds
  the launcher's services and wires them together), and the activities and
  services the manifest names (but `theme/OmarchyWallpaperService`
  and `widgets/runtime/MediaListener`). Their class names are public (the home-screen
  choice, the wallpaper set in Android, pinned shortcuts, `am start`), so they stay where they are
- `app/src/main/cpp/wlbridge.c`: JNI for unix sockets with fd passing, shm
  mapping, per-surface pixel stores, and compositing them into a window's
  `ANativeWindow`
- `app/src/main/cpp/scene3d.c`: a 3D scene's work per triangle, a port of the
  Kotlin in owl's `Space3d.kt` that gives the same numbers (`SceneNativeTest`);
  `Scene3d` takes it as its `SceneKernel` and works without one
- `app/src/main/cpp/mesh3d.c`: building a mesh (smooth corner normals, the
  `Bsp` tree, reading OBJ files), in the same library; owl's `MeshKernels`
  holds it, set in `App`, and the Kotlin it ports runs where it isn't set
  (`MeshNativeTest`). The native tests build the C for the machine they run
  on (`HostNative`) and are skipped without a compiler
- `app/src/main/cpp/pixels.c`: frost's blur and icon masks (`graphics/PixelsNative`), with the Kotlin
  kept as the fallback (`PixelsNativeTest`)
- `app/src/main/cpp/procstat.c`: `ProcShim`'s count of CPU time, with the
  Kotlin kept as the fallback (`ProcStatNativeTest`)
- `app/src/main/cpp/pty.c` and `vt.c`: the built-in terminal's pseudo-terminal and its screen,
  libghostty-vt (`scripts/fetch-ghostty-vt.sh`); without that library `noterminal.c` stands in and
  there is no built-in terminal
- `app/src/main/cpp/aap.c`: the classic L2CAP socket `android.airpods` talks AAP on
- `terminal/`: the built-in terminal's session, pty and screen (`TerminalSession`, `PtyNative`,
  `Vt`) and its keys; `ui/terminal/` draws it (`NativeTerminalView`, the glyph atlas, box drawing).
  Its font files come from the guest's `fc-match`, kept in cacheDir's `terminal-fonts` (`FontFilesCache`)
  until the guest's fontconfig dates change
- `wayland/`: the Wayland server in Kotlin (wl_compositor, wl_shm,
  wl_subcompositor, wl_seat, wl_output, wl_data_device_manager, xdg_wm_base, xdg-decoration,
  KDE server decoration, and
  text-input-v3 for where a client's text cursor is and to show there what the phone's keyboard is composing) and
  `WindowRenderer`, which draws one window into its activity's SurfaceView
  (or, for a widget's `Terminal`, into a TextureView in the tile)
- `linux/`: proot, the rootfs setup and its update steps, pacman, coding
  agents, and the bridges to Android (audio, URLs, /proc)
- `ui/`: Compose. The package itself holds what every screen shares (text
  styles, panels and dialogs, icons, key focus, the keyboard); `home/` is the
  home screen, the bar and its app list, folders and tiles; `settings/` the
  settings pages and first-run setup; `files/` Files and the editor;
  `store/` the widget store and sharing; `voice/` the Voice screen
- `voice/`: what Voice runs on: its session with an agent, what it saves
  (`VoiceStore`), the agents' links, speech to text (the phone's recognizer or Parakeet) and text to speech
- `apps/`: the phone's Android apps, their shortcuts, usage and icon packs,
  and `AppHit`, one entry of the launcher's app list (Android, Linux, OWL,
  shortcut or the store) with how it opens and its menu's actions
- `net/`: HTTPS with pinning, WebSocket, the local network
- `storage/`: the launcher's own data directories (`LauncherData`), the
  phone's folders and shared storage that Files and Linux reach, and file
  names' MIME types
- `system/`: small Android helpers (notifications, broadcasts, permissions,
  URLs and sharing, the app language)
- `widgets/`: the widget engine (`render/` draws nodes, a Browser's WebView
  and a Terminal's window among them, and renders previews offscreen;
  `runtime/` holds a running widget and its `android.*` sources); the language itself, its
  compiler (`lang/`) and the store's checks (`market/`) are in the `owl` module.
  A widget's state and sources live in its `WidgetInstance`, which runs while
  its page or a neighbour is on screen, but the pager composes only the pages
  near the current one (`PAGES_KEPT_EITHER_SIDE`, see Launcher performance): a
  node drawn in Kotlin loses its `remember` state once its page is further away,
  and keeps anything lasting in the instance
- `theme/`: Omarchy themes, applied to the launcher and the guest, and the
  launcher's current palette and style (`LauncherStyle.kt`)
- `graphics/`: decoding images and icons, icon masks and wallpaper crops, and
  `PixelsNative`
- Only `ui/`, `widgets/render/` and the package root use `ui/`
  (`UiImportTest`): what other packages share with it goes in `theme/`,
  `graphics/`, `storage/`, `apps/` or `system/`
- `upgrade/`: how installs follow app updates (see below)
- `backup/`: export and import of the launcher's own data (see Export and import)

## Rendering

A client's commit copies only the damaged rectangles of its shm buffer into
the surface's pixel store, outside the server lock, and hands the buffer back
right away. Each window's `WindowRenderer` runs on its own thread: at a vsync
`FramePacer` picks, at most 60 a second on any refresh rate, it
snapshots the surface tree, redraws only the dirty region of the SurfaceView
(everything, if a surface moved or appeared), posts, and then sends the frame
callbacks. The SurfaceView has a few buffers that take turns, and the whole
window is locked each time: locking only the dirty region makes Android copy
the rest of the frame from the buffer on screen, which cost more than the
drawing. `BufferDamage` keeps what each buffer missed while the others were
drawn, and that is what gets repainted. Hidden windows get no frame callbacks, so their clients stop
drawing.

## Launcher performance

These look like they could be simpler, and each was slower that way. Measure on
a device with a release build before changing one.

- **Home's pager** (`PAGES_KEPT_EITHER_SIDE`, `ui/home/HomeGrid.kt`) keeps two
  pages either side, swiping or not. A page coming into that reach starts empty,
  and `TilesMadeOutOfSight` adds its tiles one per frame once home rests; a page
  in sight has all of its tiles at once. Making whole pages dropped a frame in
  nearly every swipe: with one page during a swipe and two at rest, the swipe's
  end made the second one in 20-30 ms on a Pixel 10. One tile a frame took the
  time a swipe between tile pages runs late from 17 ms to 2. Four pages either
  side swiped as well, but coming home and unlocking took 3-4 ms longer.
- **What `HomeGrid` is given** stays the same object between recompositions:
  the double-tap action (`ui/home/Home.kt`) and the page curl's modifier are
  remembered. A new one each time recomposes the whole grid, and restarts the
  curl's finger tracking partway through a swipe.
- **The drawer** (`DesktopScreen`, `ui/home/Launcher.kt`) stays composed after
  its first opening, upright and in landscape, so both go through the same
  `Column`. Building its list on each opening held a Galaxy Tab A8's first frame
  for 120-220 ms. It's also made three seconds after home starts, while home
  rests: the first opening's worst frame on a Pixel 10 went from 34 ms to 17.
- **Home's menu** (`HomeMenu`, `ui/home/HomeMenu.kt`) is composed the same
  way, three seconds after home starts and hidden until a long press, with its
  theme strip scrolled back to the picked theme at each opening. Composing it
  and measuring the strip on the press took the opening's main thread on a
  Pixel 10 from 11 ms to 19.
- **A `Shader` node** (`ShaderNode`, `widgets/render/Canvas.kt`) always has a
  graphics layer. One that reads `time` redraws every frame, and without a layer
  of its own so does everything around it. One that doesn't is kept in an
  offscreen layer, so its pixels are computed again only when what it draws
  from changes.
- **A `path` that moved** (`KeptPath`, `widgets/render/Canvas.kt`) is drawn
  under a skew of a millionth (`SKEW_PAST_SKIA_MASK_CACHE`). Skia draws an
  antialiased path it can't fill on the GPU, such as a concave shape or a
  thick stroke, from a mask it rasterizes on the CPU. Under a matrix that keeps
  axes aligned it caches that mask in a texture of the path's exact size, so a
  path that moves every frame made a new GPU image each time: the fish pond
  made about 45 a frame, a third of the render thread's time. Skewed, the mask
  comes from Skia's pool of textures. Each draw of a `path` op keeps its own
  `Path`, built again only when its points change, so one that stays put keeps
  its cached mask.
- **The store's list** (`StoreList`, `ui/store/StoreList.kt`) takes what's
  installed and what has updates from `derivedStateOf`. Asking
  `installedVersion` for each entry while composing checks files on disk with
  every key typed in the search.
- **A store widget's preview drawn on the phone** (`StoreDrawings`,
  `ui/store/StoreDrawer.kt`): an entry whose catalog line has `previewData`
  (the folder's `preview.json`: the tile's size in dp and what the widget's
  sources and states held) is compiled and drawn once from those values, in the
  user's colors, and saved as a PNG in `cacheDir/store-drawn`. Such a
  `WidgetInstance` fetches and runs nothing. The cards only ever show pictures:
  real widgets in the scrolling grid dropped 4% of the frames on a Pixel 9a,
  pictures none. One widget is drawn at a time, off screen, and only while the
  grid rests. Anything that fails, a Terminal or Browser widget, and every
  entry without `previewData` shows the store's own picture as before.
  `preview.json` can hold the widget's other screens too (`"screens"`, each
  with only the values that changed since the tile), which the detail page
  draws the same way. A debug build records the file: writing
  `.check/<file>.record` with the lines of `screens.txt` makes
  `WidgetPreviews.record()` draw every screen live and again from the recorded
  values into `.preview/record/`, next to `<file>.json`, so the two can be
  compared before the file goes to the store. `.check/<file>.phone` gives that
  widget made-up phone data (`SamplePhone`: location, notifications, apps and
  so on) instead of the phone's own, because the recording is published.
- **The store's grid** (`StoreFilter`, `ui/store/StoreList.kt`) prefetches
  with `LazyGridPrefetchStrategy()`, not Compose's default cache window. The
  cache window composes the cards around the visible ones again inside the
  measure pass after each change to the filter: after a scroll, typing in the
  search spent up to 48 ms of a frame there on a Pixel 10. What it shows is
  filtered once, in `Shelf`, for the list and the tablet's detail pane.

## Page curl

`home.page-turn = "curl"` turns home's pages like sheets of paper; Android's
animation setting switched off keeps them flat. It's all in
`ui/home/PageCurl.kt`, drawn over the same `HorizontalPager` that slides the
pages flat:

- `CurlSheet` is the paper: springs move its progress from 0 (flat on the right)
  to 1 (turned over), and `build` bends a mesh to match. The constants at the
  top of the file set how it feels.
- `CurlTurnMachine` decides which sheet (`leaf`) turns, whether the finger or
  the pager leads it, and which page it lands on. Like `CurlSheet` it needs no
  Android, so `PageCurlTest` plays whole swipes through it. A wrong landing or a
  jump gets a test there first.
- `CurlOutline` projects the mesh to the screen and finds the fold, and
  `CurlPainter` draws the front and back of the sheet around it.
- `PageCurlStage` ties these to the pager. Each page records into a
  `GraphicsLayer`; while a sheet turns, the pages are held in place and drawn
  from there, and the turning one from a bitmap of its layer. If that bitmap
  fails, this swipe is flat. `CurlFling` brings the pager to the page the sheet
  lands on.

Unfolded, where two pages show side by side, the sheet turns around the middle
and its back is the next spread's left page. Otherwise it turns around the
screen's left edge and its back is the theme's background. `PageCurlTest` covers
the sheet, outline and turns, not the painting: check that on a device.

## Browser tiles

A widget's `Browser` node draws an Android System WebView inside the tile
(`widgets/render/BrowserView.kt`), not a client of the Wayland compositor. Nothing runs in
the guest, so a file with a Browser needs no Linux, and its frames go into the
tile the way any other view's do. What the page may reach is decided there and
nowhere else: https only, no file or content access, script and DOM storage only
when the node asks for `js`, and no JavaScript bridge. Every Browser in the app
shares one WebView profile, so cookies and sign-ins are shared between tiles.
Home's input owner, `TerminalTiles`, takes a Browser tile in as it takes a
terminal: the page's view takes no touch until the tile is tapped
(`TileWebView.dispatchTouchEvent` says so), so a swipe still turns the page and
a long press still lifts the tile. The tap that gives it the tile, a tap
outside it, a page turn and Back are the same code path a terminal's and a
widget's text field are, and the page is what the home screen lifts above the
keyboard. A field in the page keeps the WebView's own IME connection.

## GPU acceleration

Opt-in, in settings › linux. The device node picks the driver. Mali (v10+:
Pixel 7 and newer, recent MediaTek) uses the pinned PanVK-kbase driver on
`/dev/mali0`, from zenithblue-oss/panvk-kbase-android. Adreno 6xx and newer
use the pinned Turnip KGSL driver on `/dev/kgsl-3d0`, the Arch
`vulkan-freedreno` package from lfdevs/mesa-for-android-container
(turnip-26.3.0-devel-20260824). The model comes from
`/sys/class/kgsl/kgsl-3d0/gpu_model`. An older Adreno, or a model that cannot
be read, is not offered. Arch's own Mesa talks to DRM, so it would not see
`/dev/kgsl-3d0`. Both blobs are checked against their sha256 and installed
under `/usr/local`, and both ICD manifests live under
`/usr/local/share/vulkan/icd.d`, which pacman does not own. A download that
fails deletes its temp files on the way out. Turning one on also installs
Mesa and the Vulkan loader with pacman. OpenGL is zink. On both Adreno and Mali the guest
uses a patched Mesa 26.2.8 (`scripts/mesa/0001-egl-wayland-keep-zink-on-shm.patch`, and
`0002-zink-acquire-swapchain-resolve-before-use.patch` for zink acquiring a swapchain image it hasn't):
the compositor only offers `wl_shm`, stock Mesa clears zink after the Wayland
DRM path fails, and the shm buffer stays black while frames still count.
`MESA_LOADER_DRIVER_OVERRIDE=zink` keeps zink set so kopper presents through
Vulkan WSI. The patched libraries are downloaded from the
`mesa-zink-<version>` GitHub release, checked against their sha256, and live under
`/usr/local/omalauncher-mesa`, off the default linker path. Frames still arrive as wl_shm buffers
(`MESA_VK_WSI_DEBUG=sw`), so the compositor is the same either way.

`linux/Gpu.kt` only switches guest apps to the GPU (`Proot.graphicsEnv`)
after a check passes (vulkaninfo finds PanVK or Turnip, eglinfo gets zink),
and checks again after every system update; if that fails, the ICD manifest
is removed and apps render in software (llvmpipe). Software mode sets `LIBGL_ALWAYS_SOFTWARE=1`, and `VK_ICD_FILENAMES` and `VK_DRIVER_FILES` to
lavapipe's manifest alone (`LAVAPIPE_ICD`), so the loader does not scan the default ICD
directories and a GPU driver left behind can't be picked, while Vulkan apps still run on the CPU. The loader prefers `VK_DRIVER_FILES`, so turning the GPU on
sets both names to the real manifest. The check unsets the software values
before it exports those. Settings offers a
retry. One app can opt out with `GALLIUM_DRIVER=llvmpipe app`. Terminal apps
(foot) draw on the CPU and
don't change.

## Updates

The app writes into the rootfs and keeps state of its own, so an update must
reach existing installs without breaking them. There are four mechanisms:

- **Rootfs steps** (`linux/Bootstrap.kt`): an ordered list of idempotent steps
  (`/etc` configuration, packages, the keymap).
  Each one's id is recorded once it succeeds (`files/rootfs-steps.json`). To
  change what a step does on existing installs, give it a new id, for example
  `packages-1` → `packages-2` after changing the package list. A fresh install
  runs every step in the background, with progress in settings › linux and
  the notification. After an update, new offline steps before the first pending network step run before Linux
  starts, and steps that need the network run in the background. Their progress and failures show in settings, and they retry on
  the next start.
- **Launcher-provided files** (`upgrade/ManagedFiles.kt`): shims, desktop
  entries, default configs, default widgets, the style defaults and the widget docs. Every file written is recorded
  with its hash: the launcher's own (default widgets) in
  `files/launcher-managed.json`, the guest's in `files/managed.json`, which
  only syncs while Linux is installed and is forgotten with it.
  - `Owned` files (plumbing) always match the APK.
  - `Seeded` files are defaults the user may edit. They are updated only while
    unchanged since we wrote them, and never brought back once deleted.
  - Files dropped from the APK are deleted if they're unchanged.
  - The sync runs on every start and only hashes files when nothing changed.
- **Saved data** (`upgrade/Versioned.kt`): preferences and JSON files are
  stored as `{"v": N, "data": …}`. A format change bumps `N` and adds a
  migration step to the reader. Entries are parsed one at a time, so a bad
  one is skipped instead of losing the rest.
- **Widgets**: `Compiler.LEVEL` in the owl module is the language version.
  Widgets that need a newer one declare `meta { owl: N }`, and store entries
  carry it. An older launcher then shows "needs a newer launcher" instead of
  failing. Bump the level with every addition a widget could depend on. The
  store's `index.json` format number only changes for incompatible changes.

**System updates** (`linux/SystemUpdates.kt`) are the user's own: pacman
packages and the tools mise installed (the coding agents). The launcher
checks at most every 6 hours while it's on screen: pacman against a private
copy of the databases in /tmp, so the real ones and pacman's lock are
untouched, plus `mise outdated`. When updates are pending, a dot shows on the
app list's settings gear. "update all" in settings runs `pacman -Syyu` and then
`mise upgrade` as one job. Nothing updates automatically.

**The launcher itself** updates through whatever installed it. The `play`
build flavor asks Google Play when settings opens (`LauncherUpdates.kt` in
`app/src/play`) and lists a newer version in the same updates box; its
"update" opens Play's own update screen. The `foss` flavor (GitHub releases,
F-Droid) has a twin of that class without Play's closed-source library: it
asks GitHub's releases API instead (at most hourly) and "update" opens the
release page. Installs made by an F-Droid client never ask; F-Droid updates
them.

Pinned versions: `ThemeStore.OMARCHY_REF` (the Omarchy commit) with
`ThemeStore.BACKGROUNDS_REF` (the omarchy-themes-backgrounds commit, where the
themes' backgrounds live since Omarchy 4.6). Changing either makes every install
download the new themes on its next start (`ThemeStore.ensureRelease`, with or
without Linux); rerun `scripts/fetch-theme-colors.sh` with it, since first run
fetches only the picked theme's colors and first background by the names that
script bundles, and the download fetches the files it lists in
`assets/omarchy-files.txt` one by one (about 80 MB, where the repo's tarball
is 180), keeping what arrived across interrupted attempts. A failed download is
tried again after 5 seconds, then at longer waits for a bit over an hour, and on
the next start.

Guest processes die with the app, so the Wayland protocol, the socket and the
guest environment carry no state across an update. A guest command's leftover
children die when it exits (`--kill-on-exit`), except an app's, whose command
may only start it (`Proot.process`, `Runtime.launchApp`).

Settings › Linux can stop an installed Linux (`LinuxSession.stop`): every
guest process is killed, the foreground service goes, and `Proot.process`
refuses to start another until it's started again. The `linux_stopped`
preference keeps it stopped across restarts; meanwhile the Wayland server and
the bridges stay up, and whatever needs Linux opens its settings.

## Export and import

Settings › backup writes the launcher's data to one file and reads it back, so
it can move to an install signed with another key (Play to GitHub), where
Android wants the old app uninstalled first. Linux and connected devices aren't
in it.

- `BackupPart` is what the export screen lists to tick, each with its size; an
  import replaces only the parts its file holds. `BackupContents` lists what is
  saved, in which part, and what is left out. New preference
  files, keys in the `launcher` preferences and files under `files/` go in one
  of the lists; `BackupContentsTest` fails until they do.
- `BackupFile` is the format: a `.tar.gz` with `manifest.json` first, then
  `prefs.json` and `files/`. A file from a newer launcher is refused. Older
  data needs no conversion here: the readers migrate it (`Versioned`).
- Widgets' secrets are sealed with a key Android never gives out, so an export
  opens them and locks them with a password (`BackupKeys`, in `keys.json`). An
  import seals them again for this install before anything else is written.
- Linux itself isn't in the file, only the names of the packages the user added
  (`LinuxAppList`). After an import they wait in `files/linux-apps.json`, and
  settings › packages offers to install them with whatever widgets still need.
- Widgets that aren't in the file stay, with their values and secrets
  (`WidgetMerge`). For a widget in both, the file's version and values win, and
  its secrets too if the file has them.
- An import unpacks into `files/backup/staging` and restarts the launcher.
  `App.attachBaseContext` then swaps it in (`BackupSwap`) before anything reads
  the data. What it replaces waits in `files/backup/previous` until it's done,
  and goes back if it fails.
  A start killed halfway is finished by the next one.

## Speech

`voice/Speech.kt` turns speech into text for Voice, the prompt bar and
widgets' dictation. It listens with a model the user has downloaded in the
voice settings when it knows the language (`OwnSpeech.used`): TinyASR
(`TinyAsrModel.kt`) before Parakeet (`ParakeetModel.kt`). Otherwise it uses the
phone's recognizer: Google's on-device one first, then the default
`RecognitionService`, then a "speak now" screen.

- **TinyASR** is Telegram's, one download of 70 to 90 MB per language, for the
  languages sherpa-onnx has converted. It's the one the settings offer first.
- **Parakeet** is NVIDIA's Parakeet TDT 0.6B v3: 670 MB for 25 European
  languages, which it tells apart itself.

Both run in sherpa-onnx on the CPU (`OwnRecognizer.kt`): the launcher records
the microphone itself, Silero VAD splits phrases and each is decoded whole,
with the unfinished phrase decoded again for the live text. `ModelFiles.kt`
downloads a model (resumable, SHA-256 checked) into `noBackupFilesDir`.
sherpa-onnx isn't on Maven: `scripts/fetch-sherpa.sh` builds its AAR from
source into the gitignored `app/libs`, linked against onnxruntime's Android
release. The model loads on a tap with the microphone
already open, and stays loaded while Voice is in sight.

## Two builds

The app has two build flavors. `foss` (GitHub releases, F-Droid, the default)
may do what Google Play doesn't allow: it asks for permissions Play restricts,
like the call log. `play` is what goes on the Play Store. Apart from the
updater (see Updates), both builds run the same code:

- **The manifest decides.** A permission only the foss build has goes in
  `app/src/foss/AndroidManifest.xml`, which Gradle merges over the main one.
  Code checks `context.declares(permission)` (`system/Permissions.kt`) and does
  without it when it isn't declared. Code never checks the flavor
  (`BuildConfig.FLAVOR` is only for announcements aimed at one build).
- **Play's permissions are listed.** `app/play-permissions.txt` lists every
  permission the play build asks for, libraries' included.
  `checkPlay<Variant>Permissions` compares it with the merged manifest and fails
  `assemble`, `bundle` and `lint` of a play variant when they differ, so a
  restricted permission can't reach Play by mistake. A change to that file is a
  change to the Play listing's permissions.
- **Widgets are the same in both.** Widgets move between the builds through the
  store, so OWL and its level don't change between them. What the play build
  can't do shows up as data that isn't there (`android.calls`' `log` is
  false), the way a permission the user refused does. The widget docs say
  which fields only the foss build fills.
- **Settings follow the manifest.** The permissions screen shows a row only for
  a permission the build declares.

A flavor-specific class (`app/src/foss` and `app/src/play`) is only for code
the other build can't ship, like Play's closed-source update library.

## The phone's assistant

Omalauncher can be Android's digital assistant app: `AssistActivity`
answers `ACTION_ASSIST`, which the power button or a swipe from a bottom corner
sends, with the voice orb over the current app (`ui/voice/AssistScreen.kt`).

- It's an activity, not a `VoiceInteractionService`: Android requires one of
  those to bring a speech recognizer of its own.
- `Runtime.startForAssist` starts what Voice needs, or opens the screen that
  says what's missing.
- An agent's screen command closes it first (`Runtime.voiceAside`).
- Android grants its assistant READ_SMS, SEND_SMS and READ_CALL_LOG if the app
  declares them, as the foss launcher does, and takes them back with the role.
  `AssistantGrants` keeps them from widgets until the user turns them on in the
  permissions screen, as Android shows no dialog for what it gave already.

## The screen agent

`omalauncher screen` lets agents in Linux see the phone's screen and use it.
It runs on `ScreenAgent`, the foss build's only accessibility service, which
also locks the screen for the double-tap gesture; code checks
`ScreenAgent.declared(context)`, and the guest's AGENTS.md describes the
commands only where it is (`BuildLimits.SCREEN`).

- `linux/ScreenCommands.kt` parses the words and does the checks, in this
  order: declared, turned on, the phone unlocked, the user's consent. It
  talks to the phone through `ScreenControl`, so its tests run on the JVM
  with a fake.
- `system/ScreenReader.kt` turns the window on top into numbered nodes;
  `system/ScreenAccess.kt` taps, types, scrolls and opens apps. `NodeIds`
  keeps a node's id for as long as it and its list row say the same, across listings, and
  never gives the id to another node: a list row that came to show something
  else is refused. A row's
  text is listed once, on the row: ids skip the nodes that only repeat it.
- Acting in an app, this launcher included, needs the user's yes, per app,
  on a card at the bottom of the screen (`ui/voice/ScreenAsk.kt`, kept by
  `system/ScreenApps.kt`): ten minutes, or always until the service is
  turned off. Gestures are refused while the card shows, so an agent can't
  tap its own yes. Commands run one at a time, and after the yes the target
  is looked up again: if the screen changed meanwhile, nothing happens. A
  command acts within 100 s or not at all, as the script in the guest gives
  up after two minutes.
  Reading the screen, opening an app and Android's own places (back, home,
  recents, notifications, quick settings) don't ask.
- While a voice conversation runs, `ui/voice/FloatingBubble.kt` keeps its
  orb over other apps. It is an accessibility overlay (`ui/Overlay.kt`);
  those windows sit above the status bar, so Voice itself stays an activity
  started over the app. A screen command first sends Voice to the back, so
  the agent sees the app. An approval or question the agent waits for then
  shows on a card over the app. When the user types rather than talks, so
  does the answer, `VoiceSession.unseen`, until they close it or go back to
  Voice.

## Where to change what

Each recipe lists what a complete change touches. Tests go next to the code
they cover, in `owl/src/test` or `app/src/test`.

- **A coding agent**: an `Agent` entry in `linux/Agents.kt` (with an
  `OwnInstaller` when mise has no package for it, like Hermes); its description
  as `linux_agent_<id>` in every `strings_linux.xml`; an SVG in `art/icons/`,
  turned into PNGs by `scripts/make-icons.sh`; an `activity-alias` in
  `AndroidManifest.xml` so its window gets its own icon and label; a case in
  `AgentsTest`; and the global instructions file it reads, if it has one of its
  own, in `widgets/AgentGuide.kt`. Voice talks to it only with an entry in
  `voice/AgentLink.kt`.
- **OWL syntax, a node or a builtin**: the compiler in `lang/` (`Schema.kt`
  for what's allowed where, plus `SINCE` with the level, `Compiler.kt`,
  `Builtins.kt`); drawing in `widgets/render/`; state in
  `widgets/runtime/WidgetInstance.kt`; the page in
  `assets/widgets/docs/` and the line in `docs/versions.md`; `LangTest`.
  See AGENTS.md for when to bump `Compiler.LEVEL`.
- **An `android.*` source for widgets**: a file in `widgets/runtime/`, wired in
  `WidgetServices.kt` and `WidgetInstance.kt`; its name in the compiler as
  above; `assets/widgets/docs/android.md`. If it reads something private, add
  a warning to `market/Review.kt` so store reviewers check the widget, and
  update the privacy policy (`store/omalauncher.txt`). A new Android
  permission is asked through `ui/AskPermission.kt` and listed on the
  permissions screen (`ui/settings/PermissionsScreen.kt`). It goes in
  `app/play-permissions.txt` too, or, if Play restricts it, in
  `app/src/foss/AndroidManifest.xml` only (see Two builds).
- **A style setting** (a key in `style.toml`): a `Setting` in `theme/Style.kt`,
  whose `doc` is what users and agents read in `defaults.toml`, and its place in
  `StyleFile.ALL`, next to the others of its section: a setting missing there is
  reported as unknown. Then a getter in `LauncherStyle` (`theme/LauncherStyle.kt`) if the
  UI reads it, its row in `ui/settings/StyleScreen.kt`, that row's text in every
  `strings_style.xml`, and a case in `StyleTest` for a new kind of value.
  The default keeps existing installs as they are. Renaming a key or changing
  what a value means takes a step in `StyleFile.MIGRATIONS`.
- **A stock widget** (`assets/widgets/*.owl`): these are `Seeded` files, so
  an edit reaches every install that hasn't changed its copy. Raise the
  `version` in its `meta { }` and keep its `strings { }` sets in every app language.
- **An `omalauncher` command** (the guest's way to the phone): the script
  `assets/omalauncher.sh` (its usage text and the argument check in its last
  `case`), the answer in `linux/PhoneCommands.kt`, in
  `linux/LauncherCommands.kt` when it needs widgets or linked devices, in
  `linux/ModeCommands.kt` for a switch, the sound or what's playing, or in
  `linux/PeopleCommands.kt` for texts, calls and contacts (`all`
  is what `omalauncher version` lists; the last two reach the widgets' sources
  through `linux/WidgetPhone.kt`), the paragraph about it in the guest's AGENTS.md (`widgets/AgentGuide.kt`) and the README.
  `OmalauncherScriptTest.commandsAgree` fails until the script, its usage and
  those files list the same commands. Errors go back as `usage:`,
  `denied:` or `error:` answers, which the script turns into exit codes 2, 3
  and 1; keep those meanings, since scripts depend on them. Commands never
  ask for permissions. One that reaches other people (a text, a call) asks the
  user through `ScreenConsent`, for the app that would do it by hand.
- **UI text**: `res/values/strings_<area>.xml` and the same key in each
  `values-*` folder.
- **A message to users** (a contest, news): no app change. Edit
  `announcements.json` in the omarchy-widgets repo, published next to the
  store's catalog; settings shows it once in a dialog (`net/Announcements.kt`,
  `ui/home/AnnouncementDialog.kt`). Old launchers read new files, so only add
  fields; a message that needs a newer launcher sets `minVersionCode`. Times
  need their `Z`. A debug build reads `files/announcements.json` instead.
- **What Linux gets set up with**: a rootfs step in `linux/Bootstrap.kt` (a
  changed step needs a new id), or a file the launcher writes, listed in
  a `managed()` list (like the one in `linux/Agents.kt`, collected in
  `Runtime.kt`), synced by `upgrade/ManagedFiles.kt`. See "Updates" above.
- **A saved format** (preferences, JSON in `files/`): it is stored through
  `upgrade/Versioned.kt`: bump its version and add a migration; never drop the old reader.
  A new file or preference also goes in `backup/BackupContents.kt`.
