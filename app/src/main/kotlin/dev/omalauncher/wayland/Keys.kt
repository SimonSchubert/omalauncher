package dev.omalauncher.wayland

import android.view.KeyEvent

internal const val MOD_SHIFT = 1
internal const val MOD_LOCK = 2
internal const val MOD_CTRL = 4
internal const val MOD_ALT = 8
internal const val MOD_SUPER = 64

object Keys {
    const val KEY_LEFTSHIFT = 42
    const val KEY_BACKSPACE = 14
    const val KEY_MINUS = 12
    const val KEY_EQUAL = 13
    const val KEY_LEFTCTRL = 29
    const val KEY_LEFTALT = 56
    const val KEY_ENTER = 28
    const val KEY_LEFT = 105
    const val KEY_RIGHT = 106
    const val KEY_INSERT = 110
    const val KEY_RIGHTSHIFT = 54
    const val KEY_CAPSLOCK = 58
    const val KEY_RIGHTCTRL = 97
    const val KEY_RIGHTALT = 100
    const val KEY_LEFTMETA = 125
    const val KEY_RIGHTMETA = 126

    private val byKeyCode =
        buildMap {
            val letters = "qwertyuiop" to 16
            val row2 = "asdfghjkl" to 30
            val row3 = "zxcvbnm" to 44
            for ((row, start) in listOf(letters, row2, row3)) {
                row.forEachIndexed { i, c -> put(KeyEvent.KEYCODE_A + (c - 'a'), start + i) }
            }
            put(KeyEvent.KEYCODE_0, 11)
            for (d in 1..9) put(KeyEvent.KEYCODE_0 + d, 1 + d)
            put(KeyEvent.KEYCODE_ESCAPE, 1)
            put(KeyEvent.KEYCODE_MINUS, 12)
            put(KeyEvent.KEYCODE_EQUALS, 13)
            put(KeyEvent.KEYCODE_DEL, 14)
            put(KeyEvent.KEYCODE_TAB, 15)
            put(KeyEvent.KEYCODE_LEFT_BRACKET, 26)
            put(KeyEvent.KEYCODE_RIGHT_BRACKET, 27)
            put(KeyEvent.KEYCODE_ENTER, 28)
            put(KeyEvent.KEYCODE_NUMPAD_ENTER, 96)
            put(KeyEvent.KEYCODE_CTRL_LEFT, 29)
            put(KeyEvent.KEYCODE_SEMICOLON, 39)
            put(KeyEvent.KEYCODE_APOSTROPHE, 40)
            put(KeyEvent.KEYCODE_GRAVE, 41)
            put(KeyEvent.KEYCODE_SHIFT_LEFT, 42)
            put(KeyEvent.KEYCODE_BACKSLASH, 43)
            put(KeyEvent.KEYCODE_COMMA, 51)
            put(KeyEvent.KEYCODE_PERIOD, 52)
            put(KeyEvent.KEYCODE_SLASH, 53)
            put(KeyEvent.KEYCODE_SHIFT_RIGHT, 54)
            put(KeyEvent.KEYCODE_ALT_LEFT, 56)
            put(KeyEvent.KEYCODE_SPACE, 57)
            put(KeyEvent.KEYCODE_CAPS_LOCK, 58)
            for (f in 0..9) put(KeyEvent.KEYCODE_F1 + f, 59 + f)
            put(KeyEvent.KEYCODE_F11, 87)
            put(KeyEvent.KEYCODE_F12, 88)
            put(KeyEvent.KEYCODE_CTRL_RIGHT, 97)
            put(KeyEvent.KEYCODE_ALT_RIGHT, 100)
            put(KeyEvent.KEYCODE_MOVE_HOME, 102)
            put(KeyEvent.KEYCODE_DPAD_UP, 103)
            put(KeyEvent.KEYCODE_PAGE_UP, 104)
            put(KeyEvent.KEYCODE_DPAD_LEFT, 105)
            put(KeyEvent.KEYCODE_DPAD_RIGHT, 106)
            put(KeyEvent.KEYCODE_MOVE_END, 107)
            put(KeyEvent.KEYCODE_DPAD_DOWN, 108)
            put(KeyEvent.KEYCODE_PAGE_DOWN, 109)
            put(KeyEvent.KEYCODE_INSERT, 110)
            put(KeyEvent.KEYCODE_FORWARD_DEL, 111)
            put(KeyEvent.KEYCODE_META_LEFT, 125)
            put(KeyEvent.KEYCODE_META_RIGHT, 126)
        }

    private val numpadOff =
        mapOf(
            KeyEvent.KEYCODE_NUMPAD_0 to 110,
            KeyEvent.KEYCODE_NUMPAD_1 to 107,
            KeyEvent.KEYCODE_NUMPAD_2 to 108,
            KeyEvent.KEYCODE_NUMPAD_3 to 109,
            KeyEvent.KEYCODE_NUMPAD_4 to 105,
            KeyEvent.KEYCODE_NUMPAD_6 to 106,
            KeyEvent.KEYCODE_NUMPAD_7 to 102,
            KeyEvent.KEYCODE_NUMPAD_8 to 103,
            KeyEvent.KEYCODE_NUMPAD_9 to 104,
            KeyEvent.KEYCODE_NUMPAD_DOT to 111,
        )

    fun numpadMove(
        keyCode: Int,
        numLock: Boolean,
    ): Int? = if (numLock) null else numpadOff[keyCode]

    fun numpadText(
        keyCode: Int,
        numLock: Boolean,
    ): String? =
        when (keyCode) {
            KeyEvent.KEYCODE_NUMPAD_ADD -> "+"
            KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> "-"
            KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> "*"
            KeyEvent.KEYCODE_NUMPAD_DIVIDE -> "/"
            KeyEvent.KEYCODE_NUMPAD_EQUALS -> "="
            KeyEvent.KEYCODE_NUMPAD_COMMA -> ","
            in numpadOff if !numLock -> null
            KeyEvent.KEYCODE_NUMPAD_DOT -> "."
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> (keyCode - KeyEvent.KEYCODE_NUMPAD_0).toString()
            else -> null
        }

    fun evdev(event: KeyEvent): Int? = byKeyCode[event.keyCode]

    fun isModifier(code: Int) = modifierBit(code) != 0

    fun modifierBit(code: Int) =
        when (code) {
            42, 54 -> MOD_SHIFT
            58 -> MOD_LOCK
            29, 97 -> MOD_CTRL
            56, 100 -> MOD_ALT
            125, 126 -> MOD_SUPER
            else -> 0
        }
}
