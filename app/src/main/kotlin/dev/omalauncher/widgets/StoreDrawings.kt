package dev.omalauncher.widgets

import android.graphics.Bitmap
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import dev.omalauncher.linux.ShellResult
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.sha256Hex
import dev.omalauncher.widgets.market.CatalogEntry
import dev.omalauncher.widgets.market.PreviewData
import dev.omalauncher.widgets.render.EmbeddedBrowser
import dev.omalauncher.widgets.render.EmbeddedTerminal
import dev.omalauncher.widgets.runtime.Services
import dev.omalauncher.widgets.runtime.WidgetInstance
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

class StoreDrawings(
    private val dir: File,
    private val launcherVersion: Int,
    private val get: (String) -> ByteArray,
) {
    class Request(
        val entry: CatalogEntry,
        val shot: Int,
        val out: File,
    ) {
        val done = CompletableDeferred<File?>()
    }

    class Loaded(
        val spec: WidgetSpec,
        val instance: WidgetInstance,
        val widthDp: Double,
        val heightDp: Double,
        val wholeScreen: Boolean,
    )

    val waiting = mutableStateListOf<Request>()

    private val failed = HashSet<String>()

    fun draws(
        e: CatalogEntry,
        shot: Int = 0,
    ) = e.supported && e.previewData?.let { shot <= it.screens } == true

    fun fileOf(
        e: CatalogEntry,
        look: String,
        shot: Int = 0,
    ): File {
        val key = sha256Hex("${e.sha256} ${e.previewData?.sha256} $look $launcherVersion".toByteArray()).take(16)
        return File(dir, "${prefix(e, shot)}$key.png")
    }

    private fun prefix(
        e: CatalogEntry,
        shot: Int,
    ) = "${e.id.replace('/', '_')}.$shot."

    @MainThread
    suspend fun picture(
        e: CatalogEntry,
        look: String,
        shot: Int = 0,
    ): File? {
        if (!draws(e, shot)) return null
        val out = fileOf(e, look, shot)
        if (out.name in failed) return null
        if (withContext(Dispatchers.IO) { out.isFile }) return out
        val request = Request(e, shot, out)
        waiting += request
        try {
            return withTimeoutOrNull(WAIT_MS) { request.done.await() }
        } finally {
            waiting -= request
        }
    }

    private class Reviewed(
        val sha256: String,
        val dataSha256: String,
        val program: Program,
        val preview: PreviewData,
    )

    private var lastReviewed: Reviewed? = null

    @WorkerThread
    @Synchronized
    private fun reviewed(e: CatalogEntry): Reviewed? {
        val data = e.previewData ?: return null
        lastReviewed?.takeIf { it.sha256 == e.sha256 && it.dataSha256 == data.sha256 }?.let { return it }
        val source = get(e.path)
        val json = get(data.path)
        if (sha256Hex(source) != e.sha256 || sha256Hex(json) != data.sha256) return null
        val program = Compiler.compile(source.decodeToString())
        if (!PreviewData.drawable(program)) return null
        return Reviewed(e.sha256, data.sha256, program, PreviewData.parse(json.decodeToString())).also { lastReviewed = it }
    }

    @WorkerThread
    fun load(
        e: CatalogEntry,
        shot: Int = 0,
    ): Loaded? =
        runCatching {
            val reviewed = reviewed(e) ?: return null
            val program = reviewed.program
            val preview = reviewed.preview.shot(shot) ?: return null
            if (preview.wholeScreen && program.screen == null) return null
            val instance = WidgetInstance(program, RecordedServices, {}, recorded = preview.recorded)
            if (!preview.wholeScreen) instance.setTile(program.size?.first, program.size?.second, preview.widthDp, preview.heightDp)
            Loaded(WidgetSpec(File(e.path.substringAfterLast('/')), e.name, 1, 0, program, size = program.size), instance, preview.widthDp, preview.heightDp, preview.wholeScreen)
        }.getOrNull()

    @MainThread
    suspend fun finish(
        request: Request,
        picture: ImageBitmap?,
    ) {
        val kept = picture?.let { withContext(Dispatchers.IO) { runCatching { keep(request, it) }.getOrNull() } }
        if (kept == null) failed += request.out.name
        answer(request, kept)
    }

    @MainThread
    suspend fun drawnMeanwhile(request: Request): Boolean {
        val saved = withContext(Dispatchers.IO) { request.out.takeIf { it.isFile } } ?: return false
        answer(request, saved)
        return true
    }

    private fun answer(
        request: Request,
        picture: File?,
    ) {
        waiting -= request
        request.done.complete(picture)
    }

    @WorkerThread
    private fun keep(
        request: Request,
        picture: ImageBitmap,
    ): File? {
        val out = request.out
        val soft = picture.asAndroidBitmap().let { b -> if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b }
        dir.mkdirs()
        val tmp = File(out.path + ".tmp")
        tmp.outputStream().use { soft.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!tmp.renameTo(out)) return null
        val older = prefix(request.entry, request.shot)
        dir.listFiles { f -> f.name.startsWith(older) && f != out }?.forEach { it.delete() }
        return out
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}

internal object RecordedServices : Services {
    private val refused = ShellResult("", "a store preview runs nothing", -1)

    override suspend fun cmd(
        command: String,
        timeoutSeconds: Int,
    ) = refused

    override suspend fun http(
        url: String,
        headers: Map<String, String>,
        timeoutSeconds: Int,
        body: ByteArray?,
        method: String,
        pin: String?,
    ) = refused

    override fun run(
        command: String,
        done: (ShellResult?) -> Unit,
    ) = done(null)

    override suspend fun stream(
        command: String,
        onLine: suspend (String) -> Unit,
    ) {}

    override suspend fun android(name: String): Value = Null

    override fun act(
        name: String,
        args: List<Value>,
        done: () -> Unit,
    ) = done()

    override fun guestFile(path: String): File? = null

    override fun fileUpdates(path: String): Flow<String> = emptyFlow()

    override fun terminal(
        command: String?,
        fontSize: Double?,
    ): EmbeddedTerminal = error("a store preview has no terminal")

    override fun browser(
        url: String?,
        js: Boolean,
        zoom: Double,
    ): EmbeddedBrowser = error("a store preview has no browser")
}
