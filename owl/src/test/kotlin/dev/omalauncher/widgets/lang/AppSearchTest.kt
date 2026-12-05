package dev.omalauncher.widgets.lang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchTest {
    private val apps = listOf("Firefox", "Visual Studio Code", "Files", "Claude Code", "Settings", "btop", "Calculator", "Calendar")

    private fun top(query: String) = rankMatches(apps, query, { it }).firstOrNull()

    private fun opensApp(query: String) = top(query)?.let { isStrongMatch(it.second, query) } == true

    @Test fun prefixOpensApp() {
        assertEquals("Firefox", top("fire")?.first)
        assertTrue(opensApp("fire"))
    }

    @Test fun initialsOpenApp() {
        assertEquals("Visual Studio Code", top("vsc")?.first)
        assertTrue(opensApp("vsc"))
    }

    @Test fun wordPrefixOpensApp() {
        assertEquals("Visual Studio Code", top("studio")?.first)
        assertTrue(opensApp("claude code"))
    }

    @Test fun sentencesGoToTheAgent() {
        assertFalse(opensApp("fix my wifi"))
        assertFalse(opensApp("why is the build failing"))
    }

    @Test fun separatorsDontMatter() {
        val names = listOf("C-Link", "Steam Link", "Family Link", "BroadLink")
        val top = { q: String -> rankMatches(names, q, { it }).firstOrNull() }
        for (q in listOf("clink", "c-link", "c link", "C.Link")) {
            assertEquals(q, "C-Link", top(q)?.first)
            assertTrue(q, isStrongMatch(top(q)!!.second, q))
        }
        assertEquals(600, matchScore("Steam Link", "steamlink"))
        assertEquals(500, matchScore("Visual Studio Code", "visualstu"))
        assertEquals(200, matchScore("Notepad++", "++"))
    }

    @Test fun weakMatchesShowButDontOpen() {
        assertEquals("Firefox", top("ffx")?.first)
        assertFalse(opensApp("ffx"))
    }

    @Test fun exactBeatsPrefixAndShorterWins() {
        assertEquals("Files", top("fi")?.first)
        assertEquals("Files", top("files")?.first)
        assertEquals("Calendar", rankMatches(apps + "Cal", "calendar", { it }).first().first)
    }

    @Test fun boostReordersWithinATier() {
        val ranked = rankMatches(apps, "cal", { it }, boost = { if (it == "Calendar") 50 else 0 })
        assertEquals("Calendar", ranked.first().first)
    }

    @Test fun boostNeverCrossesTiers() {
        val ranked = rankMatches(apps, "co", { it }, boost = { if (it == "Calculator") 99 else 0 })
        assertEquals("Calculator", ranked.last().first)
    }

    @Test fun aliasFindsWorkCopy() {
        val copies = listOf("WhatsApp" to null, "WhatsApp" to "WhatsApp work")
        val ranked = { q: String, boost: (Pair<String, String?>) -> Int -> rankMatches(copies, q, { it.first }, boost, alias = { it.second }) }
        assertEquals(2, ranked("whatsapp") { 0 }.size)
        assertEquals("WhatsApp work", ranked("whatsapp") { if (it.second != null) 50 else 0 }.first().first.second)
        assertEquals(listOf("WhatsApp work"), ranked("work") { 0 }.map { it.first.second })
        assertEquals(listOf("WhatsApp work"), ranked("whatsapp work") { 0 }.map { it.first.second })
    }

    @Test fun noMatchIsEmpty() {
        assertTrue(rankMatches(apps, "zzz", { it }).isEmpty())
        assertTrue(rankMatches(apps, "  ", { it }).isEmpty())
    }

    @Test fun accentsMatchWithoutThem() {
        assertEquals("cafe", foldAccents("Café"))
        val named = listOf("Café", "Calendar")
        assertEquals("Café", rankMatches(named, "cafe", { it }).first().first)
        assertEquals("Café", rankMatches(named, "Café", { it }).first().first)
        assertEquals("Café Deluxe", rankMatches(listOf("Café Deluxe"), "cafe", { it }).first().first)
        assertEquals("Calendar", rankMatches(named, "cal", { it }).first().first)
    }

    @Test fun foldingTwiceChangesNothing() {
        // Unicode: lowercasing İ adds a dot above.
        assertEquals("istanbul", foldAccents("İstanbul"))
        assertEquals(foldAccents("Café Deluxe"), foldAccents(foldAccents("Café Deluxe")))
        assertEquals("İstanbul", rankMatches(listOf("Istria", "İstanbul"), "istanbul", { it }).first().first)
    }

    @Test fun wordsBreakAtAnythingButLettersAndNumbers() {
        val named = listOf("pocket-blocks 2", "Mail (Work)", "東京 地図", "Ⅻ Clock", "Notes²")
        assertEquals("pocket-blocks 2", rankMatches(named, "blocks 2", { it }).first().first)
        assertEquals("Mail (Work)", rankMatches(named, "work", { it }).first().first)
        assertEquals("東京 地図", rankMatches(named, "地図", { it }).first().first)
        assertEquals("Ⅻ Clock", rankMatches(named, "clock", { it }).first().first)
        assertEquals(400, matchScore("Mail (Work)", "work"))
        assertEquals(400, matchScore("Notes² beta", "beta"))
        assertEquals(400, matchScore("𝒜pp Store", "store"))
    }
}
