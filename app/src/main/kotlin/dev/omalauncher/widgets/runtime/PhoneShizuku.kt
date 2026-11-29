package dev.omalauncher.widgets.runtime

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.omalauncher.BuildConfig
import dev.omalauncher.R
import dev.omalauncher.shizuku.IShizukuShellService
import dev.omalauncher.shizuku.ShizukuShellService
import dev.omalauncher.widgets.lang.Bool
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Shizuku bridge, arbitrary Android `intent(...)` launching, and package `activities(pkg)` discovery for widgets
 * (owl 30). Normal exported intents launch directly via `startActivity` without needing Shizuku; non-exported
 * activities and privileged intents automatically fall back to Shizuku's `am start` once the user grants permission.
 */
class PhoneShizuku(
    private val context: Context,
) {
    var available by mutableStateOf(false)
        private set

    var running by mutableStateOf(false)
        private set

    var granted by mutableStateOf(false)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var shellService: IShizukuShellService? = null

    @Volatile
    private var binding = false

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(context.packageName, ShizukuShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("shizuku_shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(
                name: ComponentName?,
                service: IBinder?,
            ) {
                binding = false
                shellService = IShizukuShellService.Stub.asInterface(service)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                binding = false
                shellService = null
            }
        }

    init {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky { recheck() }
            Shizuku.addBinderDeadListener {
                shellService = null
                binding = false
                recheck()
            }
            Shizuku.addRequestPermissionResultListener { code, result ->
                if (code == REQUEST_CODE) {
                    granted = result == PackageManager.PERMISSION_GRANTED
                    recheck()
                }
            }
        }
        recheck()
    }

    fun recheck() {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val installed =
            alive ||
                runCatching {
                    if (Build.VERSION.SDK_INT >= 33) {
                        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, PackageManager.PackageInfoFlags.of(0))
                    } else {
                        @Suppress("DEPRECATION")
                        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
                    }
                    true
                }.getOrDefault(false)
        val ok =
            alive &&
                runCatching { !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
                    .getOrDefault(false)
        available = installed
        running = alive
        granted = ok
        if (ok && shellService == null && !binding) ensureBound()
    }

    private fun ensureBound() {
        if (!granted || shellService != null || binding) return
        binding = true
        runCatching { Shizuku.bindUserService(userServiceArgs, connection) }
            .onFailure {
                binding = false
                Log.w(TAG, "bindUserService failed", it)
            }
    }

    /** shizuku("request") from a tap: asks Shizuku for permission when running, else opens Shizuku. */
    fun request() {
        recheck()
        if (!running) {
            open()
            return
        }
        if (granted) return
        runCatching {
            if (!Shizuku.isPreV11()) Shizuku.requestPermission(REQUEST_CODE)
        }.onFailure { open() }
    }

    /** shizuku("open"): opens the Shizuku manager app, or its Play Store page if not installed. */
    fun open() {
        val launch = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        if (launch != null) {
            runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        val uri = Uri.parse("market://details?id=$SHIZUKU_PACKAGE")
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** android.shizuku: {available, running, granted}. */
    fun updates(): Flow<Value> =
        snapshotFlow {
            Obj(
                mapOf(
                    "available" to bool(available),
                    "running" to bool(running),
                    "granted" to bool(granted),
                ),
            )
        }.onStart { recheck() }.distinctUntilChanged()

    /** activities(pkg): all Activity classes declared in [pkg]'s manifest, each {name, label, exported}. */
    fun activities(pkg: String): Value {
        if (pkg.isBlank()) return Lst(emptyList())
        val pm = context.packageManager
        val info =
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES)
                }
            }.getOrNull() ?: return Lst(emptyList())
        val list =
            info.activities.orEmpty()
                .sortedWith(compareByDescending<android.content.pm.ActivityInfo> { it.exported }.thenBy { it.name.substringAfterLast('.') })
                .map { a ->
                    val label = runCatching { a.loadLabel(pm).toString() }.getOrDefault("").ifBlank { a.name.substringAfterLast('.') }
                    Obj(
                        mapOf(
                            "name" to Str(a.name),
                            "label" to Str(label),
                            "exported" to bool(a.exported),
                        ),
                    )
                }
        return Lst(list)
    }

    /**
     * intent({action, package, class, data, mime, extras, shizuku}):
     * launches any Android Intent, falling back to Shizuku `am start` for non-exported or privileged targets.
     */
    fun launchIntent(spec: Obj) {
        val m = spec.fields
        fun text(vararg keys: String): String =
            keys.firstNotNullOfOrNull { k ->
                when (val v = m[k]) {
                    null, Null -> null
                    else -> v.toString().trim().takeIf { it.isNotEmpty() }
                }
            }.orEmpty()

        val pkg = text("package", "pkg")
        val rawCls = text("class", "cls")
        val cls = expandClassName(pkg, rawCls)
        val data = text("data", "uri")
        val mime = text("mime", "type")
        val action = text("action").ifEmpty { if (data.isNotEmpty() || mime.isNotEmpty()) Intent.ACTION_VIEW else Intent.ACTION_MAIN }
        val extras = (m["extras"] as? Obj)?.fields.orEmpty()
        val forceShizuku = (m["shizuku"] as? Bool)?.v == true

        if (!forceShizuku) {
            val intent =
                Intent(action).apply {
                    if (pkg.isNotEmpty() && cls.isNotEmpty()) {
                        setClassName(pkg, cls)
                    } else if (pkg.isNotEmpty()) {
                        setPackage(pkg)
                    }
                    when {
                        data.isNotEmpty() && mime.isNotEmpty() -> setDataAndType(Uri.parse(data), mime)
                        data.isNotEmpty() -> setData(Uri.parse(data))
                        mime.isNotEmpty() -> setType(mime)
                    }
                    for ((k, v) in extras) {
                        when (v) {
                            is Str -> putExtra(k, v.v)
                            is Bool -> putExtra(k, v.v)
                            is Num -> if (v.v % 1.0 == 0.0) putExtra(k, v.v.toInt()) else putExtra(k, v.v.toFloat())
                            Null -> Unit
                            else -> putExtra(k, v.toString())
                        }
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            val direct = runCatching { context.startActivity(intent) }
            if (direct.isSuccess) return
            Log.w(TAG, "direct intent launch failed, checking Shizuku fallback", direct.exceptionOrNull())
        }

        recheck()
        if (!granted) {
            Toast.makeText(context, context.getString(R.string.shizuku_permission_needed), Toast.LENGTH_SHORT).show()
            return
        }
        val cmd = buildAmStart(action, pkg, cls, data, mime, extras)
        scope.launch {
            val ok =
                withContext(Dispatchers.IO) {
                    ensureBound()
                    var svc = shellService
                    var tries = 0
                    while (svc == null && tries++ < 15) {
                        kotlinx.coroutines.delay(50)
                        svc = shellService
                    }
                    if (svc == null) false else runCatching { svc.run(cmd.toTypedArray()) == 0 }.getOrDefault(false)
                }
            if (!ok) Toast.makeText(context, context.getString(R.string.shizuku_intent_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun expandClassName(
        pkg: String,
        cls: String,
    ): String =
        when {
            cls.isEmpty() -> ""
            cls.startsWith(".") && pkg.isNotEmpty() -> pkg + cls
            "." !in cls && pkg.isNotEmpty() -> "$pkg.$cls"
            else -> cls
        }

    private fun buildAmStart(
        action: String,
        pkg: String,
        cls: String,
        data: String,
        mime: String,
        extras: Map<String, Value>,
    ): List<String> {
        val cmd = mutableListOf("am", "start", "--activity-new-task")
        if (action.isNotEmpty()) {
            cmd += "-a"
            cmd += action
        }
        if (pkg.isNotEmpty() && cls.isNotEmpty()) {
            cmd += "-n"
            cmd += "$pkg/$cls"
        } else if (pkg.isNotEmpty()) {
            cmd += "-p"
            cmd += pkg
        }
        if (data.isNotEmpty()) {
            cmd += "-d"
            cmd += data
        }
        if (mime.isNotEmpty()) {
            cmd += "-t"
            cmd += mime
        }
        for ((k, v) in extras) {
            when (v) {
                is Str -> {
                    cmd += "-e"
                    cmd += k
                    cmd += v.v
                }
                is Bool -> {
                    cmd += "--ez"
                    cmd += k
                    cmd += v.v.toString()
                }
                is Num -> {
                    if (v.v % 1.0 == 0.0) {
                        cmd += "--ei"
                        cmd += k
                        cmd += v.v.toInt().toString()
                    } else {
                        cmd += "--ef"
                        cmd += k
                        cmd += v.v.toFloat().toString()
                    }
                }
                Null -> Unit
                else -> {
                    cmd += "-e"
                    cmd += k
                    cmd += v.toString()
                }
            }
        }
        return cmd
    }

    companion object {
        private const val TAG = "PhoneShizuku"
        private const val REQUEST_CODE = 0x5348
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    }
}
