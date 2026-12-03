package dev.omalauncher.widgets

import dev.omalauncher.system.AppLanguage
import dev.omalauncher.widgets.lang.OwlKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AgentLanguageTest {
    private val before = Locale.getDefault()

    @After fun restore() = Locale.setDefault(before)

    @Test fun agentsAnswerInTheLaunchersLanguage() {
        Locale.setDefault(Locale.forLanguageTag("ru"))
        assertEquals("Russian", AppLanguage.forAgents())
        assertTrue(newOwlCommand("claude", OwlKind.Widget).contains("Talk with me in Russian."))
        Locale.setDefault(Locale.forLanguageTag("id"))
        assertEquals("Indonesian", AppLanguage.forAgents())
    }

    @Test fun englishAndLanguagesTheLauncherDoesntShowAddNothing() {
        Locale.setDefault(Locale.ENGLISH)
        assertNull(AppLanguage.forAgents())
        assertFalse(newOwlCommand("claude", OwlKind.Widget).contains("Talk with me"))
        Locale.setDefault(Locale.forLanguageTag("he"))
        assertNull(AppLanguage.forAgents())
    }
}
