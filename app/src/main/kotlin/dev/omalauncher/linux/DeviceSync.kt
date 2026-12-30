package dev.omalauncher.linux

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.system.registerNotExported
import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.Policy
import dev.omalauncher.upgrade.writeAtomically
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import kotlin.concurrent.thread

private const val TAG = "devicesync"

private const val RESOLVE_TIMEOUT_MS = 10_000L

/**
 * omalauncher-sync (assets/omalauncher-sync.sh) is the same file as the Omarchy plugin's script. Android's NSD finds
 * devices on the network for it (the guest can't run avahi), in /run/user/0/omalauncher-devices.
 */
class DeviceSync(
    private val context: Context,
    private val proot: Proot,
    private val ownId: () -> String,
    private val paused: () -> Boolean,
    private val scope: CoroutineScope,
) {
    data class Device(
        val id: String,
        val name: String,
        val sync: JSONObject? = null,
    )

    var devices by mutableStateOf<List<Device>>(emptyList())
        private set

    var showCode by mutableStateOf(false)

    private val stateDir get() = File(proot.rootfs, "root/.local/state/omalauncher/sync")
    private val phonesDir get() = File(stateDir, "phones")

    fun managed(): List<Managed> =
        listOf(Managed.asset(context, SCRIPT, File(proot.rootfs, "usr/local/bin/$COMMAND"), Policy.Owned, executable = true))

    @Volatile
    private var linux = false

    fun linuxChanged(up: Boolean) {
        linux = up
        reload()
    }

    @MainThread
    fun reload() {
        val list =
            phonesDir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
                runCatching { JSONObject(f.readText()).let { Device(it.getString("id"), it.optString("name", "device"), devices.firstOrNull { d -> d.id == it.getString("id") }?.sync) } }.getOrNull()
            }.sortedBy { it.name }
        devices = list
        update()
        if (linux && !paused()) for (d in list) scope.launch { loadSync(d.id) }
    }

    @MainThread
    fun pauseChanged() = reload()

    suspend fun loadSync(
        id: String,
        vararg change: String,
    ) {
        val out = command("--device=${shellQuote(id)} sync " + change.joinToString(" ") { shellQuote(it) }) ?: return
        val json = lastObject(out) ?: return
        devices = devices.map { if (it.id == id) it.copy(sync = json) else it }
    }

    fun setSync(
        id: String,
        what: String,
        on: Boolean,
    ) {
        scope.launch { loadSync(id, what, if (on) "on" else "off") }
    }

    fun setWidget(
        id: String,
        file: String,
        on: Boolean,
    ) {
        scope.launch { loadSync(id, "widget", file, if (on) "on" else "off") }
    }

    fun disconnect(id: String) {
        scope.launch {
            command("disconnect ${shellQuote(id)}")
            reload()
        }
    }

    data class Invite(
        val link: String,
        val code: String,
    )

    suspend fun invite(): Invite? {
        // The launcher draws the code: Linux may not have qrencode.
        val out = command("invite") ?: return null
        val json = lastObject(out) ?: return null
        return runCatching { Invite(json.getString("link"), json.getString("code")) }.getOrNull()
    }

    private var waiting: Process? = null

    suspend fun await(): String? {
        discovering("wait", true)
        try {
            val result =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val p = proot.process(env("wait")).start()
                        waiting = p
                        val text = p.inputStream.bufferedReader().readText()
                        if (p.waitFor() == 0) text.lineSequence().firstOrNull { it.startsWith("Connected ") }?.removePrefix("Connected ") else null
                    }.getOrNull()
                }
            reload()
            return result
        } finally {
            waiting = null
            discovering("wait", false)
        }
    }

    fun cancel() {
        waiting?.let { p -> thread(isDaemon = true) { killTree(p) } }
    }

    private var follower: Process? = null
    private var supervisor: Thread? = null

    @Volatile
    private var wanted = false

    /**
     * Devices are looked for on the network only while the screen is on: Android hardly hears them with it off anyway, and
     * the follower tries each where it was last.
     */
    @Volatile
    private var screenOn = true
    private var screenReceiver: BroadcastReceiver? = null

    private fun update() {
        wanted = linux && !paused() && devices.isNotEmpty()
        screenOn = context.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        watchScreen(wanted)
        discovering("follow", wanted && screenOn)
        if (wanted && supervisor == null) {
            supervisor = thread(name = "device-sync", isDaemon = true) { supervise() }
        } else if (!wanted) {
            follower?.let { p -> thread(isDaemon = true) { killTree(p) } }
        }
    }

    private fun supervise() {
        var backoff = 5_000L
        while (true) {
            if (!wanted) {
                Thread.sleep(1000)
                continue
            }
            val code =
                runCatching {
                    val p = proot.process(env("follow")).start()
                    follower = p
                    p.inputStream.bufferedReader().forEachLine { Log.i(TAG, it) }
                    p.waitFor()
                }.getOrElse { -1 }
            follower = null
            if (!wanted) continue
            Log.w(TAG, "follower exited $code; again in ${backoff / 1000} s")
            Thread.sleep(backoff)
            backoff = (backoff * 2).coerceAtMost(60_000L)
        }
    }

    private fun watchScreen(on: Boolean) {
        scope.launch {
            if (on && screenReceiver == null) {
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                }
                screenReceiver =
                    context.registerNotExported(filter) { intent ->
                        screenOn = intent.action == Intent.ACTION_SCREEN_ON
                        discovering("follow", wanted && screenOn)
                    }
            } else if (!on) {
                screenReceiver?.let { runCatching { context.unregisterReceiver(it) } }
                screenReceiver = null
            }
        }
    }

    private val found = LinkedHashMap<String, String>()
    private var discovery: NsdManager.DiscoveryListener? = null
    private val discoveryUsers = HashSet<String>()

    private fun discovering(
        who: String,
        on: Boolean,
    ) {
        scope.launch {
            val nsd = context.getSystemService(NsdManager::class.java) ?: return@launch
            if (on) discoveryUsers += who else discoveryUsers -= who
            if (discoveryUsers.isNotEmpty() && discovery == null) {
                val listener =
                    object : NsdManager.DiscoveryListener {
                        override fun onServiceFound(info: NsdServiceInfo) {
                            scope.launch {
                                unresolved += info
                                resolveOneAtATime(nsd)
                            }
                        }

                        override fun onServiceLost(info: NsdServiceInfo) {
                            scope.launch {
                                found.remove(info.serviceName)
                                writeFound()
                            }
                        }

                        override fun onDiscoveryStarted(type: String) = Unit

                        override fun onDiscoveryStopped(type: String) = Unit

                        override fun onStartDiscoveryFailed(
                            type: String,
                            error: Int,
                        ) {
                            Log.w(TAG, "discovery failed: $error")
                        }

                        override fun onStopDiscoveryFailed(
                            type: String,
                            error: Int,
                        ) = Unit
                    }
                discovery = listener
                runCatching { nsd.discoverServices(ComputerLink.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { Log.w(TAG, "no discovery", it) }
            } else if (discoveryUsers.isEmpty() && discovery != null) {
                discovery?.let { runCatching { nsd.stopServiceDiscovery(it) } }
                discovery = null
                unresolved.clear()
                resolving?.cancel()
                resolving = null
            }
        }
    }

    private val unresolved = ArrayDeque<NsdServiceInfo>()
    private var resolving: Job? = null

    private fun resolveOneAtATime(nsd: NsdManager) {
        if (resolving?.isActive == true) return
        resolving =
            scope.launch {
                while (true) {
                    val info = unresolved.removeFirstOrNull() ?: break
                    val answered = CompletableDeferred<Unit>()
                    if (resolve(nsd, info) { answered.complete(Unit) }) withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { answered.await() }
                }
            }
    }

    @Suppress("DEPRECATION")
    private fun resolve(
        nsd: NsdManager,
        info: NsdServiceInfo,
        done: () -> Unit,
    ): Boolean =
        runCatching {
            nsd.resolveService(
                info,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(
                        info: NsdServiceInfo,
                        error: Int,
                    ) = done()

                    override fun onServiceResolved(info: NsdServiceInfo) {
                        done()
                        val id = info.attributes["id"]?.let { String(it) }?.takeIf { it.all(Char::isLetterOrDigit) } ?: return
                        if (id == ownId()) return
                        // IPv4: what ssh is given as it is; a link-local IPv6 address would need its interface.
                        val host = (info.host as? Inet4Address)?.hostAddress ?: return
                        scope.launch {
                            found[info.serviceName] = "$host ${info.port} $id"
                            writeFound()
                        }
                    }
                },
            )
        }.isSuccess

    private fun writeFound() {
        val text = found.values.joinToString("") { "$it\n" }
        runCatching { writeAtomically(File(proot.runtimeDir, "omalauncher-devices"), text.toByteArray()) }
    }

    private fun env(args: String) =
        "OMALAUNCHER_SYNC_HOST=omalauncher OMALAUNCHER_SYNC_NAME=${shellQuote(phoneName())} exec $COMMAND $args"

    private suspend fun command(args: String): String? =
        withContext(Dispatchers.IO) {
            if (!linux || paused()) return@withContext null
            runCatching {
                val out = StringBuilder()
                val code = proot.run(env(args)) { out.append(it).append('\n') }
                if (code == 0) out.toString() else null.also { Log.w(TAG, "$args: exit $code: $out") }
            }.getOrNull()
        }

    companion object {
        const val COMMAND = "omalauncher-sync"
        private const val SCRIPT = "$COMMAND.sh"

        fun lastObject(out: String): JSONObject? =
            out.lineSequence().mapNotNull { runCatching { JSONObject(it) }.getOrNull() }.lastOrNull()
                ?: runCatching { JSONObject(out.substring(out.indexOf('{'), out.lastIndexOf('}') + 1)) }.getOrNull()

        fun phoneName() = Build.MODEL.orEmpty().ifEmpty { "device" }

        fun widgetsOf(sync: JSONObject?): List<String> = sync?.optJSONArray("widgets")?.let { a -> (0 until a.length()).map(a::getString) }.orEmpty()
    }
}
