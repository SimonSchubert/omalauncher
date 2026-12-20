package dev.omalauncher.pp.widgets

import dev.omalauncher.pp.widgets.lang.sha256Hex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory

class OwlCheckScriptTest {
    private val script = File("src/main/assets/owl-check.sh")
    private lateinit var home: File
    private lateinit var check: File
    private lateinit var want: File
    private lateinit var hash: String

    @Before fun setUp() {
        assumeTrue("needs bash and sha256sum", listOf("bash", "sha256sum").all { tool -> System.getenv("PATH").split(':').any { File(it, tool).canExecute() } })
        home = createTempDirectory("owl-check").toFile().canonicalFile
        val widgets = File(home, ".config/omalauncher/widgets")
        val source = "widget \"a\" { }"
        File(widgets, ".check").mkdirs()
        File(widgets, "a.owl").writeText(source)
        hash = sha256Hex(source.toByteArray())
        check = File(widgets, ".check/a.owl.txt")
        want = File(widgets, ".check/a.owl.want")
    }

    @After fun tearDown() {
        if (::home.isInitialized) home.deleteRecursively()
    }

    private fun answer(cell: String) = check.writeText("sha256 $hash\nresult ok\npreview $hash 2x2 10x10\nhome $hash $cell\n")

    private fun run(launcher: () -> Unit): String {
        val p =
            ProcessBuilder("bash", script.absolutePath, File(check.parentFile.parentFile, "a.owl").path)
                .redirectErrorStream(true)
                .apply { environment()["HOME"] = home.path }
                .start()
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!want.exists() && System.nanoTime() < until) Thread.sleep(10)
        assertTrue("owl-check asked for no new preview", want.exists())
        assertEquals(hash, want.readText().trim())
        launcher()
        assertTrue("owl-check hung", p.waitFor(30, TimeUnit.SECONDS))
        return p.inputStream.bufferedReader().readText()
    }

    @Test fun aMovedTileIsReportedWhereItIsNow() {
        answer("0 8 2 2 6 11")
        val out =
            run {
                Thread.sleep(300)
                answer("3 6 3 3 6 11")
                want.delete()
            }
        assertTrue(out, "on home: 3x3 cells at x=3 y=6 on a grid of 6x11, as" in out)
        assertFalse(out, "y=8" in out)
    }

    @Test fun aGridNotLaidOutYetIsLeftOut() {
        answer("0 8 2 2")
        val out = run { want.delete() }
        assertTrue(out, "on home: 2x2 cells at x=0 y=8, as" in out)
    }

    private fun wallpaper(state: String): String {
        check.writeText("sha256 $hash\nresult ok\npreview-skipped $hash a wallpaper has no tile\nscreen $hash 10x20\nlater $hash\nwallpaper $hash $state\n")
        return run { want.delete() }
    }

    @Test fun aWallpaperSaysWhereItShows() {
        val shown = wallpaper("lock nowhere")
        assertTrue(shown, ".preview/a.owl.later.png" in shown)
        assertTrue(shown, "picked: for the lock screen, by lock-wallpaper" in shown)
        assertTrue(shown, "on show: yes" in shown)
    }

    @Test fun aWallpaperAndroidDoesntShowSaysWhatToDo() {
        val hidden = wallpaper("both lock")
        assertTrue(hidden, "picked: for home and the lock screen" in hidden)
        assertTrue(hidden, "isn't Android's wallpaper on the lock screen; ask the user to open settings" in hidden)
        assertFalse(hidden, "on show: yes" in hidden)
    }

    @Test fun aWallpaperNotPickedSaysHow() {
        val unpicked = wallpaper("nowhere nowhere")
        assertTrue(unpicked, "set wallpaper = \"a.owl\" to show it on home or lock-wallpaper = \"a.owl\"" in unpicked)
        assertFalse(unpicked, "on show" in unpicked)
    }
}
