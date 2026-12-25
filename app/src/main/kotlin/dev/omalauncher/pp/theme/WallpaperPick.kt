package dev.omalauncher.pp.theme

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.annotation.WorkerThread
import dev.omalauncher.pp.widgets.WidgetEngine
import dev.omalauncher.pp.widgets.lang.OwlKind
import java.io.File

enum class WallpaperPlace {
    Home,
    Lock,
    ;

    companion object {
        @WorkerThread
        fun shown(context: Context): Set<WallpaperPlace> {
            val manager = WallpaperManager.getInstance(context)
            val own = ComponentName(context, OmarchyWallpaperService::class.java)
            val home = manager.wallpaperInfo?.component == own
            val lockIsOwn = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK)?.component == own
            val lock = onLock(home, lockIsOwn, manager.getWallpaperId(WallpaperManager.FLAG_LOCK), OmarchyWallpaperService.drawnOn.value)
            return setOfNotNull(Home.takeIf { home }, Lock.takeIf { lock })
        }

        internal fun onLock(
            home: Boolean,
            lockIsOwn: Boolean,
            lockId: Int,
            drawnOn: Set<WallpaperPlace>,
        ): Boolean =
            when {
                lockIsOwn -> true
                lockId < 0 -> home
                lockId == SAMSUNG_NO_LOCK_ID -> home && (drawnOn.isEmpty() || Lock in drawnOn)
                else -> false
            }

        fun lockMayShareHome(manager: WallpaperManager) = manager.getWallpaperId(WallpaperManager.FLAG_LOCK) <= SAMSUNG_NO_LOCK_ID

        private const val SAMSUNG_NO_LOCK_ID = 0
    }
}

sealed interface WallpaperPick {
    data class Animated(
        val file: String,
    ) : WallpaperPick

    data class Image(
        val name: String? = null,
    ) : WallpaperPick
}

data class WallpaperSource(
    val image: File?,
    val animated: String?,
)

private const val BACKGROUND_IMAGE = "background"

val Style.lockFollowsHome get() = this[Style.LOCK_WALLPAPER] == null

fun Style.wallpaperOn(place: WallpaperPlace): WallpaperPick {
    val lock = this[Style.LOCK_WALLPAPER]
    return when {
        place == WallpaperPlace.Home || lock == null -> this[Style.WALLPAPER]?.let(WallpaperPick::Animated) ?: WallpaperPick.Image()
        lock == BACKGROUND_IMAGE -> WallpaperPick.Image()
        lock.endsWith(".owl") -> WallpaperPick.Animated(lock)
        else -> WallpaperPick.Image(lock)
    }
}

fun Style.withWallpaper(
    place: WallpaperPlace,
    pick: WallpaperPick,
): Style =
    when (place) {
        WallpaperPlace.Home ->
            when (pick) {
                is WallpaperPick.Animated -> with(Style.WALLPAPER, pick.file)
                is WallpaperPick.Image -> with(Style.WALLPAPER, null).let { if (pick.name == null) it else it.with(Style.BACKGROUND, pick.name) }
            }
        WallpaperPlace.Lock ->
            with(
                Style.LOCK_WALLPAPER,
                when (pick) {
                    is WallpaperPick.Animated -> pick.file
                    is WallpaperPick.Image -> pick.name ?: BACKGROUND_IMAGE
                },
            )
    }

fun Style.withoutWallpaper(file: String): Style =
    listOf(Style.WALLPAPER, Style.LOCK_WALLPAPER).fold(this) { style, key -> if (style[key] == file) style.with(key, null) else style }

fun Style.withTheme(name: String): Style =
    with(Style.THEME, name)
        .with(Style.BACKGROUND, null)
        .let { if (wallpaperOn(WallpaperPlace.Lock) is WallpaperPick.Image && !lockFollowsHome) it.withWallpaper(WallpaperPlace.Lock, WallpaperPick.Image()) else it }

class WallpaperFile(
    val kind: OwlKind,
    val compiles: Boolean,
)

fun wallpaperProblems(
    style: Style,
    theme: String,
    files: Map<String, WallpaperFile>,
    hasImage: (String) -> Boolean,
): List<String> =
    listOfNotNull(
        style[Style.WALLPAPER]?.let { name ->
            if (name.endsWith(".owl")) {
                fileProblem(name, files[name], "home")
            } else {
                "\"$name\" isn't an .owl file. It takes an animated wallpaper; for an image, set background and leave wallpaper out"
            }
        }?.let { "${Style.WALLPAPER.key}: $it" },
        style[Style.LOCK_WALLPAPER]?.let { name ->
            when (val pick = style.wallpaperOn(WallpaperPlace.Lock)) {
                is WallpaperPick.Animated -> fileProblem(name, files[name], "the lock screen")
                is WallpaperPick.Image -> pick.name?.takeUnless(hasImage)?.let { "\"$it\" is neither an .owl file nor one of $theme's backgrounds; showing the image home has" }
            }
        }?.let { "${Style.LOCK_WALLPAPER.key}: $it" },
    )

private fun fileProblem(
    name: String,
    file: WallpaperFile?,
    place: String,
): String? =
    when {
        file == null -> "there's no $name in ~/${WidgetEngine.GUEST_DIR}; $place shows the background"
        !file.compiles -> "$name doesn't compile, owl-check $name says why; $place keeps the last version that did, or shows the background"
        file.kind != OwlKind.Wallpaper -> "$name isn't a wallpaper \"name\" { } file; $place shows the background"
        else -> null
    }

fun wallpaperState(
    style: Style,
    file: String,
    shown: Set<WallpaperPlace>,
): String {
    val asked = WallpaperPlace.entries.filter { it == WallpaperPlace.Home || !style.lockFollowsHome || it in shown }
    val picked = asked.filter { style.wallpaperOn(it) == WallpaperPick.Animated(file) }.toSet()
    return "${word(picked)} ${word(picked - shown)}"
}

private fun word(places: Set<WallpaperPlace>) =
    when (places) {
        emptySet<WallpaperPlace>() -> "nowhere"
        setOf(WallpaperPlace.Home) -> "home"
        setOf(WallpaperPlace.Lock) -> "lock"
        else -> "both"
    }
