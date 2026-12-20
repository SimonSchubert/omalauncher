# Animated wallpapers per home page

Builds on `2026-12-20-page-backgrounds-design.md` (per-page images, shipped in 2.9.1-beta.2).

## Intent

The user wants page 1 to show an animated wallpaper and page 2 a still image, and in general
any page to have its own animated wallpaper, a different one per page if they like. Today a
page's own background can only be an image, and while home's common wallpaper is animated,
pages' own images aren't drawn at all (a scope cut in the last round, not a technical limit).

## Goals

- A page's own background is an image **or** an animated wallpaper (a `wallpaper "name" { }`
  .owl file in the widgets folder, as `Style.WALLPAPER` takes). Different pages can have
  different animated ones.
- Animated page backgrounds work whether or not the launcher is Android's wallpaper: the
  launcher draws them itself, in its own window, below the pager.
- Pages' own backgrounds (image or animated) also show while home's common wallpaper is
  animated: the restriction from the last round goes away.
- Fade and slide (`home.page-backgrounds`) work for animated layers exactly as for images,
  the same-surface rule included (neighbours with the same background don't change).
- The page-background strip (home menu and Settings › pages) offers the animated wallpapers
  after the images, each as a still preview with a ▶ badge and its name, as Settings › style ›
  wallpaper shows them. Settings › pages' row thumbnail shows the still for an animated page.
- layout.toml: `background = "wallpaper-aurora.owl"` names an animated one; any other name
  is an image, as today.

## Non-goals

- The lock screen. Android's wallpaper service only gains the pause below.
- Creating new animated wallpapers from the strip (the home menu's `[wallpaper]` action and
  Settings › style already do it).
- Touch input to an animated page background.

## Anti-goals

- No extra battery drain: an animated page background runs only while its page, or the page
  it is being swiped to, is on screen and the launcher is in front; it stops when its page
  leaves that range.
- No change for users who don't set animated page backgrounds; no layout.toml migration, no
  new owl language level (wallpaper programs already exist).
- The animated layer must never take touches meant for home (long-press, double tap, swipes).

## Constraints from the code

- An animated wallpaper is a compiled OWL program run by a `WidgetInstance`;
  `WidgetEngine.newWallpaper(name, current, shown)` compiles and starts one and returns null
  when `current` is unchanged; `instance.stop()()` stops it; `WallpaperContent(inst)`
  (widgets/render/Render.kt) draws it with Compose. `OmarchyWallpaperService` uses exactly
  these, and follows edits with `widgets.wallpaperEdits()`. `engine.wallpapers()` lists the
  compiled wallpaper specs; `engine.wallpaperStill(spec)` renders a still PNG.
- The per-page pipeline: `PublishPageBackgrounds` resolves names to `state.slotBackgrounds:
  List<File?>` off the main thread; the pure `backdropLayers`/`withoutCommon`/
  `pageBackdropFile`/`nearestBackdropFile`/`pageBackdropShift` (ui/home/PageBackgrounds.kt)
  work on `File?`; `PageBackdrop` draws image layers in one Canvas; `showsPageBackdrop` holds
  the animated-pick restriction.
- With the launcher as Android's wallpaper the window is transparent and a null ("common")
  layer draws nothing, so the service's (possibly animated) common wallpaper shows through.
- Frost needs an image file; for an animated common wallpaper `runtime.themes.backdrop` is
  null under the live wallpaper and tiles only tint.

## Approaches

1. **The launcher draws animated page layers itself (chosen by the user).** Works with or
   without the launcher as Android's wallpaper, each layer runs only while visible, fade and
   slide reuse the existing pipeline. Cost: running OWL instances inside home.
2. **The wallpaper service switches per page.** Only works when the launcher is Android's
   wallpaper, lags the pager by a frame, and needs page state in the service. Rejected.
3. **Only lift the restriction (common animated + page images).** Cheap, but one animated
   wallpaper for all and still needs the launcher as Android's wallpaper. Folded into 1.

## Design

### Model

- `sealed interface PageBackground` with `data class Image(val file: File)` and
  `data class Animated(val file: String)` (the .owl file name), in ui/home/PageBackgrounds.kt.
- `state.slotBackgrounds` becomes `List<PageBackground?>`; null still means "common".
- The pure layer functions work on `PageBackground?` (or generically on `T?`); their tests
  stay and gain animated cases.
- A pure resolver decides a name: ends with `.owl` and is a compiled wallpaper → `Animated`;
  `.owl` but not one (deleted, broken, not a wallpaper) → null (common); otherwise the image
  as `ThemeStore.pageImage` resolves it. An `Animated` equal to home's common animated pick
  while the launcher is Android's wallpaper → null, so the service's instance shows through
  instead of a second one.

### Running

- A holder (new file under ui/home/) keeps one started wallpaper per animated file in the
  slots on screen and next to it (round(position) ± 1), created with
  `engine.newWallpaper(file, current, shown)`, where `shown` is true while that file is in a
  layer being drawn and the launcher is visible (`engine.visible`). Files leaving that range
  are stopped. Edits are followed as the service does (re-create when the spec's stamp
  changes). An animated layer counts as ready once its instance exists; until then it falls
  back to common, as an undecoded image does.

### Pausing the covered common wallpaper *(builder check; my call)*

- With the launcher as Android's wallpaper and home's common pick animated, the service's
  instance keeps running even when every layer home draws covers it (a page with its own
  image or animated background), which would break the battery anti-goal. Home publishes,
  in memory (same process), whether the common wallpaper is fully covered right now: true
  only while the launcher is visible and every layer being drawn has its own background
  (no null layer, also mid-swipe and mid-fade). The service adds `!covered` to the `shown`
  check it passes to `newWallpaper` for the home place only, so the animation pauses while
  covered and resumes as soon as a common slot comes into view. The lock place is unchanged.
  The decision "covered" is a pure function of the layers, with tests.

### Drawing

- `PageBackdrop` draws the layers bottom first as a stack: image layers as today (Canvas,
  `drawWallpaper`), animated layers as `WallpaperContent(inst)` in a full-size box with the
  layer's alpha and its shift (`graphicsLayer { alpha; translationX }`), never taking touches.
- `showsPageBackdrop` is true whenever some slot has its own background, whatever home's
  common pick is.
- Frost: on a slot whose own background is animated, frosted tiles get no image (they tint,
  as over an animated common wallpaper); they don't fall back to the common image. The
  launcher-level backdrop (prompt bar, rails) follows the nearest slot the same way.

### UI

- `PageBackgroundStrip`: after the images, `engine.wallpapers()` as still previews with
  "▶ name" (as `WallpaperSection.AnimatedStrip`); selected when the page's name is that file;
  tap sets it. The muted "only with an image wallpaper" note and its string go away.
- `PageBackgroundThumbnail` (Settings › pages) shows the still for an animated page.

### Docs

- `HomeFile.HEADER`'s background line and `assets/widgets/docs/home.md` say `background` takes
  an image or an animated wallpaper's .owl file name, drop the "not under an animated
  wallpaper" sentence, and say an animated page background runs only while its page shows.

### Tests

- Resolver: image, animated, unknown .owl, animated equal to the live common pick.
- Layers/frost/shift with `Animated` values: fade and slide between image and animated,
  same animated on both sides merges, animated not ready falls back to common, frost file is
  null (not common) on an animated slot.

## Left to the builder

- Names of new files and classes; whether the pure functions become generic or take
  `PageBackground?`.
- How the holder is scoped (composable `remember` in `PageBackdrop` is the natural place).
