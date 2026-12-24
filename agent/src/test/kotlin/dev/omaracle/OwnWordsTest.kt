package dev.omaracle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OwnWordsTest {
    private val script = ownWords(File("../core/src/main/assets/omalauncher.sh").readText())

    @Test
    fun theGuestCommandNeverSpeaksOfTheLauncher() {
        assertEquals(emptyList<String>(), script.lines().filter { it.contains("launcher", ignoreCase = true) })
    }

    @Test
    fun theUsageLeavesOutWhatOnlyTheLauncherHas() {
        val usage = script.substringAfter("<<USAGE").substringBefore("\nUSAGE\n")
        for (word in listOf("airpods", "environment", "steps", "devices", "sync call", "anc,", "pressure")) assertFalse(word, word in usage)
        for (word in listOf("location", "calendar", "battery", "notify", "share", "folders", "pick", "screen tap", "version")) assertTrue(word, "omaracle $word" in usage)
    }

    @Test
    fun descriptionsStayInTheirColumn() {
        val line = script.lines().first { "omaracle battery" in it }
        assertEquals(34, line.indexOf('{'))
    }

    @Test
    fun theScriptIsStillBash() {
        val check = ProcessBuilder("bash", "-n").redirectErrorStream(true).start()
        check.outputStream.use { it.write(script.toByteArray()) }
        assertEquals(check.inputStream.bufferedReader().readText(), 0, check.waitFor())
    }

    @Test
    fun answersNameThisApp() {
        val launcher = "the user hasn't let the launcher use the screen; they turn it on in the launcher's settings (permissions), an accessibility service"
        assertEquals("the user hasn't let Omaracle use the screen; they turn it on in Omaracle's settings, an accessibility service", ownWords(launcher))
    }

    @Test
    fun noSharedAnswerNamesTheLauncher() {
        val said = Regex(""""((?:[^"\\]|\\.)*launcher(?:[^"\\]|\\.)*)"""")
        val folder = File("../core/src/main/kotlin/dev/omalauncher/linux")
        val texts = listOf("PhoneAnswer.kt", "PhoneCommands.kt", "ScreenCommands.kt").flatMap { said.findAll(File(folder, it).readText()).map { m -> m.groupValues[1] } }
        assertTrue(texts.size >= 5)
        assertEquals(emptyList<String>(), texts.map(::ownWords).filter { it.contains("launcher", ignoreCase = true) })
    }

    @Test
    fun theGuideNamesOnlyThisApp() {
        assertEquals(emptyList<String>(), AGENT_GUIDE.lines().filter { "launcher" in it && "github.com" !in it })
    }
}
