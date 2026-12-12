package dev.omalauncher.widgets.runtime

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import dev.omalauncher.system.changeObserver
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class Wifi(
    private val context: Context,
) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val wifi = context.getSystemService(WifiManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    fun value(): Value {
        val caps =
            connectivity?.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }?.takeIf {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            }
        return wifiValue(radioOn(), caps != null, caps?.signalStrength, ::bars)
    }

    private fun radioOn() =
        runCatching { Settings.Global.getInt(context.contentResolver, WIFI_ON) }.getOrNull().let { it == 1 || it == 2 }

    @Suppress("DEPRECATION")
    private fun bars(rssi: Int): Int? =
        runCatching {
            val manager = wifi ?: return null
            if (Build.VERSION.SDK_INT >= 30) manager.calculateSignalLevel(rssi) else WifiManager.calculateSignalLevel(rssi, WIFI_LEVELS)
        }.getOrNull()

    fun updates(): Flow<Value> =
        callbackFlow {
            val callback =
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        trySend(Unit)
                    }

                    override fun onLost(network: Network) {
                        trySend(Unit)
                    }

                    override fun onCapabilitiesChanged(
                        network: Network,
                        caps: NetworkCapabilities,
                    ) {
                        trySend(Unit)
                    }
                }
            connectivity?.registerDefaultNetworkCallback(callback)
            val observer = changeObserver(main) { trySend(Unit) }
            context.contentResolver.registerContentObserver(Settings.Global.getUriFor(WIFI_ON), false, observer)
            trySend(Unit)
            awaitClose {
                connectivity?.unregisterNetworkCallback(callback)
                context.contentResolver.unregisterContentObserver(observer)
            }
        }.conflate()
            .map { value() }
            .distinctUntilChanged()

    private companion object {
        const val WIFI_ON = "wifi_on"
        const val WIFI_LEVELS = 5
    }
}

internal const val NO_RSSI = -127

internal fun wifiValue(
    enabled: Boolean,
    connected: Boolean,
    rssi: Int?,
    bars: (Int) -> Int?,
): Value {
    val dBm = rssi?.takeIf { it != NO_RSSI && it != Int.MIN_VALUE }
    return Obj(
        mapOf(
            "enabled" to bool(enabled),
            "connected" to bool(connected),
            "signal" to (dBm?.let { bars(it) }?.let { Num(it.toDouble()) } ?: Null),
            "rssi" to (dBm?.let { Num(it.toDouble()) } ?: Null),
        ),
    )
}
