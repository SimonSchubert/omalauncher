package dev.omalauncher.net

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.annotation.WorkerThread
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL
import dev.omalauncher.system.hasPermission

/**
 * Android 17 keeps apps that target it off the local network (192.168.x, printers, Home Assistant, Cast)
 * until they hold ACCESS_LOCAL_NETWORK: TCP connections there time out, UDP fails with EPERM.
 */
object LocalNetwork {
    const val PERMISSION = Manifest.permission.ACCESS_LOCAL_NETWORK

    fun missing(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
            !context.hasPermission(PERMISSION)

    @WorkerThread
    fun hint(
        context: Context,
        url: String,
    ): String? {
        if (!missing(context)) return null
        return if (isLocal(url)) "Android keeps the launcher off the local network until it's allowed: settings, local network" else null
    }

    private val webSocketScheme = Regex("^ws(s?)://", RegexOption.IGNORE_CASE)

    private fun hostOf(url: String): String? =
        runCatching { URL(url.replaceFirst(webSocketScheme, "http$1://")).host }.getOrNull()?.removeSurrounding("[", "]")?.takeIf { it.isNotEmpty() }

    private fun addressesOf(host: String): List<InetAddress> = runCatching { InetAddress.getAllByName(host).asList() }.getOrNull().orEmpty()

    private val InetAddress.isLocalAddress: Boolean
        get() = isSiteLocalAddress || isLinkLocalAddress || (this is Inet6Address && (address[0].toInt() and 0xfe) == 0xfc)

    fun isLocal(url: String): Boolean = hostOf(url)?.let(::addressesOf).orEmpty().any { it.isLocalAddress }

    fun refuse(url: String): String? {
        val host = hostOf(url) ?: return null
        val addresses = addressesOf(host)
        if (addresses.any { it.isLoopbackAddress || it.isAnyLocalAddress }) return "$host is this device's own loopback address"
        if (addresses.any { it.isLocalAddress }) return "$host is on the local network, which widgets can't reach"
        return null
    }
}
