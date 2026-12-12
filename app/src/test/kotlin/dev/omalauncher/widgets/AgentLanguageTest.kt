package dev.omalauncher.widgets

import dev.omalauncher.system.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentLanguageTest {
    @Test fun agentsAnswerInTheLanguageTheLauncherShows() {
        assertEquals("Russian", AppLanguage.forAgents(null, listOf("ru")))
        assertEquals("Indonesian", AppLanguage.forAgents(null, listOf("in")))
        assertEquals("Russian", AppLanguage.forAgents(null, listOf("he", "ru", "de")))
        assertEquals("German", AppLanguage.forAgents("de", listOf("ru")))
    }

    @Test fun englishAndLanguagesTheLauncherDoesntShowAddNothing() {
        assertNull(AppLanguage.forAgents(null, listOf("en", "ru")))
        assertNull(AppLanguage.forAgents("en", listOf("ru")))
        assertNull(AppLanguage.forAgents(null, listOf("he")))
        assertNull(AppLanguage.forAgents(null, emptyList()))
    }

    @Test fun promptsAddTheLanguage() {
        assertEquals("Do it. Talk with me in Russian.", inLanguage("Do it.", "Russian"))
        assertEquals("Do it.", inLanguage("Do it.", null))
    }
}
