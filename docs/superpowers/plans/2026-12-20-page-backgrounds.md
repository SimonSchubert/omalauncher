# Page Backgrounds Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Each home page can have its own background image, set from the home menu or Settings › pages, with fade or slide between pages as a style choice.

**Architecture:** A page's image name is stored on its `[[page]]` entry in layout.toml and kept in `HomeStore` by page number (remapped when pages are reordered or removed). Home publishes the slots' images and the pager position to `LauncherState`; a pure function turns them into layers that `Launcher.kt` draws in place of the single wallpaper image (also over the transparent window when the launcher is Android's wallpaper). One shared strip composable picks the image in both UI places.

**Tech Stack:** Kotlin, Jetpack Compose, JUnit 4 (`app/src/test`), the repo's TOML (`theme/Toml`).

**Spec:** `docs/superpowers/specs/2026-12-20-page-backgrounds-design.md`

## Global Constraints

- Read `AGENTS.md` first. All its rules apply; the ones that bite here are below.
- Existing installs must keep working: a layout.toml without `background` must encode byte for byte as before. No `HomeFile.VERSION` bump, no migration, no rootfs step.
- Fork code goes in new files where it can (`ForkStyle`, `strings_page_backgrounds.xml`, new `ui/home/PageBackground*.kt`); upstream files get small hooks only.
- UI text only through `scripts/add-string.py page_backgrounds <key> en=… de=… …` with all 20 locales (ar, b+zh+Hant, cs, de, es, fa, fr, hu, in, it, ja, ko, pl, pt, ru, th, tr, uk, vi, zh). German lower case wherever the English is, casual (du); cs/hu use formal "you". `HardcodedTextTest` must pass.
- No new code comments except those AGENTS.md allows; `CommentPolicyTest` must pass. Never raise the baseline.
- No `inline` functions in owl called by the app (not expected to come up).
- Images are decoded only on `Dispatchers.IO` via `decodeForScreen`; at most the slot on screen and its neighbors stay decoded.
- Style setting: key `home.page-backgrounds`, values `"fade"` (default) and `"slide"`.
- Commits: one subject line as a sentence about what changed for the user, stage files by name, end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. No CHANGELOG entry.

## Review Focus

- A page whose image the current theme doesn't have (after a theme switch) shows the common background and keeps its name in layout.toml → Task 2 test `missingImageFallsBackToCommon`.
- Reordering pages, then removing one, then moving the last tile off a page: every remaining page keeps its own image, and a page that disappeared doesn't hand its image to a later new page with the same number → Task 2 tests `reorderKeepsBackgroundWithPage`, `removedPageDropsBackground`, `vanishedPagePruned`.
- An agent writes `background = ""` or `background = 3`, or a `[[page]]` with only a background → a problem in errors.txt, the rest of the file still applies → Task 1 test `badBackgroundsAreProblems`.
- Swiping fast across three pages A, common, B: no frame shows a wrong image or a black gap while an image is still decoding (the common image stands in) → Task 4 test `undecodedFallsBackToCommon`, and the device check in Task 5.
- Cover screen gets its first own move after backgrounds were set on main pages: the cover keeps showing them → Task 2 test `screenGettingOwnPagesCopiesMain`.

---

### Task 1: `background` on pages in layout.toml

**Files:**
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/widgets/HomeFile.kt`
- Test: `app/src/test/kotlin/dev/omalauncher/pp/widgets/HomeFileTest.kt`

**Interfaces:**
- Produces: `FacePage(file: String, background: String? = null)`, `TilePage(tiles: List<Tile>, background: String? = null)`, `sealed interface PageEntry { val background: String? }`; `HomeFile.backgrounds(pages: List<PageEntry>): Map<Int, String>` (page number, as `numbers()` gives it, → name; first entry with a background wins).

- [ ] **Step 1: Write the failing tests** in `HomeFileTest`:

```kotlin
@Test fun backgroundsRoundTrip() {
    val l = HomeLayout(6, listOf(FacePage("f.owl", background = "a.jpg"), TilePage(listOf(AppTile("x", Cell(0, 0, 1, 1))), background = "b.png")))
    val cover = HomeLayout(6, listOf(TilePage(listOf(AppTile("x", Cell(0, 0, 1, 1))), background = "c.jpg")))
    val text = Toml.write(HomeFile.encode(emptyMap(), l, mapOf(Screen.COVER to cover)), HomeFile.HEADER)
    assertTrue(text.contains("background = \"a.jpg\""))
    val decoded = HomeFile.decode(Toml.parse(text), 6)
    assertEquals(emptyList<String>(), decoded.problems)
    assertEquals(mapOf(0 to "a.jpg", 1 to "b.png"), HomeFile.backgrounds(decoded.layout.pages))
    assertEquals(mapOf(1 to "c.jpg"), HomeFile.backgrounds(decoded.screens.getValue(Screen.COVER).pages))
}

@Test fun noBackgroundWritesAsBefore() {
    val before = Toml.write(HomeFile.encode(emptyMap(), layout), HomeFile.HEADER)
    assertTrue(!before.contains("background ="))
}

@Test fun badBackgroundsAreProblems() {
    val text = "version = 1\n[[page]]\ntiles = [ { app = \"x\" } ]\nbackground = \"\"\n[[page]]\ntiles = [ { app = \"y\" } ]\nbackground = 3\n[[page]]\nbackground = \"c.jpg\"\n"
    val decoded = HomeFile.decode(Toml.parse(text), 6)
    assertEquals(2, decoded.layout.pages.size)
    assertEquals(emptyMap<Int, String>(), HomeFile.backgrounds(decoded.layout.pages))
    assertEquals(3, decoded.problems.size)
}
```

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :app:testFossDebugUnitTest --tests '*HomeFileTest*'`
Expected: compile failure (no `background` parameter).

- [ ] **Step 3: Implement** in `HomeFile.kt`: the `background` field on both entries; `encodePages` writes `"background"` after `face`/`tiles` only when non-null; `decodeScreen` accepts the key (`"face"`, `"tiles"`, `"background"`), takes a non-blank string, and reports `"$where: background takes an image's file name in quotes"` otherwise, and `"$where: a page has a face or tiles; its background went nowhere"` for a page with neither. A page with both face and tiles keeps the background on the face entry. Add `backgrounds()`. Add one line to `HEADER` after the opacity/border line:
  `# A page may take background = "file.jpg", an image from the style's backgrounds, shown behind that page only.`

- [ ] **Step 4: Run the tests to see them pass** (same command). Expected: PASS, and `readsWhatItWrites` still passes.

- [ ] **Step 5: Commit**: `git add` the two files; message: "layout.toml can give a home page its own background image, as background = \"file\" on its [[page]]".

---

### Task 2: Backgrounds kept with their pages

**Files:**
- Create: `app/src/main/kotlin/dev/omalauncher/pp/widgets/PageBackgroundMap.kt`
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/widgets/HomeStore.kt`, `app/src/main/kotlin/dev/omalauncher/pp/widgets/WidgetEngine.kt` (`arrangePages`, `removePage`), `app/src/main/kotlin/dev/omalauncher/pp/theme/ThemeStore.kt` (`removeBackground`, `pageImage`), `app/src/main/kotlin/dev/omalauncher/pp/Runtime.kt` (wiring)
- Test: `app/src/test/kotlin/dev/omalauncher/pp/widgets/PageBackgroundMapTest.kt`

**Interfaces:**
- Consumes: Task 1's `PageEntry.background`, `HomeFile.backgrounds`.
- Produces (pure, in `PageBackgroundMap.kt`):
  - `fun renumbered(backgrounds: Map<Int, String>, oldToNew: Map<Int, Int>): Map<Int, String>` (entries whose page isn't in `oldToNew` are dropped)
  - `fun seededFor(screen: Screen, main: Map<Int, String>): Map<Int, String>` (`screen.fromMain(p)`, lowest p wins)
  - `fun pruned(backgrounds: Map<Int, String>, pages: Collection<Int>): Map<Int, String>`
  - `fun withoutImage(backgrounds: Map<Int, String>, name: String): Map<Int, String>`
  - `fun pageImage(name: String?, named: (String) -> File?): File?` (null = show the common background)
- Produces (HomeStore, `@MainThread`, compose state):
  - `fun background(screen: Screen, page: Int): String?`
  - `fun setBackground(screen: Screen, page: Int, name: String?)` (writes the file via `changed()`)
  - `fun renumberBackgrounds(screen: Screen, oldToNew: Map<Int, Int>)`
  - `fun forgetImage(name: String)` (all screens)
- Produces (ThemeStore): `fun pageImage(name: String?): File? = pageImage(name) { current?.backgroundNamed(it) }`; `var onBackgroundRemoved: (name: String) -> Unit = {}`, set where `Runtime` builds both stores to `widgets.home::forgetImage`.

- [ ] **Step 1: Write the failing tests** in `PageBackgroundMapTest`:

```kotlin
@Test fun reorderKeepsBackgroundWithPage() =
    assertEquals(mapOf(3 to "a", 1 to "b"), renumbered(mapOf(1 to "a", 3 to "b"), mapOf(1 to 3, 2 to 2, 3 to 1)))

@Test fun removedPageDropsBackground() =
    assertEquals(mapOf(1 to "c"), renumbered(mapOf(1 to "a", 2 to "c"), mapOf(2 to 1)))

@Test fun vanishedPagePruned() =
    assertEquals(mapOf(1 to "a"), pruned(mapOf(1 to "a", 4 to "b"), listOf(1, 2, 3)))

@Test fun screenGettingOwnPagesCopiesMain() {
    assertEquals(mapOf(0 to "f", 1 to "a", 2 to "c"), seededFor(Screen.UNFOLDED, mapOf(0 to "f", 1 to "a", 2 to "b", 3 to "c")))
    assertEquals(mapOf(1 to "a", 2 to "b"), seededFor(Screen.COVER, mapOf(1 to "a", 2 to "b")))
}

@Test fun removedImageClearsPages() =
    assertEquals(mapOf(2 to "b"), withoutImage(mapOf(1 to "a", 2 to "b", 3 to "a"), "a"))
```

```kotlin
@Test fun missingImageFallsBackToCommon() {
    assertNull(pageImage("gone.jpg") { null })
    assertNull(pageImage(null) { File(it) })
    assertEquals(File("a.jpg"), pageImage("a.jpg") { File(it) })
}
```

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :app:testFossDebugUnitTest --tests '*PageBackgroundMapTest*'`
Expected: compile failure.

- [ ] **Step 3: Implement the pure functions** in `PageBackgroundMap.kt`.

- [ ] **Step 4: Wire `HomeStore`.** Hold `mutableStateMapOf<Screen, Map<Int, String>>()` (`own`). Lookup rule: `layout.has(screen)` false (and not MAIN) → MAIN's map; true but no `own[screen]` → store `seededFor(screen, own[MAIN])` first. `snapshot(screen)` puts `background(screen, page)` on the first entry it emits for each page, after `pruned` against the pages it has. Reading the file (`read`, and the unedited-since-written path in `loaded()`, as `takeLooks` does) replaces `own` with `HomeFile.backgrounds(...)` per screen; a screen whose section was dropped (`layout.reset`) loses its entry.

- [ ] **Step 5: Wire `WidgetEngine`.** In `arrangePages(order)`, build `oldToNew` from the same `i - first + 1` numbering and call `home.renumberBackgrounds(layout.screen, oldToNew)` before the moves. In `removePage(page)`, call `home.setBackground(layout.screen, page, null)` before removing items. In `ThemeStore.removeBackground`, call `onBackgroundRemoved(file.name)` next to the existing `lock-wallpaper` clearing, and wire it in `Runtime`.

- [ ] **Step 6: Run the unit tests**

Run: `./gradlew :app:testFossDebugUnitTest --tests '*PageBackgroundMapTest*' --tests '*HomeFileTest*'`
Expected: PASS.

- [ ] **Step 7: Commit**: "A home page's own background stays with it when pages are reordered, and goes with it when the page is removed".

---

### Task 3: The fade/slide setting

**Files:**
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/theme/ForkStyle.kt`, `app/src/main/kotlin/dev/omalauncher/pp/theme/Style.kt` (the `ALL` list only), `app/src/main/kotlin/dev/omalauncher/pp/ui/settings/StyleScreen.kt` (one `item`)
- Create (via script): `app/src/main/res/values*/strings_page_backgrounds.xml`

**Interfaces:**
- Produces: `ForkStyle.PAGE_BACKGROUNDS: Setting.Choice` and `ForkStyle.FADE = "fade"`, `ForkStyle.SLIDE = "slide"`; read with `LauncherStyle.style[ForkStyle.PAGE_BACKGROUNDS]`.

- [ ] **Step 1: Add the setting** as `Setting.Choice("home.page-backgrounds", "fade", listOf("fade", "slide"), "How a home page's own background (layout.toml's background) changes to the next page's while swiping: \"fade\" crossfades them, \"slide\" moves each image with its page. Pages showing the same image don't change either way.")`, listed in `Style.ALL` right after `PAGE_TURN`.

- [ ] **Step 2: Add the strings** with `scripts/add-string.py page_backgrounds <key> en=… de=… …` for all 20 locales:
  - `style_page_backgrounds`: en "page backgrounds", de "seitenhintergründe"
  - `style_page_backgrounds_fade`: en "fade", de "überblenden"
  - `style_page_backgrounds_slide`: en "slide", de "mitschieben"

- [ ] **Step 3: Add the option** after page turn in `StyleScreen`: `ChoiceOption(R.string.style_page_backgrounds, listOf(R.string.style_page_backgrounds_fade to ForkStyle.FADE, R.string.style_page_backgrounds_slide to ForkStyle.SLIDE), ForkStyle.PAGE_BACKGROUNDS, style)`.

- [ ] **Step 4: Run the checks**

Run: `./gradlew :app:testFossDebugUnitTest`
Expected: PASS, including `HardcodedTextTest`, `CommentPolicyTest` and any test over the style file's defaults.

- [ ] **Step 5: Commit**: "Settings › style chooses whether pages' own backgrounds fade or slide while swiping".

---

### Task 4: Layers to draw

**Files:**
- Create: `app/src/main/kotlin/dev/omalauncher/pp/ui/home/PageBackgrounds.kt`
- Test: `app/src/test/kotlin/dev/omalauncher/pp/ui/home/PageBackgroundsTest.kt`

**Interfaces:**
- Produces:
  - `data class BackdropLayer(val image: File?, val alpha: Float, val shift: Float)` (`image` null = the common background; `shift` in widths, negative = left)
  - `fun backdropLayers(slots: List<File?>, position: Float, slide: Boolean, ready: (File) -> Boolean): List<BackdropLayer>` (bottom first)
  - `fun slotImage(pages: List<Int>, imageOf: (Int) -> File?): File?` (first page in the slot that has one)

- [ ] **Step 1: Write the failing tests** in `PageBackgroundsTest` (`a`, `b` are `File("a")`, `File("b")`; `all = { _: File -> true }`):

```kotlin
@Test fun restingShowsItsPage() = assertEquals(listOf(BackdropLayer(a, 1f, 0f)), backdropLayers(listOf(a, b), 0f, false, all))
@Test fun fadeHalfway() = assertEquals(listOf(BackdropLayer(a, 1f, 0f), BackdropLayer(b, 0.5f, 0f)), backdropLayers(listOf(a, b), 0.5f, false, all))
@Test fun slideHalfway() = assertEquals(listOf(BackdropLayer(a, 1f, -0.5f), BackdropLayer(b, 1f, 0.5f)), backdropLayers(listOf(a, b), 0.5f, true, all))
@Test fun sameImageIsOneSurface() = assertEquals(listOf(BackdropLayer(null, 1f, 0f)), backdropLayers(listOf(null, null), 0.3f, true, all))
@Test fun undecodedFallsBackToCommon() = assertEquals(listOf(BackdropLayer(null, 1f, 0f)), backdropLayers(listOf(a, null), 0f, false) { false })
@Test fun pastTheEndsClamps() = assertEquals(listOf(BackdropLayer(b, 1f, 0f)), backdropLayers(listOf(a, b), 1.4f, true, all))
@Test fun spreadTakesFirstOwnImage() = assertEquals(b, slotImage(listOf(3, 4)) { if (it == 4) b else null })
```

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :app:testFossDebugUnitTest --tests '*PageBackgroundsTest*'`
Expected: compile failure.

- [ ] **Step 3: Implement** both functions: floor/ceil the clamped position, map not-ready images to null, merge equal neighbors into one layer, fade = second layer at alpha = fraction, slide = shifts `-fraction` and `1 - fraction`.

- [ ] **Step 4: Run the tests to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit**: "Work out how two pages' backgrounds blend while swiping, for fade and slide".

---

### Task 5: Drawing the pages' backgrounds

**Files:**
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/ui/home/LauncherState.kt`, `app/src/main/kotlin/dev/omalauncher/pp/ui/home/Home.kt` (next to the `wallpaperOffset` `LaunchedEffect`), `app/src/main/kotlin/dev/omalauncher/pp/ui/home/Launcher.kt` (the wallpaper `Canvas` and `showOwnBackground`)
- Create: `app/src/main/kotlin/dev/omalauncher/pp/ui/home/PageBackgroundImages.kt` (decode cache)

**Interfaces:**
- Consumes: Task 2 `HomeStore.background`, `ThemeStore.pageImage`; Task 3 setting; Task 4 `backdropLayers`, `slotImage`.
- Produces:
  - `LauncherState.slotBackgrounds: List<File?>` and `LauncherState.slotPosition: Float` (compose state)
  - `class PageBackgroundImages(context: Context)` with `@MainThread fun get(file: File): ImageBitmap?` and `suspend fun keep(files: Set<File>)` (decodes missing ones on IO with `decodeForScreen`, drops the rest)

- [ ] **Step 1: Publish from `Home.kt`.** `slotBackgrounds = slots.map { slotImage(it) { p -> runtime.themes.pageImage(engine.home.background(screen, p)) } }`; `slotPosition = pager.currentPage + pager.currentPageOffsetFraction`. Both only change on swipe or a background change.

- [ ] **Step 2: Draw in `Launcher.kt`.** Keep slot `round(position)` and its neighbors in `PageBackgroundImages`. Draw `backdropLayers(state.slotBackgrounds, state.slotPosition, slide, images::has)` with `drawWallpaper(image, state.wallpaperOffset)` per layer, translated by `shift * width`, at its alpha; a null-image layer draws `runtime.themes.wallpaper` when the launcher draws its own background and nothing when the launcher is Android's wallpaper (its window stays transparent). `slide` is `setting == SLIDE && !pagesCurl(LauncherStyle.pageTurn, reducedMotion())`. When home's pick is animated, draw nothing new (today's path). With no page backgrounds at all, the drawing must equal today's.

- [ ] **Step 3: Build and run the unit tests**

Run: `./gradlew :app:testFossDebugUnitTest :app:assembleFossDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Check on a device** with `scripts/dev.sh install`, set `background = "<a theme image>"` on page 2 in layout.toml via `scripts/dev.sh exec`, `scripts/dev.sh shot` on pages 1, 2 and mid-swipe, for fade and slide, with and without the launcher as Android's wallpaper. Expected: page 1 common, page 2 its image, mid-swipe blended or split; no black frame.

- [ ] **Step 5: Commit**: "Home draws each page's own background, fading or sliding between pages, also when the launcher is Android's wallpaper".

---

### Task 6: Frost follows its page

**Files:**
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/widgets/render/Frost.kt` (`Backdrop`, `FrostCache`, `FrostNode.draw`), `app/src/main/kotlin/dev/omalauncher/pp/ui/home/HomeGrid.kt` (provide per slot inside the `HorizontalPager` content)

**Interfaces:**
- Consumes: `LauncherState.slotBackgrounds`, `slotPosition` (pass into `HomeGrid` as lambdas from `Home.kt`).
- Produces: `class Backdrop(val file: () -> File?, val offset: () -> Float, val shift: () -> Float = { 0f })` (`shift` in px added to the image's x).

- [ ] **Step 1: Change `Backdrop` and `FrostNode.draw`** to add `backdrop.shift()` to the image's x; `FrostCache` keeps up to 3 files' blurs (drop least recently used) instead of only the last.

- [ ] **Step 2: Provide per slot.** Inside the pager's `{ slot -> }` content, `CompositionLocalProvider(LocalBackdrop provides Backdrop({ slotBackgrounds()[slot] ?: commonBackdrop() }, offset, { if (slide) (slot - position()) * width else 0f }))`, where `commonBackdrop` is today's `runtime.themes.backdrop`.

- [ ] **Step 3: Build and check on a device** with `widgets.frost = true`, mid-swipe in slide mode. Expected: each page's tiles blur their own page's image.

Run: `./gradlew :app:testFossDebugUnitTest :app:assembleFossDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**: "Frosted tiles blur their own page's background, also while it slides out".

---

### Task 7: The strip, and the home menu

**Files:**
- Create: `app/src/main/kotlin/dev/omalauncher/pp/ui/home/PageBackgroundStrip.kt`
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/ui/home/HomeGrid.kt` (`onLongPressEmpty: (page: Int) -> Unit`, passing `shown[side]`), `app/src/main/kotlin/dev/omalauncher/pp/ui/home/Home.kt` (sets `state.homeMenuPage`), `app/src/main/kotlin/dev/omalauncher/pp/ui/home/LauncherState.kt` (`var homeMenuPage: Int?`), `app/src/main/kotlin/dev/omalauncher/pp/ui/home/HomeMenu.kt` (the section), `app/src/main/kotlin/dev/omalauncher/pp/ui/settings/StyleScreen.kt` (`Thumbnail` stays `internal`; reuse it)
- Strings via `scripts/add-string.py page_backgrounds`

**Interfaces:**
- Consumes: Task 2 `HomeStore.background/setBackground`, `ThemeStore.addBackground/removeBackground`, `OmarchyTheme.backgrounds()`.
- Produces: `@Composable internal fun PageBackgroundStrip(runtime: Runtime, screen: Screen, page: Int)`

- [ ] **Step 1: Add the strings** (all 20 locales):
  - `page_background_title`: en "page background", de "hintergrund dieser seite"
  - `page_background_like_all`: en "like all pages", de "wie alle seiten"
  - `page_background_animated`: en "a page's own image shows while home has an image, not an animated wallpaper", de "eigene bilder der seiten zeigen sich nur, wenn home ein bild hat, kein animiertes"

- [ ] **Step 2: Build `PageBackgroundStrip`**: a `LazyRow` of `Thumbnail`s like `WallpaperSection.ImageStrip`: first a "like all pages" tile (selected when the page has none; tap → `setBackground(screen, page, null)`), then `theme.backgrounds()` (selected = the page's file; tap sets its name; long-press on the user's own opens the same remove `ConfirmDialog` with the existing `style_remove_*` strings), then `[ add image ]` (`PickVisualMedia`, then `addBackground` and set it). Below it, `page_background_animated` in muted small text when home's pick is `WallpaperPick.Animated`.

- [ ] **Step 3: Add it to the home menu** between "android widgets" and the theme strip, with `page_background_title` as its heading, for `state.homeMenuPage` on `engine.layout.screen`; hidden when that page has no items (`engine.itemsOn(page).isEmpty()`) or the page is null.

- [ ] **Step 4: Build, run the unit tests, check on a device**: long-press an empty spot on page 2, pick an image, see it behind the dim; pick "like all pages", see the common one; long-press on the empty page at the end, see no section.

Run: `./gradlew :app:testFossDebugUnitTest :app:assembleFossDebug`
Expected: BUILD SUCCESSFUL, `HardcodedTextTest` passes.

- [ ] **Step 5: Commit**: "Long-pressing a home page sets its own background from the home menu".

---

### Task 8: Settings › pages

**Files:**
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/ui/home/PagesScreen.kt` (`PageRow` gets a thumbnail and an action; a dialog or overlay holding `PageBackgroundStrip`)
- Strings via `scripts/add-string.py page_backgrounds`

**Interfaces:**
- Consumes: Task 7 `PageBackgroundStrip`, Task 2 `HomeStore.background`.

- [ ] **Step 1: Add the string** (all 20 locales): `pages_background`: en "background", de "hintergrund".

- [ ] **Step 2: Show it in each row**: a small thumbnail (about 40×25 dp, the page's image or the common one) between the handle and the text, and `[background]` in the row's `FlowRow` before `[remove]`, opening `PageBackgroundStrip(runtime, engine.layout.screen, page)` in a panel/dialog titled `page_background_title`.

- [ ] **Step 3: Build, run the unit tests, check on a device**: set a background on a face page from here; drag pages around and check each thumbnail and home page keep their image.

Run: `./gradlew :app:testFossDebugUnitTest :app:assembleFossDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**: "Settings › pages shows each page's background and sets it, also for full-screen widget pages".

---

### Task 9: Docs and the full check

**Files:**
- Modify: `app/src/main/assets/widgets/docs/home.md` (its layout.toml part)

- [ ] **Step 1: Document `background`** in `home.md` next to where layout.toml's pages are described: what it takes, that a missing image shows the common background, that it moves with its page, and that `home.page-backgrounds` in style.toml picks fade or slide.

- [ ] **Step 2: Run everything CI runs**

Run:
```sh
./gradlew :owl:test :app:testFossDebugUnitTest :owl:owlJar
./gradlew :app:assembleFossDebug :app:lintFossDebug :app:lintPlayDebug
```
Expected: BUILD SUCCESSFUL, no lint errors (`MissingTranslation` included).

- [ ] **Step 3: Commit**: "The widget docs tell agents how to give a home page its own background".
