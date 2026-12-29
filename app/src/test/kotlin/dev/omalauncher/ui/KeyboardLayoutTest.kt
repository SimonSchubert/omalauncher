package dev.omalauncher.ui

import android.view.KeyCharacterMap
import dev.omalauncher.ui.KeyboardLayout.Typed
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardLayoutTest {
    private val layout = KeyboardLayout { accent, char -> if (accent == '´'.code && char == 'a'.code) 'á'.code else 0 }

    private fun read(
        code: Int,
        char: Char,
        shift: Boolean = false,
    ) = layout.read(code, char.code, shift)

    private fun accent(char: Char) = layout.read(10, char.code or KeyCharacterMap.COMBINING_ACCENT, false)

    @Test fun usKeysStayKeys() {
        assertEquals(Typed.AsUsKey, read(30, 'a'))
        assertEquals(Typed.AsUsKey, read(30, 'A', shift = true))
        assertEquals(Typed.AsUsKey, read(2, '!', shift = true))
        assertEquals(Typed.AsUsKey, read(57, ' ', shift = true))
        assertEquals(Typed.AsUsKey, read(28, '\n'))
        assertEquals(Typed.AsUsKey, layout.read(103, 0, false))
    }

    @Test fun capsLockLettersStayKeys() {
        assertEquals(Typed.AsUsKey, read(30, 'A'))
        assertEquals(Typed.AsUsKey, read(30, 'a', shift = true))
    }

    @Test fun hungarianKeysTypeWhatTheySay() {
        assertEquals(Typed.Text("é"), read(39, 'é'))
        assertEquals(Typed.Text("Ű"), read(43, 'Ű', shift = true))
        assertEquals(Typed.Text("í"), read(86, 'í'))
        assertEquals(Typed.Text("0"), read(41, '0'))
        assertEquals(Typed.Text("\""), read(3, '"', shift = true))
        assertEquals(Typed.Text("/"), read(7, '/', shift = true))
        assertEquals(Typed.Text("@"), read(47, '@'))
        assertEquals(Typed.Text("|"), read(17, '|'))
    }

    @Test fun accentsWaitForTheirLetter() {
        assertEquals(Typed.AwaitsLetter, accent('´'))
        assertEquals(Typed.Text("á"), read(30, 'a'))
        assertEquals(Typed.AsUsKey, read(30, 'a'))
    }

    @Test fun accentsWithoutALetterTypeThemselves() {
        accent('´')
        assertEquals(Typed.Text("´"), read(57, ' '))
        accent('´')
        assertEquals(Typed.Text("´"), accent('´'))
        accent('´')
        assertEquals(Typed.Text("´x"), read(45, 'x'))
        accent('´')
        assertEquals(Typed.Text("´"), accent('^'))
        assertEquals(Typed.Text("^"), read(57, ' '))
    }

    @Test fun aKeyWithoutTextDropsTheAccent() {
        accent('´')
        assertEquals(Typed.AsUsKey, layout.read(103, 0, false))
        assertEquals(Typed.AsUsKey, read(30, 'a'))
    }
}
