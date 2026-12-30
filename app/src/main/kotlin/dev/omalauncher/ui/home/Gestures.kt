package dev.omalauncher.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import dev.omalauncher.ScreenAgent
import dev.omalauncher.apps.appOf
import dev.omalauncher.apps.open
import dev.omalauncher.system.EdgeGestures
import dev.omalauncher.system.NavigationMode
import dev.omalauncher.system.SystemShade
import dev.omalauncher.ui.settings.AppPickDialog
import dev.omalauncher.SettingsPage
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.ui.ScreenAccessRow
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.theme.Style
import dev.omalauncher.theme.StyleStore
import dev.omalauncher.widgets.WidgetEngine
import dev.omalauncher.widgets.WidgetSpec
import dev.omalauncher.widgets.editWidgetCommand
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import dev.omalauncher.ui.BelowAnchorEnd
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.ChoicePopup
import dev.omalauncher.ui.Glyph
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.Symbol
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.card

/** Kept in style.toml, so agents can set them too. */
class Gestures(
    internal val context: Context,
    private val style: StyleStore,
    private val appLabel: (key: String) -> String?,
) {
    var swipeUp: String
        get() = LauncherStyle.style[Style.SWIPE_UP]
        set(choice) = style.update { it.with(Style.SWIPE_UP, choice) }

    var swipeDown: String
        get() = LauncherStyle.style[Style.SWIPE_DOWN]
        set(choice) = style.update { it.with(Style.SWIPE_DOWN, choice) }

    var swipeDownLeft: String
        get() = LauncherStyle.style[Style.SWIPE_DOWN_LEFT]
        set(choice) = style.update { it.with(Style.SWIPE_DOWN_LEFT, choice) }

    var swipeDownRight: String
        get() = LauncherStyle.style[Style.SWIPE_DOWN_RIGHT]
        set(choice) = style.update { it.with(Style.SWIPE_DOWN_RIGHT, choice) }

    var doubleTap: String
        get() = LauncherStyle.style[Style.DOUBLE_TAP]
        set(choice) = style.update { it.with(Style.DOUBLE_TAP, choice) }

    val canLock: Boolean get() = ScreenAgent.declared(context)

    internal val swipesDown: Boolean get() = HomeHalf.entries.any { swipeDownOn(it) != NONE }

    internal fun swipeDownOn(half: HomeHalf): String =
        when (half) {
            HomeHalf.Left -> swipeDownLeft
            HomeHalf.Right -> swipeDownRight
        }.takeIf { it != SAME } ?: swipeDown

    fun label(choice: String): String? =
        when {
            choice == NONE -> context.getString(R.string.gestures_nothing)
            choice == SAME -> context.getString(R.string.gestures_same)
            choice == LOCK && canLock -> context.getString(R.string.gestures_lock)
            choice == SPLIT && canLock -> context.getString(R.string.gestures_split)
            choice == SystemShade.Notifications.word -> context.getString(R.string.permissions_notifications)
            choice == SystemShade.QuickSettings.word -> context.getString(R.string.gestures_quick_settings)
            else -> appLabel(choice)
        }

    fun forget(panel: String) {
        if (swipeUp == panel) swipeUp = Style.SWIPE_UP.default
        if (swipeDown == panel) swipeDown = Style.SWIPE_DOWN.default
        if (swipeDownLeft == panel) swipeDownLeft = Style.SWIPE_DOWN_LEFT.default
        if (swipeDownRight == panel) swipeDownRight = Style.SWIPE_DOWN_RIGHT.default
        if (doubleTap == panel) doubleTap = Style.DOUBLE_TAP.default
    }

    init {
        // Launchers before style.toml kept swipe up in preferences; moved over once, and left there for a downgrade.
        val prefs = LauncherData.prefs(context)
        if (!prefs.getBoolean(MOVED, false)) {
            if (prefs.getString(OLD_SWIPE_UP, null) == NONE) swipeUp = NONE
            prefs.edit { putBoolean(MOVED, true) }
        }
    }

    companion object {
        const val NONE = "none"
        const val LOCK = "lock"
        const val SPLIT = "split"
        const val SAME = "same"
        private const val OLD_SWIPE_UP = "gesture_swipe_up"
        private const val MOVED = "gestures_in_style"
    }
}

internal enum class HomeHalf {
    Left,
    Right,
    ;

    companion object {
        fun at(
            x: Float,
            width: Int,
        ) = if (x < width / 2f) Left else Right
    }
}

internal fun Runtime.panelOf(choice: String) = choice.takeIf { it != Gestures.NONE }?.takeIf { widgets.panelInstance(it) != null }

internal fun Runtime.gestureLabel(choice: String): String =
    gestures.label(choice)
        ?: widgets.panels().firstOrNull { it.file.name == choice }?.let(::panelName)
        ?: if (widgets.loaded && androidApps.listed) gestures.context.getString(R.string.gestures_missing, choice.substringAfter(':')) else choice.removeSuffix(".owl")

internal fun Runtime.panelName(spec: WidgetSpec) =
    if (spec.file.name == WidgetEngine.DRAWER && spec.name == widgets.specs.firstOrNull { it.file.name == WidgetEngine.STOCK_DRAWER }?.name) {
        gestures.context.getString(R.string.gestures_app_drawer)
    } else {
        spec.name
    }

internal fun Runtime.gestureAction(
    choice: String,
    state: LauncherState,
): (() -> Unit)? {
    val shade = SystemShade.of(choice)
    return when {
        choice == Gestures.NONE -> null
        choice == Gestures.LOCK -> if (gestures.canLock) ({ if (!ScreenAgent.lock()) state.show(SettingsPage.Gestures) }) else null
        choice == Gestures.SPLIT -> if (gestures.canLock) ({ if (!ScreenAgent.splitScreen()) state.show(SettingsPage.Gestures) }) else null
        shade != null -> ({ shade.open(gestures.context) })
        else -> ({ panelOf(choice)?.let(state::openPull) ?: appOf(this, choice)?.open(this) })
    }
}

internal fun Runtime.gestureProblems(): List<Pair<String, List<String>>> {
    val context = gestures.context
    val drawer =
        widgets.drawerPanel()?.let { if (it == WidgetEngine.STOCK_DRAWER) context.getString(R.string.gestures_stock_drawer) else gestureLabel(it) }
            ?: context.getString(R.string.gestures_nothing)
    val drawerShows = context.getString(R.string.gestures_drawer_shows, drawer)
    val meanwhile =
        linkedMapOf(gestures.swipeUp to drawerShows, WidgetEngine.DRAWER to drawerShows) +
            HomeHalf.entries.map { gestures.swipeDownOn(it) to context.getString(R.string.gestures_swipe_down_nothing) } +
            (gestures.doubleTap to context.getString(R.string.gestures_double_tap_nothing))
    val panels =
        meanwhile.mapNotNull { (choice, what) ->
            val spec = widgets.panels().firstOrNull { it.file.name == choice && it.error != null } ?: return@mapNotNull null
            spec.file.name to listOf(context.getString(R.string.gestures_until_fixed, what, spec.error!!.lineSequence().first()))
        }
    val keys = widgets.specs.firstOrNull { it.file.name == WidgetEngine.KEYBAR && it.error != null }?.let { it.file.name to listOf(context.getString(R.string.gestures_keybar_until_fixed, it.error!!.lineSequence().first())) }
    val strip =
        widgets.specs.firstOrNull { it.file.name == WidgetEngine.STRIP && it.error != null && LauncherStyle.recentApps }
            ?.let { it.file.name to listOf(context.getString(R.string.gestures_strip_until_fixed, it.error!!.lineSequence().first())) }
    return panels + listOfNotNull(keys, strip)
}

@Composable
internal fun Modifier.drawerSwipe(
    state: LauncherState,
    enabled: Boolean = true,
): Modifier {
    val screenHeight = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    return draggable(
        orientation = Orientation.Vertical,
        enabled = enabled,
        state = rememberDraggableState { dy -> state.dragBy(-dy / screenHeight) },
        onDragStopped = { velocity -> state.settle(velocity) },
    )
}

private val ActionDrag = 48.dp

private enum class HomeDrag { Undecided, Drawer, Pull, Action, Ignored }

private class DragTrack {
    var kind = HomeDrag.Undecided
    var half = HomeHalf.Left
    var moved = 0f
    var action: () -> Unit = {}
    var placed: LayoutCoordinates? = null

    fun startAt(at: Offset) {
        kind = HomeDrag.Undecided
        moved = 0f
        val here = placed?.takeIf { it.isAttached } ?: return
        half = HomeHalf.at(here.localToRoot(at).x, here.findRootCoordinates().size.width)
    }
}

@Composable
internal fun Modifier.homeSwipe(
    runtime: Runtime,
    state: LauncherState,
    enabled: Boolean = true,
): Modifier {
    val gestures = runtime.gestures
    val drawerShown by remember(state) { derivedStateOf { state.drawer.value > 0f } }
    // Box is inline in Compose: reading whether the drawer shows here would recompose all of home each time it opens or closes.
    val drags = gestures.swipeUp != Gestures.NONE || gestures.swipesDown || drawerShown
    val screenHeight = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val actionDrag = with(LocalDensity.current) { ActionDrag.toPx() }
    val drag = remember { DragTrack() }
    // Compose drops a drag under way when its handler is replaced.
    return onPlaced { drag.placed = it }.draggable(
        orientation = Orientation.Vertical,
        enabled = enabled && drags,
        state =
            rememberDraggableState { dy ->
                if (drag.kind == HomeDrag.Undecided && dy != 0f) {
                    drag.kind =
                        when {
                            state.drawer.value > 0f -> HomeDrag.Drawer
                            dy < 0f && gestures.swipeUp != Gestures.NONE -> HomeDrag.Drawer
                            dy > 0f -> {
                                val choice = gestures.swipeDownOn(drag.half)
                                val panel = runtime.panelOf(choice)
                                val action = runtime.gestureAction(choice, state)
                                when {
                                    panel != null -> { state.pulled = panel; HomeDrag.Pull }
                                    action != null -> { drag.action = action; HomeDrag.Action }
                                    else -> HomeDrag.Ignored
                                }
                            }
                            else -> HomeDrag.Ignored
                        }
                }
                when (drag.kind) {
                    HomeDrag.Drawer -> state.dragBy(-dy / screenHeight)
                    HomeDrag.Pull -> state.pullBy(dy / screenHeight)
                    HomeDrag.Action -> {
                        drag.moved += dy
                        if (drag.moved >= actionDrag) {
                            drag.kind = HomeDrag.Ignored
                            drag.action()
                        }
                    }
                    else -> {}
                }
            },
        onDragStarted = { at ->
            drag.startAt(at)
            state.startPull()
        },
        onDragStopped = { velocity ->
            when (drag.kind) {
                HomeDrag.Drawer -> state.settle(velocity)
                HomeDrag.Pull -> state.settlePull(velocity)
                else -> {}
            }
            drag.kind = HomeDrag.Undecided
        },
    )
}

@Composable
internal fun Modifier.pullSwipe(state: LauncherState): Modifier {
    val screenHeight = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val pushToClose =
        remember(state, screenHeight) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput || available.y <= 0f || state.pull.value >= 1f) return Offset.Zero
                    state.pullBy(available.y / screenHeight)
                    return Offset(0f, available.y)
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                    if (state.pull.value >= 1f) state.startPull()
                    state.pullBy(available.y / screenHeight)
                    return Offset(0f, available.y)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (state.pull.value >= 1f) return Velocity.Zero
                    state.settlePull(available.y)
                    return available
                }
            }
        }
    return nestedScroll(pushToClose).draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { dy -> state.pullBy(dy / screenHeight) },
        onDragStarted = { state.startPull() },
        onDragStopped = { velocity -> state.settlePull(velocity) },
    )
}

@Composable
fun GesturesScreen(
    runtime: Runtime,
    onDismiss: () -> Unit,
    onAgent: (title: String, command: (bin: String) -> String) -> Unit,
    onStore: () -> Unit,
    onShare: (WidgetSpec) -> Unit,
) {
    val gestures = runtime.gestures
    val panels = runtime.widgets.panels().map { it.file.name to runtime.panelName(it).let { name -> if (it.program == null) stringResource(R.string.gestures_has_errors, name) else name } }
    val nothing = Gestures.NONE to stringResource(R.string.gestures_nothing)
    val same = Gestures.SAME to stringResource(R.string.gestures_same)
    val system = SystemShade.entries.map { it.word } + if (gestures.canLock) listOf(Gestures.LOCK, Gestures.SPLIT) else emptyList()
    val actions = system.map { it to runtime.gestureLabel(it) } + panels
    OverlayPanel(stringResource(R.string.gestures_title), onDismiss, contentWidth = ReadingWidth) {
        SystemNavigationRow()
        Spacer(Modifier.height(8.dp))
        GestureRow(stringResource(R.string.gestures_swipe_up), panels + listOf(nothing), gestures.swipeUp) { gestures.swipeUp = it }
        EditPanel(runtime, gestures.swipeUp, onAgent, onShare)
        for ((label, choice, first) in listOf(
            Triple(R.string.gestures_swipe_down, gestures::swipeDown, listOf(nothing)),
            Triple(R.string.gestures_swipe_down_left, gestures::swipeDownLeft, listOf(same, nothing)),
            Triple(R.string.gestures_swipe_down_right, gestures::swipeDownRight, listOf(same, nothing)),
            Triple(R.string.gestures_double_tap, gestures::doubleTap, listOf(nothing)),
        )) {
            Spacer(Modifier.height(8.dp))
            val current = choice.get()
            GestureRow(stringResource(label), first + actions, current, runtime) { choice.set(it) }
            if ((current == Gestures.LOCK || current == Gestures.SPLIT) && gestures.canLock) {
                ScreenAccessRow(
                    stringResource(R.string.gestures_lock_on),
                    stringResource(R.string.gestures_lock_off),
                    stringResource(R.string.gestures_lock_why),
                    Modifier.padding(start = 6.dp, top = 2.dp),
                )
            }
            EditPanel(runtime, current, onAgent, onShare)
        }
        Spacer(Modifier.height(8.dp))
        BracketAction(stringResource(R.string.gestures_store), Palette.accent, Modifier.padding(start = 6.dp), onStore)
        BasicText(
            stringResource(R.string.gestures_hint),
            Modifier.padding(top = 12.dp, start = 14.dp, end = 14.dp),
            style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
        )
    }
}

@Composable
private fun SystemNavigationRow() {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(NavigationMode.current(context)) }
    LifecycleResumeEffect(Unit) {
        mode = NavigationMode.current(context)
        onPauseOrDispose {}
    }
    val choices =
        listOf(
            NavigationMode.BUTTONS to stringResource(R.string.gestures_navigation_buttons),
            NavigationMode.GESTURES to stringResource(R.string.gestures_navigation_gestures),
        ) +
            when (mode) {
                NavigationMode.TwoButton -> listOf(NavigationMode.TWO_BUTTON to stringResource(R.string.gestures_navigation_two_buttons))
                NavigationMode.Unknown -> listOf(NavigationMode.UNKNOWN to stringResource(R.string.gestures_navigation_unknown))
                NavigationMode.Buttons, NavigationMode.Gestures -> emptyList()
            }
    GestureRow(stringResource(R.string.gestures_navigation), choices, mode.key) { key ->
        val wanted = NavigationMode.fromKey(key) ?: return@GestureRow
        if (wanted == mode || wanted == NavigationMode.Unknown) return@GestureRow
        if (NavigationMode.apply(context, wanted)) {
            mode = NavigationMode.current(context)
        } else {
            NavigationMode.openSettings(context)
        }
    }
    BasicText(
        stringResource(R.string.gestures_navigation_hint),
        Modifier.padding(top = 6.dp, start = 14.dp, end = 14.dp),
        style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
    )
    if (ScreenAgent.declared(context)) {
        Spacer(Modifier.height(8.dp))
        var edgeOn by remember { mutableStateOf(EdgeGestures.enabled(context)) }
        GestureRow(
            stringResource(R.string.gestures_edge),
            listOf(
                EDGE_OFF to stringResource(R.string.style_off),
                EDGE_ON to stringResource(R.string.style_on),
            ),
            if (edgeOn) EDGE_ON else EDGE_OFF,
        ) { key ->
            val enabled = key == EDGE_ON
            edgeOn = enabled
            EdgeGestures.setEnabled(context, enabled)
        }
        if (edgeOn) {
            ScreenAccessRow(
                stringResource(R.string.gestures_edge_on),
                stringResource(R.string.gestures_edge_off),
                stringResource(R.string.gestures_edge_why),
                Modifier.padding(start = 6.dp, top = 2.dp),
            )
        }
    }
}

private const val EDGE_ON = "on"
private const val EDGE_OFF = "off"

@Composable
private fun EditPanel(
    runtime: Runtime,
    choice: String,
    onAgent: (title: String, command: (bin: String) -> String) -> Unit,
    onShare: (WidgetSpec) -> Unit,
) {
    val spec = runtime.widgets.panels().firstOrNull { it.file.name == choice } ?: return
    Row(
        Modifier.padding(start = 6.dp, top = 2.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelAction(stringResource(R.string.gestures_edit)) { onAgent("Edit ${spec.name}") { editWidgetCommand(it, spec) } }
        PanelAction(stringResource(R.string.gestures_share)) { onShare(spec) }
        BasicText(spec.file.name, Modifier.weight(1f).padding(start = 8.dp), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PanelAction(
    label: String,
    onClick: () -> Unit,
) {
    BasicText(
        "[ $label ]",
        Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
        style = Mono.copy(color = Palette.accent),
    )
}

private const val PICK_APP = "app"

@Composable
private fun GestureRow(
    label: String,
    choices: List<Pair<String, String>>,
    current: String,
    appsFrom: Runtime? = null,
    onPick: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var pickingApp by remember { mutableStateOf(false) }
    val picked = choices.firstOrNull { it.first == current } ?: (current to (appsFrom?.gestureLabel(current) ?: stringResource(R.string.gestures_missing, current)))
    val app = PICK_APP to stringResource(R.string.gestures_app)
    if (pickingApp && appsFrom != null) {
        AppPickDialog(appsFrom, onDismiss = { pickingApp = false }) {
            pickingApp = false
            onPick(it.key)
        }
    }
    Row(
        Modifier.card(onClick = { open = !open }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, Modifier.weight(1f), style = Mono.copy(fontSize = TextSize.Item))
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    picked.second,
                    Modifier.widthIn(max = 200.dp),
                    style = Mono.copy(color = Palette.accent, fontSize = TextSize.Item),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Symbol(if (open) Glyph.ChevronUp else Glyph.ChevronDown, Palette.muted, Modifier.padding(start = 4.dp))
            }
            if (open) {
                ChoicePopup(
                    if (appsFrom != null) choices + app else choices,
                    picked,
                    BelowAnchorEnd,
                    onDismiss = { open = false },
                    onPick = { if (it == app) pickingApp = true else onPick(it.first) },
                    label = { it.second },
                )
            }
        }
    }
}

