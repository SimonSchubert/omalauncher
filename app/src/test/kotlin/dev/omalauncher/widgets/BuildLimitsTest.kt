package dev.omalauncher.widgets

import dev.omalauncher.widgets.lang.Compiler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class BuildLimitsTest {
    private val play = BuildLimits(readsTexts = false, readsCallLog = false, usesScreen = false, reachesAllFiles = false, countsSteps = false)
    private val github = BuildLimits(readsTexts = true, readsCallLog = true, usesScreen = true, reachesAllFiles = true, countsSteps = true)

    private fun example(name: String) = Compiler.compile(File("src/main/assets/widgets/examples/$name.owl").readText())

    @Test fun playWarnsAboutTextsTheCallLogAndSteps() {
        assertEquals(listOf(BuildLimits.NO_TEXTS), play.warnings(example("messages")))
        assertEquals(listOf(BuildLimits.NO_CALL_LOG), play.warnings(example("phone")))
        assertEquals(listOf(BuildLimits.NO_STEPS), play.warnings(example("pedometer")))
        assertEquals(emptyList<String>(), play.warnings(example("calendar")))
    }

    @Test fun githubWarnsAboutNothing() {
        assertEquals(emptyList<String>(), github.warnings(example("messages")))
        assertEquals(emptyList<String>(), github.warnings(example("phone")))
        assertEquals(emptyList<String>(), github.warnings(example("pedometer")))
        assertEquals(BuildLimits.SCREEN, github.guide)
    }

    @Test fun playGuideSaysWhatItCantRead() {
        val guide = AgentGuide.guide(play)
        assertTrue(guide.contains("can't read text messages or the call log or the steps walked"))
        assertTrue(guide.contains(BuildLimits.NO_TEXTS))
        assertTrue(guide.contains(BuildLimits.NO_CALL_LOG))
        assertTrue(guide.contains(BuildLimits.NO_STEPS))
        assertTrue(guide.endsWith("instead.\n"))
        assertTrue(!guide.contains("omalauncher screen"))
    }

    @Test fun githubGuideTellsAboutTheScreenOnly() {
        val guide = AgentGuide.guide(github)
        assertTrue(guide.endsWith(BuildLimits.SCREEN))
        assertTrue(!guide.contains("Google Play"))
    }

    @Test fun onlyGithubGuideOffersAllFiles() {
        assertTrue(AgentGuide.guide(github).contains(BuildLimits.ALL_FILES))
        assertTrue(AgentGuide.guide(play).contains(BuildLimits.OWN_FILES))
        for (limits in listOf(github, play)) assertTrue(!AgentGuide.guide(limits).contains("{storage}"))
        assertTrue(!AgentGuide.guide(play).contains("\"all files\""))
    }

    @Test fun aGlobalFileNeverHidesTheUsersClaudeMd() {
        val home = createTempDirectory("agents").toFile()
        try {
            val pi = File(home, ".pi/agent/AGENTS.md")
            assertTrue(pi in AgentGuide.globalFiles(home))
            pi.parentFile!!.mkdirs()
            pi.resolveSibling("CLAUDE.md").writeText("mine")
            assertTrue(pi !in AgentGuide.globalFiles(home))
            assertTrue(File(home, ".ori/AGENTS.md") in AgentGuide.globalFiles(home))
        } finally {
            home.deleteRecursively()
        }
    }

    @Test fun agentsReadWhatTheyCanDoBeforeAnythingElse() {
        for (text in listOf(AgentGuide.pointer(github), AgentGuide.guide(github).substringBefore("\n## This Linux"))) {
            assertTrue(text, text.contains("see and control the phone's screen"))
            assertTrue(text, text.contains("accessibility service"))
        }
        for (text in listOf(AgentGuide.pointer(play), AgentGuide.guide(play))) {
            assertTrue(text, text.contains("## What you can do here"))
            assertTrue(text, !text.contains("accessibility") && !text.contains("control the phone's screen"))
        }
    }
}
