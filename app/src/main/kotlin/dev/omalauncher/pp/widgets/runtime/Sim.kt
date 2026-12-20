package dev.omalauncher.pp.widgets.runtime

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import dev.omalauncher.pp.system.changeObserver
import dev.omalauncher.pp.widgets.lang.Null
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Str
import dev.omalauncher.pp.widgets.lang.Value
import dev.omalauncher.pp.widgets.lang.bool
import dev.omalauncher.pp.system.changeObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Android needs the phone permission for the network type (LTE, 5G) and which SIM takes calls. */
class Sim(
    private val context: Context,
) {
    private val telephony: TelephonyManager? =
        context.takeIf { it.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) }?.getSystemService(TelephonyManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var signal: Int? = null

    fun value(): Value {
        val t = telephony
        val present = t != null && t.simState == TelephonyManager.SIM_STATE_READY
        val carrier = if (t != null && present) t.networkOperatorName.ifBlank { t.simOperatorName }.takeIf { it.isNotBlank() } else null
        val level = if (t != null && present) signal ?: runCatching { t.signalStrength?.level }.getOrNull() else null
        val data = if (present) mobileData() else null
        return Obj(
            mapOf(
                "available" to bool(t != null),
                "present" to bool(present),
                // Another network's name while roaming.
                "carrier" to (carrier?.let(::Str) ?: Null),
                "signal" to (level?.let { Num(it.toDouble()) } ?: Null),
                "data" to (data?.let(::bool) ?: Null),
                "roaming" to bool(t != null && present && runCatching { t.isNetworkRoaming }.getOrDefault(false)),
            ),
        )
    }

    /** Android's mobile data switch writes it; some phones don't let an app read it. */
    private fun mobileData(): Boolean? = runCatching { Settings.Global.getInt(context.contentResolver, MOBILE_DATA) == 1 }.getOrNull()

    fun updates(): Flow<Value> {
        val t = telephony ?: return callbackFlow<Unit> { trySend(Unit); awaitClose() }.map { value() }
        return callbackFlow {
            val onSignal: (SignalStrength) -> Unit = {
                signal = it.level
                trySend(Unit)
            }
            val unregister: () -> Unit =
                if (Build.VERSION.SDK_INT >= 31) {
                    val callback =
                        object : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener, TelephonyCallback.ServiceStateListener {
                            override fun onSignalStrengthsChanged(s: SignalStrength) = onSignal(s)

                            override fun onServiceStateChanged(s: ServiceState) {
                                trySend(Unit)
                            }
                        }
                    t.registerTelephonyCallback(context.mainExecutor, callback)
                    ({ t.unregisterTelephonyCallback(callback) })
                } else {
                    @Suppress("DEPRECATION")
                    val listener =
                        object : PhoneStateListener() {
                            @Deprecated("Deprecated in Java")
                            override fun onSignalStrengthsChanged(s: SignalStrength) = onSignal(s)

                            @Deprecated("Deprecated in Java")
                            override fun onServiceStateChanged(s: ServiceState?) {
                                trySend(Unit)
                            }
                        }
                    @Suppress("DEPRECATION")
                    t.listen(listener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or PhoneStateListener.LISTEN_SERVICE_STATE)
                    @Suppress("DEPRECATION")
                    ({ t.listen(listener, PhoneStateListener.LISTEN_NONE) })
                }
            val observer = changeObserver(main) { trySend(Unit) }
            context.contentResolver.registerContentObserver(Settings.Global.getUriFor(MOBILE_DATA), true, observer)
            trySend(Unit)
            awaitClose {
                unregister()
                context.contentResolver.unregisterContentObserver(observer)
            }
        }.conflate().map { withContext(Dispatchers.IO) { value() } }.distinctUntilChanged()
    }

    private companion object {
        /** Settings.Global.MOBILE_DATA, which Android keeps hidden; with several SIMs, the default one's. */
        const val MOBILE_DATA = "mobile_data"
    }
}
