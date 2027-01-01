package dev.omalauncher.widgets

import android.content.Context
import android.util.Log
import androidx.annotation.MainThread
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshotFlow
import dev.omalauncher.Runtime
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.WallpaperPlace
import dev.omalauncher.theme.wallpaperState
import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.market.PreviewData
import dev.omalauncher.widgets.render.Previews
import dev.omalauncher.widgets.runtime.WidgetInstance
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class WidgetPreviews(
    private val context: Context,
    private val runtime: Runtime,
    private val engine: WidgetEngine,
    private val checks: WidgetChecks,
) {
    private val dir = File(engine.dir, ".preview")
    private val previews = Previews(context)
    private val queue = Channel<String>(Channel.UNLIMITED)
    private val queued = HashSet<String>()

    private val previewing = mutableStateListOf<String>()

    @MainThread
    fun request(name: String) {
        if (queued.add(name)) queue.trySend(name)
    }

    @MainThread
    suspend fun renew(
        name: String,
        hash: String,
    ) {
        val spec = engine.specs.firstOrNull { it.file.name == name && it.program != null } ?: return
        request(name)
        checks.result(spec.file, hash, "ok").join()
    }

    private suspend fun draw(name: String) {
        queued.remove(name)
        val spec = engine.specs.firstOrNull { it.file.name == name } ?: return
        val program = spec.program ?: return
        val hash = checks.hashes[name] ?: return
        val skip =
            when {
                program.terminal -> "Terminal tiles aren't previewed"
                program.browser -> "Browser tiles aren't previewed"
                engine.waitsForLinux(spec) -> "it needs Linux, which isn't installed"
                !engine.missing[name].isNullOrEmpty() -> "it needs ${engine.missing[name]!!.joinToString(" ")}; install with pacman -S --needed"
                engine.instance(spec) == null -> "it isn't running"
                else -> null
            }
        if (skip != null) {
            checks.result(spec.file, hash, "ok", "preview-skipped $hash $skip")
            return
        }
        val inst = engine.instance(spec)!!
        if (!engine.onHome(spec)) return view(spec, inst, hash)
        val cells = tileCells(spec)
        val (w, h) = if (spec.isFace) engine.layout.pagePx(context.resources.displayMetrics) else engine.layout.tilePx(cells, context.resources.displayMetrics)
        previewing += name
        val loaded = loadedOf(inst)
        var screen: String? = null
        val ok =
            try {
                previews.render(spec, inst, shownCells(cells), w, h, File(dir, "$name.png"), loaded).also {
                    if (it && program.screen != null) {
                        val dm = context.resources.displayMetrics
                        if (previews.renderScreen(spec, inst, dm.widthPixels, dm.heightPixels, File(dir, "$name.screen.png"), loaded)) {
                            screen = "screen $hash ${dm.widthPixels}x${dm.heightPixels}"
                        }
                    }
                }
            } finally {
                previewing.remove(name)
            }
        if (checks.hashes[name] != hash || name in queued) return
        val line = if (ok) shownCells(cells).let { (c, r) -> "preview $hash ${c}x$r ${w}x$h" } else "preview-skipped $hash rendering failed"
        val home = if (spec.isFace) null else engine.layout.cell(name)?.let { listOfNotNull("home $hash ${it.x} ${it.y} ${it.w} ${it.h}", engine.layout.grid?.let { (cols, rows) -> "$cols $rows" }).joinToString(" ") }
        checks.result(spec.file, hash, "ok", listOfNotNull(line, screen, home).joinToString("\n"))
    }

    private fun tileCells(spec: WidgetSpec) = (if (spec.isFace) engine.layout.grid ?: (engine.layout.columns to 12) else null) ?: engine.layout.cell(spec.file.name)?.let { it.w to it.h } ?: spec.size?.let { (w, h) -> w.coerceIn(1, engine.layout.columns) to h.coerceAtLeast(1) } ?: (3 to 3)

    private fun shownCells(cells: Pair<Int, Int>) = if (engine.layout.turned) cells.second to cells.first else cells

    private fun loadedOf(inst: WidgetInstance): suspend () -> Unit = { snapshotFlow { inst.loaded() }.first { it } }

    private suspend fun view(
        spec: WidgetSpec,
        inst: WidgetInstance,
        hash: String,
    ) {
        val name = spec.file.name
        val dm = context.resources.displayMetrics
        val wallpaper = spec.kind == OwlKind.Wallpaper
        val screen = File(dir, "$name.screen.png")
        val shots = if (wallpaper) listOf(Previews.Shot(screen, 2_000), Previews.Shot(File(dir, "$name.later.png"), 3_000)) else listOf(Previews.Shot(screen))
        previewing += name
        val ok =
            try {
                previews.renderScreen(spec, inst, dm.widthPixels, dm.heightPixels, shots, loadedOf(inst))
            } finally {
                previewing.remove(name)
            }
        if (checks.hashes[name] != hash || name in queued) return
        val tile =
            "preview-skipped $hash " +
                when (spec.kind) {
                    OwlKind.Panel -> "a panel has no tile"
                    OwlKind.Keybar -> "the terminal key bar has no tile"
                    OwlKind.Strip -> "the strip has no tile"
                    OwlKind.Wallpaper -> "a wallpaper has no tile"
                    else -> "an app has no tile"
                }
        val lines = mutableListOf(if (ok) "$tile\nscreen $hash ${dm.widthPixels}x${dm.heightPixels}" else "$tile; rendering its screen failed")
        if (wallpaper) {
            if (ok) lines += "later $hash"
            lines += "wallpaper $hash ${wallpaperState(LauncherStyle.style, name, withContext(Dispatchers.IO) { WallpaperPlace.shown(context) })}"
        }
        checks.result(spec.file, hash, "ok", lines.joinToString("\n"))
    }

    /**
     * For scripts/store-previews.sh in debug builds: writing .check/<file>.themes asks for .preview/themes/<theme>/<file>.png
     * in every bundled Omarchy theme, then .preview/themes/<file>.done. Each line of the .themes file is a screen: the
     * states to set before it's drawn, as `view = "watch"; openId = ""`, in order; `wait = 60` pauses that many seconds
     * there. The first is <file>.png, the rest <file>.<n>.png.
     */
    suspend fun themes(
        name: String,
        screens: List<String> = emptyList(),
    ) {
        val spec = engine.specs.firstOrNull { it.file.name == name } ?: return
        val inst = engine.instance(spec) ?: return
        val cells = tileCells(spec)
        val (w, h) = if (spec.isFace) engine.layout.pagePx(context.resources.displayMetrics) else engine.layout.tilePx(cells, context.resources.displayMetrics)
        val bundled = withContext(Dispatchers.IO) { runtime.themes.bundled }
        val before = Palette.current
        val themed = File(dir, "themes")
        previewing += name
        try {
            val loaded = loadedOf(inst)
            withTimeoutOrNull(30_000) { loaded() }
            val dm = context.resources.displayMetrics
            // A widget's screen { } instead of its tile, from a `screen = true` line on, until `screen = false`.
            var full = false
            for ((n, screen) in screens.ifEmpty { listOf("") }.withIndex()) {
                full = enter(spec, inst, n, screen, full)
                val ready: suspend () -> Unit = {}
                for (theme in bundled) {
                    Palette.apply(theme.colors)
                    val out = File(themed, "${theme.name}/$name${if (n > 0) ".${n + 1}" else ""}.png")
                    if (!engine.onHome(spec) || full) {
                        previews.renderScreen(spec, inst, dm.widthPixels, dm.heightPixels, out, ready)
                    } else {
                        previews.render(spec, inst, shownCells(cells), w, h, out, ready)
                    }
                }
            }
        } finally {
            Palette.restore(before)
            previewing.remove(name)
        }
        withContext(Dispatchers.IO) { File(themed, "$name.done").writeText("${cells.first}x${cells.second} ${w}x$h\n") }
    }

    private suspend fun enter(
        spec: WidgetSpec,
        inst: WidgetInstance,
        n: Int,
        screen: String,
        wasFull: Boolean,
    ): Boolean {
        val name = spec.file.name
        var full = wasFull
        for ((state, value) in assignments(screen)) {
            if (state == "wait") {
                delay((value.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 300.0).times(1000).toLong())
                continue
            }
            if (state == "screen" && spec.kind == OwlKind.Widget) {
                full = value == "true" && inst.program.screen != null
                if (value == "true" && !full) Log.w("widgets", "preview screen ${n + 1} of $name: it has no screen { }; drawing the tile")
                continue
            }
            inst.setState(state, Json.parseOrText(value))?.let { Log.w("widgets", "preview screen ${n + 1} of $name: $it") }
        }
        if (screen.isNotEmpty()) {
            delay(SCREEN_SETTLE_MS)
            withTimeoutOrNull(30_000) { snapshotFlow { inst.loaded() }.first { it } }
        }
        return full
    }

    suspend fun record(
        name: String,
        screens: List<String> = emptyList(),
    ) {
        val out = File(dir, "record")
        val spec = engine.specs.firstOrNull { it.file.name == name }
        val program = spec?.program
        val inst = spec?.let(engine::instance)
        if (spec == null || program == null || inst == null || !PreviewData.drawable(program) || engine.waitsForLinux(spec) || !engine.missing[name].isNullOrEmpty()) {
            withContext(Dispatchers.IO) {
                out.mkdirs()
                File(out, "$name.done").writeText("0 ${engine.missing[name].orEmpty().joinToString(" ")}\n")
            }
            return
        }
        val cells = tileCells(spec)
        val dm = context.resources.displayMetrics
        val tile = engine.layout.tilePx(cells, dm)
        val shots = ArrayList<PreviewData.Shot>()
        previewing += name
        try {
            withTimeoutOrNull(30_000) { snapshotFlow { inst.loaded() }.first { it } }
            var full = false
            for ((n, screen) in screens.ifEmpty { listOf("") }.withIndex()) {
                full = enter(spec, inst, n, screen, full)
                val (w, h) = if (full) dm.widthPixels to dm.heightPixels else tile
                val file = "$name${if (n > 0) ".${n + 1}" else ""}"
                val text = Json.write(Obj(inst.recordable())) ?: break
                val recorded = (runCatching { Json.parse(text) }.getOrNull() as? Obj)?.fields ?: break
                previews.renderStoreShot(spec, inst, full, w, h, File(out, "$file.png"))
                val shot = PreviewData.Shot((w / dm.density).toDouble(), (h / dm.density).toDouble(), full, recorded)
                val frozen = WidgetInstance(program, RecordedServices, {}, recorded = recorded)
                if (!full) frozen.setTile(program.size?.first, program.size?.second, shot.widthDp, shot.heightDp)
                coroutineScope {
                    val ownPictures = CoroutineScope(coroutineContext + Job(coroutineContext.job))
                    frozen.start(ownPictures) { true }
                    previews.renderStoreShot(spec, frozen, full, w, h, File(out, "$file.frozen.png"))
                    ownPictures.cancel()
                }
                shots += shot
            }
        } finally {
            previewing.remove(name)
        }
        withContext(Dispatchers.IO) {
            out.mkdirs()
            if (shots.size == screens.size.coerceAtLeast(1)) PreviewData.write(shots[0], shots.drop(1))?.let { File(out, "$name.json").writeText(it) }
            File(out, "$name.done").writeText("${shots.size}\n")
        }
    }

    private fun assignments(screen: String) = SCREEN_STATE.findAll(screen).map { it.groupValues[1] to it.groupValues[2].trim() }.toList()

    suspend fun wallpaperStill(spec: WidgetSpec): File? = drawingStill.withLock { drawStill(spec) }

    private val drawingStill = Mutex()

    private suspend fun drawStill(spec: WidgetSpec): File? {
        val inst = engine.instance(spec) ?: return null
        val name = spec.file.name
        val dm = context.resources.displayMetrics
        val stills = File(context.cacheDir, "wallpapers")
        val colors = Palette.current.named.hashCode()
        val out = File(stills, "$name.${listOf(spec.stamp, colors, dm.widthPixels, dm.heightPixels).joinToString("-")}.png")
        if (withContext(Dispatchers.IO) { out.isFile }) return out
        previewing += name
        val ok =
            try {
                previews.renderScreen(spec, inst, dm.widthPixels, dm.heightPixels, listOf(Previews.Shot(out, STILL_AFTER_MS, shrink = 3)), loadedOf(inst))
            } finally {
                previewing.remove(name)
            }
        withContext(Dispatchers.IO) { stills.listFiles { f -> f.name.startsWith("$name.") && f != out }?.forEach { it.delete() } }
        return out.takeIf { ok }
    }

    suspend fun drawQueued() {
        for (name in queue) draw(name)
    }

    fun showing(name: String) = name in previewing

    fun forget(fileName: String) {
        File(dir, "$fileName.png").delete()
        File(dir, "$fileName.screen.png").delete()
    }

    private companion object {
        val SCREEN_STATE = Regex("""(\w+)\s*=\s*("(?:[^"\\]|\\.)*"|[^;]+)""")

        const val SCREEN_SETTLE_MS = 3_000L

        const val STILL_AFTER_MS = 1_000L
    }
}
