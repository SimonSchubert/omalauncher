package dev.omaracle

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.KeyboardBridge
import dev.omalauncher.ui.KeyboardButton
import dev.omalauncher.ui.KeyboardSink
import dev.omalauncher.ui.LeftToRight
import dev.omalauncher.ui.RepeatingKeyCap
import dev.omalauncher.ui.ownKeyboardHeight
import dev.omalauncher.ui.terminal.NativeTerminalView
import dev.omalauncher.ui.terminal.TerminalColors
import dev.omalauncher.ui.terminal.TerminalWindows
import dev.omalauncher.widgets.lang.KeyNames

class TerminalActivity : AgentActivity() {
    private var terminal: TerminalWindows.Window? = null
    private var view: NativeTerminalView? = null
    private var facesLoaded = false
    private val closeWhenEnded = { closeInstantly() }

    override fun create(savedInstanceState: Bundle?) {
        openOverPrevious {}
        val terminal = runtime.terminals[intent.data?.lastPathSegment]
        if (terminal == null) {
            finishAndRemoveTask()
            return
        }
        this.terminal = terminal
        terminal.onEnd = closeWhenEnded
        setInstantContent {
            LeftToRight { Terminal(terminal) }
            LaunchedEffect(Unit) {
                val faces = runtime.terminals.faces(TERMINAL_FONT)
                view?.let {
                    it.faces = faces
                    facesLoaded = true
                    startTerminal(it)
                }
            }
            LaunchedEffect(Unit) { describeTask(terminal.name, null) }
        }
    }

    @Composable
    private fun Terminal(terminal: TerminalWindows.Window) {
        var sink by remember { mutableStateOf<KeyboardSink?>(null) }
        val density = LocalDensity.current
        val keyboard = ownKeyboardHeight(sink)
        Box(Modifier.fillMaxSize().background(Palette.background).systemBarsPadding()) {
            AndroidView(factory = { KeyboardSink(it, runtime.keyboard).also { v -> sink = v } }, modifier = Modifier.size(1.dp))
            Column(Modifier.fillMaxSize().padding(bottom = with(density) { keyboard.toDp() })) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        factory = { context ->
                            NativeTerminalView(context).also { v ->
                                view = v
                                v.emPx = TEXT_SP * resources.displayMetrics.density * resources.configuration.fontScale
                                v.padPx = (8 * resources.displayMetrics.density).toInt()
                                v.colors = TerminalColors.from(COLORS)
                                v.onTap = { sink?.takeUnless { it.showing }?.show() }
                                v.onGrid = { _, _, _, _ -> startTerminal(v) }
                                terminal.session?.let { v.session = it }
                                if (hasWindowFocus()) takeKeyboard()
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    KeyboardButton(Modifier.align(Alignment.BottomEnd)) { sink?.toggle() }
                }
                TerminalKeys(runtime.keyboard)
            }
        }
    }

    private fun startTerminal(v: NativeTerminalView) {
        val terminal = terminal ?: return
        if (terminal.session != null || !facesLoaded || v.columns == 0) return
        v.session =
            runCatching { runtime.terminals.start(terminal, v.columns, v.rows, v.cellWidth, v.cellHeight) }.getOrElse {
                Log.w("terminal", "can't start the terminal", it)
                runtime.terminals.close(terminal)
                closeInstantly()
                return
            }
    }

    private fun takeKeyboard() {
        val v = view ?: return
        runtime.keyboard.target = v
        v.keyboardFocus = true
    }

    private fun leaveKeyboard() {
        val v = view ?: return
        if (runtime.keyboard.target === v) runtime.keyboard.target = null
        v.keyboardFocus = false
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) takeKeyboard() else leaveKeyboard()
    }

    override fun onResume() {
        super.onResume()
        takeKeyboard()
    }

    override fun onPause() {
        super.onPause()
        if (view != null) runtime.keyboard.releaseHeld()
    }

    override fun onDestroy() {
        super.onDestroy()
        val t = terminal ?: return
        leaveKeyboard()
        if (t.onEnd === closeWhenEnded) t.onEnd = null
        if (isFinishing) runtime.terminals.close(t)
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (view != null && runtime.keyboard.target === view && runtime.keyboard.handle(event)) return true
        return super.dispatchKeyEvent(event)
    }

    companion object {
        private const val TEXT_SP = 13f

        fun intent(
            context: Context,
            window: TerminalWindows.Window,
        ): Intent =
            Intent(context, TerminalActivity::class.java)
                .setData("omaracle://${TerminalWindows.HOST}/${window.id}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
    }
}

private class TerminalKey(
    val label: String,
    combo: String,
    val repeats: Boolean = false,
) {
    val combo = checkNotNull(KeyNames.combo(combo)) { combo }
}

private val TERMINAL_KEYS =
    listOf(
        TerminalKey("esc", "esc"),
        TerminalKey("tab", "tab"),
        TerminalKey("^c", "ctrl+c"),
        TerminalKey("←", "left", repeats = true),
        TerminalKey("↓", "down", repeats = true),
        TerminalKey("↑", "up", repeats = true),
        TerminalKey("→", "right", repeats = true),
        TerminalKey("⏎", "enter"),
    )

@Composable
private fun TerminalKeys(keyboard: KeyboardBridge) {
    Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (key in TERMINAL_KEYS) {
            RepeatingKeyCap(key.label, null, 0f, key.repeats, Modifier.weight(1f).height(40.dp)) { keyboard.press(key.combo) }
        }
    }
}
