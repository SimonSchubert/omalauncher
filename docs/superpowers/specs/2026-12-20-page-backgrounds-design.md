# A background image per home page

## Intent

Today home shows one background image behind all of its pages (`Style.BACKGROUND`,
or an animated wallpaper). The user wants each home page to be able to have its own
image, so pages look and feel distinct and are easy to tell apart at a glance. A page
without its own image keeps showing the common background, exactly as today.

## Goals

- Set, change and clear a page's own background in two places:
  1. **Home menu:** long-press an empty spot on a page; the menu gains a row
     "page background" with an image strip for *that* page.
  2. **Settings › pages:** each page row shows a small preview of its background and a
     `[background]` action that opens the same strip for that page. This is the only way
     for full-screen widget pages (a face fills the page, so there is no empty spot to
     long-press) and gives an overview of all pages.
- The strip: first tile "like all pages" (clears the page's own image), then the theme's
  backgrounds and the user's own (the same list as Settings › style › wallpaper), then
  `[ add image ]` from the gallery. Tapping applies at once, visible behind the menu's dim.
- How the image changes while swiping between two pages with different images is a
  style setting, chosen by the user: **fade** (default; the images crossfade, parallax
  stays) or **slide** (each image is fixed to its page and moves with it, with a hard
  edge between them). Neighboring pages that show the same image act as one surface in
  both modes: swiping between them looks exactly like today.
- Works both when the launcher draws its own background and when the launcher is
  Android's wallpaper.
- Frosted tiles (`widgets.frost`) blur the image of the page they are on, also while
  that page slides out.
- Cover screen and the unfolded inner screen: their pages can have backgrounds the same
  way. A screen without its own pages (no `[cover]`/`[unfolded]` section) uses the main
  pages' backgrounds, since it shows those pages.
- A page's background moves with the page when pages are reordered in Settings › pages,
  and goes away with the page when it is removed.
- Every new UI string in English and every translation (the 20 `values-*` locales).

## Non-goals

- Animated (OWL) wallpapers per page. While home shows an animated wallpaper, pages'
  own images are not drawn; the strip says so in one line.
- The lock screen. It keeps its own setting.
- A different image for each half of a two-page spread (unfolded without
  `home.unfolded-layout`): a spread shows the first of its pages that has its own image,
  else the common one.
- A background on a page with nothing on it (the extra empty page left/right, or the
  empty page while dragging). Pages only exist as the things on them, so there is
  nothing to attach it to; the home menu hides the row there.

## Anti-goals

- Existing installs must not change: no layout.toml rewrite that differs for users who
  never set a page background, no new rootfs step, no migration.
- No jank: swiping must not decode images on the main thread or hold more than the
  images of the page on screen and its neighbors.
- Upstream merges stay clean: the fork's code goes in new files where it can
  (as `ForkStyle`, `strings_fork.xml` do), with small hooks into upstream files.

## Constraints from the code

- A page has no identity of its own: it is the page number its items carry
  (`WidgetEngine.pages`, `itemsByPage`). `arrangePages(order)` renumbers pages by moving
  items; `removePage` removes items then renumbers. So backgrounds are kept by page
  number and must be remapped by the same `order` in `arrangePages`, dropped in
  `removePage`, and pruned for numbers that no longer have a page.
- layout.toml (`HomeFile`, `HomeStore`) is what agents and the user edit; it already
  carries per-widget looks the same way (`looks`, `TileLook`). Decode reports unknown
  page keys as problems, so older launchers will list `background` in errors.txt and
  drop it on their next rewrite. That is acceptable for a downgrade; no `VERSION` bump.
- With the launcher as Android's wallpaper, its window is transparent and the service
  draws the common image behind it on its own surface, at least a frame behind the
  launcher. The offsets Android passes can't tell the page either: with
  `home.parallax = false` the offset is always 0.5.
- The cover screen gets its own pages lazily: the first move on it makes
  `WidgetLayout.has(COVER)` true and from then on its pages are written under
  `[[cover.page]]`.
- `Thumbnail` (`StyleScreen.kt`) and the image list (`OmarchyTheme.backgrounds()`,
  `ThemeStore.addBackground/removeBackground/backgroundNamed`) already exist.
- `ui/home/PageCurl.kt` records pages into layers drawn over the background; the
  background layer is separate, so curl and per-page backgrounds don't interact.
- UI text goes through `scripts/add-string.py`; German lower case and casual.

## Approaches

1. **On the page entry in layout.toml, kept by page number in `HomeStore` (chosen).**
   `background = "file.jpg"` on a `[[page]]` (and `[[cover.page]]`, `[[unfolded.page]]`).
   It travels with the page in the file, agents can set it, and it mirrors how tile
   looks are stored. Cost: remapping on reorder/remove.
2. **A map in style.toml** (`home.page-backgrounds = { "2" = "x.jpg" }`). Simple to
   store, but it does not follow pages when they're reordered, and page numbers like 0
   and -1 are confusing to edit. Rejected.
3. **A page id stored on every item.** Real page identity, but it touches the saved data
   of every widget, app, folder and Android widget, needs a `Versioned` migration, and
   conflicts with upstream. Far too big for this. Rejected.

User decided: UI in both places (home menu and Settings › pages); fade *or* slide as a
user choice.

## Design

### Data

- `PageEntry` (`FacePage`, `TilePage`) gains `background: String?` (a file name as
  `Style.BACKGROUND` takes it). `HomeFile.encode` writes it on the first entry for that
  page number; `decode` reads it and accepts the key. A `[[page]]` with only a
  background reports "a page has a face or tiles; its background went nowhere".
- `HomeFile.HEADER` gets one line explaining `background = "…"`.
- `HomeStore` keeps `backgrounds: Map<Screen, Map<Int, String>>` as compose state,
  like `looks`; `background(screen, page)`, `setBackground(screen, page, name?)`.
  `snapshot` writes them only for pages that exist (pruning the rest); reading the file
  replaces them.
- `WidgetEngine.arrangePages` remaps the shown screen's numbers (old number at index i →
  its new number); `removePage` drops the page's entry first. The remap is a pure
  function so it can be tested.
- A screen without pages of its own shows main's pages, so it reads and writes main's
  backgrounds (setting one on the cover changes that page on the phone screen too,
  as moving a tile there does). When a screen gets its own pages (unfolded seeding,
  or the cover's first move), it starts with a copy of main's backgrounds: main page p's
  goes to `screen.fromMain(p)`, the first one wins. *(Builder check; my call.)*
- Removing an image in the strip clears every page background naming it, as
  `ThemeStore.removeBackground` already does for `lock-wallpaper`.
- A name the current theme doesn't have (after a theme switch) shows the common
  background; the name stays in the file, so switching back brings it back.

### Setting

`ForkStyle.PAGE_BACKGROUNDS`: choice `home.page-backgrounds`, `"fade"` (default) or
`"slide"`, with a doc string for style.toml; listed in `StyleFile.ALL`; a `ChoiceOption`
next to "page turn" in Settings › style.

### Drawing

- A pure function (new file, e.g. `ui/home/PageBackgrounds.kt`) takes the slots'
  images (a file or null for "common"), the pager position (slot + fraction) and the
  mode, and returns the layers to draw: image, alpha, horizontal shift as a fraction of
  the width. Same image on both sides → one layer, no shift, full alpha.
- `Home.kt` publishes the slot images and the position next to where it computes
  `wallpaperOffset` today, into `LauncherState`.
- `Launcher.kt` draws the layers with `drawWallpaper` (each with the parallax offset),
  in place of the single image, when home shows an image.
- With the launcher as Android's wallpaper, the launcher draws the layers itself too,
  in its transparent window, and a "common" layer draws nothing, so the service's
  common image shows through. That keeps the edge in step with the pages and leaves
  `OmarchyWallpaperService` unchanged; outside home (app open animations, recents) the
  wallpaper shows the common image. *(Builder check; my call.)*
- With `home.page-turn = "curl"` pages don't move sideways, so the images fade in
  either mode. *(Builder check; my call.)*
- Decoded images are cached by file for the slot on screen and its neighbors, decoded
  on IO with `decodeForScreen`; until one is ready, the common image is drawn.
- Frost follows the page it's on: each page in the pager provides its own
  `LocalBackdrop` (its image, and in slide mode its shift), and `FrostCache` keeps the
  blurred images of the page on screen and its neighbors instead of only the last one.
  *(Builder check; my call.)*

### UI

- Home menu (`HomeMenu.kt`): `onLongPressEmpty` passes the page that was pressed
  (in a spread, the half under the finger); a new section "page background" with the
  strip for that page, hidden when the page has nothing on it.
- Settings › pages (`PagesScreen.kt`): a small thumbnail in each row and a
  `[background]` action opening the strip for that page in a dialog/panel.
- The strip (new file, shared by both): "like all pages" tile, the theme's images
  (long-press removes the user's own, as in Settings › style), `[ add image ]`; when
  home shows an animated wallpaper, one muted line saying pages' own images show only
  with an image wallpaper.

### Docs and strings

- `app/src/main/assets/widgets/docs/home.md` (layout.toml section) and the `HomeFile`
  header describe `background`.
- New strings in a new area file `strings_page_backgrounds.xml` via `add-string.py`,
  in every locale.

### Tests

- `HomeFileTest`: background encodes/decodes on main, cover and unfolded pages; a
  background-only page is a problem; files without it are unchanged byte for byte.
- Remap: reorder and remove keep each background with its page.
- Layers: fade and slide at 0, mid and 1; same image merges; null means common; spread
  takes its first page's image.

## Left to the builder

- Names of new files and classes.
- The exact strip layout in the dialog for Settings › pages.
- Whether reduced motion forces fade.
- Exact English wording of the strings, in the app's lower-case style.
