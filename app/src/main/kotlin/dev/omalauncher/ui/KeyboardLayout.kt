package dev.omalauncher.ui

import android.view.KeyCharacterMap
import dev.omalauncher.widgets.lang.KeyNames

internal class KeyboardLayout(
    private val combine: (accent: Int, char: Int) -> Int = KeyCharacterMap::getDeadChar,
) {
    sealed interface Typed {
        data object AsUsKey : Typed

        data object AwaitsLetter : Typed

        data class Text(
            val text: String,
        ) : Typed
    }

    private var accent = 0

    fun reset() {
        accent = 0
    }

    fun read(
        code: Int,
        char: Int,
        shift: Boolean,
    ): Typed {
        val pending = accent
        accent = 0
        if (isAccent(char)) {
            val pressed = char and KeyCharacterMap.COMBINING_ACCENT_MASK
            if (pending == pressed) return text(pressed)
            accent = pressed
            return if (pending == 0) Typed.AwaitsLetter else text(pending)
        }
        if (char == 0 || Character.isISOControl(char)) return Typed.AsUsKey
        if (pending != 0) {
            val combined = combine(pending, char)
            return when {
                combined != 0 -> text(combined)
                char == ' '.code -> text(pending)
                else -> text(pending, char)
            }
        }
        return if (isOnUsKey(code, char, shift)) Typed.AsUsKey else text(char)
    }

    private fun isOnUsKey(
        code: Int,
        char: Int,
        shift: Boolean,
    ): Boolean {
        if (char > 0xffff) return false
        val (usCode, usShift) = KeyNames.forChar(char.toChar()) ?: return false
        return usCode == code && (usShift == shift || Character.isLetter(char) || char == ' '.code)
    }

    private fun text(vararg codePoints: Int) = Typed.Text(String(codePoints, 0, codePoints.size))

    companion object {
        fun isAccent(char: Int) = char and KeyCharacterMap.COMBINING_ACCENT != 0
    }
}
