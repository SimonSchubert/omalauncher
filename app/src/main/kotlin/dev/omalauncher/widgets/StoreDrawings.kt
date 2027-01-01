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
        val out: File,
    ) {
        val done = CompletableDeferred<File?>()
    }

    class Loaded(
        val spec: WidgetSpec,
        val instance: WidgetInstance,
        val widthDp: Double,
        val heightDp: Double,
    )

    val waiting = mutableStateListOf<Request>()

    private val failed = HashSet<String>()

    fun draws(e: CatalogEntry) = e.previewData != null && e.supported

    fun fileOf(
        e: CatalogEntry,
        look: String,
    ): File {
        val key = sha256Hex("${e.sha256} ${e.previewData?.sha256} $look $launcherVersion".toByteArray()).take(16)
        return File(dir, "${prefix(e)}$key.png")
    }

    private fun prefix(e: CatalogEntry) = e.id.replace('/', '_') + "."

    @MainThread
    suspend fun picture(
        e: CatalogEntry,
        look: String,
    ): File? {
        if (!draws(e)) return null
        val out = fileOf(e, look)
        if (out.name in failed) return null
        if (withContext(Dispatchers.IO) { out.isFile }) return out
        val request = Request(e, out)
        waiting += request
        try {
            return withTimeoutOrNull(WAIT_MS) { request.done.await() }
        } finally {
            waiting -= request
        }
    }

    @WorkerThread
    fun load(e: CatalogEntry): Loaded? =
        runCatching {
            val data = e.previewData ?: return null
            val source = get(e.path)
            val json = get(data.path)
            if (sha256Hex(source) != e.sha256 || sha256Hex(json) != data.sha256) return null
            val preview = PreviewData.parse(json.decodeToString())
            val program = Compiler.compile(source.decodeToString())
            if (!PreviewData.drawable(program)) return null
            val instance = WidgetInstance(program, NoServices, {}, recorded = preview.recorded)
            instance.setTile(program.size?.first, program.size?.second, preview.widthDp, preview.heightDp)
            Loaded(WidgetSpec(File(e.path.substringAfterLast('/')), e.name, 1, 0, program, size = program.size), instance, preview.widthDp, preview.heightDp)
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
        val older = prefix(request.entry)
        dir.listFiles { f -> f.name.startsWith(older) && f != out }?.forEach { it.delete() }
        return out
    }

    private object NoServices : Services {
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

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
