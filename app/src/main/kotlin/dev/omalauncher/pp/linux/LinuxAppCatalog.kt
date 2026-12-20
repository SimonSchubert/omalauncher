package dev.omalauncher.pp.linux

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.omalauncher.pp.graphics.PixelIcons
import dev.omalauncher.pp.linux.LinuxApp
import dev.omalauncher.pp.linux.Proot
import dev.omalauncher.pp.linux.loadLinuxApps
import dev.omalauncher.pp.graphics.bitmapMask
import dev.omalauncher.pp.graphics.decodeIcon
import dev.omalauncher.pp.graphics.pixelTile
import dev.omalauncher.pp.theme.LauncherStyle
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

    private val pixelTiles = mutableStateMapOf<String, Pair<ImageBitmap, ImageBitmap>>()

    fun icon(
        id: String,
        mono: Boolean,
    ): ImageBitmap? {
        pixelTiles[id]?.takeIf { LauncherStyle.pixelIcons }?.let { (icon, mask) -> return if (mono) mask else icon }
        return if (mono) masks[id] else icons[id]
    }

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
        pixelTiles.keys.retainAll(ids)
        for (app in loaded) {
            val name = PIXEL_TILES[app.icon] ?: continue
            if (app.id !in pixelTiles) pixelTiles[app.id] = withContext(Dispatchers.IO) { pixelTile(name, size) }
        }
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

    private fun pixelTile(
        name: String,
        size: Int,
    ): Pair<ImageBitmap, ImageBitmap> {
        val tile = pixelTile(requireNotNull(PixelIcons.named(context, name)) { "pixel-icons.txt has no $name" }, size, TILE_PLATE, TILE_COLORS)
        return tile.asImageBitmap() to bitmapMask(tile).asImageBitmap()
    }

    fun clear() {
        pixelTiles.clear()
        apps.clear()
        removals = emptyMap()
        icons.clear()
        masks.clear()
        iconFiles.clear()
    }
}

private val PIXEL_TILES = listOf("files", "editor", "voice", "omaterminal").associate { bundledIcon(it) to "app-$it" }

private const val TILE_PLATE = 0xFF1A1B26.toInt()

private val TILE_COLORS = mapOf('m' to 0xFF7AA2F7.toInt(), 'k' to 0xFFBB9AF7.toInt())
