package dev.omalauncher.pp.widgets

import dev.omalauncher.pp.upgrade.writeAtomically
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class WidgetChecks(
    private val widgets: File,
    private val scope: CoroutineScope,
) {
    private val errors = File(widgets, ".errors")

    /** What `owl-check` reads: per file, the SHA-256 the launcher last compiled, the result and the preview. */
    val dir = File(widgets, ".check")

    val hashes = ConcurrentHashMap<String, String>()

    /** Error files are written in order: a clear must never land after the error that follows it. */
    private val writer = Dispatchers.IO.limitedParallelism(1)

    fun error(
        file: File,
        error: String?,
        append: Boolean = false,
    ) {
        val target = File(errors, file.name + ".txt")
        scope.launch(writer) {
            runCatching {
                when {
                    error == null -> target.delete()
                    append -> {
                        errors.mkdirs()
                        val line = "runtime: $error"
                        if (target.length() < 64 shl 10 && (!target.exists() || line !in target.readLines())) target.appendText("$line\n")
                    }
                    else -> {
                        errors.mkdirs()
                        target.writeText(error + "\n")
                    }
                }
            }
        }
    }

    fun retract(
        file: File,
        error: String,
    ) {
        val target = File(errors, file.name + ".txt")
        scope.launch(writer) {
            runCatching {
                if (!target.exists()) return@runCatching
                val lines = target.readLines()
                val kept = lines - "runtime: $error"
                when {
                    kept.size == lines.size -> Unit
                    kept.isEmpty() -> target.delete()
                    else -> target.writeText(kept.joinToString("\n", postfix = "\n"))
                }
            }
        }
    }

    /**
     * Writes .check/<file>.txt for `owl-check`: `sha256 <hash>`, `result ok` or
     * `result error`, and once rendered, `preview <hash> <cells> <pixels>` or
     * `preview-skipped <hash> <why>`, then `screen <hash> <pixels>` for a screen { } and `home <hash> <x> <y> <w> <h> <columns> <rows>`
     * for a tile's cell on home and home's grid. After the error file, in the same order,
     * so a check that sees the hash also sees that version's errors.
     */
    fun result(
        file: File,
        hash: String,
        result: String,
        preview: String? = null,
    ): Job {
        val text = "sha256 $hash\nresult $result\n" + (preview?.let { "$it\n" } ?: "")
        return scope.launch(writer) {
            runCatching { writeAtomically(File(dir, "${file.name}.txt"), text.toByteArray()) }
        }
    }

    fun forget(fileName: String) {
        hashes.remove(fileName)
        File(dir, "$fileName.txt").delete()
        error(File(widgets, fileName), null)
    }
}
