package dev.omalauncher.ui

import android.content.Context
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import dev.omalauncher.R
import dev.omalauncher.apps.AndroidAppCatalog
import dev.omalauncher.apps.androidAppKey
import dev.omalauncher.apps.androidShortcutKey
import dev.omalauncher.graphics.PixelIcons
import dev.omalauncher.graphics.bitmapMask
import dev.omalauncher.graphics.decodeImageIcon
import dev.omalauncher.graphics.decodeSvgIcon
import dev.omalauncher.graphics.pixelTile
import dev.omalauncher.linux.LinuxAppCatalog
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.widgets.Shortcut
import dev.omalauncher.widgets.WidgetEngine
import dev.omalauncher.widgets.WidgetSpec
import dev.omalauncher.widgets.app
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.runtime.NotificationDots
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ShortcutLooks(
    private val context: Context,
    private val androidApps: AndroidAppCatalog,
    private val linuxApps: LinuxAppCatalog,
    private val widgets: WidgetEngine,
    private val scope: CoroutineScope,
) {
    fun icon(
        shortcut: Shortcut,
        mono: Boolean,
    ): ImageBitmap? {
        if (shortcut.isStore) return storeIcon(mono)
        androidKeyOf(shortcut)?.let { return if (mono) androidApps.masks[it] else androidApps.icons[it] }
        shortcut.owl?.let { file -> return widgets.specs.app(file)?.let { owlIcon(it, mono) } }
        val id = shortcut.linux?.id ?: return null
        return linuxApps.icon(id, mono)
    }

    val storeLabel get() = context.getString(R.string.store_apps_title)

    private data class StoreLook(
        val accent: Int,
        val plate: Int,
        val mark: Int,
        val pixel: Boolean,
    )

    private var storeIcons by mutableStateOf<Pair<StoreLook, Pair<ImageBitmap, ImageBitmap>>?>(null)

    private var storeIconsAsked: StoreLook? = null

    @MainThread
    fun storeIcon(mono: Boolean): ImageBitmap? {
        val drawn = storeIcons
        val wanted = StoreLook(Palette.accent.toArgb(), Palette.surface.toArgb(), (Palette.named("bright_magenta") ?: Palette.accent).toArgb(), LauncherStyle.pixelIcons)
        if (drawn?.first != wanted && storeIconsAsked != wanted) {
            storeIconsAsked = wanted
            scope.launch {
                val icons = withContext(Dispatchers.Default) { drawStoreIcons(wanted) } ?: return@launch
                if (storeIconsAsked == wanted) storeIcons = wanted to icons
            }
        }
        val icons = drawn?.second ?: return null
        return if (mono) icons.second else icons.first
    }

    private fun drawStoreIcons(look: StoreLook): Pair<ImageBitmap, ImageBitmap>? {
        val size = (52 * context.resources.displayMetrics.density).toInt()
        if (look.pixel) {
            val tile = pixelTile(PixelIcons.named(context, "app-store") ?: return null, size, look.plate, mapOf('m' to look.accent, 'k' to look.mark))
            return tile.asImageBitmap() to bitmapMask(tile).asImageBitmap()
        }
        val icon = decodeSvgIcon(storeSvg(look.plate), size, look.accent) ?: return null
        val bag = decodeSvgIcon(STORE_BAG_SVG, size, look.accent) ?: return null
        return icon.asImageBitmap() to bitmapMask(bag).asImageBitmap()
    }

    private val owlIcons = mutableStateMapOf<Pair<String, Int>, Pair<ImageBitmap, ImageBitmap>>()

    private val owlIconsAsked = ConcurrentHashMap.newKeySet<Pair<String, Int>>()

    fun owlIcon(
        spec: WidgetSpec,
        mono: Boolean,
    ): ImageBitmap? {
        val program = spec.program ?: return null
        val key = program.iconKey ?: return null
        val accent = Palette.accent.toArgb()
        val drawn =
            owlIcons[key to accent] ?: run {
                if (owlIconsAsked.add(key to accent)) {
                    scope.launch {
                        val icon = withContext(Dispatchers.Default) { drawOwlIcon(program, accent) } ?: return@launch
                        owlIcons[key to accent] = icon
                        owlIcons.keys.removeAll { it.first == key && it.second != accent }
                        owlIconsAsked.removeAll { it.first == key && it.second != accent }
                    }
                }
                owlIcons.entries.firstOrNull { it.key.first == key }?.value
            }
        return if (mono) drawn?.second else drawn?.first
    }

    suspend fun drawOwlIcons(specs: List<WidgetSpec>) {
        val accent = Palette.accent.toArgb()
        val programs = specs.mapNotNull { it.program }.filter { p -> p.iconKey.let { it != null && owlIconsAsked.add(it to accent) } }
        val drawn = withContext(Dispatchers.Default) { programs.map { p -> async { p.iconKey!! to drawOwlIcon(p, accent) } }.awaitAll() }
        for ((key, icon) in drawn) if (icon != null) owlIcons[key to accent] = icon
    }

    private fun drawOwlIcon(
        program: Program,
        accent: Int,
    ): Pair<ImageBitmap, ImageBitmap>? {
        val size = (52 * context.resources.displayMetrics.density).toInt()
        val image = program.iconImage
        val bmp = if (image != null) decodeImageIcon(image, size) else decodeSvgIcon(program.icon!!, size, accent)
        return bmp?.let { it.asImageBitmap() to bitmapMask(it).asImageBitmap() }
    }

    fun label(shortcut: Shortcut) =
        storeLabel.takeIf { shortcut.isStore }
            ?: androidKeyOf(shortcut)?.let { androidApps.labels[it] }
            ?: shortcut.owl?.let { widgets.specs.app(it)?.name }
            ?: shortcut.label

    fun hasDot(shortcut: Shortcut) =
        shortcut.component?.let { NotificationDots.has(it.packageName, shortcut.profile) }
            ?: shortcut.androidShortcut?.let { NotificationDots.has(it.packageName, shortcut.profile, it.id) }
            ?: false

    fun androidKeyOf(shortcut: Shortcut) =
        shortcut.component?.let { androidApps.pinned(it, shortcut.profile)?.key ?: androidAppKey(it, shortcut.profile) }
            ?: shortcut.androidShortcut?.let { androidShortcutKey(it, shortcut.profile) }

    fun usageKeyOf(shortcut: Shortcut) = usageKey(shortcut, androidKeyOf(shortcut))
}

internal fun usageKey(
    shortcut: Shortcut,
    androidKey: String?,
): String? =
    when {
        shortcut.component != null -> "a:$androidKey"
        shortcut.androidShortcut != null -> "s:$androidKey"
        shortcut.linux != null -> "l:" + shortcut.linux.id
        shortcut.owl != null -> "o:" + shortcut.owl
        else -> null
    }
