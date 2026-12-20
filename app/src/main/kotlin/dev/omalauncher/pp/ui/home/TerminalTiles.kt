package dev.omalauncher.pp.ui.home

import dev.omalauncher.pp.widgets.render.EmbeddedTerminal
import androidx.annotation.MainThread
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.linux.TerminalFont
import dev.omalauncher.pp.linux.shellQuote
import dev.omalauncher.pp.wayland.XdgToplevel
import dev.omalauncher.pp.widgets.runtime.WidgetInstance
import java.util.Collections
import java.util.WeakHashMap
import dev.omalauncher.pp.widgets.render.EmbeddedBrowser
import dev.omalauncher.pp.ui.KeyboardSink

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
