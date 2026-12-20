package dev.omalauncher.pp.widgets

import dev.omalauncher.pp.widgets.lang.Compiler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BuildLimitsTest {
    private val play = BuildLimits(readsTexts = false, readsCallLog = false, usesScreen = false)
    private val github = BuildLimits(readsTexts = true, readsCallLog = true, usesScreen = true)

    private fun example(name: String) = Compiler.compile(File("src/main/assets/widgets/examples/$name.owl").readText())

    @Test fun playWarnsAboutTextsAndTheCallLog() {
        assertEquals(listOf(BuildLimits.NO_TEXTS), play.warnings(example("messages")))
        assertEquals(listOf(BuildLimits.NO_CALL_LOG), play.warnings(example("phone")))
        assertEquals(emptyList<String>(), play.warnings(example("calendar")))
    }

    @Test fun githubWarnsAboutNothing() {
        assertEquals(emptyList<String>(), github.warnings(example("messages")))
        assertEquals(emptyList<String>(), github.warnings(example("phone")))
        assertEquals(BuildLimits.SCREEN, github.guide)
    }

    @Test fun playGuideSaysWhatItCantRead() {
        val guide = WidgetEngine.agentGuide(play)
        assertTrue(guide.contains("can't read text messages or the call log"))
        assertTrue(guide.contains(BuildLimits.NO_TEXTS))
        assertTrue(guide.contains(BuildLimits.NO_CALL_LOG))
        assertTrue(guide.endsWith("instead.\n"))
        assertTrue(!guide.contains("omalauncher screen"))
    }

    @Test fun githubGuideTellsAboutTheScreenOnly() {
        val guide = WidgetEngine.agentGuide(github)
        assertTrue(guide.endsWith(BuildLimits.SCREEN))
        assertTrue(!guide.contains("Google Play"))
    }

    @Test fun agentsReadWhatTheyCanDoBeforeAnythingElse() {
        for (text in listOf(WidgetEngine.agentPointer(github), WidgetEngine.agentGuide(github).substringBefore("\n## This Linux"))) {
            assertTrue(text, text.contains("see and control the phone's screen"))
            assertTrue(text, text.contains("accessibility service"))
        }
        for (text in listOf(WidgetEngine.agentPointer(play), WidgetEngine.agentGuide(play))) {
            assertTrue(text, text.contains("## What you can do here"))
            assertTrue(text, !text.contains("accessibility") && !text.contains("control the phone's screen"))
        }
    }
}
