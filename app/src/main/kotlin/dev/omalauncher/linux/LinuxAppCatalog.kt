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
import dev.omalauncher.graphics.bitmapMask
import dev.omalauncher.graphics.decodeIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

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

    private val iconFiles = HashMap<String, File>()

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
        val files = withContext(Dispatchers.IO) { loaded.mapNotNull { app -> iconFile(proot.rootfs, app)?.let { app.id to it } }.toMap() }
        for (id in iconFiles.filter { (id, file) -> files[id] != file }.keys) {
            icons -= id
            masks -= id
            iconFiles -= id
        }
        icons.keys.retainAll(ids)
        masks.keys.retainAll(ids)
        val size = (52 * context.resources.displayMetrics.density).toInt()
        for ((id, file) in files) {
            if (id in icons) continue
            val (icon, mask) =
                withContext(Dispatchers.IO) {
                    decodeIcon(file, size)?.let { it.asImageBitmap() to bitmapMask(it).asImageBitmap() }
                } ?: continue
            icons[id] = icon
            masks[id] = mask
            iconFiles[id] = file
        }
    }

    fun clear() {
        apps.clear()
        removals = emptyMap()
        icons.clear()
        masks.clear()
        iconFiles.clear()
    }
}
