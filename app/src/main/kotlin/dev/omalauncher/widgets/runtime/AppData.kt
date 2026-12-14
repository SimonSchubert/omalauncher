package dev.omalauncher.widgets.runtime

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import dev.omalauncher.system.changeObserver
import dev.omalauncher.system.registerNotExported
import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What another Android app shares with launchers, for widgets: `source x = android.app("com.example.app")`. The app
 * offers a provider at `<package>.omalauncher` whose call("read") answers with its own JSON, once its user has allowed
 * this launcher there; see docs/APP_DATA.md. Read while a widget showing it is on screen, again when the app says its
 * data changed, when it's installed, updated or removed, and every few minutes in case it didn't say.
 */
class AppData(
    private val context: Context,
) {
    /** android.app(pkg): {installed, shares, status, data, updated, allow, name}, as [answer] makes it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun updates(pkg: String): Flow<Value> =
        changes(pkg).mapLatest {
            // A provider call is a binder call into another app, which may have to start first: never on the UI thread.
            withContext(Dispatchers.IO) { read(pkg) }
        }.distinctUntilChanged()

    private fun changes(pkg: String): Flow<Unit> =
        callbackFlow {
            val resolver = context.contentResolver
            val observer = changeObserver(Handler(Looper.getMainLooper())) { trySend(Unit) }
            var watching = false

            // Android refuses an observer for an authority no installed app has: tried again as the app comes.
            fun watch() {
                if (!watching) watching = runCatching { resolver.registerContentObserver(uri(pkg), true, observer) }.isSuccess
            }
            watch()
            val packages =
                IntentFilter().apply {
                    addAction(Intent.ACTION_PACKAGE_ADDED)
                    addAction(Intent.ACTION_PACKAGE_REPLACED)
                    addAction(Intent.ACTION_PACKAGE_REMOVED)
                    addDataScheme("package")
                }
            val receiver =
                context.registerNotExported(packages) {
                    if (it.data?.schemeSpecificPart == pkg) {
                        watch()
                        trySend(Unit)
                    }
                }
            trySend(Unit)
            val timer =
                launch {
                    while (true) {
                        delay(EVERY_MS)
                        watch()
                        trySend(Unit)
                    }
                }
            awaitClose {
                timer.cancel()
                if (watching) resolver.unregisterContentObserver(observer)
                context.unregisterReceiver(receiver)
            }
        }.conflate()

    /** Asks [pkg]'s provider once. Any thread but the main one. */
    private fun read(pkg: String): Value {
        val pm = context.packageManager
        val info =
            try {
                pm.getApplicationInfo(pkg, 0)
            } catch (_: PackageManager.NameNotFoundException) {
                return answer(installed = false)
            }
        val name = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(pkg)
        val authority = authority(pkg)
        // Only the app itself may answer for it: another app can't claim its authority, but check anyway.
        val provider = pm.resolveContentProvider(authority, 0)
        if (provider == null || provider.packageName != pkg || !provider.exported) return answer(installed = true, name = name)
        val out: Bundle? =
            try {
                // Unstable, so the app crashing mid-call doesn't take the launcher with it.
                context.contentResolver.acquireUnstableContentProviderClient(authority)?.use {
                    it.call(authority, "read", null, Bundle().apply { putInt("contract", CONTRACT) })
                }
            } catch (_: Exception) {
                return answer(installed = true, name = name, shares = true, status = "error")
            }
        if (out == null) return answer(installed = true, name = name, shares = true, status = "error")
        return answer(
            installed = true,
            name = name,
            shares = true,
            status = out.getString("status"),
            json = out.getString("json"),
            updated = if (out.containsKey("updated")) out.getLong("updated") else null,
            allow = out.getString("allow"),
        )
    }

    companion object {
        /** The contract version this launcher speaks; see docs/APP_DATA.md. */
        const val CONTRACT = 1

        /** The most JSON an app may share: more is an error rather than a slow widget. */
        const val MAX_JSON = 256 * 1024

        private const val EVERY_MS = 5 * 60_000L

        fun authority(pkg: String) = "$pkg.omalauncher"

        fun uri(pkg: String): Uri = Uri.parse("content://${authority(pkg)}/data")

        /**
         * The source's value from what the app answered: `status` is the app's ok, ask or locked, else missing (not
         * installed, or it shares nothing) or error (no answer, a status this launcher doesn't know, or JSON that
         * doesn't parse or is too big). `data` is the parsed JSON, only with ok; `updated` Unix seconds.
         */
        fun answer(
            installed: Boolean,
            name: String? = null,
            shares: Boolean = false,
            status: String? = null,
            json: String? = null,
            updated: Long? = null,
            allow: String? = null,
        ): Value {
            var said = if (!shares) "missing" else status?.takeIf { it in STATUSES } ?: "error"
            var data: Value = Null
            if (said == "ok") {
                data = json?.takeIf { it.length <= MAX_JSON }?.let { runCatching { Json.parse(it.trim()) }.getOrNull() } ?: Null
                if (data == Null) said = "error"
            }
            return Obj(
                mapOf(
                    "installed" to bool(installed),
                    "shares" to bool(shares),
                    "status" to Str(said),
                    "data" to data,
                    "updated" to (updated?.let { Num((it / 1000).toDouble()) } ?: Null),
                    "allow" to (allow?.takeIf { shares && it.isNotBlank() }?.let(::Str) ?: Null),
                    "name" to (name?.let(::Str) ?: Null),
                ),
            )
        }

        private val STATUSES = setOf("ok", "ask", "locked")
    }
}
