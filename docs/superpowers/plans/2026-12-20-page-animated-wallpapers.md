# Animated Page Wallpapers Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A home page's own background can be an animated wallpaper as well as an image, a different one per page, drawn by the launcher itself, and pages' own backgrounds also show over an animated common wallpaper.

**Architecture:** `state.slotBackgrounds` changes from `List<File?>` to `List<PageBackground?>` (`Image(file)` / `Animated(file)`); the pure layer functions follow. A holder in home runs one wallpaper instance per animated file near the current slot; `PageBackdrop` draws image layers on a Canvas and animated layers with `WallpaperContent` in a stack. Home tells the wallpaper service, in memory, when its common animation is fully covered so it pauses.

**Tech Stack:** Kotlin, Jetpack Compose, JUnit 4 (`app/src/test`).

**Spec:** `docs/superpowers/specs/2026-12-20-page-animated-wallpapers-design.md` (builds on `docs/superpowers/specs/2026-12-20-page-backgrounds-design.md`)

## Global Constraints

- Read `AGENTS.md` first; all its rules apply (comments policy and `CommentPolicyTest`, strings through `scripts/add-string.py` in all 20 locales, small hooks in upstream files, existing installs keep working).
- No new owl language level; no layout.toml migration; users without animated page backgrounds see no change.
- An animated page background runs only while its page, or the page it is being swiped to, is on screen and the launcher is visible; it stops when it leaves round(position) ± 1.
- The animated layer never takes touches.
- No disk I/O or compiling on the main thread (compiling happens inside `WidgetEngine.newWallpaper`, already off Main).
- `layout.toml`: a `background` name ending in `.owl` names an animated wallpaper; any other name is an image.
- Commits: one subject line as a sentence about what changed for the user, files staged by name.

## Review Focus

- Swiping from an animated page to an image page and back several times fast: no instance leak (each file has at most one running instance), no black frame (common stands in until an instance exists) → Task 2 holder tests `keepStopsWhatLeaves`, `oneInstancePerFile` and the device check.
- Home's common wallpaper animated, launcher is Android's wallpaper, page 2 has an image: page 1 animates (service), page 2 shows its image, and the service pauses only while page 2 fully covers it → Task 1 test `coveredOnlyWhenEveryLayerHasItsOwn`, Task 3.
- A page names `wallpaper-x.owl` and the file is deleted or doesn't compile: the page shows the common background, nothing crashes → Task 1 test `unknownOwlIsCommon`.
- Frosted tiles on an animated page: tint only, never the common image's blur → Task 1 test `frostOnAnimatedSlotHasNoFile`.
- A long-press or double tap on an empty spot of an animated page still opens the home menu / runs the double-tap action → Task 2 device check and review.

---

### Task 1: The model and the pure functions

**Files:**
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/ui/home/PageBackgrounds.kt`, its callers (`PageBackdrop.kt`, `Launcher.kt`, `LauncherState.kt`) mechanically
- Test: `app/src/test/kotlin/dev/omalauncher/pp/ui/home/PageBackgroundsTest.kt`

**Interfaces:**
- Produces:
  - `sealed interface PageBackground { data class Image(val file: File) : PageBackground; data class Animated(val file: String) : PageBackground }`
  - `data class BackdropLayer(val background: PageBackground?, val alpha: Float, val shift: Float)`
  - `fun backdropLayers(slots: List<PageBackground?>, position: Float, slide: Boolean, ready: (PageBackground) -> Boolean): List<BackdropLayer>`
  - `fun slotBackground(pages: List<Int>, backgroundOf: (Int) -> PageBackground?): PageBackground?` (replaces `slotImage`)
  - `fun withoutCommon(layers: List<BackdropLayer>): List<BackdropLayer>` (unchanged meaning)
  - `fun pageBackdropFile(slots: List<PageBackground?>, slot: Int, common: File?, pageImagesShown: Boolean): File?` — `Image` → its file, `Animated` → null, null slot → `common`
  - `fun nearestBackdropFile(...)` and `fun pageBackdropShift(...)` with `List<PageBackground?>` in place of `List<File?>`
  - `fun resolvePageBackground(name: String?, wallpapers: Set<String>, image: (String) -> File?, commonAnimated: String?, live: Boolean): PageBackground?`
  - `fun commonCovered(layers: List<BackdropLayer>): Boolean` — true iff `layers` is non-empty and every layer has a non-null background
  - `LauncherState.slotBackgrounds: List<PageBackground?>`

- [ ] **Step 1: Write the failing tests** (keep every existing test, rewritten for `Image(File(...))`; `a = Image(File("a"))`, `w = Animated("wallpaper-w.owl")`):

```kotlin
@Test fun fadeImageToAnimated() = assertEquals(listOf(BackdropLayer(a, 1f, 0f), BackdropLayer(w, 0.5f, 0f)), backdropLayers(listOf(a, w), 0.5f, false) { true })
@Test fun sameAnimatedIsOneSurface() = assertEquals(listOf(BackdropLayer(w, 1f, 0f)), backdropLayers(listOf(w, w), 0.4f, true) { true })
@Test fun animatedNotReadyIsCommon() = assertEquals(listOf(BackdropLayer(null, 1f, 0f)), backdropLayers(listOf(w), 0f, false) { false })
@Test fun frostOnAnimatedSlotHasNoFile() = assertNull(pageBackdropFile(listOf(w), 0, File("common"), true))
@Test fun frostOnCommonSlotTakesCommon() = assertEquals(File("common"), pageBackdropFile(listOf(null), 0, File("common"), true))
@Test fun resolvesAnimated() = assertEquals(w, resolvePageBackground("wallpaper-w.owl", setOf("wallpaper-w.owl"), { null }, null, false))
@Test fun resolvesImage() = assertEquals(a, resolvePageBackground("a", emptySet(), { File(it) }, null, false))
@Test fun unknownOwlIsCommon() = assertNull(resolvePageBackground("gone.owl", setOf("wallpaper-w.owl"), { File(it) }, null, false))
@Test fun animatedLikeLiveCommonIsCommon() {
    assertNull(resolvePageBackground("wallpaper-w.owl", setOf("wallpaper-w.owl"), { null }, "wallpaper-w.owl", true))
    assertEquals(w, resolvePageBackground("wallpaper-w.owl", setOf("wallpaper-w.owl"), { null }, "wallpaper-w.owl", false))
}
@Test fun coveredOnlyWhenEveryLayerHasItsOwn() {
    assertTrue(commonCovered(listOf(BackdropLayer(a, 1f, 0f), BackdropLayer(w, 0.3f, 0f))))
    assertFalse(commonCovered(listOf(BackdropLayer(a, 1f, -0.5f), BackdropLayer(null, 1f, 0.5f))))
    assertFalse(commonCovered(emptyList()))
}
```

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :app:testFossDebugUnitTest --tests '*PageBackgroundsTest*'`
Expected: compile failure.

- [ ] **Step 3: Implement** the model and functions in `PageBackgrounds.kt`, and adapt callers so behavior stays exactly as today: `PublishPageBackgrounds` wraps resolved images as `Image(file)` (animated resolution comes in Task 2), `PageBackdrop`/`PageBackgroundImages` use `(layer.background as? Image)?.file` and keep only image files, `Launcher.kt`'s backdrop uses the new `nearestBackdropFile`.

- [ ] **Step 4: Run the tests and the build**

Run: `./gradlew :app:testFossDebugUnitTest :app:assembleFossDebug`
Expected: PASS / BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**: "Home's page backgrounds can describe an animated wallpaper as well as an image, ready for drawing them".

---

### Task 2: Running and drawing animated page backgrounds

**Files:**
- Create: `app/src/main/kotlin/dev/omalauncher/pp/ui/home/PageWallpapers.kt` (holder)
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/ui/home/PageBackdrop.kt` (resolution, `showsPageBackdrop`, drawing)
- Test: `app/src/test/kotlin/dev/omalauncher/pp/ui/home/PageWallpapersTest.kt`

**Interfaces:**
- Consumes: Task 1's model and `resolvePageBackground`; `WidgetEngine.newWallpaper(name, current, shown): WidgetEngine.Wallpaper?`, `WidgetEngine.Wallpaper(file, stamp, instance)`, `engine.wallpapers(): List<WidgetSpec>`, `engine.wallpaperEdits()`, `engine.visible`, `WallpaperContent(inst)`, `instance.stop()()`.
- Produces:
  - `class PageWallpapers(start: suspend (file: String, current: WidgetEngine.Wallpaper?) -> WidgetEngine.Wallpaper?, stop: (WidgetEngine.Wallpaper) -> Unit)` with `@MainThread fun get(file: String): WidgetEngine.Wallpaper?`, `fun has(file: String): Boolean`, `suspend fun keep(files: Set<String>)`, `fun stopAll()`. The two lambdas make it testable without an engine; `PageBackdrop` passes `engine.newWallpaper(file, current, shown)` and `{ it.instance.stop()() }`.

- [ ] **Step 1: Write the failing holder tests** in `PageWallpapersTest` with fake `start`/`stop` lambdas recording calls:
  - `oneInstancePerFile`: `keep(setOf("x.owl"))` twice → `start` called once, `has("x.owl")`.
  - `keepStopsWhatLeaves`: `keep(setOf("x.owl"))` then `keep(setOf("y.owl"))` → `stop` called for x, `has("x.owl")` false, `has("y.owl")` true.
  - `editRestarts`: `start` returns a new Wallpaper when called with the current one (a changed stamp) → the old one is stopped and replaced; when `start` returns null (unchanged) the current one stays.
  - `stopAllStopsEverything`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :app:testFossDebugUnitTest --tests '*PageWallpapersTest*'`
Expected: compile failure.

- [ ] **Step 3: Implement `PageWallpapers`** as the interface says; state kept in a `mutableStateMapOf` so drawing recomposes when an instance appears.

- [ ] **Step 4: Wire `PageBackdrop.kt`:**
  - Resolution in `PublishPageBackgrounds`: `resolvePageBackground(name, engine.wallpapers().map { it.file.name }.toSet(), runtime.themes::pageImage, (home pick as? WallpaperPick.Animated)?.file, runtime.themes.liveWallpaperActive)`, still on IO for the image lookups; re-run when the names, slots, theme, wallpaper specs (`engine.wallpaperEdits()`) or the home pick change.
  - `showsPageBackdrop`: true whenever some slot has its own background (drop the animated-pick condition).
  - A `PageWallpapers` remembered in `PageBackdrop`, `keep` fed with the `Animated` files in slots round(position) ± 1, `stopAll` on dispose; `shown` for a file = `engine.visible` and the file is in a layer currently drawn; re-`keep` on `engine.wallpaperEdits()`.
  - Drawing: the layers bottom first as a stack — image layers as today, animated layers as `Box(Modifier.fillMaxSize().graphicsLayer { alpha = layer.alpha; translationX = layer.shift * slideWidth })` holding `WallpaperContent(wallpaper.instance)`; `ready` = image decoded / `wallpapers.has(file)`. The animated box takes no touches (no clickable/pointerInput; verify `WallpaperContent` doesn't add any, otherwise block them).
  - Frost: `rememberPageBackdrops` and the launcher-level backdrop keep using `pageBackdropFile`/`nearestBackdropFile`, which now give null on an animated slot.

- [ ] **Step 5: Build and test**

Run: `./gradlew :app:testFossDebugUnitTest :app:assembleFossDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Device check (skip and say so if no device):** `scripts/dev.sh install`, set `background = "<a stock wallpaper .owl>"` on page 1 and an image on page 2 in layout.toml via `scripts/dev.sh exec`, `scripts/dev.sh shot` on both pages and mid-swipe in fade and slide; long-press an empty spot on page 1 → home menu opens.

- [ ] **Step 7: Commit**: "A home page's own background can be an animated wallpaper, a different one per page, running only while its page is on screen".

---

### Task 3: Pause the covered common animation

**Files:**
- Create: `app/src/main/kotlin/dev/omalauncher/pp/theme/HomeWallpaperCover.kt`
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/ui/home/PageBackdrop.kt` (publish), `app/src/main/kotlin/dev/omalauncher/pp/theme/OmarchyWallpaperService.kt` (one condition in the `shown` lambda passed to `newWallpaper`, around line 248)

**Interfaces:**
- Consumes: Task 1 `commonCovered(layers)`.
- Produces: `object HomeWallpaperCover { var covered: Boolean }` backed by compose state (`mutableStateOf(false)`), so the service's `shown` lambda observes it.

- [ ] **Step 1: Publish from home:** in `PageBackdrop`, set `HomeWallpaperCover.covered = engine.visible && runtime.themes.liveWallpaperActive && commonCovered(layers drawn now)` whenever those change (a `snapshotFlow`, not per draw), and `false` on dispose.

- [ ] **Step 2: Service:** the home place's `shown` becomes `shown && pictures[place]?.animated?.file == source.animated && !(place == WallpaperPlace.Home && HomeWallpaperCover.covered)`. The lock place is unchanged.

- [ ] **Step 3: Build and test**

Run: `./gradlew :app:testFossDebugUnitTest :app:assembleFossDebug`
Expected: BUILD SUCCESSFUL (the decision's logic is `commonCovered`, tested in Task 1).

- [ ] **Step 4: Commit**: "The animated wallpaper behind home pauses while a page's own background covers it completely".

---

### Task 4: Picking animated wallpapers for a page

**Files:**
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/ui/home/PageBackgroundStrip.kt`, `app/src/main/kotlin/dev/omalauncher/pp/ui/home/PageBackgroundRow.kt`
- Remove: string `page_background_animated` from every `values*/strings_page_backgrounds.xml`

**Interfaces:**
- Consumes: `engine.wallpapers()`, `engine.wallpaperStill(spec): File?` (suspend, @MainThread), `home.background/setBackground`, `FileImage`.

- [ ] **Step 1: Strip:** after the theme's images, one tile per `engine.wallpapers()` spec: its still (`produceState` keyed on file, stamp and `Palette.current`, as `WallpaperSection`'s `Still`), "▶ " + `spec.name` on an overlay band at the bottom as `AnimatedStrip` draws it, selected when the page's name equals `spec.file.name`, tap → `setBackground(screen, page, spec.file.name)`. `[ add image ]` stays last. Remove the muted animated note and its string from all locales.

- [ ] **Step 2: Settings › pages thumbnail:** for a name ending in `.owl` that is a compiled wallpaper, show its still instead of an image.

- [ ] **Step 3: Build and test**

Run: `./gradlew :app:testFossDebugUnitTest :app:assembleFossDebug`
Expected: BUILD SUCCESSFUL, `HardcodedTextTest` passes.

- [ ] **Step 4: Commit**: "The page background strip offers the animated wallpapers too, and Settings › pages shows their stills".

---

### Task 5: Docs and the full check

**Files:**
- Modify: `app/src/main/kotlin/dev/omalauncher/pp/widgets/HomeFile.kt` (HEADER background line), `app/src/main/assets/widgets/docs/home.md`

- [ ] **Step 1: Docs:** the HEADER line becomes `# A page may take background = "file.jpg", an image from the style's backgrounds, or "wallpaper-name.owl", an animated wallpaper, shown behind that page only.`; `home.md`'s background bullet says the same, drops "While home shows an animated wallpaper, pages' own images aren't drawn", and says an animated page background runs only while its page shows.

- [ ] **Step 2: Run everything CI runs**

Run:
```sh
./gradlew :owl:test :app:testFossDebugUnitTest :owl:owlJar
./gradlew :app:assembleFossDebug :app:lintFossDebug :app:lintPlayDebug
```
Expected: BUILD SUCCESSFUL, lint 0 errors.

- [ ] **Step 3: Commit**: "The widget docs tell agents a home page's background can be an animated wallpaper".
