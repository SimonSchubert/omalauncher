package dev.omalauncher.terminal

import android.view.KeyEvent
import dev.omalauncher.HostNative
import dev.omalauncher.ui.typingKeys
import dev.omalauncher.wayland.Keys
import dev.omalauncher.widgets.lang.KeyNames
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test

class TerminalKeyboardTest {
    private val vt = Vt(20, 4)
    private val keys = TerminalKeyboard()

    @After fun close() = vt.close()

    private fun chord(vararg codes: Int): Any? {
        var last: TerminalKeyboard.Action? = null
        for (c in codes) last = keys.key(vt, c, true)
        for (c in codes.reversed()) keys.key(vt, c, false)
        return when (val a = last) {
            is TerminalKeyboard.Action.Send -> a.bytes.decodeToString()
            else -> a
        }
    }

    private fun combo(name: String): Any? {
        val c = KeyNames.combo(name)!!
        return chord(*(c.held + c.code).toIntArray())
    }

    @Test fun letters() {
        assertEquals("a", chord(30))
        assertEquals("A", chord(Keys.KEY_LEFTSHIFT, 30))
        assertEquals("!", chord(Keys.KEY_LEFTSHIFT, 2))
        assertEquals("|", chord(Keys.KEY_LEFTSHIFT, 43))
        assertEquals(" ", chord(57))
    }

    @Test fun capsLock() {
        chord(Keys.KEY_CAPSLOCK)
        assertEquals("A", chord(30))
        assertEquals("a", chord(Keys.KEY_LEFTSHIFT, 30))
        assertEquals("1", chord(2))
        chord(Keys.KEY_CAPSLOCK)
        assertEquals("a", chord(30))
    }

    @Test fun keyBarCombos() {
        assertEquals("\u0003", combo("ctrl+c"))
        assertEquals("\u001b", combo("esc"))
        assertEquals("\t", combo("tab"))
        assertEquals("\u001b[A", combo("up"))
        assertEquals("\u001b[1;5D", combo("ctrl+left"))
        assertEquals("\u001bx", combo("alt+x"))
        assertEquals("\u001b[Z", combo("shift+tab"))
        assertEquals("\u001b[6~", combo("pgdn"))
    }

    @Test fun shiftEnterUnderKittyProtocol() {
        vt.write("\u001b[>1u".encodeToByteArray())
        assertEquals("\u001b[13;2u", combo("shift+enter"))
        assertEquals("\r", combo("enter"))
    }

    @Test fun shiftedTextUnderKittyProtocol() {
        // nvim and Claude Code turn on "disambiguate": keys that type text with Shift still send just the text.
        vt.write("\u001b[>1u".encodeToByteArray())
        assertEquals("A", chord(Keys.KEY_LEFTSHIFT, 30))
        assertEquals(":", chord(Keys.KEY_LEFTSHIFT, 39))
        assertEquals("!", chord(Keys.KEY_LEFTSHIFT, 2))
        assertEquals("a", chord(30))
        assertEquals("\u001b[13;2u", combo("shift+enter"))
        assertEquals("\u001b[97;6u", chord(Keys.KEY_LEFTCTRL, Keys.KEY_LEFTSHIFT, 30))
    }

    @Test fun modifierPressedTwiceIsUpAfterOneRelease() {
        // The keyboard bridge can press Shift twice (implied by a key's meta state, then its own press) and release
        // it once, as Wayland takes it: it must not stay held.
        keys.key(vt, Keys.KEY_LEFTSHIFT, true)
        keys.key(vt, Keys.KEY_LEFTSHIFT, true)
        keys.key(vt, Keys.KEY_LEFTSHIFT, false)
        assertEquals(0, keys.mods)
        assertEquals("a", chord(30))
        keys.key(vt, Keys.KEY_LEFTSHIFT, true)
        keys.key(vt, Keys.KEY_RIGHTSHIFT, true)
        keys.key(vt, Keys.KEY_LEFTSHIFT, false)
        assertEquals(Vt.SHIFT, keys.mods)
        keys.key(vt, Keys.KEY_RIGHTSHIFT, false)
        assertEquals(0, keys.mods)
    }

    private fun typed(
        c: Char,
        vararg held: Int,
    ): String {
        held.forEach { keys.key(vt, it, true) }
        val (code, shift) = KeyNames.forChar(c)!!
        val sent =
            typingKeys(code, shift, held.toList()).mapNotNull { (k, pressed) ->
                (keys.key(vt, k, pressed) as? TerminalKeyboard.Action.Send)?.bytes?.decodeToString()
            }
        held.forEach { keys.key(vt, it, false) }
        return sent.joinToString("")
    }

    @Test fun textTypedWhileShiftIsHeld() {
        assertEquals(",", typed(',', Keys.KEY_LEFTSHIFT))
        assertEquals("/", typed('/', Keys.KEY_RIGHTSHIFT))
        assertEquals("a", typed('a', Keys.KEY_LEFTSHIFT, Keys.KEY_RIGHTSHIFT))
        assertEquals("\"", typed('"', Keys.KEY_LEFTSHIFT))
        assertEquals("A", typed('A'))
        assertEquals(",", typed(','))
        assertEquals(0, keys.mods)
    }

    @Test fun shiftStaysHeldAfterTypedText() {
        keys.key(vt, Keys.KEY_LEFTSHIFT, true)
        for ((k, pressed) in typingKeys(51, false, listOf(Keys.KEY_LEFTSHIFT))) keys.key(vt, k, pressed)
        for ((k, pressed) in typingKeys(40, true, listOf(Keys.KEY_LEFTSHIFT))) keys.key(vt, k, pressed)
        assertEquals("A", chord(30))
    }

    @Test fun copyAndPaste() {
        assertEquals(TerminalKeyboard.Action.Copy, chord(Keys.KEY_LEFTCTRL, Keys.KEY_LEFTSHIFT, 46))
        assertEquals(TerminalKeyboard.Action.Paste, chord(Keys.KEY_LEFTCTRL, Keys.KEY_LEFTSHIFT, 47))
        assertEquals("\u0016", chord(Keys.KEY_LEFTCTRL, 47))
    }

    @Test fun keyBarCopyAndPaste() {
        assertEquals(TerminalKeyboard.Action.Copy, combo("ctrl+insert"))
        assertEquals(TerminalKeyboard.Action.Paste, combo("shift+insert"))
        assertEquals("\u001b[2~", combo("insert"))
    }

    @Test fun releasesSendNothing() {
        assertEquals(null, keys.key(vt, 30, false))
        assertEquals(0, keys.mods)
        keys.key(vt, Keys.KEY_LEFTCTRL, true)
        assertEquals(Vt.CTRL, keys.mods)
        keys.reset()
        assertEquals(0, keys.mods)
    }

    companion object {
        @BeforeClass
        @JvmStatic
        fun build() = HostNative.load("vt.c", extra = HostNative.ghosttyVt())
    }

    @Test fun numpadTypesDigitsWithNumLockAndMovesWithout() {
        assertEquals("0", Keys.numpadText(KeyEvent.KEYCODE_NUMPAD_0, true))
        assertEquals("9", Keys.numpadText(KeyEvent.KEYCODE_NUMPAD_9, true))
        assertEquals(".", Keys.numpadText(KeyEvent.KEYCODE_NUMPAD_DOT, true))
        assertEquals(null, Keys.numpadMove(KeyEvent.KEYCODE_NUMPAD_8, true))
        assertEquals(null, Keys.numpadText(KeyEvent.KEYCODE_NUMPAD_8, false))
        assertEquals("\u001b[A", chord(Keys.numpadMove(KeyEvent.KEYCODE_NUMPAD_8, false)!!))
        for (numLock in listOf(true, false)) {
            assertEquals("+", Keys.numpadText(KeyEvent.KEYCODE_NUMPAD_ADD, numLock))
            assertEquals("/", Keys.numpadText(KeyEvent.KEYCODE_NUMPAD_DIVIDE, numLock))
            assertEquals(null, Keys.numpadText(KeyEvent.KEYCODE_A, numLock))
        }
    }
}
