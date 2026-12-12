package dev.omalauncher.linux

import androidx.annotation.StringRes
import dev.omalauncher.R
import dev.omalauncher.widgets.lang.shQuote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** [s] as one single-quoted shell word; the owl language's `sh()` quotes the same way. */
fun shellQuote(s: String) = shQuote(s)

/**
 * [refresh] re-downloads the package databases even if pacman thinks they're current: mirrors lag each other, and a
 * database from one names versions another no longer has.
 */
fun pacmanInstall(
    packages: Collection<String>,
    refresh: Boolean = false,
    upgrade: Boolean = true,
) = "pacman -S${if (refresh) "y" else ""}${if (upgrade) "yu" else "y"} --noconfirm --needed " +
    "${packages.joinToString(" ") { shellQuote(it) }} && $CLEAN_PACMAN_CACHE"

internal fun shellSyntaxError(script: String): String? {
    val shell = if (File("/system/bin/sh").isFile) "/system/bin/sh" else "sh"
    return runCatching {
        val process = ProcessBuilder(shell, "-n", "-c", script).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
        if (process.waitFor() == 0) null else output.ifEmpty { "$shell -n failed" }
    }.getOrElse { "could not check the script with $shell -n: ${it.message}" }
}

/** `pacman -Scc --noconfirm` answers its "remove all?" prompt with the default, No, so delete directly. */
const val CLEAN_PACMAN_CACHE = "rm -rf /var/cache/pacman/pkg/*"

sealed interface JobState {
    data object Idle : JobState

    data class Working(
        @StringRes val action: Int,
        val log: List<String>,
    ) : JobState

    data class Failed(
        val log: List<String>,
    ) : JobState
}

/**
 * The last [max] lines of a command's output, with progress bars kept at their latest state. A terminal's
 * bar redraws with carriage returns. Without a terminal, mise prints a whole new frame every few seconds: a
 * bar line and an indented line per tool under it; each frame replaces the one before.
 */
class OutputTail(
    private val max: Int = 200,
) {
    private val lines = ArrayDeque<String>()

    private var dropped = 0

    private var frame: IntRange? = null

    private var inFrame = false

    private var redrawing = false

    fun add(raw: String): Boolean {
        val redraw = raw.endsWith('\r')
        val drawn = raw.trimEnd('\r').substringAfterLast('\r')
        val text = drawn.trim()
        if (text.isEmpty()) {
            if (!redraw) redrawing = false
            return false
        }
        if (redrawing) {
            lines.removeLastOrNull()
            frame = frame?.let { it.first..minOf(it.last, end - 1) }?.takeUnless { it.isEmpty() }
        }
        redrawing = redraw
        when {
            PROGRESS_BAR.containsMatchIn(text) -> {
                frame?.let { removeRange(it) }
                frame = end..end
                inFrame = true
            }
            inFrame && drawn.first().isWhitespace() -> frame = frame?.let { it.first..end }
            else -> inFrame = false
        }
        lines.addLast(text)
        while (lines.size > max) {
            lines.removeFirst()
            dropped++
        }
        return true
    }

    private val end get() = dropped + lines.size

    private fun removeRange(range: IntRange) {
        val from = (range.first - dropped).coerceAtLeast(0)
        val to = (range.last - dropped).coerceAtMost(lines.size - 1)
        for (i in to downTo from) lines.removeAt(i)
    }

    fun toList() = lines.toList()

    fun clear() {
        lines.clear()
        dropped = 0
        frame = null
        inFrame = false
        redrawing = false
    }

    override fun toString() = lines.joinToString("\n")

    private companion object {
        val PROGRESS_BAR = Regex("[░▒▓█▏▎▍▌▋▊▉━]{4,}")
    }
}

fun Proot.run(
    script: String,
    keepChildren: Boolean = false,
    onLine: (String) -> Unit = {},
): Int {
    val process = process(script, keepChildren).start()
    process.inputStream.bufferedReader().use { forEachOutputLine(it, onLine) }
    return process.waitFor()
}

internal fun forEachOutputLine(
    reader: java.io.Reader,
    onLine: (String) -> Unit,
) {
    val line = StringBuilder()
    while (true) {
        val c = reader.read()
        if (c < 0) break
        when (c.toChar()) {
            '\n' -> onLine(line.toString())
            '\r' -> onLine(line.append('\r').toString())
            else -> {
                line.append(c.toChar())
                continue
            }
        }
        line.clear()
    }
    if (line.isNotEmpty()) onLine(line.toString())
}

fun Proot.runJob(
    script: String,
    tail: OutputTail = OutputTail(),
    report: (List<String>) -> Unit = {},
): Pair<Boolean, OutputTail> {
    val ok =
        runCatching { run(script) { if (tail.add(it)) report(tail.toList()) } == 0 }
            .getOrElse {
                tail.add(it.message ?: it.toString())
                false
            }
    return ok to tail
}

suspend fun Proot.trackedJob(
    @StringRes action: Int,
    script: String,
    lock: Mutex? = null,
    publish: (JobState) -> Unit,
): Pair<Boolean, OutputTail> {
    if (lock != null) publish(JobState.Working(R.string.linux_job_waiting, emptyList()))
    val job: suspend () -> Pair<Boolean, OutputTail> = {
        withContext(Dispatchers.IO) {
            publish(JobState.Working(action, emptyList()))
            val first = runJob(script) { publish(JobState.Working(action, it)) }
            val result =
                if (!first.first && Mirrors.downloadFailed(first.second.toList()) && Mirrors.rotate(rootfs, first.second.toList())) {
                    runJob(script, first.second) { publish(JobState.Working(action, it)) }
                } else {
                    first
                }
            result.also { (ok, tail) ->
                publish(if (ok) JobState.Idle else JobState.Failed(tail.toList()))
            }
        }
    }
    return if (lock != null) lock.withLock { job() } else job()
}
