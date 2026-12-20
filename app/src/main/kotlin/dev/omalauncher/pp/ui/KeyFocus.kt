package dev.omalauncher.pp.ui

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.toSize
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.theme.Palette

private class KeyHold {
    var down = false
    var longed = false
    var self = false
    var within = false
}

/** A gamepad's A comes as itself, or as the D-pad's center where nothing takes it. */
internal val activateKeys = setOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar, Key.ButtonA)

/** Compose's arrows only move between neighbors, never into one. */
@Composable
fun Modifier.keyActivated(
    onTap: (() -> Unit)?,
    onLongPress: (() -> Unit)?,
    inside: FocusRequester = remember { FocusRequester() },
    ring: Boolean = false,
    radius: () -> Float = { 4f * LauncherStyle.cornerScale },
    onFocus: (FocusState) -> Unit = {},
): Modifier {
    val inputMode = LocalInputModeManager.current
    val focusManager = LocalFocusManager.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val hold = remember { KeyHold() }
    var ringed by remember { mutableStateOf(false) }
    val self = remember { FocusRequester() }
    val refocus = remember { { self.requestFocus() } }
    return this
        .focusProperties { canFocus = inputMode.inputMode == InputMode.Keyboard }
        .onFocusChanged {
            if (!it.isFocused) hold.down = false
            hold.self = it.isFocused
            if (it.isFocused) lastFocused = java.lang.ref.WeakReference(refocus)
            hold.within = it.hasFocus
            if (ring) ringed = it.isFocused
            onFocus(it)
        }.onKeyEvent { e ->
            when {
                e.key in activateKeys && hold.self ->
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (e.nativeKeyEvent.repeatCount == 0) {
                                hold.down = true
                                hold.longed = false
                            } else if (hold.down && !hold.longed && onLongPress != null && onTap != null) {
                                hold.longed = true
                                onLongPress()
                            }
                            true
                        }
                        KeyEventType.KeyUp -> {
                            // Enter that opened this screen lifts on it.
                            val ours = hold.down
                            if (ours && !hold.longed) (onTap ?: onLongPress)?.invoke()
                            hold.down = false
                            ours
                        }
                        else -> false
                    }
                e.key == Key.Menu && onLongPress != null -> {
                    if (e.type == KeyEventType.KeyUp) onLongPress()
                    true
                }
                e.key == (if (ltr) Key.DirectionRight else Key.DirectionLeft) && hold.self ->
                    e.type == KeyEventType.KeyDown && inside.requestFocus(if (ltr) FocusDirection.Right else FocusDirection.Left)
                e.key == (if (ltr) Key.DirectionLeft else Key.DirectionRight) && hold.within && !hold.self -> {
                    if (e.type == KeyEventType.KeyDown) {
                        if (!focusManager.moveFocus(if (ltr) FocusDirection.Left else FocusDirection.Right) || !hold.within) self.requestFocus()
                    }
                    true
                }
                else -> false
            }
        }.focusRequester(self)
        .focusable()
        .focusRequester(inside)
        .focusGroup()
        .drawWithContent {
            drawContent()
            if (ringed) drawKeyFocus(radius())
        }
}

/** Compose's combinedClickable only long-presses as Enter is held. */
fun Modifier.menuLongPresses(onLongPress: () -> Unit): Modifier =
    onKeyEvent { e ->
        if (e.key != Key.Menu) return@onKeyEvent false
        if (e.type == KeyEventType.KeyUp) onLongPress()
        true
    }

@Composable
fun Modifier.holdsKeys(
    start: FocusRequester? = null,
    enters: Boolean = true,
    traps: Boolean = true,
): Modifier {
    val inputMode = LocalInputModeManager.current
    val view = LocalView.current
    val window = LocalWindowInfo.current
    val screen = LocalKeysScreen.current ?: view.rootView
    val entry = remember { FocusRequester() }
    // A menu's own window gives its first node focus by itself.
    val opener =
        remember {
            val under = holders.lastOrNull { it.screen === screen }
            lastFocused.takeIf { enters && (under?.focused ?: keysFocused(screen)) }
        }
    val holder = remember(view, screen, start, traps) { KeyHolder(view, screen, entry, start, traps, opener) }
    DisposableEffect(holder) {
        holders += holder
        onDispose {
            val newest = holders.lastOrNull() === holder
            holders -= holder
            // A panel gone from the window leaves Compose giving keys to the window's first node, and a menu's or a
            // dialog's own window gives them back to none in particular.
            val under = holders.lastOrNull { it.screen === holder.screen }
            val opener = holder.opener
            if (under != null && opener != null) under.back = opener
            // Entering the one under it only gets as far as its direct child, like the drawer's list.
            if (newest && inputMode.inputMode == InputMode.Keyboard) {
                screen.post { if (opener?.get()?.invoke() != true) under?.enter(first = true) }
            }
        }
    }
    LaunchedEffect(holder) {
        if (!enters) return@LaunchedEffect
        // A new window, like a screen's or a dialog's, knows whether keys are in use once it has focus, and Compose then
        // gives its first node focus by itself: going in after that, it starts where it should.
        snapshotFlow { window.isWindowFocused }.first { it }
        if (inputMode.inputMode != InputMode.Keyboard) return@LaunchedEffect
        // Content that isn't laid out yet takes it a frame later.
        if (!holder.enter(first = true)) withFrameNanos {}.also { holder.enter(first = true) }
    }
    return focusRequester(entry)
        .onFocusChanged { holder.focused = it.hasFocus }
        .focusProperties {
            onExit = {
                if (traps && requestedFocusDirection in keyMoves) cancelFocusChange() else entry.saveFocusedChild()
            }
        }.focusGroup()
}

private class KeyHolder(
    val view: View,
    val screen: View,
    private val entry: FocusRequester,
    private val start: FocusRequester?,
    val traps: Boolean,
    val opener: java.lang.ref.WeakReference<() -> Boolean>?,
) {
    var focused = false

    /** [FocusRequester.restoreFocusedChild] only reaches its direct children, not a row in a list. */
    var back: java.lang.ref.WeakReference<() -> Boolean>? = null

    fun enter(first: Boolean = false): Boolean =
        !first && focused || entry.restoreFocusedChild() || back?.get()?.invoke() == true || start?.requestFocus() == true || entry.requestFocus()
}

private var lastFocused: java.lang.ref.WeakReference<() -> Boolean>? = null

private val holders = mutableListOf<KeyHolder>()

private val dropped = java.util.WeakHashMap<View, Long>()

private val focusedIn = java.util.WeakHashMap<View, Boolean>()

private val waiting = java.util.WeakHashMap<View, Boolean>()

private val passing = java.util.WeakHashMap<View, Long>()

/** Compose gives keys' focus straight to the window's first node once it leaves everything in it, which would scroll there. */
@Composable
fun Modifier.keysRoot(): Modifier {
    val view = LocalView.current
    return onFocusChanged {
        focusedIn[view.rootView] = it.hasFocus
        if (!it.hasFocus) dropped[view.rootView] = SystemClock.uptimeMillis()
    }
        .focusProperties { onEnter = { if (view.rootView in passing) cancelFocusChange() } }
        .focusGroup()
}

fun keyPressed(window: View) {
    waiting -= window.rootView
    keyDownAt = SystemClock.uptimeMillis()
}

private var keyDownAt = 0L

/** A window's first layout gives its first node focus by itself, keys in use or not. */
fun focusFromKey() = keyDownAt > 0 && SystemClock.uptimeMillis() - keyDownAt < 500

@Composable
fun Modifier.passesKeys(vararg to: FocusRequester): Modifier {
    val view = LocalView.current
    val inputMode = LocalInputModeManager.current
    val had = remember { booleanArrayOf(false) }
    val targets = to.toList()
    val pass = remember { arrayOf<() -> Unit>({}) }
    pass[0] = {
        val at = SystemClock.uptimeMillis()
        val root = view.rootView
        passing[root] = at
        // Focus leaving the window's content with it, rather than moving on, is lost. What takes its place is laid out
        // in the same frame, so it can take focus once that's done.
        view.post {
            if (passing[root] == at) passing -= root
            // While touching, all that has focus is a text field, and one that let go, like a widget's as its keyboard
            // closes, would have the next text field take it, and raise the keyboard again.
            if (inputMode.inputMode != InputMode.Keyboard) return@post
            if ((dropped[root] ?: -1) >= at && targets.none { it.requestFocus() }) waiting[root] = true
        }
    }
    DisposableEffect(Unit) { onDispose { if (had[0]) pass[0]() } }
    return onFocusChanged {
        if (had[0] && !it.hasFocus) pass[0]()
        had[0] = it.hasFocus
    }
}

@Composable
fun Modifier.takesPassedKeys(): Modifier {
    val view = LocalView.current
    val self = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        if (waiting[view.rootView] == true && self.requestFocus()) waiting -= view.rootView
    }
    return focusRequester(self)
}

fun keysFocused(window: View) = focusedIn[window.rootView] == true

fun keysStartAgain(window: View): Boolean {
    val holder = holders.lastOrNull { it.view.rootView === window.rootView } ?: return false
    return (!keysFocused(window) || holder.traps && !holder.focused) && holder.enter()
}

fun movesFocus(keyCode: Int) = keyCode in arrowKeys || keyCode == KeyEvent.KEYCODE_TAB

@Composable
fun Modifier.leavesUpDown(): Modifier {
    val focusManager = LocalFocusManager.current
    return onPreviewKeyEvent { e ->
        val direction =
            when (e.key) {
                Key.DirectionUp -> FocusDirection.Up
                Key.DirectionDown -> FocusDirection.Down
                else -> return@onPreviewKeyEvent false
            }
        e.type == KeyEventType.KeyDown && focusManager.moveFocus(direction)
    }
}

private val arrowKeys = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)

private val keyMoves = setOf(FocusDirection.Up, FocusDirection.Down, FocusDirection.Left, FocusDirection.Right, FocusDirection.Next, FocusDirection.Previous)

@Composable
fun Modifier.keyStepped(
    vertical: Boolean,
    onStep: (by: Int, fine: Boolean) -> Boolean,
): Modifier {
    val inputMode = LocalInputModeManager.current
    var focused by remember { mutableStateOf(false) }
    return this
        .focusProperties { canFocus = inputMode.inputMode == InputMode.Keyboard }
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent { e ->
            val by =
                when (e.key) {
                    if (vertical) Key.DirectionUp else Key.DirectionLeft -> -1
                    if (vertical) Key.DirectionDown else Key.DirectionRight -> 1
                    else -> return@onKeyEvent false
                }
            e.type != KeyEventType.KeyDown || onStep(by, e.isShiftPressed)
        }.focusable()
        .drawWithContent {
            drawContent()
            if (focused) drawKeyFocus()
        }
}

@Composable
fun Modifier.keyScrolled(around: Boolean = false): Modifier {
    val inputMode = LocalInputModeManager.current
    val scope = rememberCoroutineScope()
    val requester = remember { BringIntoViewRequester() }
    val step = with(LocalDensity.current) { 48.dp.toPx() }
    var focused by remember { mutableStateOf(false) }
    val laid = remember { arrayOfNulls<Laid>(1) }
    return this
        .bringIntoViewRequester(requester)
        .then(LaidElement(laid))
        .focusProperties { canFocus = inputMode.inputMode == InputMode.Keyboard }
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            val at = laid[0]?.coordinates() ?: return@onKeyEvent false
            // Its bounds in the window are cut to what it's in.
            val seen = at.boundsInWindow().translate(-at.positionInWindow())
            if (seen.isEmpty) return@onKeyEvent false
            val page = (seen.height - step).coerceAtLeast(step)
            val next =
                when (e.key) {
                    Key.DirectionDown -> Rect(seen.left, seen.bottom, seen.right, seen.bottom + step)
                    Key.DirectionUp -> Rect(seen.left, seen.top - step, seen.right, seen.top)
                    Key.PageDown -> Rect(seen.left, seen.bottom, seen.right, seen.bottom + page)
                    Key.PageUp -> Rect(seen.left, seen.top - page, seen.right, seen.top)
                    Key.DirectionRight -> Rect(seen.right, seen.top, seen.right + step, seen.bottom)
                    Key.DirectionLeft -> Rect(seen.left - step, seen.top, seen.left, seen.bottom)
                    else -> return@onKeyEvent false
                }.intersect(Rect(Offset.Zero, at.size.toSize()))
            if (next.width < 1f || next.height < 1f) return@onKeyEvent false
            scope.launch { requester.bringIntoView(next) }
            true
        }.focusable()
        .drawWithContent {
            drawContent()
            if (focused) {
                val out = if (around) -6.dp.toPx() else 0f
                inset(out) { drawKeyFocus() }
            }
        }
}

/** onGloballyPositioned would be told on each frame of a scroll around it. */
private class Laid : Modifier.Node() {
    fun coordinates(): LayoutCoordinates? = if (isAttached) runCatching { requireLayoutCoordinates() }.getOrNull() else null
}

private class LaidElement(
    private val into: Array<Laid?>,
) : ModifierNodeElement<Laid>() {
    override fun create() = Laid().also { into[0] = it }

    override fun update(node: Laid) {
        into[0] = node
    }

    override fun equals(other: Any?) = other is LaidElement && other.into === into

    override fun hashCode() = System.identityHashCode(into)
}

fun DrawScope.drawKeyFocus(radius: Float = 4f * LauncherStyle.cornerScale) {
    val ring = 3.dp.toPx()
    val gap = 2.dp.toPx()
    val r = radius.dp.toPx()
    drawRoundRect(Palette.accent.copy(alpha = 0.15f), cornerRadius = CornerRadius(r))
    drawRoundRect(Palette.accent, Offset(ring / 2, ring / 2), Size(size.width - ring, size.height - ring), CornerRadius(r), style = Stroke(ring))
    val inset = ring + gap / 2
    val inner = CornerRadius((r - ring).coerceAtLeast(0f))
    drawRoundRect(Palette.background, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), inner, style = Stroke(gap))
}

private object KeyIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource)

    override fun equals(other: Any?) = other === this

    override fun hashCode() = 0

    private class Node(
        private val source: InteractionSource,
    ) : Modifier.Node(),
        DrawModifierNode,
        FocusRequesterModifierNode {
        private val refocus = { isAttached && requestFocus() }

        private var pressed = 0
        private var hovered = 0
        private var focused = 0

        override fun onAttach() {
            coroutineScope.launch {
                source.interactions.collect {
                    when (it) {
                        is PressInteraction.Press -> pressed++
                        is PressInteraction.Release, is PressInteraction.Cancel -> pressed--
                        is HoverInteraction.Enter -> hovered++
                        is HoverInteraction.Exit -> hovered--
                        is FocusInteraction.Focus -> {
                            focused++
                            lastFocused = java.lang.ref.WeakReference(refocus)
                        }
                        is FocusInteraction.Unfocus -> focused--
                    }
                    invalidateDraw()
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            when {
                pressed > 0 -> drawRect(Color.Black.copy(alpha = 0.3f))
                hovered > 0 -> drawRect(Color.Black.copy(alpha = 0.1f))
            }
            if (focused > 0) drawKeyFocus()
        }
    }
}

private val LocalKeysScreen = staticCompositionLocalOf<View?> { null }

@Composable
fun KeyIndicated(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalIndication provides KeyIndication, LocalKeysScreen provides LocalView.current.rootView) { ScreenShaped(content) }
