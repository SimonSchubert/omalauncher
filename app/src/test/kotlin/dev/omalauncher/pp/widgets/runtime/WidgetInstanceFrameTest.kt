package dev.omalauncher.pp.widgets.runtime

import dev.omalauncher.pp.linux.ShellResult
import dev.omalauncher.pp.widgets.render.EmbeddedBrowser
import dev.omalauncher.pp.widgets.render.EmbeddedTerminal
import dev.omalauncher.pp.widgets.lang.Compiler
import dev.omalauncher.pp.widgets.lang.Null
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Str
import dev.omalauncher.pp.widgets.lang.Value
import dev.omalauncher.pp.widgets.lang.bool
import kotlinx.coroutines.flow.Flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WidgetInstanceFrameTest {
    private class Nothing : Services {
        override fun browser(
            url: String?,
            js: Boolean,
            zoom: Double,
        ): EmbeddedBrowser = error("no browser")

        override suspend fun cmd(
            command: String,
            timeoutSeconds: Int,
        ): ShellResult = error("no shell")

        override suspend fun http(
            url: String,
            headers: Map<String, String>,
            timeoutSeconds: Int,
            body: ByteArray?,
            method: String,
            pin: String?,
        ): ShellResult = error("no http")

        override fun run(
            command: String,
            done: (ShellResult?) -> Unit,
        ) = error("no run")

        override suspend fun stream(
            command: String,
            onLine: suspend (String) -> Unit,
        ) = error("no stream")

        override suspend fun android(name: String): Value = error("no android")

        override fun act(
            name: String,
            args: List<Value>,
            done: () -> Unit,
        ) = error("no act")

        override fun guestFile(path: String): File = error("no guest")

        override fun fileUpdates(path: String): Flow<String> = error("no files")

        override fun terminal(
            command: String?,
            fontSize: Double?,
        ): EmbeddedTerminal = error("no terminal")
    }

    private fun widget(
        src: String,
        errors: MutableList<String>,
    ) = WidgetInstance(Compiler.compile(src), Nothing(), { errors += it })

    @Test fun everyFrameMovesByTheTimeSinceTheLastFrame() {
        val errors = ArrayList<String>()
        val w = widget("widget {\n meta { owl: 21 }\n state x = 0\n every frame { x = x + 100 * dt }\n Text { text: x } }", errors)
        assertTrue(w.runsEachFrame)
        repeat(60) { w.frame(1.0 / 60) }
        assertEquals(100.0, (w.read(0) as Num).v, 1e-9)
        w.frame(60.0)
        assertEquals(110.0, (w.read(0) as Num).v, 1e-9)
        assertTrue(errors.isEmpty())
    }

    @Test fun manyFramesASecondAreNotHeldBack() {
        val errors = ArrayList<String>()
        val w = widget("widget {\n meta { owl: 21 }\n state n = 0\n every frame { n = n + 1 }\n Text { text: n } }", errors)
        repeat(120) { w.frame(1.0 / 120) }
        assertEquals(120.0, (w.read(0) as Num).v, 0.0)
        assertTrue(errors.isEmpty())
    }

    @Test fun aWidgetWithoutItRunsNothing() {
        val w = widget("widget {\n meta { owl: 21 }\n state n = 0\n every 1s { n = n + 1 }\n Text { text: n } }", ArrayList())
        assertTrue(!w.runsEachFrame)
        w.frame(0.016)
        assertEquals(0.0, (w.read(0) as Num).v, 0.0)
    }

    @Test fun aTapBetweenSlowFramesReadsTheClockNotTheLastFrame() {
        val errors = ArrayList<String>()
        val w = widget("widget {\n meta { owl: 21 }\n state startT = 0\n onTap: { startT = time }\n Text { text: startT } }", errors)
        w.startClock(System.nanoTime() - 5_000_000_000L)
        w.time = 1.0
        w.program.onTap!!.run(w.root, emptyList())
        val tapped = (w.read(0) as Num).v
        assertTrue("tap read $tapped", tapped >= 5.0)
        w.time = 4.0
        assertTrue(w.time() >= tapped)
        assertTrue(errors.isEmpty())
    }

    @Test fun onlyAWallpaperStandsStillAtNoFrames() {
        val body = "state saver = false\n fps: saver ? 0 : 20\n Text { text: time } }"
        val wallpaper = widget("wallpaper \"w\" {\n meta { owl: 32 }\n $body", ArrayList())
        val tile = widget("widget {\n meta { owl: 32 }\n $body", ArrayList())
        assertEquals(20.0, wallpaper.frameRate(), 0.0)
        assertFalse(wallpaper.standsStill)
        wallpaper.write(0, bool(true))
        tile.write(0, bool(true))
        assertTrue(wallpaper.standsStill)
        assertEquals(1.0, tile.frameRate(), 0.0)
        assertFalse(tile.standsStill)
    }

    @Test fun aWallpaperLearnsOnlyWhetherMusicPlays() {
        val media = Obj(mapOf("available" to bool(true), "playing" to bool(true), "title" to Str("a song"), "artist" to Str("a singer"), "app" to Str("a player")))
        assertEquals(Obj(mapOf("available" to bool(true), "playing" to bool(true))), onlyWhetherPlaying(media))
        assertEquals(Obj(emptyMap()), onlyWhetherPlaying(Null))
    }

    @Test fun aHeldClockLendsNoTime() {
        val w = widget("widget {\n meta { owl: 21 }\n state t = 0\n onTap: { t = time }\n Text { text: t } }", ArrayList())
        w.startClock(System.nanoTime() - 5_000_000_000L)
        w.time = 1.0
        w.holdClock()
        w.program.onTap!!.run(w.root, emptyList())
        assertEquals(1.0, (w.read(0) as Num).v, 0.0)
    }

    @Test fun everyFrameReadsTheFramesTime() {
        val errors = ArrayList<String>()
        val w = widget("widget {\n meta { owl: 21 }\n state t = 0\n every frame { t = time }\n Text { text: t } }", errors)
        w.startClock(System.nanoTime() - 5_000_000_000L)
        w.time = 1.0
        w.frame(1.0 / 60)
        assertEquals(1.0, (w.read(0) as Num).v, 0.0)
        assertTrue(errors.isEmpty())
    }
}
