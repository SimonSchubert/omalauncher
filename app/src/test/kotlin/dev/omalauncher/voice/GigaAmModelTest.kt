package dev.omalauncher.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class GigaAmModelTest {
    @Test
    fun speaksRussianAlone() {
        for (tag in listOf("ru-RU", "ru-UA", "ru")) assertTrue(tag, GigaAmModel.speaks(Locale.forLanguageTag(tag)))
        for (tag in listOf("uk-UA", "en-US", "be-BY", "de-DE")) assertFalse(tag, GigaAmModel.speaks(Locale.forLanguageTag(tag)))
    }

    @Test
    fun downloadIsTheModelAndItsOwnVad() {
        assertEquals(241_730_293L, GigaAmModel.files.size)
    }
}
