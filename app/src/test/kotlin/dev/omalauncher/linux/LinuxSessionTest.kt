package dev.omalauncher.linux

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

class LinuxSessionTest {
    private val events: MutableList<String> = Collections.synchronizedList(mutableListOf())

    private inner class Setup(
        override var wanted: Boolean = true,
        override var isInstalled: Boolean = true,
        var installs: Boolean = true,
        val gate: CompletableDeferred<Unit>? = null,
    ) : LinuxSetup {
        override suspend fun run() {
            events += "run"
            gate?.await()
            isInstalled = wanted && installs
        }

        override suspend fun install(picked: List<Agent>) {
            wanted = true
            run()
        }

        override suspend fun remove() {
            events += "delete"
            wanted = false
            isInstalled = false
        }

        override fun cancel() = !isInstalled

        override fun installedWhileStopped() = wanted
    }

    private inner class Guest : GuestProcesses {
        override var stopped = false

        override fun prepare() {
            events += "prepare"
        }

        override fun stop() {
            stopped = true
            events += "stop guest"
        }

        override fun killAll() {
            events += "kill"
        }
    }

    private inner class Services : GuestServices {
        lateinit var session: LinuxSession

        override suspend fun beforeRunning() {
            events += "before running=${session.running}"
        }

        override suspend fun running() {
            events += "up running=${session.running}"
        }

        override fun notRunning(removing: Boolean) {
            events += "down running=${session.running} removing=$removing"
        }

        override suspend fun removed() {
            events += "removed"
        }
    }

    private val guest = Guest()

    private fun CoroutineScope.session(
        setup: Setup,
        wasStopped: Boolean = false,
    ): LinuxSession {
        val services = Services()
        return LinuxSession(setup, guest, services, this, wasStopped, { events += "save stopped=$it" }, { events += "service=$it" })
            .also { services.session = it }
    }

    private fun take(): List<String> = events.toList().also { events.clear() }

    @Test
    fun startsServicesAroundTheRunningFlag() {
        runBlocking { session(Setup()).resume() }
        assertEquals(listOf("service=true", "prepare", "run", "before running=false", "up running=true"), take())
    }

    @Test
    fun aFailedSetupLeavesNothingRunning() {
        runBlocking { session(Setup(isInstalled = false, installs = false)).resume() }
        assertEquals(listOf("service=true", "prepare", "run", "service=false"), take())
    }

    @Test
    fun withoutLinuxOnlyTheSetupIsAsked() {
        runBlocking { session(Setup(wanted = false, isInstalled = false)).resume() }
        assertEquals(listOf("run"), take())
    }

    @Test
    fun staysStoppedAcrossARestart() {
        runBlocking {
            val session = session(Setup(), wasStopped = true)
            session.resume()
            assertTrue(session.stopped)
            assertFalse(session.running)
        }
        assertTrue(guest.stopped)
        assertEquals(emptyList<String>(), take())
    }

    @Test
    fun stopsAndStartsAgainWithoutPreparingTwice() {
        lateinit var session: LinuxSession
        runBlocking {
            session = session(Setup())
            session.resume()
            session.stop()
            session.start()
        }
        assertTrue(session.running)
        assertFalse(session.stopped)
        assertFalse(guest.stopped)
        assertEquals(
            listOf(
                "service=true", "save stopped=true", "save stopped=false", "prepare", "run", "before running=false", "up running=true",
                "down running=false removing=false", "stop guest", "service=false",
                "service=true", "run", "before running=false", "up running=true",
            ).sorted(),
            events.sorted(),
        )
        assertTrue(events.indexOf("stop guest") < events.lastIndexOf("run"))
    }

    @Test
    fun removesInOrderAndForgetsItWasStopped() {
        val setup = Setup()
        lateinit var session: LinuxSession
        runBlocking {
            session = session(setup, wasStopped = true)
            session.resume()
            session.remove()
        }
        assertFalse(session.stopped)
        assertFalse(guest.stopped)
        assertEquals(
            listOf("down running=false removing=true", "kill", "delete", "removed", "service=false", "save stopped=false"),
            take(),
        )
    }

    @Test
    fun cancelKillsTheGuestAndDeletesTheRest() {
        lateinit var session: LinuxSession
        runBlocking {
            session = session(Setup(wanted = false, isInstalled = false, gate = CompletableDeferred()))
            session.install(emptyList())
            while ("run" !in events) yield()
            session.cancel()
        }
        assertFalse(session.running)
        assertEquals(listOf("service=true", "prepare", "run", "kill", "delete", "service=false"), take())
    }

    @Test
    fun retryAndRemoveAreIgnoredWhileBusy() {
        val gate = CompletableDeferred<Unit>()
        runBlocking {
            val session = session(Setup(gate = gate))
            session.resume()
            while ("run" !in events) yield()
            session.retry()
            session.remove()
            gate.complete(Unit)
        }
        assertEquals(1, events.count { it == "run" })
        assertFalse("delete" in events)
    }
}
