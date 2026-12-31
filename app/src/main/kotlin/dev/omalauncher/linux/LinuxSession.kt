package dev.omalauncher.linux

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

interface LinuxSetup {
    val wanted: Boolean
    val isInstalled: Boolean

    suspend fun run()

    suspend fun install(picked: List<Agent>)

    suspend fun remove()

    fun cancel(): Boolean

    fun installedWhileStopped(): Boolean
}

interface GuestProcesses {
    var stopped: Boolean

    fun prepare()

    fun stop()

    fun killAll()
}

interface GuestServices {
    suspend fun beforeRunning()

    suspend fun running()

    fun notRunning(removing: Boolean)

    suspend fun removed()
}

class LinuxSession(
    private val setup: LinuxSetup,
    private val guest: GuestProcesses,
    private val services: GuestServices,
    private val scope: CoroutineScope,
    wasStopped: Boolean,
    private val saveStopped: (Boolean) -> Unit,
    private val keepAlive: (Boolean) -> Unit,
) {
    var running by mutableStateOf(false)
        private set

    var stopped by mutableStateOf(wasStopped)
        private set

    private var job: Job? = null
    private var prepared = false

    init {
        guest.stopped = wasStopped
    }

    suspend fun resume() {
        when {
            !setup.wanted -> setup.run()
            stopped && setup.installedWhileStopped() -> Unit
            else -> {
                if (stopped) {
                    markStopped(false)
                    guest.stopped = false
                }
                launchUnlessBusy { setup.run() }
            }
        }
    }

    fun install(agents: List<Agent>) = launchUnlessBusy { setup.install(agents) }

    fun retry() = if (stopped) start() else launchUnlessBusy { setup.run() }

    fun cancel() {
        val install = job
        if (!setup.cancel()) return
        job =
            scope.launch {
                install?.cancel()
                withContext(Dispatchers.IO) { guest.killAll() }
                install?.join()
                setup.remove()
                keepAlive(false)
            }
    }

    fun stop() {
        if (stopped || !setup.isInstalled) return
        markStopped(true)
        val before = job
        job =
            scope.launch {
                before?.join()
                takeDown(removing = false)
                withContext(Dispatchers.IO) { guest.stop() }
                keepAlive(false)
            }
    }

    fun start() {
        if (!stopped) return
        markStopped(false)
        val before = job
        job =
            scope.launch {
                before?.join()
                guest.stopped = false
                bringUp { setup.run() }
            }
    }

    fun remove() {
        if (!setup.isInstalled || job?.isActive == true) return
        job =
            scope.launch {
                takeDown(removing = true)
                withContext(Dispatchers.IO) { guest.killAll() }
                setup.remove()
                services.removed()
                keepAlive(false)
                markStopped(false)
                guest.stopped = false
            }
    }

    private fun launchUnlessBusy(work: suspend () -> Unit) {
        if (job?.isActive == true) return
        job = scope.launch { bringUp(work) }
    }

    private suspend fun bringUp(work: suspend () -> Unit) {
        keepAlive(true)
        withContext(Dispatchers.IO) {
            if (!prepared) {
                guest.prepare()
                prepared = true
            }
        }
        work()
        if (!setup.isInstalled) return keepAlive(false)
        if (running) return
        services.beforeRunning()
        running = true
        services.running()
    }

    private fun takeDown(removing: Boolean) {
        running = false
        services.notRunning(removing)
    }

    private fun markStopped(value: Boolean) {
        stopped = value
        saveStopped(value)
    }
}
