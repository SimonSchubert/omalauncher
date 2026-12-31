# Versions

Part of the widget docs: README.md, one folder up, comes first, and paths here are from the widgets folder.

`meta { owl: N }` is the language version a file needs; this launcher has 38, and without `meta` it's 1. Declare
the highest level of what the file uses: using something from a later level than the file declares is an error,
and a launcher older than the level says "update the launcher" instead of failing on what it doesn't know. Declaring
higher than the file needs only shuts out older launchers: a store widget at the lowest level that works reaches the most phones.

- **2**: `Terminal`
- **3**: `sprite`
- **4**: triggers, `file`, `Slider`, `Input`, `android.notifications`, `android.volume`, `volume` and `notification`
- **5**: `screen { }`, `screen()`, `close()`, `screenWidth` and `screenHeight`; `optional` sources, `linux` and `android.system`
- **6**: Input's `focus`, `sh()` and `corners`
- **7**: `android.alarm`, `android.modes`, `torch`, `share` and `haptic`
- **8**: `app "…" { }` files, `android.apps`, `enc`, `post`, images from the web, `sound` and `screenInset`
- **9**: `parseTime`, `fmtAgo`, `fmtNum`, `random`, `shuffle`, `hash`, fmtTime's zone and language, `set`, `remove`,
  `merge`, `reduce`, `scan`, `groupBy`, `toJson`, `capitalize`, `asin`, `acos`, flatten's depth, `on … first`, and
  `if` and `let` in handlers
- **10**: `face "…" { }` files, `onLongPress`, Text's `spans`, `fontWeight` and `letterSpacing`, gradient backgrounds,
  `frost`, fonts of a widget's own and Canvas `text`'s `font`, `fontWeight`, `italic` and `letterSpacing`,
  `android.agents`, `android.recent`, `open`, `ask`, `Popup` and Input's `underline`. A Text in a Row or Flow is as
  wide as its text (see Text in a Row in docs/nodes.md)
- **11**: `android.drawer`, `appAction`, `workApps`, `rank`, `strongMatch`, `chunk`, Column's and Grid's `lazy` and
  `reverse`, `panel "…" { }` files with `query`, `enter`, `onSubmit` and `onKey`, `shortcuts`, Image's `label`, Text's
  `minLines` and an app's `statusBar`. A Column in a Row is as wide as its content
- **12**: `screenTop`, `gapsIn`, `gapsOut`, `borderWidth`, `keybar "…" { }` files, `pressKey`, `typeText`, `latch`, `android.modifiers`, `onPress`,
  `onRelease`, `repeats`, post's `method:`, `toBase64`, `fromBase64`, `secret` states and Input's `password`
- **13**: `settings`, `notification("clear")`, `"action"` and `"reply"`, `volume`'s stream, `drag`, `onDragEnd`, `android.network`, `android.volume`'s
  `output`, a panel's `opacity`, `android.sim`, `dnd`, `torch(level)`,
  `notification("snooze")`, `"snoozeAll"`, `"unsnooze"` and `"unsnoozeAll"`, `animate offset`, `tileOpacity`, `tileFrost`, and in `android.modes` the radios, location, rotation, dark theme, brightness, `dndAllows` and `torchLevel`.
  Only a brightness written out, `torch(40)`, asks for owl 13; `torch(value)` from a Slider can't be told from on and off when the file is
  checked, so a file that dims the torch should say `owl: 13` itself, as older launchers do nothing with a number
- **14**: a face's `edge`, with `screenTop`, `screenLeft` and `screenRight` in a face, and `ripple`
- **15**: a panel's `keyboard`, `pickImages`, `android.speech` and `speech`, `android.power`, and `launcher("page:N")`, which older launchers ignore
- **16**: `strings { }` and `str`, and `lang()`
- **17**: `onPull`, `pin:` on `http`, `post` and `ws`, `ws`, `send` and `on … each`
- **18**: `Input`'s `lines`, a widget's or a face's `lock:`, `Browser`, `web`, and the page's `onNavigate`, `onTitle` and `onProgress`, `android.location` and `location`, `android.airpods` and `airpods`, and `android.calendar` and `calendar`
- **19**: `fps:` on a widget, face, app or panel
- **20**: `dot` on the apps of `android.drawer`
- **21**: `android.motion` and `every frame`
- **22**: `onTouch`; 3D: Canvas `scene` and `model`, `cube`, `sphere`, `cylinder`, `cone`, `plane`, `terrain`, `mesh`, `parseObj`,
  `project`, `turn`, `dot`, `cross`, `norm` and `dist`; Shader image uniforms (`uniform shader`) and array uniforms
- **23**: `media("seek", seconds)`, `media("speed", ...)` and `media("action", id)`; `android.media`'s `canSeek`, `speed` and `actions`; `haptic("light")`, `"medium"` and `"strong"`
- **24**: `strip "…" { }` files and `android.strip`, Row's `scroll`, and `mask` on the apps of `android.drawer` and `android.strip` (`Image { src: "mask:…" }`, an app's silhouette)
- **25**: `launcher("store:apps")`, the store on its apps alone, which older launchers ignore; `volume("request")` and `android.volume`'s `output.battery` and `output.granted`
- **26**: `appAction("voice", key)`, an owl app changed by talking to the agent in Voice
- **27**: a file whose `strings` has a set for a right-to-left language (`ar`, `fa`, `he`, `ur` and the others docs/declarations.md lists) is laid out right to left on a phone in that language; see Right to left in docs/declarations.md
- **28**: 4000 drawing calls per frame and 64 images on show at once, where launchers before it stop at 2000 and 32 (see Limits in README.md); no new names
- **29**: Input's `font`, `android.calls` and `calls`; `x = paste()`, the clipboard's text; `android.sms` and `sms`
- **30**: `launcher("lock")`, which locks the screen (the launcher from GitHub and F-Droid) and older launchers ignore
- **31**: an animated GIF or WebP plays in `Image` and Canvas `image(...)` while it's on screen, where launchers before it show its first frame; `radius: screen`, a node's outline following the screen's rounded corners, and `screenRadius`, their radius; `photo = pickImage()` and `photos = pickImages()`, photos picked on Android for a widget to show
- **32**: a `zht` set in `strings`, shown on a phone in Traditional Chinese, where launchers before it show the `zh` set; a file with one can declare a lower level; `appAction("pin", "launcher:store")`, the app store put on home; `wallpaper "…" { }` files
- **33**: `android.acceleration`, `android.environment`, `android.compass`, `android.steps` and `steps("request")`, and `spin` in `android.motion`
- **34**: `pixelIcons`, whether the launcher draws its icons in pixels, and `Image { src: "pixel:gear" }`, its pixel icons
- **35**: a panel's `bar`, how the prompt bar under it looks
- **36**: `launcher("notifications")` and `launcher("quick-settings")`, which open Android's own and older launchers ignore
- **37**: two numbers in a row in a path, `grid.0.1`, which older launchers read as one name; write `grid[0][1]` to reach them too.
  `parseTime` takes a month or a year without a day, `parseTime("10/2027", "MM/yyyy")`, where launchers before it give `null`; a
  file that needs it should say `owl: 37` itself
- **38**: `appAction("split", key)` and `appAction("float", key)`, which open an Android app in split screen with the
  other app used last, or as a floating window over what's in front, where launchers before it do nothing. A phone that
  can't split or float leaves the words out of an app's `actions`; a file that needs the words should say `owl: 38` itself
