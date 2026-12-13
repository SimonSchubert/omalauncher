package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CliAppsTest {
    @get:Rule val dir = TemporaryFolder()

    private val rootfs get() = dir.root

    private val applications get() = File(rootfs, "root/.local/share/applications")

    private fun write(
        path: String,
        text: String = "",
    ) = File(rootfs, path).also { it.parentFile!!.mkdirs() }.writeText(text)

    private fun pkg(
        name: String,
        vararg files: String,
    ) {
        write("var/lib/pacman/local/$name-1.0-1/files", "%FILES%\nusr/\n" + files.joinToString("\n") + "\n")
        files.filter { !it.endsWith(".desktop") }.forEach { write(it) }
    }

    private fun entry(
        path: String,
        exec: String,
        extra: String = "",
    ) = write(path, "[Desktop Entry]\nType=Application\nName=${File(path).nameWithoutExtension}\nExec=$exec\n$extra")

    private fun apps() = loadLinuxApps(rootfs, applications)

    private fun removals() = AppRemovals(rootfs, applications).of(apps())

    @Test
    fun aKnownProgramWithoutAnEntryIsListedWithItsPackage() {
        pkg("lazygit", "usr/bin/lazygit")
        val app = apps().single()
        assertEquals("lazygit", app.id)
        assertEquals(true, app.terminal)
        assertEquals(mapOf("lazygit" to AppRemoval.Package("lazygit")), removals())
    }

    @Test
    fun anEntryReplacesTheMapping() {
        pkg("htop", "usr/bin/htop", "usr/share/applications/htop.desktop")
        entry("usr/share/applications/htop.desktop", "htop")
        pkg("ncdu", "usr/bin/ncdu")
        entry("root/.local/share/applications/ncdu.desktop", "ncdu", "NoDisplay=true\n")
        pkg("mc", "usr/bin/mc")
        entry("root/.local/share/applications/files.desktop", "mc -b")
        assertEquals(listOf("files", "htop"), apps().map { it.id })
    }

    @Test
    fun theLaunchersEntryGoesWithItsProgram() {
        entry("root/.local/share/applications/btop.desktop", "btop")
        assertEquals(emptyList<LinuxApp>(), apps())
        pkg("btop", "usr/bin/btop", "usr/share/applications/btop.desktop")
        assertEquals(mapOf("btop" to AppRemoval.Package("btop")), removals())
    }

    @Test
    fun theLaunchersBtopWrapperIsNotBtop() {
        entry("root/.local/share/applications/btop.desktop", "btop")
        write("usr/local/bin/btop")
        assertEquals(emptyList<LinuxApp>(), apps())
        pkg("btop", "usr/bin/btop")
        assertEquals(mapOf("btop" to AppRemoval.Package("btop")), removals())
    }

    @Test
    fun cliampIsRemovedByItsFile() {
        entry("root/.local/share/applications/cliamp.desktop", "cliamp")
        write("usr/local/bin/cliamp")
        assertEquals(AppRemoval.Program(File(rootfs, "usr/local/bin/cliamp"), "/usr/local/bin/cliamp"), removals()["cliamp"])
    }

    @Test
    fun whatTheLauncherNeedsStays() {
        pkg("foot", "usr/bin/foot", "usr/share/applications/foot.desktop")
        entry("root/.local/share/applications/foot.desktop", "foot")
        pkg("micro", "usr/bin/micro", "usr/share/applications/micro.desktop")
        entry("usr/share/applications/micro.desktop", "micro")
        entry("root/.local/share/applications/omarchy-files.desktop", FILES_COMMAND)
        entry("root/.local/share/applications/agent-claude.desktop", "claude")
        assertEquals(4, apps().size)
        assertEquals(emptyMap<String, AppRemoval>(), removals())
    }

    @Test
    fun aUsersOwnEntryNeverTakesTheProgramItRuns() {
        pkg("chromium", "usr/bin/chromium", "usr/share/applications/chromium.desktop")
        entry("usr/share/applications/chromium.desktop", "chromium")
        entry("root/.local/share/applications/mail.desktop", "chromium --app=https://example.com")
        assertEquals(AppRemoval.Entry(File(applications, "mail.desktop")), removals()["mail"])
        assertEquals(AppRemoval.Package("chromium"), removals()["chromium"])
    }

    @Test
    fun everyCuratedTerminalAppIsKnown() {
        for (id in listOf("btop", "cliamp")) assertNotNull(CLI_APPS[id])
    }
}
