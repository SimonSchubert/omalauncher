package dev.omalauncher.widgets

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class StoreLanguageTest {
    @Test
    fun translatedLanguagesReadTheirOwnCatalog() {
        assertEquals("de/index.json", Market.catalogPath("index.json", Locale.GERMANY))
        assertEquals("pt/apps.json", Market.catalogPath("apps.json", Locale.forLanguageTag("pt-BR")))
        assertEquals("id/faces.json", Market.catalogPath("faces.json", Locale("in", "ID")))
        assertEquals("zh/index.json", Market.catalogPath("index.json", Locale.forLanguageTag("zh-Hans-CN")))
    }

    @Test
    fun otherLanguagesReadTheEnglishOne() {
        assertEquals("index.json", Market.catalogPath("index.json", Locale.US))
        assertEquals("index.json", Market.catalogPath("index.json", Locale.JAPAN))
    }
}
