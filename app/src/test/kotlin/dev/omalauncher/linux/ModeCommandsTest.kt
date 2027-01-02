package dev.omalauncher.linux

import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModeCommandsTest {
    private class FakePhone : PhoneSwitches {
        override var notificationAccess = true
        var listenerConnected = true
        var dnd = false
        var dndHeldByUser = false
        var flash = true
        var torchOn = false
        var cameraBusy = false
        var player = true
        val volumes = mutableMapOf("media" to 40.0, "ring" to 80.0)
        val done = ArrayList<String>()

        override suspend fun modes(): Value = Obj(mapOf("dnd" to bool(dnd), "torch" to bool(torchOn)))

        override suspend fun hasTorch() = flash

        override suspend fun torch(arg: Value) {
            done += "torch $arg"
            if (!cameraBusy) torchOn = arg.toString() != "off"
        }

        override suspend fun dnd(arg: Value): Boolean {
            if (!listenerConnected) return false
            done += "dnd $arg"
            dnd = arg.toString() != "off" || dndHeldByUser
            return true
        }

        override suspend fun volume(): Value = Obj(mapOf("level" to Num(volumes.getValue("media")), "ring" to Obj(mapOf("level" to Num(volumes.getValue("ring"))))))

        override suspend fun setVolume(
            arg: Value,
            stream: String,
        ) {
            done += "volume $arg $stream"
            (arg as? Num)?.let { volumes[stream] = it.v }
        }

        override suspend fun media(): Value =
            if (!player) {
                Obj(mapOf("available" to bool(true), "playing" to bool(false)))
            } else {
                Obj(
                    mapOf(
                        "available" to bool(true),
                        "playing" to bool(true),
                        "title" to Str("Song"),
                        "package" to Str("org.player"),
                        "art" to Str("media:art:1"),
                        "actions" to Lst(listOf(Obj(mapOf("id" to Str("like"), "title" to Str("Like"))))),
                    ),
                )
            }

        override suspend fun mediaControl(
            word: String,
            value: Value?,
        ) {
            done += "media $word${value?.let { " $it" }.orEmpty()}"
        }

        override suspend fun alarm(): Value = Obj(mapOf("set" to bool(false)))
    }

    private val phone = FakePhone()
    private val commands = ModeCommands(phone, sleep = {})

    private fun run(vararg words: String): String = runBlocking { commands.all.getValue(words[0])(words.drop(1)).text }

    @Test fun dndSwitchesAndSaysWhenItStays() {
        assertEquals("ok", run("dnd", "alarms"))
        assertEquals(listOf("dnd alarms"), phone.done)
        assertEquals("ok", run("dnd", "off"))
        phone.dnd = true
        phone.dndHeldByUser = true
        assertTrue(run("dnd", "off").startsWith("error: Do Not Disturb stays on"))
    }

    @Test fun dndNeedsNotificationAccess() {
        phone.notificationAccess = false
        assertTrue(run("dnd", "on").startsWith("denied: "))
        phone.notificationAccess = true
        phone.listenerConnected = false
        assertTrue(run("dnd", "on").startsWith("error: "))
        assertEquals(emptyList<String>(), phone.done)
    }

    @Test fun wrongWordsAreUsage() {
        for (words in listOf(listOf("dnd"), listOf("dnd", "toggle"), listOf("torch", "0"), listOf("torch", "101"), listOf("torch"), listOf("volume", "loud"), listOf("volume", "101"), listOf("volume", "10", "call"), listOf("media", "stop"), listOf("media", "seek"), listOf("media", "seek", "-1"), listOf("media", "speed", "0"), listOf("media", "play", "now"))) {
            assertTrue(words.toString(), run(*words.toTypedArray()).startsWith("usage: "))
        }
        assertEquals(emptyList<String>(), phone.done)
    }

    @Test fun torchTurnsOnAtALevelAndReportsARefusal() {
        assertEquals("ok", run("torch", "50"))
        assertEquals(listOf("torch 50"), phone.done)
        assertEquals("ok", run("torch", "off"))
        phone.cameraBusy = true
        assertTrue(run("torch", "on").startsWith("error: Android didn't switch the torch"))
        phone.flash = false
        assertEquals("error: this phone has no torch", run("torch", "on"))
    }

    @Test fun volumeSetsAStreamAndPrintsTheVolumes() {
        assertTrue(run("volume").startsWith("ok\n{\"level\":40"))
        assertTrue(run("volume", "30", "ring"), "\"ring\":{\"level\":30}" in run("volume", "30", "ring"))
        run("volume", "up")
        assertEquals(listOf("volume 30 ring", "volume 30 ring", "volume up media"), phone.done)
    }

    @Test fun mediaReadsWithoutWhatOnlyWidgetsUse() {
        val read = run("media")
        assertTrue(read, "\"title\":\"Song\"" in read && "art" !in read && "available" !in read)
        phone.player = false
        assertEquals("ok\n{\"playing\":false}", run("media"))
    }

    @Test fun mediaControlsThePlayer() {
        assertEquals("ok", run("media", "next"))
        assertEquals("ok", run("media", "seek", "90"))
        assertEquals("ok", run("media", "action", "like"))
        assertTrue(run("media", "action", "ban").startsWith("error: the player has no action ban; it has: like"))
        assertEquals(listOf("media next", "media seek 90", "media action like"), phone.done)
        phone.player = false
        assertTrue(run("media", "play").startsWith("error: no app has a player open"))
        phone.notificationAccess = false
        assertTrue(run("media").startsWith("denied: "))
    }
}
