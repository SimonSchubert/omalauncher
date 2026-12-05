package dev.omalauncher.theme

import androidx.annotation.WorkerThread
import dev.omalauncher.net.httpGet
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.upgrade.writeAtomically
import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

data class ReleaseFile(
    val path: String,
    val size: Long,
)

/** The list scripts/fetch-theme-colors.sh writes to assets/omarchy-files.txt. */
data class ReleaseFiles(
    val ref: String,
    val files: List<ReleaseFile>,
) {
    companion object {
        /** Lines of "size path" after one "ref <omarchy commit> <backgrounds commit>"; "#" lines are comments. */
        fun parse(text: String): ReleaseFiles {
            var ref = ""
            val files = mutableListOf<ReleaseFile>()
            text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
                val (first, rest) = line.substringBefore(' ') to line.substringAfter(' ', "")
                if (first == "ref") ref = rest else files += ReleaseFile(rest, first.toLong())
            }
            return ReleaseFiles(ref, files)
        }
    }
}

/** Omarchy's repo, where Omarchy keeps it (~/.local/share/omarchy). */
class OmarchyRelease(
    val dir: File,
    private val fetch: (String) -> ByteArray = ::fetchRaw,
) {
    private val marker = File(dir, ".omalauncher-ref")

    fun isCurrent() = runCatching { marker.readText().trim() }.getOrNull() == ThemeStore.RELEASE

    @WorkerThread
    fun downloadTheme(
        name: String,
        background: String?,
    ) {
        val theme = File(dir, "themes/$name")
        // The background first: a theme dir counts as installed once colors.toml is there.
        background?.let { writeAtomically(File(theme, "backgrounds/$it"), fetch("themes/$name/backgrounds/$it")) }
        writeAtomically(File(theme, "colors.toml"), fetch("themes/$name/colors.toml"))
    }

    @WorkerThread
    fun download(
        release: ReleaseFiles,
        picked: String,
        userThemes: File,
        onProgress: (Int) -> Unit,
    ) {
        val staging = File(dir.parentFile, ".omarchy.download")
        val stagingMarker = File(staging, marker.name)
        if (runCatching { stagingMarker.readText().trim() }.getOrNull() != release.ref) {
            LauncherData.deleteTree(staging)
            staging.mkdirs()
            stagingMarker.writeText(release.ref + "\n")
        }
        val root = staging.canonicalFile
        val have = AtomicLong()
        var reported = -1L
        val report = { bytes: Long ->
            synchronized(have) {
                val megabytes = have.addAndGet(bytes) shr 20
                if (megabytes != reported) {
                    reported = megabytes
                    onProgress(megabytes.toInt())
                }
            }
        }
        val pool = Executors.newFixedThreadPool(PARALLEL)
        try {
            release.files
                .map { file ->
                    val target = requireNotNull(root.inside(file.path)) { "bad path ${file.path}" }
                    pool.submit {
                        if (target.length() != file.size || !target.isFile) {
                            val bytes = fetch(file.path)
                            if (bytes.size.toLong() != file.size) throw IOException("${file.path}: ${bytes.size} bytes, expected ${file.size}")
                            writeAtomically(target, bytes)
                        }
                        report(file.size)
                    }
                }.forEach {
                    try {
                        it.get()
                    } catch (e: ExecutionException) {
                        throw e.cause ?: e
                    }
                }
        } finally {
            pool.shutdownNow()
        }
        keepDroppedTheme(File(dir, "themes"), File(staging, "themes"), userThemes, picked)
        LauncherData.deleteTree(dir)
        check(staging.renameTo(dir)) { "can't move the themes into place" }
    }

    private companion object {
        const val PARALLEL = 4
    }
}

private fun fetchRaw(path: String): ByteArray = httpGet(rawUrl(path), connectTimeout = 15_000, readTimeout = 30_000)

private val THEME_BACKGROUND = Regex("^themes/([^/]+)/backgrounds/(.+)$")

internal fun rawUrl(path: String): String =
    THEME_BACKGROUND.matchEntire(path)?.let { m ->
        "https://raw.githubusercontent.com/omacom/omarchy-themes-backgrounds/${ThemeStore.BACKGROUNDS_REF}/${m.groupValues[1]}/${m.groupValues[2]}"
    } ?: "https://raw.githubusercontent.com/omacom/omarchy/${ThemeStore.OMARCHY_REF}/$path"

/**
 * Omarchy 4.5 dropped Osaka Jade. Omarchy keeps whoever uses such a theme on
 * it, since the current theme is a copy there.
 */
internal fun keepDroppedTheme(
    old: File,
    new: File,
    userThemes: File,
    name: String,
) {
    if (!ThemeDirs.isValidName(name)) return
    val from = File(old, name)
    if (!from.isDirectory || File(new, name).exists()) return
    val to = File(userThemes, name)
    from.walkTopDown().filter { it.isFile }.forEach { f ->
        val target = File(to, f.relativeTo(from).path)
        if (!target.exists()) f.copyTo(target)
    }
}
