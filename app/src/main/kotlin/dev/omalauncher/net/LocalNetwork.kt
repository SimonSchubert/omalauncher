package dev.omalauncher.net

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.annotation.WorkerThread
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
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

    fun isLocal(url: String): Boolean {
        val host = runCatching { URI(url).host?.removeSurrounding("[", "]") }.getOrNull() ?: return false
        return runCatching { InetAddress.getAllByName(host) }.getOrNull().orEmpty().any {
            it.isSiteLocalAddress || it.isLinkLocalAddress || (it is Inet6Address && (it.address[0].toInt() and 0xfe) == 0xfc)
        }
    }
}
