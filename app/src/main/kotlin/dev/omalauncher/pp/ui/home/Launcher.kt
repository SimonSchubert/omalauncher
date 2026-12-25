package dev.omalauncher.pp.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import dev.omalauncher.pp.linux.ComputerLink
import dev.omalauncher.pp.ui.settings.LinkComputerScreen
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.theme.Style
import dev.omalauncher.pp.theme.StyleStore
import dev.omalauncher.pp.widgets.HomeStore
import dev.omalauncher.pp.widgets.checkSecretsCommand
import dev.omalauncher.pp.widgets.editWidgetCommand
import dev.omalauncher.pp.widgets.publishWidgetCommand
import dev.omalauncher.pp.widgets.reviewSharedWidgetCommand
import dev.omalauncher.pp.widgets.render.Backdrop
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.omalauncher.pp.R
import dev.omalauncher.pp.widgets.render.LocalBackdrop
import dev.omalauncher.pp.widgets.render.LocalHomeCovered
import dev.omalauncher.pp.widgets.render.LocalInputFocus
import dev.omalauncher.pp.widgets.render.LocalMenuOpened
import dev.omalauncher.pp.ui.EdgeGap
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.ui.LeftToRight
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.PanelGap
import dev.omalauncher.pp.ui.ReadingWidth
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.frame
import dev.omalauncher.pp.ui.holdsKeys
import dev.omalauncher.pp.ui.keysRoot
import dev.omalauncher.pp.ui.settings.SetupScreen
import dev.omalauncher.pp.ui.store.ShareWidgetScreen
import dev.omalauncher.pp.ui.store.SharedWidgetScreen
import dev.omalauncher.pp.ui.RenameAppDialog
import dev.omalauncher.pp.ui.WidgetPick
import dev.omalauncher.pp.ui.WidgetPicker
import dev.omalauncher.pp.ui.bind
import dev.omalauncher.pp.SettingsPage
import dev.omalauncher.pp.graphics.drawWallpaper
import dev.omalauncher.pp.apps.AppHandlers
import dev.omalauncher.pp.apps.AppHit
import dev.omalauncher.pp.apps.open
import dev.omalauncher.pp.apps.opensAnimated
import dev.omalauncher.pp.apps.shortcutMenu

@Composable
fun LauncherRoot(
    runtime: Runtime,
    state: LauncherState,
) {
    state.bindScope()
    val ready = runtime.launcherReady
    // With our live wallpaper active the window is transparent and Android draws the wallpaper behind it.
    val showOwnBackground = !ready || !runtime.themes.liveWallpaperActive && runtime.themes.wallpaper == null
    Box(
        Modifier
            .fillMaxSize()
            .then(if (showOwnBackground) Modifier.background(Palette.background) else Modifier)
            .keysRoot(),
    ) {
        if (ready) DesktopScreen(runtime, state) else SetupScreen(runtime)
    }
}

@Composable
private fun DesktopScreen(
    runtime: Runtime,
    state: LauncherState,
) {
    val context = LocalContext.current
    BackHandler {
        when {
            state.shared != null -> state.shared = null
            state.sharing != null -> state.sharing = null
            state.pickingWidget != null -> state.pickingWidget = null
            runtime.widgets.openScreen != null -> runtime.widgets.openScreen = null
            state.pulled != null -> state.closePull()
            else -> state.close()
        }
    }

    val pageBackdrop by remember(runtime, state) { derivedStateOf { showsPageBackdrop(state) } }
    if (pageBackdrop) {
        PageBackdrop(runtime, state)
    } else if (!runtime.themes.liveWallpaperActive) {
        runtime.themes.wallpaper?.let { bmp ->
            Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                drawWallpaper(bmp, state.wallpaperOffset)
            }
        }
    }
    if (!state.faceShowing) SystemBarFrames()
    val covered = remember(state) { { state.homeCovered || runtime.widgets.openScreen != null } }
    val backdrop =
        remember(runtime, state) {
            val file = derivedStateOf { nearestBackdropFile(state.slotBackgrounds, state.slotPosition, runtime.themes.backdrop, showsPageBackdrop(state)) }
            Backdrop({ file.value }, { state.wallpaperOffset })
        }
    CompositionLocalProvider(LocalHomeCovered provides covered, LocalBackdrop provides backdrop) {
        HomeScreen(runtime, state, Modifier.fillMaxSize())
    }

    val panelShown by remember(state) { derivedStateOf { state.drawer.value > 0.01f } }
    val drawerOpen by remember(state) { derivedStateOf { state.drawer.value >= 1f } }
    LaunchedEffect(panelShown) { if (!panelShown) state.query = "" }

    fun launch(hit: AppHit) {
        val staysUntilCovered = hit is AppHit.Linux && runtime.opensBuiltInTerminal(hit.app)
        if (!hit.opensAnimated && !staysUntilCovered) {
            state.query = ""
            state.closeNow()
        }
        hit.open(runtime)
    }

    val handlers =
        remember(runtime, state, context) {
            AppHandlers(
                launch = ::launch,
                pin = { hit ->
                    when (hit) {
                        is AppHit.Linux -> runtime.widgets.shortcuts.addLinux(hit.app, state.currentPage)
                        is AppHit.Android -> runtime.widgets.shortcuts.addAndroid(hit.app, state.currentPage)
                        is AppHit.Shortcut -> runtime.widgets.shortcuts.addAndroidShortcut(hit.shortcut, state.currentPage)
                        is AppHit.Owl -> runtime.widgets.shortcuts.addOwl(hit.spec, state.currentPage)
                        is AppHit.Store -> runtime.widgets.shortcuts.addStore(hit.label, state.currentPage)
                    }
                    state.close()
                },
                info = { app ->
                    state.closeNow()
                    runtime.androidApps.openInfo(app)
                },
                uninstall = { app -> runtime.androidApps.uninstall(app) },
                uninstallLinux = { app, removal -> state.uninstalling = app to removal },
                remove = { shortcut ->
                    runtime.androidApps.remove(shortcut)
                    runtime.widgets.shortcuts.removeAndroidShortcut(shortcut)
                },
                shortcuts = { app -> shortcutMenu(runtime, app, page = { state.currentPage }, onOpen = state::closeNow, onPinned = state::close) },
                edit = { spec ->
                    if (!runtime.builtInTerminal) state.closeNow()
                    state.withAgent(runtime, "Edit ${spec.name}") { editWidgetCommand(it, spec) }
                },
                voice = { spec ->
                    state.closeNow()
                    runtime.editByVoice(spec)
                },
                share = { spec ->
                    state.closeNow()
                    state.sharing = spec
                },
                removeOwl = { spec -> runtime.widgets.removeWidget(spec) },
                // Over home, to put one on the page showing.
                widgets = { app ->
                    state.closeNow()
                    state.pickingWidget = WidgetPick(app.component.packageName)
                },
                hide = { hit, hidden -> runtime.appTweaks.hide(hit.key, hidden) },
                // Over the drawer, which then shows the new name.
                rename = { state.renaming = it },
                timer = { app ->
                    state.closeNow()
                    runtime.focus.pickingTimer = app.component.packageName
                    state.show(SettingsPage.Focus)
                },
            )
        }

    LaunchedEffect(state) { runtime.linuxWindowShown.collect { state.closeNow() } }
    LaunchedEffect(handlers) { runtime.widgets.appHandlers = handlers }
    LaunchedEffect(state) { runtime.search.bind(state) }

    val drawer = runtime.widgets.drawerPanel()
    val shownPanels by remember(state, drawer) {
        derivedStateOf { setOfNotNull(drawer?.takeIf { state.drawer.value > 0f }, state.pulled?.takeIf { state.pull.value > 0f }) }
    }
    LaunchedEffect(shownPanels) { runtime.widgets.shownPanels = shownPanels }
    LaunchedEffect(state) {
        runtime.widgets.panelCloses.collect { name ->
            if (name == state.pulled) state.closePull() else if (name == runtime.widgets.drawerPanel()) state.close()
        }
    }

    if (panelShown) {
        val opacity = drawer?.let { runtime.widgets.panelInstance(it)?.second?.panelOpacity() } ?: 0.97f
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = state.drawer.value.coerceAtMost(1f)
                    // A full-screen offscreen buffer each frame of the slide was most of a slow tablet's GPU time.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .background(Palette.background.copy(alpha = opacity))
                .focusProperties { canFocus = false }
                .clickable { state.close() }
                .drawerSwipe(state),
        )
    }
    val locked = runtime.terminals.locked
    val side = homeSide()
    val railShown = side != null && !panelShown
    if (side != null && railShown && !runtime.terminals.typing) {
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            LeftToRight {
                SideRail(runtime, state, handlers, side, Modifier.fillMaxSize().graphicsLayer { translationX = state.barShift() * size.width }.safePadding().lockedTaps(locked))
            }
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .safePadding()
            .imePadding()
            .then(if (side != null) Modifier.wrapContentWidth().widthIn(max = ReadingWidth) else Modifier),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val slide =
                Modifier.graphicsLayer {
                    val progress = state.drawer.value
                    alpha = progress.coerceAtMost(1f)
                    // ModulateAlpha took a Galaxy Tab A8's slide from 40 ms a frame to 21.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    translationY = (1f - progress) * size.height * 0.6f
                }
            val release = remember(state) { { state.promptRequest = PromptRequest.Release } }
            // Composing and measuring the drawer's list on each opening held a Galaxy Tab A8's first frame for 120-220 ms.
            var drawerKept by remember(drawer) { mutableStateOf(false) }
            LaunchedEffect(drawer, panelShown) {
                if (!panelShown) {
                    delay(DRAWER_AHEAD_MS)
                    snapshotFlow { state.homeMoving() }.first { !it }
                }
                drawerKept = true
            }
            if ((panelShown || drawerKept) && drawer != null) {
                val keys = if (panelShown) Modifier.holdsKeys(enters = false, traps = false) else Modifier
                val hidden = remember(state) { { state.drawer.value <= 0.01f } }
                CompositionLocalProvider(LocalMenuOpened provides release, LocalBackdrop provides backdrop) {
                    UpPanel(runtime, state, drawer, hidden, Modifier.placedWhile { panelShown }.then(slide).then(keys))
                }
            }
            if (!panelShown) RemovedBar(runtime, state, Modifier.align(Alignment.BottomCenter))
        }
        if (!railShown && (!runtime.terminals.typing || runtime.terminals.keyboardLeaving)) {
            Column(Modifier.graphicsLayer { if (!panelShown) translationX = state.barShift() * size.width }) {
                CompositionLocalProvider(LocalBackdrop provides backdrop) {
                    // Compose's focus search doesn't go between the strip and home's tiles.
                    if (LauncherStyle.recentApps && !drawerOpen) {
                        RecentStrip(
                            runtime,
                            Modifier
                                .leavesWith(state)
                                .homeSwipe(runtime, state, enabled = !locked)
                                .lockedTaps(locked)
                                .focusRequester(state.stripEntry)
                                .focusGroup(),
                            home = state.homeEntry,
                        )
                    }
                    PromptBar(runtime, state, modifier = Modifier.homeSwipe(runtime, state, enabled = !locked).lockedTaps(locked))
                }
            }
        }
    }

    if (!panelShown) VoiceBubble(runtime, Modifier.safePadding())
    HomeMenu(runtime, state)
    CompositionLocalProvider(LocalBackdrop provides backdrop) { PulledPanel(runtime, state) }
    ThemesOverlay(runtime, state)
    FileErrors(listOf(StyleStore.FILE to runtime.style.errors, HomeStore.FILE to runtime.widgets.home.errors) + runtime.gestureProblems())
}

@Composable
private fun FileErrors(files: List<Pair<String, List<String>>>) {
    var hidden by remember { mutableStateOf(emptySet<String>()) }
    val shown = files.map { (name, errors) -> name to errors.filterNot { "$name: $it" in hidden } }.filter { it.second.isNotEmpty() }
    if (shown.isEmpty()) return
    Box(Modifier.fillMaxSize().safePadding().padding(PanelGap), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = ReadingWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PanelGap)) {
            for ((name, errors) in shown) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .frame(2.dp, Palette.red, Palette.background)
                        .clickable { hidden = hidden + errors.map { "$name: $it" } }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    BasicText(pluralStringResource(R.plurals.home_file_problems, errors.size, name, errors.size), style = Mono.copy(color = Palette.red))
                    for (line in errors.take(MAX_ERRORS)) BasicText(line, style = Mono.copy(fontSize = TextSize.Small))
                    val more = errors.size - MAX_ERRORS
                    BasicText(
                        if (more > 0) pluralStringResource(R.plurals.home_file_problems_more, more, more) else stringResource(R.string.home_file_problems_hide),
                        style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
                    )
                }
            }
        }
    }
}

private const val MAX_ERRORS = 3

private const val DRAWER_AHEAD_MS = 3_000L

@Composable
private fun ThemesOverlay(
    runtime: Runtime,
    state: LauncherState,
) {
    runtime.widgets.screenInstance()?.let { (spec, inst) ->
        CompositionLocalProvider(LocalInputFocus provides true) {
            WidgetScreenPanel(spec, inst, onDismiss = { runtime.widgets.openScreen = null })
        }
    }
    state.shared?.let { link ->
        if (ComputerLink.Invite.isInvite(link)) {
            LinkComputerScreen(runtime, link, onDismiss = { state.shared = null })
            return@let
        }
        SharedWidgetScreen(
            runtime.widgets,
            link,
            state.currentPage,
            onReview = { path -> state.withAgent(runtime, "Review widget") { reviewSharedWidgetCommand(it, path) } },
            onDismiss = { state.shared = null },
        )
    }
    state.pickingWidget?.let { pick -> WidgetPicker(runtime, pick, state.currentPage, onDismiss = { state.pickingWidget = null }) }
    state.renaming?.let { RenameAppDialog(runtime, it, onDismiss = { state.renaming = null }) }
    state.uninstalling?.let { (app, removal) ->
        UninstallLinuxDialog(app, removal, onDismiss = { state.uninstalling = null }) {
            state.uninstalling = null
            runtime.uninstall(app, removal)
        }
    }
    state.sharing?.let { spec ->
        ShareWidgetScreen(
            spec,
            // Only your own: a widget from the store or from someone else isn't yours to submit.
            onPublish =
                if (!runtime.widgets.isOwnWidget(spec)) {
                    null
                } else {
                    {
                        state.sharing = null
                        state.withAgent(runtime, "Publish ${spec.name}") { publishWidgetCommand(it, spec) }
                    }
                },
            onCheck = {
                state.sharing = null
                state.withAgent(runtime, "Check ${spec.name}") { checkSecretsCommand(it, spec) }
            },
            onDismiss = { state.sharing = null },
        )
    }
}

@Composable
private fun Modifier.safePadding() = windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))

@Composable
private fun SystemBarFrames() {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val status = WindowInsets.statusBars
    val nav = WindowInsets.navigationBars
    with(density) {
        val top = status.getTop(density).toDp()
        val bottom = nav.getBottom(density).toDp()
        // Three-button navigation stands at a side in a phone's landscape.
        val left = nav.getLeft(density, direction).toDp()
        val right = nav.getRight(density, direction).toDp()
        val status = Style.STATUS_BAR
        val navigation = Style.NAVIGATION_BAR
        Box(Modifier.fillMaxSize()) {
            fun Dp.band() = takeIf { it >= 8.dp }
            val across = Modifier.fillMaxWidth()
            top.band()?.let { Band(across.align(Alignment.TopCenter).height(it), status) { w -> Rect(0f, size.height - w, size.width, size.height) } }
            bottom.band()?.let { Band(across.align(Alignment.BottomCenter).height(it), navigation) { w -> Rect(0f, 0f, size.width, w) } }
            val between = Modifier.fillMaxSize().padding(top = top + EdgeGap, bottom = bottom + EdgeGap)
            left.band()?.let { Band(between.wrapContentWidth(AbsoluteAlignment.Left).width(it), navigation) { w -> Rect(size.width - w, 0f, size.width, size.height) } }
            right.band()?.let { Band(between.wrapContentWidth(AbsoluteAlignment.Right).width(it), navigation) { w -> Rect(0f, 0f, w, size.height) } }
        }
    }
}

@Composable
private fun Band(
    modifier: Modifier,
    bar: Style.Bar,
    line: DrawScope.(width: Float) -> Rect,
) {
    val fill = LauncherStyle.barFill(bar) ?: return
    val border = LauncherStyle.barLine(bar)
    val width = LauncherStyle.barLineWidth(bar)
    Box(
        modifier.background(fill).drawBehind {
            if (border == null || width == 0.dp) return@drawBehind
            val r = line(width.toPx())
            drawRect(border, r.topLeft, r.size)
        },
    )
}

@Composable
internal fun Modifier.placedWhile(shown: () -> Boolean): Modifier {
    val kept = remember { arrayOfNulls<Constraints>(1) }
    return layout { measurable, constraints ->
        val show = shown()
        if (show || kept[0] == null) kept[0] = constraints
        val placeable = measurable.measure(kept[0]!!)
        layout(constraints.constrainWidth(placeable.width), constraints.constrainHeight(placeable.height)) {
            if (show) placeable.place(0, 0)
        }
    }
}

private fun Modifier.leavesWith(state: LauncherState): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val height = if (state.drawer.value > 0.01f) 0 else placeable.height
        layout(placeable.width, height) { placeable.place(0, height - placeable.height) }
    }.graphicsLayer {
        val out = (state.drawer.value * 2f).coerceIn(0f, 1f)
        alpha = 1f - out
        translationY = out * size.height
    }
