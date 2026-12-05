package dev.omalauncher.widgets

import dev.omalauncher.widgets.lang.Compiler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BuildLimitsTest {
    private val play = BuildLimits(readsTexts = false, readsCallLog = false)
    private val github = BuildLimits(readsTexts = true, readsCallLog = true)

    private fun example(name: String) = Compiler.compile(File("src/main/assets/widgets/examples/$name.owl").readText())

    @Test fun playWarnsAboutTextsAndTheCallLog() {
        assertEquals(listOf(BuildLimits.NO_TEXTS), play.warnings(example("messages")))
        assertEquals(listOf(BuildLimits.NO_CALL_LOG), play.warnings(example("phone")))
        assertEquals(emptyList<String>(), play.warnings(example("calendar")))
    }

    @Test fun githubWarnsAboutNothing() {
        assertEquals(emptyList<String>(), github.warnings(example("messages")))
        assertEquals(emptyList<String>(), github.warnings(example("phone")))
        assertEquals("", github.guide)
    }

    @Test fun playGuideSaysWhatItCantRead() {
        val guide = WidgetEngine.agentGuide(play)
        assertTrue(guide.contains("can't read text messages or the call log"))
        assertTrue(guide.contains(BuildLimits.NO_TEXTS))
        assertTrue(guide.contains(BuildLimits.NO_CALL_LOG))
        assertTrue(guide.endsWith("instead.\n"))
    }

    @Test fun githubGuideIsUnchanged() {
        assertEquals(WidgetEngine.agentGuide(github), WidgetEngine.agentGuide(BuildLimits(readsTexts = true, readsCallLog = true)))
        assertTrue(!WidgetEngine.agentGuide(github).contains("Google Play"))
    }
}
