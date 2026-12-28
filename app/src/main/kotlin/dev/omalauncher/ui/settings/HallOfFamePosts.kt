package dev.omalauncher.ui.settings

import android.content.Context
import android.util.Log
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.net.httpGet
import dev.omalauncher.system.assetText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class HallOfFamePosts(
    private val context: Context,
) {
    private val scope = MainScope()
    private val downloaded = File(context.filesDir, HallOfFame.LIST_ASSET)

    var ids by mutableStateOf<List<String>?>(null)
        private set

    var refreshing by mutableStateOf(false)
        private set

    @MainThread
    fun refresh(force: Boolean = false) {
        if (refreshing) return
        refreshing = true
        scope.launch {
            try {
                if (ids == null) ids = withContext(Dispatchers.IO) { readDownloaded() ?: readBundled() }
                if (!force && !isStale(downloaded.lastModified(), System.currentTimeMillis())) return@launch
                withContext(Dispatchers.IO) { download() }?.let { ids = it }
            } catch (e: Exception) {
                Log.w(HallOfFame.TAG, "loading the hall of fame list failed", e)
            } finally {
                refreshing = false
            }
        }
    }

    @WorkerThread
    private fun readDownloaded(): List<String>? =
        runCatching { downloaded.takeIf { it.isFile }?.readText() }
            .getOrNull()
            ?.let(HallOfFame::postIds)
            ?.takeIf { it.isNotEmpty() }

    @WorkerThread
    private fun readBundled(): List<String> =
        runCatching { HallOfFame.postIds(context.assetText(HallOfFame.LIST_ASSET)) }
            .onFailure { Log.w(HallOfFame.TAG, "no bundled hall of fame list", it) }
            .getOrDefault(emptyList())

    @WorkerThread
    private fun download(): List<String>? {
        val text = String(httpGet(LIST_URL), Charsets.UTF_8)
        val fresh = HallOfFame.postIds(text).takeIf { it.isNotEmpty() } ?: return null
        val partial = File(downloaded.path + ".part")
        partial.writeText(text)
        if (!partial.renameTo(downloaded)) partial.delete()
        return fresh
    }

    internal companion object {
        const val LIST_URL = "https://raw.githubusercontent.com/SimonSchubert/omalauncher/main/app/src/main/assets/halloffame.txt"
        const val CHECK_EVERY = 60 * 60_000L

        fun isStale(
            downloadedAt: Long,
            now: Long,
        ): Boolean = now - downloadedAt !in 0 until CHECK_EVERY
    }
}
