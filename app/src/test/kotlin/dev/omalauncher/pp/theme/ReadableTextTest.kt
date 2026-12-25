package dev.omalauncher.pp.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadableTextTest {
    @Test
    fun secondaryTextIsReadableInTokyoNight() {
        val palette = ThemePalette(emptyMap())
        assertTrue(contrast(palette.muted, palette.surface) >= 4.5f)
        assertTrue(contrast(palette.muted, palette.surface) < contrast(palette.foreground, palette.surface))
        assertEquals(Color(0xFF565F89), palette.themeMuted)
    }

    @Test
    fun aColorThatIsReadableStays() {
        val color = Color(0xFF9AA5CE)
        assertEquals(color, readable(color, Color(0xFF1A1B26), Color.White))
    }

    @Test
    fun coloredTextIsReadableOnCards() {
        val nord = mapOf("background" to "#2e3440", "lighter_background" to "#3b4252", "foreground" to "#d8dee9", "accent" to "#81a1c1", "red" to "#bf616a", "green" to "#a3be8c")
        for (palette in listOf(ThemePalette(emptyMap()), ThemePalette(nord))) {
            for (color in listOf(palette.accent, palette.red, palette.green, palette.subtle)) assertTrue(contrast(color, palette.surface) >= 4.5f)
        }
        assertEquals(Color(0xFF81A1C1), ThemePalette(nord).themeAccent)
    }

    @Test
    fun aThemeWithFaintTextKeepsTheTwoApart() {
        val muted = readable(Color(0xFF333333), Color(0xFF222222), Color(0xFF555555))
        assertTrue(muted != Color(0xFF555555))
    }
}
