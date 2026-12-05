package dev.omalauncher.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class HallOfFameTest {
    @Test fun readsOnePostPerLineInOrder() {
        val list =
            """
            # a heading
            https://x.com/seree/status/2110057419116351591

            https://twitter.com/madness807/status/2110099945994776746?s=20
              https://x.com/vikrantpagare/status/2110111153447895218/photo/1  
            https://mobile.x.com/justinsmokess/status/2110237106195124301?a=KhShJSBEYGFrl4Eonss&s=20
            """.trimIndent()
        assertEquals(
            listOf("2110057419116351591", "2110099945994776746", "2110111153447895218", "2110237106195124301"),
            HallOfFame.postIds(list),
        )
    }

    @Test fun skipsLinesThatArentPostsAndRepeats() {
        val list =
            """
            https://x.com/seree/status/2110057419116351591
            https://x.com/seree
            http://x.com/seree/status/1
            https://example.com/seree/status/2
            # https://x.com/seree/status/3
            https://x.com/seree/status/2110057419116351591
            """.trimIndent()
        assertEquals(listOf("2110057419116351591"), HallOfFame.postIds(list))
    }

    @Test fun bundledListIsValid() {
        val list = java.io.File("src/main/assets/${HallOfFame.LIST_ASSET}").readText()
        val links = list.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        assertEquals(links.size, HallOfFame.postIds(list).size)
    }

    @Test fun xGetsTodaysLanguageCodes() {
        assertEquals("id", HallOfFame.xLanguage(java.util.Locale("in")))
        assertEquals("de", HallOfFame.xLanguage(java.util.Locale.GERMAN))
        assertEquals("zh", HallOfFame.xLanguage(java.util.Locale.SIMPLIFIED_CHINESE))
    }
}
