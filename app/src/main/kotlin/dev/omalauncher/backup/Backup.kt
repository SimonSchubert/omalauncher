package dev.omalauncher.backup

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.BuildConfig
import dev.omalauncher.MainActivity
import dev.omalauncher.linux.Proot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.system.exitProcess

sealed interface BackupJob {
    data object Idle : BackupJob

    data object Exporting : BackupJob

    data object Exported : BackupJob

    data class ExportFailed(
        val reason: String,
    ) : BackupJob

    data object Reading : BackupJob

    data class Ready(
        val info: BackupInfo,
    ) : BackupJob

    data class ImportFailed(
        val error: Exception,
    ) : BackupJob

    data object Restarting : BackupJob
}

@MainThread
class Backup(
    private val context: Context,
    private val proot: Proot,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs = AndroidPrefs(context)
    private val swap = BackupSwap(context.filesDir, prefs)

    var job by mutableStateOf<BackupJob>(BackupJob.Idle)
        private set

    private val busy get() = job == BackupJob.Exporting || job == BackupJob.Reading || job == BackupJob.Restarting

    suspend fun sizes(): Map<BackupPart, Long> = withContext(Dispatchers.IO) { BackupPart.entries.associateWith { BackupFile.size(context.filesDir, it) } }

    fun export(
        to: Uri,
        parts: Set<BackupPart>,
    ) {
        if (busy || parts.isEmpty()) return
        job = BackupJob.Exporting
        scope.launch {
            job =
                try {
                    withContext(Dispatchers.IO) { write(to, parts) }
                    BackupJob.Exported
                } catch (e: Exception) {
                    Log.e(TAG, "export failed", e)
                    BackupJob.ExportFailed(e.message ?: e.toString())
                }
        }
    }

    @WorkerThread
    private fun write(
        to: Uri,
        parts: Set<BackupPart>,
    ) {
        val info = BackupInfo(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME, System.currentTimeMillis(), parts)
        try {
            val out = context.contentResolver.openOutputStream(to, "wt") ?: throw FileNotFoundException("$to")
            out.use { BackupFile.write(it, context.filesDir, prefs.saved(parts), info) }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, to) }
            throw e
        }
    }

    fun read(from: Uri) {
        if (busy) return
        job = BackupJob.Reading
        scope.launch {
            job =
                try {
                    BackupJob.Ready(
                        withContext(Dispatchers.IO) {
                            swap.clearStaging()
                            if (!swap.staging.mkdirs()) throw IOException("can't create ${swap.staging}")
                            val input = context.contentResolver.openInputStream(from) ?: throw FileNotFoundException("$from")
                            input.use { BackupFile.unpack(it, swap.staging, BuildConfig.VERSION_CODE) }
                        },
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "can't read the export", e)
                    withContext(Dispatchers.IO) { runCatching { swap.clearStaging() } }
                    BackupJob.ImportFailed(e)
                }
        }
    }

    fun cancelImport() {
        if (job !is BackupJob.Ready) return
        job = BackupJob.Idle
        scope.launch(Dispatchers.IO) { runCatching { swap.clearStaging() } }
    }

    fun import() {
        if (job !is BackupJob.Ready) return
        job = BackupJob.Restarting
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    swap.commit()
                    proot.killAll()
                }
            } catch (e: Exception) {
                Log.e(TAG, "can't start the import", e)
                job = BackupJob.ImportFailed(e)
                return@launch
            }
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            exitProcess(0)
        }
    }

    companion object {
        private const val TAG = "backup"

        var outcomeAtStart: SwapOutcome? = null
            private set

        private var toShow = false

        fun applyPending(context: Context) {
            val swap = BackupSwap(context.filesDir, AndroidPrefs(context))
            if (!swap.pending()) return
            outcomeAtStart = swap.apply().also { Log.i(TAG, "import: $it") }
            toShow = true
        }

        fun takeOutcomeToShow() = toShow.also { toShow = false }
    }
}

private class AndroidPrefs(
    private val context: Context,
) : PrefsAccess {
    private fun prefs(name: String): SharedPreferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    override fun read(name: String): Map<String, Any> = prefs(name).all.mapNotNull { (key, value) -> value?.let { key to it } }.toMap()

    override fun change(
        name: String,
        remove: Set<String>,
        put: Map<String, Any>,
    ) {
        if (remove.isEmpty() && put.isEmpty()) return
        val editor = prefs(name).edit()
        remove.forEach(editor::remove)
        for ((key, value) in put) {
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                else -> error("$name/$key is a ${value.javaClass.name}")
            }
        }
        if (!editor.commit()) throw IOException("can't save $name")
    }
}
