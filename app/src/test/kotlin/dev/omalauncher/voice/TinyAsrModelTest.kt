package dev.omalauncher.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class TinyAsrModelTest {
    private fun of(tag: String) = TinyAsrModel.of(Locale.forLanguageTag(tag))

    @Test
    fun aLanguageHasOneModelInAllItsRegions() {
        for (tag in listOf("en-US", "de-DE", "es-MX", "fr-CA", "it-IT", "pt-BR", "ja-JP", "ko-KR", "th-TH", "zh-CN")) {
            assertSame(tag, of(tag.substringBefore('-')), requireNotNull(of(tag)) { tag })
        }
    }

    @Test
    fun chineseGoesByItsScript() {
        for (tag in listOf("zh", "zh-SG", "zh-Hans-HK")) assertSame(tag, of("zh-CN"), of(tag))
        for (tag in listOf("zh-HK", "zh-MO", "zh-Hant", "zh-Hant-TW")) assertSame(tag, of("zh-TW"), of(tag))
        assertNotSame(of("zh-CN"), of("zh-TW"))
    }

    @Test
    fun languagesNotConvertedYetHaveNone() {
        for (tag in listOf("pl-PL", "tr-TR", "ca-ES", "id-ID")) assertNull(tag, of(tag))
    }

    @Test
    fun aKnownLanguageOffersTinyAsrBeforeParakeet() {
        fun models(tag: String) = OwnSpeech.models(Locale.forLanguageTag(tag))
        assertEquals(listOf(of("de"), ParakeetModel), models("de-DE"))
        assertEquals(listOf(of("ja")), models("ja-JP"))
        assertEquals(listOf(ParakeetModel), models("pl-PL"))
        assertTrue(models("tr-TR").isEmpty())
    }

    @Test
    fun aDownloadIsSmall() {
        for (tag in listOf("en", "de", "es", "fr", "it", "pt", "ja", "ko", "th", "zh-CN", "zh-TW")) {
            assertTrue(tag, requireNotNull(of(tag)) { tag }.files.size in 65_000_000L..95_000_000L)
        }
    }
}
