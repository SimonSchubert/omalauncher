package dev.omalauncher.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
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

    private fun store(vararg published: String): (String) -> ByteArray =
        { path -> if (path in published) path.toByteArray() else throw IOException("HTTP 404 for $path") }

    @Test
    fun aLanguageTheStoreStoppedPublishingReadsTheEnglishCatalog() {
        assertEquals("index.json", String(Market.fetchCatalog("index.json", Locale.GERMANY, store("index.json"))))
    }

    @Test
    fun aPublishedTranslationIsReadFirst() {
        assertEquals("de/index.json", String(Market.fetchCatalog("index.json", Locale.GERMANY, store("index.json", "de/index.json"))))
    }

    @Test
    fun otherFailuresOfATranslationAreNotHidden() {
        assertThrows(IOException::class.java) {
            Market.fetchCatalog("index.json", Locale.GERMANY) { throw IOException("HTTP 503 for $it") }
        }
    }

    @Test
    fun anUnpublishedCatalogStaysNotFound() {
        val e = assertThrows(IOException::class.java) { Market.fetchCatalog("faces.json", Locale.GERMANY, store()) }
        assertEquals("HTTP 404 for faces.json", e.message)
    }
}
