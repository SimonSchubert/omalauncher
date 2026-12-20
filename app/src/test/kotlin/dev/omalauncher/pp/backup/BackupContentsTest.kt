package dev.omalauncher.pp.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BackupContentsTest {
    private val sources = File("src/main/kotlin/dev/omalauncher").walk().filter { it.extension == "kt" && it.parentFile?.name != "backup" }.map { it.readText() }.toList()

    private fun constants(text: String) = Regex("""const val (\w+) = "([^"]*)"""").findAll(text).associate { it.groupValues[1] to it.groupValues[2] }

    private fun named(
        text: String,
        argument: String,
    ) = if (argument.startsWith('"')) argument.trim('"') else constants(text)[argument.substringAfterLast('.')]

    @Test
    fun everyPreferenceFileIsSavedOrLeftOut() {
        val found = sources.flatMap { text -> Regex("""getSharedPreferences\(([^,]+),""").findAll(text).map { checkNotNull(named(text, it.groupValues[1])) { it.value } } }.toSet()
        assertTrue("$found", "shortcuts" in found)
        assertEquals(TELL, emptySet<String>(), found - BackupContents.prefs.keys - BackupContents.leftOutPrefs)
    }

    @Test
    fun everyLauncherKeyIsSavedOrLeftOut() {
        val launcher = BackupContents.prefs.getValue("launcher")
        val themes = setOf("theme", "background", "mono_icons", "bare_app_icons", "recent_apps", "framed_system_bars", "corners")
        val found =
            sources.filter { "LauncherData.prefs(" in it }.flatMap { text ->
                Regex("""\b(?:get|put)(?:String|Int|Boolean|Long|Float|StringSet)\(("[^"]+"|\w+),""").findAll(text).mapNotNull { named(text, it.groupValues[1]) }
            }.toSet()
        assertTrue("$found", "language" in found && "setup_done" in found)
        assertEquals(TELL, emptySet<String>(), found - launcher.keys.keys - launcher.leftOut - themes)
    }

    @Test
    fun everyFileIsSavedOrLeftOut() {
        val found = sources.flatMap { text -> Regex("""File\((?:\w+\.)*filesDir, ("[^"]+")\)""").findAll(text).map { it.groupValues[1].trim('"') } }.toSet()
        assertTrue("$found", "widgets" in found && "arch" in found)
        val saved = BackupPart.entries.flatMap { it.roots }
        assertEquals(TELL, emptySet<String>(), found - saved.toSet() - BackupContents.leftOutFiles)
    }

    @Test
    fun picksFiles() {
        for (path in listOf("widgets/clock.owl", "widgets/.market.json", "widgets/.dots-game/state.json", "widgets/docs/a.md", "widget-state/clock.owl.json", "home/layout.toml", "themes/mine/.git/HEAD", "voice/settings.json", "launcher-managed.json")) {
            assertTrue(path, BackupContents.savesFile(path))
        }
        for (path in listOf("widgets/.errors/a.txt", "widgets/.a.owl.tmp", "widgets/.removed/a.owl", "widget-state/clock.owl.secret", "home/errors.txt", "voice/transcript-claude.json", "link/computers.json", "arch/etc/passwd", "widgets/../arch/x", "themes", "/widgets/a.owl")) {
            assertFalse(path, BackupContents.savesFile(path))
        }
    }

    private companion object {
        const val TELL = "add these to BackupContents, saved by an export or left out:"
    }
}
