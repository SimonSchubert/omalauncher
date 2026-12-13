package dev.omalauncher.linux

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.omalauncher.linux.LinuxApp
import dev.omalauncher.linux.Proot
import dev.omalauncher.linux.loadLinuxApps
import dev.omalauncher.linux.resolveLinuxIcon
import dev.omalauncher.ui.bitmapMask
import dev.omalauncher.ui.decodeIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LinuxAppCatalog(
    private val context: Context,
    private val proot: Proot,
) {
    val apps = mutableStateListOf<LinuxApp>()

    val icons = mutableStateMapOf<String, ImageBitmap>()

    val masks = mutableStateMapOf<String, ImageBitmap>()

    var removals by mutableStateOf(emptyMap<String, AppRemoval>())
        private set

    private val appRemovals = AppRemovals(proot.rootfs, proot.applications)

    private val iconNames = HashMap<String, String>()

    var listed by mutableStateOf(false)

    private val refreshing = Mutex()

    suspend fun refresh() = refreshing.withLock { rescan() }

    private suspend fun rescan() {
        val (loaded, removable) =
            withContext(Dispatchers.IO) {
                val found = loadLinuxApps(proot.rootfs, proot.applications)
                found to appRemovals.of(found)
            }
        removals = removable
        if (loaded != apps.toList()) {
            apps.clear()
            apps += loaded
        }
        listed = true
        val ids = loaded.mapTo(HashSet()) { it.id }
        // An entry can change its Icon= under the same id: on a fresh install, pacman's micro.desktop
        // shows up before the launcher's Editor entry replaces it.
        for (app in loaded) {
            if (iconNames[app.id].let { it != null && it != app.icon }) {
                icons -= app.id
                masks -= app.id
                iconNames -= app.id
            }
        }
        icons.keys.retainAll(ids)
        masks.keys.retainAll(ids)
        iconNames.keys.retainAll(ids)
        val missing = loaded.filter { it.icon != null && it.id !in icons }
        if (missing.isEmpty()) return
        val size = (52 * context.resources.displayMetrics.density).toInt()
        for (app in missing) {
            val decoded =
                withContext(Dispatchers.IO) {
                    resolveLinuxIcon(proot.rootfs, app.icon!!)?.let { decodeIcon(it, size) }?.let { it.asImageBitmap() to bitmapMask(it).asImageBitmap() }
                } ?: continue
            icons[app.id] = decoded.first
            masks[app.id] = decoded.second
            iconNames[app.id] = app.icon!!
        }
    }

    fun clear() {
        apps.clear()
        removals = emptyMap()
        icons.clear()
        masks.clear()
        iconNames.clear()
    }
}
