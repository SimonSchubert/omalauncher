package dev.omalauncher.ui.home

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import androidx.annotation.MainThread
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import dev.omalauncher.R
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import dev.omalauncher.Runtime
import dev.omalauncher.linux.TerminalFont
import dev.omalauncher.theme.Style
import dev.omalauncher.linux.shellQuote
import dev.omalauncher.wayland.WindowRenderer
import dev.omalauncher.wayland.XdgToplevel
import dev.omalauncher.widgets.runtime.WidgetInstance
import java.util.Collections
import java.util.WeakHashMap
import dev.omalauncher.ui.EmbeddedBrowser
import dev.omalauncher.ui.KeyboardSink
import dev.omalauncher.ui.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.keyActivated
import dev.omalauncher.ui.terminalScrollInput
import dev.omalauncher.ui.linuxWindowInput

/**
 * Each tile runs its own foot with a unique app_id, and the window manager hands that toplevel to the tile. A WebView
 * would take every touch meant for the page swipe or a long press, so a Browser tile is inert until tapped.
 */
@MainThread
class TerminalTiles(
    private val runtime: Runtime,
) {
    private val wm get() = runtime.wm
    private val sessions = mutableStateListOf<EmbeddedTerminal>()
    private var nextId = 1

    var keyboard: KeyboardSink? = null

    var extraKeys: Rect? = null

    var extraKeysHeight by mutableFloatStateOf(0f)

    var lift = 0f
        private set

    var cut by mutableFloatStateOf(0f)
        private set

    var keyboardLeaving by mutableStateOf(false)

    var tile: Rect? = null

    var field by mutableStateOf<TileField?>(null)
        private set

    var browser by mutableStateOf<EmbeddedBrowser?>(null)
        private set

    val typing get() = active != null || field != null || browser != null

    private val holds = HomeLock()

    var editing by mutableStateOf(false)

    val locked get() = holds.locked || (browser != null && !editing)

    fun holdWidgets(
        showing: Set<Any>,
        holding: Set<Any>,
    ) = holds.widgets(showing, holding)

    fun unlock() {
        deactivate()
        holds.unlockAll()
    }

    fun typingIn(instance: WidgetInstance) = instance.owns(active) || instance.owns(browser) || field?.widget === instance

    init {
        wm.claim = { window -> sessions.firstOrNull { it.appId == window.appId }?.attach(window) != null }
        wm.release = { window -> sessions.firstOrNull { it.window === window }?.detach() }
    }

    fun hasOwnFont(appId: String) = sessions.any { it.appId == appId && it.fontSize != null }

    val active: EmbeddedTerminal?
        get() {
            val focused = wm.focused ?: return null
            return sessions.firstOrNull { it.window === focused }
        }

    fun create(
        command: String?,
        fontSize: Double?,
    ): EmbeddedTerminal = EmbeddedTerminal(this, "$APP_ID_PREFIX${nextId++}", command, fontSize).also { sessions += it }

    internal fun forget(term: EmbeddedTerminal) {
        sessions -= term
    }

    fun activate(term: EmbeddedTerminal) {
        val window = term.window ?: return
        tile = null
        releaseBrowser()
        wm.focus(window)
        keyboard?.show()
    }

    /** An Android screen that covers home, like the photo picker, takes the keyboard. False if the window is gone. */
    fun refocus(window: XdgToplevel): Boolean {
        sessions.firstOrNull { it.window === window }?.let {
            activate(it)
            return true
        }
        if (window !in wm.appWindows) return false
        if (wm.focused !== window) wm.focus(window)
        return true
    }

    fun deactivate() {
        if (active != null) {
            // Keys still down, like the Super of Super+Esc, would stay held for the terminal.
            runtime.keyboard.releaseHeld()
            wm.focus(null)
        }
        tile = null
        keyboard?.hide()
        field?.release()
        field = null
        releaseBrowser()
    }

    fun focused(f: TileField) {
        if (active != null) wm.focus(null)
        keyboard?.hide()
        tile = null
        releaseBrowser()
        field = f
    }

    fun unfocused(f: TileField) {
        if (field === f) field = null
    }

    fun focused(b: EmbeddedBrowser) {
        if (active != null) wm.focus(null)
        keyboard?.hide()
        tile = null
        field?.release()
        field = null
        browser = b
    }

    fun unfocused(b: EmbeddedBrowser) {
        if (browser === b) browser = null
    }

    private fun releaseBrowser() {
        browser?.clearFocus()
        browser = null
    }

    private val surfaceBounds get() = browser?.bounds ?: active?.bounds

    fun pressAt(p: Offset) {
        val bounds = typingBounds(field != null, tile, surfaceBounds) ?: return
        if (extraKeys?.contains(p) == true) return
        if (!bounds.translate(0f, -lift).contains(p)) deactivate()
    }

    fun liftFor(
        imeHeight: Int,
        imeTarget: Int,
        windowHeight: Int,
        margin: Float,
        top: Float,
        minHeight: Float,
    ): Float {
        val bounds = typingBounds(field != null, tile, surfaceBounds)
        val (l, c) = bounds?.let { liftAndCut(it, imeHeight, imeTarget, windowHeight, margin, top, minHeight) } ?: (0f to 0f)
        lift = l
        cut = c
        return lift
    }

    internal fun launch(
        term: EmbeddedTerminal,
        onExit: () -> Unit,
    ) {
        val font = term.fontSize?.let { " -o " + shellQuote("main.font=${runtime.terminalFont.family}:size=${TerminalFont.format(it)}") }.orEmpty()
        val command = term.command?.let { " -e bash -c " + shellQuote(it) }.orEmpty()
        // foot's alpha applies to its default background, not to cells an app colors.
        runtime.launch("foot --app-id=${term.appId} -o colors-dark.alpha=0$font$command", onExit)
    }

    internal fun close(window: XdgToplevel) = wm.close(window)

    internal val server get() = runtime.server
    internal val windowManager get() = wm

    companion object {
        const val APP_ID_PREFIX = "omarchy.tile-"

        internal fun typingBounds(
            fieldFocused: Boolean,
            tile: Rect?,
            surface: Rect?,
        ): Rect? = if (fieldFocused) tile else surface?.let { tile ?: it }

        internal fun liftAndCut(
            bounds: Rect,
            imeHeight: Int,
            imeTarget: Int,
            windowHeight: Int,
            margin: Float,
            top: Float,
            minHeight: Float,
        ): Pair<Float, Float> {
            fun overlap(ime: Int) = if (ime == 0) 0f else (bounds.bottom + margin - (windowHeight - ime)).coerceAtLeast(0f)
            val room = (bounds.top - top).coerceAtLeast(0f)
            return minOf(overlap(imeHeight), room) to (overlap(imeTarget) - room).coerceIn(0f, (bounds.height - minHeight).coerceAtLeast(0f))
        }
    }
}

/** Never saved, so a restart comes up unlocked. */
@MainThread
internal class HomeLock {
    // Compose has no mutableStateSetOf.
    private val widgets = mutableStateMapOf<Any, Unit>()

    private val released: MutableSet<Any> = Collections.newSetFromMap(WeakHashMap())

    val locked get() = widgets.isNotEmpty()

    fun widgets(
        showing: Set<Any>,
        holding: Set<Any>,
    ) {
        released.removeAll { it in showing && it !in holding }
        val now = holding - released
        widgets.keys.retainAll(now)
        now.forEach { widgets[it] = Unit }
    }

    fun unlockAll() {
        released.addAll(widgets.keys)
        widgets.clear()
    }
}

class TileField(
    val widget: Any,
    val release: () -> Unit,
)

class EmbeddedTerminal internal constructor(
    internal val tiles: TerminalTiles,
    val appId: String,
    val command: String?,
    val fontSize: Double?,
) {
    private val main = Handler(Looper.getMainLooper())

    var window by mutableStateOf<XdgToplevel?>(null)
        private set

    var running by mutableStateOf(false)
        private set

    private var closed = false
    private var started = false

    internal var bounds = Rect.Zero

    /** Paging a tile back into composition must not restart an exited terminal. */
    internal fun autoStart() {
        if (!started) start()
    }

    fun start() {
        if (running || closed) return
        started = true
        running = true
        tiles.launch(this) {
            main.post {
                running = false
                window = null
                if (closed) tiles.forget(this)
            }
        }
    }

    /** One still starting stays claimable until its window shows up, else that window would open as an app of its own. */
    fun close() {
        closed = true
        if (running && window == null) return
        tiles.forget(this)
        window?.let(tiles::close)
    }

    internal fun attach(w: XdgToplevel) {
        if (closed) {
            tiles.forget(this)
            tiles.close(w)
        } else {
            window = w
        }
    }

    internal fun detach() {
        window = null
    }
}

@Composable
fun TerminalView(
    term: EmbeddedTerminal,
    modifier: Modifier,
    interactive: Boolean = true,
) {
    val tiles = term.tiles
    val window = term.window
    val active = tiles.active === term
    LaunchedEffect(term) { term.autoStart() }
    // Otherwise the keys go to wherever Android gives the window's focus as the terminal lets the keyboard go.
    val back = remember { FocusRequester() }
    var keysIn by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active || !keysIn) return@LaunchedEffect
        keysIn = false
        withFrameNanos {}
        back.requestFocus()
    }
    DisposableEffect(term) { onDispose { if (tiles.active === term) tiles.deactivate() } }
    val scroll = if (interactive && !active && window != null && LauncherStyle.style[Style.TERMINAL_SCROLL_UNFOCUSED]) Modifier.terminalScrollInput(tiles.windowManager, window) else Modifier
    Box(modifier.onGloballyPositioned { term.bounds = it.boundsInWindow().translate(0f, tiles.lift) }.then(scroll)) {
        AndroidView(
            factory = { EmbeddedWindowView(it, tiles) },
            update = { it.window = window },
            onRelease = { it.window = null },
            modifier = Modifier.fillMaxSize(),
        )
        when {
            window == null ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .keyActivated({ term.start() }, null, ring = true)
                        .pointerInput(term) { detectTapGestures { term.start() } },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(stringResource(if (term.running) R.string.home_terminal_starting else R.string.home_terminal_exited), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                }
            active -> {
                // Over the TextureView, which Compose's pointer input doesn't reach.
                Box(Modifier.fillMaxSize().linuxWindowInput(tiles.windowManager, window) { tiles.keyboard?.takeUnless { it.showing }?.show() })
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(32.dp)
                        .background(Palette.overlay, CircleShape)
                        .clickable { tiles.keyboard?.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("⌨", style = Mono.copy(color = Palette.foreground))
                }
            }
            interactive ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .focusRequester(back)
                        .keyActivated({
                            keysIn = true
                            tiles.activate(term)
                        }, null, ring = true)
                        .pointerInput(term) { detectTapGestures { tiles.activate(term) } },
                )
        }
    }
}

/** A TextureView, since a SurfaceView would stay behind on its own layer instead of moving with the Compose tile. */
private class EmbeddedWindowView(
    context: Context,
    private val tiles: TerminalTiles,
) : TextureView(context),
    TextureView.SurfaceTextureListener {
    private var surface: Surface? = null
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var renderer: WindowRenderer? = null

    /** Android keeps a TextureView's surface while home is stopped: a busy tile (`yes`, btop) kept the launcher drawing behind other apps. */
    private var stopped = false
    private val lifecycle =
        LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    stopped = true
                    renderer?.detach()
                }
                Lifecycle.Event.ON_START -> {
                    stopped = false
                    surface?.let(::attachSurface)
                }
                else -> Unit
            }
        }

    var window: XdgToplevel? = null
        set(value) {
            if (value === field) return
            unbind()
            field = value
            bind()
        }

    init {
        surfaceTextureListener = this
        isOpaque = false
    }

    private fun bind() {
        val w = window ?: return
        if (renderer != null || !isAttachedToWindow) return
        val r = WindowRenderer(tiles.server, w, translucent = true).also { it.background = android.graphics.Color.TRANSPARENT }
        renderer = r
        showing.getOrPut(w) { ArrayList() } += r
        w.renderer = r
        surface?.let { attachSurface(it) }
    }

    private fun unbind() {
        val r = renderer ?: return
        window?.let { w ->
            val others = showing[w]?.apply { remove(r) }
            if (others.isNullOrEmpty()) showing -= w
            if (w.renderer === r) w.renderer = others?.lastOrNull()?.also { it.requestFrame() }
        }
        r.release()
        renderer = null
    }

    companion object {
        private val showing = HashMap<XdgToplevel, ArrayList<WindowRenderer>>()
    }

    private fun attachSurface(s: Surface) {
        if (!stopped) renderer?.attach(s, surfaceWidth, surfaceHeight)
        window?.let { tiles.windowManager.applyAppLayout(it, surfaceWidth, surfaceHeight) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        findViewTreeLifecycleOwner()?.lifecycle?.let { stopped = !it.currentState.isAtLeast(Lifecycle.State.STARTED); it.addObserver(lifecycle) }
        bind()
    }

    override fun onDetachedFromWindow() {
        findViewTreeLifecycleOwner()?.lifecycle?.removeObserver(lifecycle)
        unbind()
        super.onDetachedFromWindow()
    }

    override fun onSurfaceTextureAvailable(
        st: SurfaceTexture,
        width: Int,
        height: Int,
    ) {
        surfaceWidth = width
        surfaceHeight = height
        attachSurface(Surface(st).also { surface = it })
    }

    override fun onSurfaceTextureSizeChanged(
        st: SurfaceTexture,
        width: Int,
        height: Int,
    ) {
        surfaceWidth = width
        surfaceHeight = height
        surface?.let(::attachSurface)
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        renderer?.detach()
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
}
