package dev.omalauncher.pp.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import android.app.WallpaperManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import dev.omalauncher.pp.ScreenAgent
import dev.omalauncher.pp.widgets.FACE_PAGE
import dev.omalauncher.pp.widgets.isFacePage
import dev.omalauncher.pp.widgets.lang.OwlKind
import dev.omalauncher.pp.widgets.AndroidWidget
import dev.omalauncher.pp.widgets.Folder
import dev.omalauncher.pp.widgets.HomeItem
import dev.omalauncher.pp.widgets.Shortcut
import dev.omalauncher.pp.widgets.WidgetItem
import dev.omalauncher.pp.widgets.WidgetSpec
import dev.omalauncher.pp.widgets.app
import dev.omalauncher.pp.widgets.Screen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemBars
import dev.omalauncher.pp.theme.Style
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import kotlinx.coroutines.CoroutineScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.res.stringResource
import dev.omalauncher.pp.R
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.theme.GestureAction
import dev.omalauncher.pp.linux.LinuxState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import dev.omalauncher.pp.widgets.render.LocalHomeTiles
import dev.omalauncher.pp.widgets.editWidgetCommand
import dev.omalauncher.pp.widgets.fixDependenciesCommand
import dev.omalauncher.pp.widgets.newOwlCommand
import dev.omalauncher.pp.ui.LauncherDirection
import dev.omalauncher.pp.ui.LeftToRight
import dev.omalauncher.pp.ui.BracketAction
import dev.omalauncher.pp.ui.EdgeGap
import dev.omalauncher.pp.ui.ExtraKeys
import dev.omalauncher.pp.ui.ExtraKeysHeight
import dev.omalauncher.pp.ui.HomeGap
import dev.omalauncher.pp.ui.KeyboardSink
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.ui.MenuItems
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.extraKeysWanted
import dev.omalauncher.pp.ui.frame
import dev.omalauncher.pp.ui.passesKeys
import dev.omalauncher.pp.SettingsPage
import dev.omalauncher.pp.ui.keyActivated
import dev.omalauncher.pp.ui.AppWidgetTile
import dev.omalauncher.pp.ui.WidgetPick
import dev.omalauncher.pp.ui.appHitOf
import dev.omalauncher.pp.ui.homeGestures
import dev.omalauncher.pp.ui.perform
import dev.omalauncher.pp.ui.performOnHome
import dev.omalauncher.pp.ui.restoreAndroidWidget
import dev.omalauncher.pp.apps.shortcutMenu

@Composable
fun HomeScreen(
    runtime: Runtime,
    state: LauncherState,
    modifier: Modifier = Modifier,
) {
    val engine = runtime.widgets
    val linuxState = linuxPhase(runtime)
    val arrange = remember { Arrange() }
    val screen =
        when {
            coverScreen() -> Screen.COVER
            unfoldedScreen() -> Screen.UNFOLDED
            else -> Screen.MAIN
        }
    SideEffect { engine.show(screen) }
    val per = if (showsTwoPages(windowSize())) 2 else 1
    val pageNumbers =
        pagerPages(
            engine.pages,
            lastEmpty = engine.itemsOn(engine.pages.last()).isEmpty(),
            // Compose's pager: a page added before the one on screen would shift it under the finger.
            emptyPageLeft = LauncherStyle.emptyPageLeft,
            emptyPageRight = LauncherStyle.emptyPageRight || arrange.carry != null,
        )
    fun faceOn(page: Int?) = page?.let { engine.layout.owner(engine.itemsOn(it)) as? WidgetItem }?.takeIf { it.isFace }
    fun full(page: Int?) = page != null && (isFacePage(page) || faceOn(page) != null)
    val slots = if (engine.loaded) slotsOf(pageNumbers, per, ::full) else emptyList()
    fun slotOf(page: Int) = slots.indexOfFirst { page in it }
    fun homePage() = homePageIn(engine.pages, LauncherStyle.homePage)
    val pager = key(engine.loaded) { rememberPagerState(initialPage = slotOf(homePage()).coerceAtLeast(0)) { slots.size } }
    var showPage by remember { mutableStateOf<Int?>(null) }
    val currentSlots by rememberUpdatedState(slots)
    LaunchedEffect(showPage) {
        val page = showPage ?: return@LaunchedEffect
        try {
            withTimeoutOrNull(2_000) { snapshotFlow { currentSlots.indexOfFirst { page in it } }.first { it >= 0 } } ?: return@LaunchedEffect
            // Compose's pager follows its page's key once it's laid out: scrolled before that, it ends up a page off.
            withFrameNanos {}
            pager.scrollToPage(currentSlots.indexOfFirst { page in it }.coerceAtLeast(0))
        } finally {
            if (showPage == page) showPage = null
        }
    }

    val terminals = runtime.terminals
    val editing = state.editing != null || arrange.folder != null
    SideEffect { terminals.editing = editing }
    // A BackHandler composed later takes Back first.
    BackHandler(enabled = terminals.locked) { terminals.unlock() }
    BackHandler(enabled = terminals.typing) { terminals.deactivate() }
    val page = terminals.browser
    BackHandler(enabled = page != null && page.canGoBack) { page?.back() }
    BackHandler(enabled = state.homeMenuOpen) { state.homeMenuOpen = false }
    BackHandler(enabled = arrange.folder != null && !state.homeMenuOpen) { arrange.folder = null }
    // After the folder's, so back puts down an app selected in it before closing it.
    BackHandler(enabled = state.editing != null && !state.homeMenuOpen) { state.editing = null }
    LaunchedEffect(arrange.folder) {
        if (arrange.folder == null && engine.shortcuts.items.any { it.key == state.editing && it.folder != null }) state.editing = null
    }
    LaunchedEffect(engine) {
        engine.launcherAction = { action ->
            when (action) {
                // "themes" from before the screen was style; widgets still send it.
                "style", "themes" -> state.show(SettingsPage.Style)
                "agents" -> state.show(SettingsPage.Agents)
                "jobs" -> state.show(SettingsPage.Jobs)
                "store" -> state.show(SettingsPage.Store)
                "store:apps" -> state.show(SettingsPage.AppStore)
                "linux" -> state.show(SettingsPage.Linux)
                "ssh" -> state.show(SettingsPage.Ssh)
                "focus" -> state.show(SettingsPage.Focus)
                "drawer" -> state.open()
                "settings" -> state.show()
                "lock" -> runtime.perform(GestureAction.Lock, state)
                else ->
                    action.removePrefix("page:").takeIf { it != action }?.toIntOrNull()?.let {
                        state.close()
                        state.closePull()
                        state.closeScreens()
                        engine.openScreen = null
                        state.requestedPage = it
                    }
            }
        }
    }
    LaunchedEffect(state.editing) { if (state.editing != null) engine.forgetRemoved() }
    DisposableEffect(state) {
        state.onRemovalUndone = { showPage = it }
        onDispose { state.onRemovalUndone = {} }
    }
    var shownPer by remember { mutableIntStateOf(per) }
    LaunchedEffect(per) {
        if (per == shownPer) return@LaunchedEffect
        val i = slotOf(engine.activePage)
        shownPer = per
        if (i >= 0) pager.scrollToPage(i)
    }
    val lastPage = remember { HashMap<Screen, Int>() }
    var shownScreen by remember { mutableStateOf(screen) }
    LaunchedEffect(screen) {
        if (screen == shownScreen) return@LaunchedEffect
        shownScreen = screen
        state.editing = null
        arrange.folder = null
        arrange.drop()
        showPage = lastPage[screen] ?: homePage()
    }
    val listed = remember { arrayOf(slots) }
    OnPage(pager, slots, engine.loaded) {
        if (!engine.loaded) return@OnPage
        if (slots != listed[0]) {
            if (listed[0].isEmpty()) engine.activePage = slots.getOrNull(pager.currentPage)?.first() ?: 1
            listed[0] = slots
            val i = slotOf(engine.activePage)
            if (showPage == null && i >= 0 && i != pager.currentPage) {
                pager.scrollToPage(i)
                return@OnPage
            }
        }
        engine.activePage = slots.getOrNull(pager.currentPage)?.first() ?: 1
        if (engine.layout.screen == shownScreen && showPage == null) lastPage[shownScreen] = engine.activePage
        state.currentPage = engine.activePage.takeIf { it >= 1 && !full(it) } ?: 1
    }
    val shown = remember(pager, engine) { derivedStateOf(structuralEqualityPolicy()) { currentSlots.getOrElse(pager.currentPage) { listOf(1) } } }
    val faceTyping = remember(shown, terminals) { derivedStateOf { shown.value.mapNotNull(::faceOn).any { f -> engine.instance(f.spec)?.let(terminals::typingIn) == true } } }
    val faceShowing by remember(shown) { derivedStateOf { shown.value.all(::full) } }
    val statusBarAway by remember(shown) { derivedStateOf { shown.value.all { faceOn(it)?.let { f -> engine.instance(f.spec) }?.showsStatusBar() == false } } }
    LaunchedEffect(engine, shown) {
        snapshotFlow {
            val showing = shown.value.flatMap(engine::itemsOn).filterIsInstance<WidgetItem>().mapNotNullTo(HashSet()) { engine.instance(it.spec) }
            showing to showing.filterTo(HashSet()) { it.holdsHome() }
        }.collect { (showing, holding) -> terminals.holdWidgets(showing, holding) }
    }
    val fullSlots by rememberUpdatedState(slots.map { it.all(::full) })
    val faceShowingNow = faceShowing
    val statusBarAwayNow = statusBarAway
    SideEffect {
        state.faceShowing = faceShowingNow
        state.statusBarAway = statusBarAwayNow
    }
    DisposableEffect(state, pager) {
        state.homeMoving = { pager.isScrollInProgress }
        state.barShift = { barShift(fullSlots, pager.currentPage + pager.currentPageOffsetFraction) }
        onDispose {}
    }
    PublishPageBackgrounds(runtime, state, screen, slots, pager)
    // Android passes the wallpaper offsets on to our live wallpaper.
    val view = LocalView.current
    DisposableEffect(engine, view) {
        engine.view = view
        onDispose { if (engine.view === view) engine.view = null }
    }
    LaunchedEffect(pager, view) {
        val wallpapers = WallpaperManager.getInstance(view.context)
        snapshotFlow {
            val last = pager.pageCount - 1
            val offset = if (last <= 0 || !LauncherStyle.parallax) 0.5f else ((pager.currentPage + pager.currentPageOffsetFraction) / last).coerceIn(0f, 1f)
            // A live wallpaper just picked starts out centered.
            offset to runtime.themes.liveWallpaperActive
        }.collect { (offset, live) ->
            state.wallpaperOffset = offset
            if (live) {
                view.windowToken?.let {
                    wallpapers.setWallpaperOffsetSteps(if (pager.pageCount > 1) 1f / (pager.pageCount - 1) else 1f, 1f)
                    wallpapers.setWallpaperOffsets(it, offset, 0.5f)
                }
            }
        }
    }
    OnPage(pager) { terminals.deactivate() }
    val typing = terminals.active != null
    LaunchedEffect(typing) { if (!typing) terminals.keyboard?.hide() }
    DisposableEffect(state) {
        state.onHomeAgain = { if (arrange.folder != null) arrange.folder = null else state.requestedPage = homePage() }
        onDispose { state.onHomeAgain = {} }
    }
    LaunchedEffect(state.requestedPage) {
        state.requestedPage?.let { slotOf(it).takeIf { i -> i >= 0 }?.let { i -> pager.animateScrollToPage(i) } }
        state.requestedPage = null
    }

    fun remove(item: HomeItem) {
        state.editing = null
        engine.removeFromHome(item)
    }

    fun edit(spec: WidgetSpec) {
        state.editing = null
        state.withAgent(runtime, "Edit ${spec.name}") { editWidgetCommand(it, spec) }
    }

    fun editByVoice(spec: WidgetSpec) {
        state.editing = null
        runtime.editByVoice(spec)
    }

    val density = LocalDensity.current
    val ime = WindowInsets.ime
    @OptIn(ExperimentalLayoutApi::class)
    val imeTarget = WindowInsets.imeAnimationTarget
    val statusBar = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    // Android: Back with the soft keyboard up only reaches the keyboard app, which closes itself. Hiding it again while a
    // back swipe still drives its animation leaves home taking no touches.
    LaunchedEffect(terminals) {
        snapshotFlow { ime.getBottom(density) > 0 }.collect { shown ->
            if (!shown && (terminals.keyboard?.wanted == true || terminals.field != null)) terminals.deactivate()
        }
    }
    LaunchedEffect(terminals) {
        snapshotFlow { imeTarget.getBottom(density) == 0 && (terminals.keyboard?.wanted == true || terminals.field != null) }
            .collect { terminals.keyboardLeaving = it }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val extraKeys = terminals.active != null && extraKeysWanted()
    val side = homeSide()
    val focusManager = LocalFocusManager.current
    val turned = homeTurned()
    val sideRoom = sideWidth(runtime)
    val barRoom = with(density) { state.barHeight.takeIf { it > 0 }?.toDp() ?: (PromptBarHeight + HomeGap + EdgeGap) }
    LaunchedEffect(extraKeys) { if (!extraKeys) terminals.extraKeys = null }
    Box(
        modifier
            .onGloballyPositioned { origin = it.positionInWindow() }
            .pointerInput(terminals) {
                awaitEachGesture { terminals.pressAt(origin + awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position) }
            },
    ) {
        var ownKeyboard by remember { mutableStateOf<KeyboardSink?>(null) }
        LifecycleResumeEffect(ownKeyboard) {
            terminals.keyboard = ownKeyboard
            onPauseOrDispose {}
        }
        AndroidView(
            factory = { KeyboardSink(it, runtime.keyboard).also { sink -> ownKeyboard = sink } },
            onRelease = { if (terminals.keyboard === it) terminals.keyboard = null },
            modifier = Modifier.size(1.dp),
        )
    CompositionLocalProvider(LocalHomeTiles provides terminals) {
    Column(
        Modifier
            .fillMaxSize()
            .homeGestures(runtime, state, enabled = !terminals.typing && state.editing == null && arrange.folder == null && !terminals.locked)
            .homeSwipe(runtime, state, enabled = !terminals.typing && state.editing == null && arrange.folder == null && !terminals.locked)
            .graphicsLayer {
                val keys = if (extraKeys) terminals.extraKeysHeight.takeIf { it > 0f } ?: ExtraKeysHeight.toPx() else 0f
                translationY =
                    -terminals.liftFor(
                        imeHeight = ime.getBottom(density),
                        imeTarget = imeTarget.getBottom(density),
                        windowHeight = view.height,
                        margin = 8.dp.toPx() + keys,
                        top = statusBar.getTop(density) + EdgeGap.toPx(),
                        minHeight = 40.dp.toPx(),
                    )
            }
            .drawWithContent {
                // Reading the keyboard's inset would draw this again on each frame it slides.
                val keyboard = if (!terminals.typing || faceTyping.value) 0 else ime.getBottom(density)
                if (keyboard == 0) {
                    drawContent()
                } else {
                    val keys = if (extraKeys) terminals.extraKeysHeight.takeIf { it > 0f } ?: ExtraKeysHeight.toPx() else 0f
                    val lift = terminals.lift - origin.y
                    clipRect(
                        top = statusBar.getTop(density) + lift,
                        bottom = view.height - keyboard - keys - 8.dp.toPx() + lift,
                    ) { this@drawWithContent.drawContent() }
                }
            }
    ) {
        @OptIn(ExperimentalLayoutApi::class)
        val bars = (if (LauncherStyle.style[Style.STATUS_BAR_SHOWN]) WindowInsets.systemBarsIgnoringVisibility else WindowInsets.systemBars).union(WindowInsets.displayCutout)
        val direction = LocalLayoutDirection.current
        val keepClear =
            with(density) {
                GridPad(
                    left = bars.getLeft(density, direction) + if (side == HomeSide.Left) sideRoom.roundToPx() else 0,
                    top = bars.getTop(density),
                    right = bars.getRight(density, direction) + if (side == HomeSide.Right) sideRoom.roundToPx() else 0,
                    bottom = bars.getBottom(density) + if (side != null) 0 else barRoom.roundToPx(),
                )
            }
        val recognizer = rememberRecognizer()
        LeftToRight {
        HomeGrid(
            pager = pager,
            keepClear = keepClear,
            slots = slots,
            full = ::full,
            itemsOn = engine::itemsOn,
            layout = engine.layout,
            arrange = arrange,
            backdropOf = rememberPageBackdrops(runtime, state),
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // Compose's focus search passes over the recent apps going Down out of the tiles.
                    .focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Down) state.stripEntry.requestFocus() } }
                    .then(
                        if (side == null) {
                            Modifier
                        } else {
                            Modifier.onKeyEvent { e ->
                                val direction =
                                    when (e.key) {
                                        Key.DirectionDown -> FocusDirection.Down
                                        Key.DirectionLeft -> FocusDirection.Left.takeIf { side == HomeSide.Left }
                                        Key.DirectionRight -> FocusDirection.Right.takeIf { side == HomeSide.Right }
                                        else -> null
                                    } ?: return@onKeyEvent false
                                e.type == KeyEventType.KeyDown && (focusManager.moveFocus(direction) || state.stripEntry.requestFocus())
                            }
                        },
                    )
                    .focusRequester(state.homeEntry)
                    .focusGroup(),
            selected = state.editing,
            locked = terminals.locked,
            onSelect = { state.editing = it },
            actions = { item ->
                val app = (item as? Shortcut)?.component?.let { runtime.androidApps.pinned(it, item.profile) }
                val (menu, offered) =
                    offeredShortcuts(item.key) {
                        app?.let { shortcutMenu(runtime, it, page = { item.page }, onOpen = { arrange.folder = null }) }
                    }
                if (offered != null) LauncherDirection { Column {
                    if (menu != null && offered.isNotEmpty()) {
                        MenuItems(emptyList(), { state.editing = null }, minWidth = 160.dp, itemPadding = 12.dp) {
                            ShortcutRows(offered, menu, { state.editing = null }, TextSize.Item, rule = false)
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    EditBar {
                        val spec = if (item is WidgetItem) item.spec else (item as? Shortcut)?.owl?.let(engine.specs::app)
                        if (spec != null) EditAction(stringResource(R.string.home_edit)) { edit(spec) }
                        // A pinned app's name, as its menu in the drawer renames it: everywhere.
                        appHitOf(runtime, item)?.let { hit ->
                            EditAction(stringResource(R.string.app_tweaks_rename)) {
                                state.editing = null
                                state.renaming = hit
                            }
                        }
                        // A pinned app's own widgets, as its menu in the drawer offers them.
                        if (app != null && runtime.appWidgets.offers(app)) {
                            EditAction(stringResource(R.string.fork_home_widgets)) {
                                state.editing = null
                                state.pickingWidget = WidgetPick(app.component.packageName)
                            }
                        }
                        // An Android widget whose app lets its settings be changed after it's on home.
                        if (item is AndroidWidget) {
                            val activity = LocalActivity.current
                            val info = remember(item.id) { runtime.appWidgets.info(item.id) }
                            if (activity != null && info != null && runtime.appWidgets.reconfigurable(info)) {
                                EditAction(stringResource(R.string.fork_home_widget_settings)) {
                                    state.editing = null
                                    runtime.appWidgets.configure(activity, item.id, requestCode = 0)
                                }
                            }
                        }
                        if (spec != null && recognizer.value && runtime.voice.voiceAgents.isNotEmpty()) VoiceEditAction { editByVoice(spec) }
                        if (spec != null && !engine.isAgentWidget(spec)) {
                            EditAction(stringResource(R.string.home_share)) {
                                state.editing = null
                                state.sharing = spec
                            }
                        }
                        EditAction(stringResource(R.string.home_remove), Palette.red) { remove(item) }
                    }
                } }
            },
            // Compose skips a function of its own when its tile didn't change; a lambda's body here would run for every tile.
            render = { item, placed, selected -> HomeTile(item, placed, selected, runtime, state, arrange, turned, linuxState) },
            room = if (LauncherStyle.recentApps && side == null) stripRoom(runtime, vertical = false) else 0.dp,
            turned = turned,
            side = side,
            per = per,
            onLongPressEmpty = { page ->
                state.homeMenuPage = page
                state.homeMenuOpen = true
            },
            onDoubleTap = { runtime.performOnHome(HomeGesture.DoubleTap, state) }.takeIf { runtime.gestures[HomeGesture.DoubleTap] != GestureAction.None },
            feed = { page ->
                val agent = runtime.agents.default?.name
                LauncherDirection {
                PageInvite(
                    stringResource(R.string.home_face_invite_title),
                    agent?.let { stringResource(R.string.home_face_invite_text, it) } ?: stringResource(R.string.home_face_invite_text_no_agent),
                    agent,
                    onBrowse = { state.show(SettingsPage.FaceStore) },
                ) {
                    if (linuxState == LinuxPhase.Installed) {
                        state.withAgent(runtime, "New face") { newOwlCommand(it, OwlKind.Face, page) }
                    } else {
                        state.show(SettingsPage.Linux)
                    }
                }
                }
            },
            invite = {
                val agent = runtime.agents.default?.name
                LauncherDirection {
                PageInvite(
                    stringResource(R.string.home_widget_invite_title),
                    agent?.let { stringResource(R.string.home_widget_invite_text, it) } ?: stringResource(R.string.home_widget_invite_text_no_agent),
                    agent,
                    onBrowse = { state.show(SettingsPage.Store) },
                ) {
                    if (linuxState == LinuxPhase.Installed) {
                        state.withAgent(runtime, "New widget") { newOwlCommand(it, OwlKind.Widget) }
                    } else {
                        state.show(SettingsPage.Linux)
                    }
                }
                }
            },
            onNoRoom = { item ->
                val turn = engine.placedOnPhone(item)
                val page = engine.moveToFreePage(item)
                if (turn) showPage = page
            },
            onMove = { item, page ->
                engine.moveToPage(item, page)
                showPage = page
            },
            onGroup = { app, target -> engine.shortcuts.group(app, target) },
            onReorder = { app, before -> engine.shortcuts.moveBefore(app.key, before) },
            onRenameFolder = { folder, name -> engine.shortcuts.rename(folder.key, name) },
        )
        }
    }
    }

    // Over the pages, so a widget that covers the tile area can't cover the way out.
    if (terminals.locked) {
        LockCue(
            face = faceShowing,
            onUnlock = terminals::unlock,
        )
    }

    if (extraKeys) {
        ExtraKeys(
            runtime,
            Modifier
                .align(Alignment.BottomCenter)
                .imePadding()
                .onGloballyPositioned {
                    terminals.extraKeys = it.boundsInWindow()
                    terminals.extraKeysHeight = it.size.height.toFloat()
                },
        )
    }

    }
}


@Composable
private fun PageInvite(
    title: String,
    text: String,
    agent: String?,
    onBrowse: () -> Unit,
    onCreate: () -> Unit,
) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 360.dp)
                .frame(1.dp, Palette.border, Palette.background.copy(alpha = 0.85f))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BasicText(title, style = Mono.copy(color = Palette.accent))
            BasicText(text, style = Mono)
            Column(Modifier.offset(x = (-8).dp)) {
                BracketAction(createWithLabel(agent), Palette.accent, onClick = onCreate)
                BracketAction(stringResource(R.string.home_browse_store), Palette.accent, onClick = onBrowse)
            }
        }
    }
}

@Composable
internal fun createWithLabel(agent: String?): String =
    agent?.let { stringResource(R.string.home_create_with, it.lowercase()) } ?: stringResource(R.string.home_create_with_an_agent)

internal fun pagerPages(
    pages: List<Int>,
    lastEmpty: Boolean,
    emptyPageLeft: Boolean,
    emptyPageRight: Boolean,
): List<Int> {
    val withFace = if (emptyPageLeft) listOf(minOf(pages.first(), FACE_PAGE + 1) - 1) + pages else pages
    return if (!emptyPageRight || lastEmpty) withFace else withFace + (withFace.last() + 1)
}

internal fun homePageIn(
    pages: List<Int>,
    wanted: Int,
): Int = pages.firstOrNull { it >= wanted } ?: pages.last()

internal fun slotsOf(
    pages: List<Int>,
    per: Int,
    full: (Int) -> Boolean,
): List<List<Int>> {
    if (per == 1) return pages.map { listOf(it) }
    val slots = ArrayList<List<Int>>()
    var i = 0
    while (i < pages.size) {
        val page = pages[i]
        val next = pages.getOrNull(i + 1)
        slots +=
            when {
                full(page) -> listOf(page)
                next == null -> listOf(page, page + 1)
                full(next) -> listOf(page)
                else -> listOf(page, next).also { i++ }
            }
        i++
    }
    return slots
}

internal fun barShift(
    full: List<Boolean>,
    position: Float,
): Float {
    val left = kotlin.math.floor(position).toInt()
    val f = position - left
    val leftFull = full.getOrElse(left) { false }
    val rightFull = full.getOrElse(left + 1) { leftFull }
    return when {
        !leftFull && !rightFull -> 0f
        !leftFull -> -f
        !rightFull -> 1f - f
        else -> 1f
    }
}

@Composable
private fun OnPage(
    pager: PagerState,
    vararg keys: Any?,
    block: suspend CoroutineScope.() -> Unit,
) {
    LaunchedEffect(pager.currentPage, *keys, block = block)
}

@Composable
private fun HomeTile(
    item: HomeItem,
    placed: Modifier,
    selected: Boolean,
    runtime: Runtime,
    state: LauncherState,
    arrange: Arrange,
    turned: Boolean,
    linuxState: LinuxPhase,
) {
    // An app focus mode leaves out leaves its cell empty while the profile is on.
    if (item is Shortcut && !runtime.focus.allows(item)) return
    val engine = runtime.widgets
    val terminals = runtime.terminals
    val density = LocalDensity.current
    val context = LocalContext.current
    val open: () -> Unit =
        when (item) {
            is WidgetItem -> { -> engine.tap(item.spec) }
            is Shortcut -> { ->
                arrange.folder = null
                runtime.open(item)
            }
            is Folder -> { -> arrange.folder = item.key }
            // The widget's app takes its touches itself; there's nothing for the tile to open. One restored from a
            // backup and not bound here yet is added again, in its cell.
            is AndroidWidget -> { -> restoreAndroidWidget(context, runtime, item) }
        }
    var keyed by remember(item.key) { mutableStateOf(false) }
    val dot by remember(item, runtime) {
        derivedStateOf {
            when (item) {
                is Shortcut -> runtime.looks.hasDot(item)
                is Folder -> item.apps.any(runtime.looks::hasDot)
                is WidgetItem, is AndroidWidget -> false
            }
        }
    }
    val inside = remember(item.key) { FocusRequester() }
    val keyOpen: () -> Unit = if (item is WidgetItem && item.spec.program?.onTap == null) { { inside.requestFocus() } } else open
    val tile = placed.passesKeys(state.homeEntry).keyActivated(keyOpen, { state.editing = item.key }, inside) { keyed = it.hasFocus }
    val highlighted = selected || keyed
    when (item) {
        is WidgetItem -> {
            val instance = engine.instance(item.spec)
            val typing = instance != null && terminals.typingIn(instance)
            WidgetTile(
                spec = item.spec,
                instance = engine.instance(item.spec),
                cells = (if (item.isFace) engine.layout.grid else engine.layout.cell(item.key)?.let { it.w to it.h })?.let { (w, h) -> if (turned) h to w else w to h },
                focused = if (typing && item.isFace) selected else highlighted || typing,
                keyboard = if (typing && item.isFace) terminals.cut else 0f,
                look = engine.home.look(item.key),
                modifier =
                    if (typing && item.isFace) {
                        tile.onGloballyPositioned { terminals.tile = it.boundsInWindow().translate(0f, terminals.lift) }
                    } else if (typing) {
                        tile
                            .onGloballyPositioned { terminals.tile = it.boundsInWindow().translate(0f, terminals.lift) }
                            .padding(bottom = with(density) { terminals.cut.toDp() })
                    } else {
                        tile
                    },
                onTap = open,
                needs = engine.missing[item.spec.file.name].orEmpty(),
                install = engine.installs[item.spec.file.name],
                onInstall = { engine.installDependencies(item.spec) },
                waitsForLinux = if (engine.waitsForLinux(item.spec)) linuxState else null,
                onInstallLinux = { state.show(SettingsPage.Linux) },
                onFix = { log -> state.withAgent(runtime, "Fix ${item.spec.name}") { fixDependenciesCommand(it, item.spec, log) } },
            )
        }
        is Shortcut ->
            ShortcutTile(
                shortcut = item,
                label = runtime.looks.label(item),
                icon = runtime.looks.icon(item, LauncherStyle.monochromeIcons),
                focused = highlighted,
                modifier = tile,
                onTap = open,
                paused = runtime.androidApps.paused(item.profile),
                clone = runtime.androidApps.cloned(item.profile),
                dot = dot,
            )
        is AndroidWidget -> AppWidgetTile(item, runtime.appWidgets, highlighted, tile, onRestore = open)
        is Folder ->
            FolderTile(
                folder = item,
                icons = item.apps.take(4).map { runtime.looks.icon(it, LauncherStyle.monochromeIcons) },
                labels = item.apps.take(4).map { runtime.looks.label(it) },
                focused = highlighted,
                modifier = tile,
                onTap = open,
                dot = dot,
            )
    }
}

enum class LinuxPhase {
    Checking,
    Installing,
    Installed,

    /** Installed and shut down ([LinuxState.Off]). */
    Off,

    Absent,
}

@Composable
fun linuxPhase(runtime: Runtime): LinuxPhase {
    val bootstrap = runtime.bootstrap
    val phases = remember(bootstrap) { bootstrap.state.phases() }
    val initial = remember(bootstrap) { linuxPhase(bootstrap.state.value) }
    return phases.collectAsState(initial).value
}

internal fun Flow<LinuxState>.phases(): Flow<LinuxPhase> = map(::linuxPhase).distinctUntilChanged()

private fun linuxPhase(state: LinuxState) =
    when (state) {
        LinuxState.Checking -> LinuxPhase.Checking
        is LinuxState.Installing -> LinuxPhase.Installing
        LinuxState.Installed -> LinuxPhase.Installed
        LinuxState.Off -> LinuxPhase.Off
        LinuxState.NotInstalled, is LinuxState.Failed, LinuxState.Removing -> LinuxPhase.Absent
    }
