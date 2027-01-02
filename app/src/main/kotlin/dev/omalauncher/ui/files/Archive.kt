package dev.omalauncher.ui.files

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.apache.commons.compress.archivers.zip.Zip64Mode
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

internal enum class ArchiveFormat(
    val extension: String,
) {
    Zip("zip"),
    Tar("tar"),
}

internal class ArchiveNode(
    val name: String,
    val directory: Boolean = false,
    val link: String? = null,
    val size: Long = 0,
    val modified: Long = 0,
    val mode: Int = 0,
    val open: (() -> InputStream)? = null,
    val children: () -> List<ArchiveNode> = { emptyList() },
)

private const val TYPE_FILE = 0x8000
private const val TYPE_DIR = 0x4000
private const val TYPE_LINK = 0xA000
private const val MODE_DIR = 0x1ED
private const val MODE_FILE = 0x1A4
private const val MODE_LINK = 0x1FF
private const val PERMISSIONS = 0xFFF
private const val MAX_LINK = 64 * 1024

internal object ArchiveWriter {

    fun write(
        format: ArchiveFormat,
        root: ArchiveNode,
        out: OutputStream,
    ) {
        when (format) {
            ArchiveFormat.Zip -> writeZip(root, out)
            ArchiveFormat.Tar -> writeTar(root, out)
        }
    }

    private fun writeZip(
        root: ArchiveNode,
        out: OutputStream,
    ) {
        ZipArchiveOutputStream(out).use { zip ->
            zip.setEncoding("UTF-8")
            zip.setUseLanguageEncodingFlag(true)
            zip.setUseZip64(Zip64Mode.AsNeeded)
            forEach(root) { path, node ->
                val directory = node.directory
                val name = if (directory) "$path/" else path
                val entry = ZipArchiveEntry(name)
                val permissions =
                    when {
                        directory -> node.mode.takeUnless { it == 0 } ?: MODE_DIR
                        node.link != null -> node.mode.takeUnless { it == 0 } ?: MODE_LINK
                        else -> node.mode.takeUnless { it == 0 } ?: MODE_FILE
                    }
                val type =
                    when {
                        directory -> TYPE_DIR
                        node.link != null -> TYPE_LINK
                        else -> TYPE_FILE
                    }
                entry.setUnixMode(type or permissions)
                if (node.modified > 0) entry.setTime(node.modified)
                zip.putArchiveEntry(entry)
                val target = node.link
                if (target != null) {
                    if (target.length > MAX_LINK) throw IOException("link target is too long: ${node.name}")
                    zip.write(target.toByteArray(Charsets.UTF_8))
                } else if (!directory) {
                    val open = node.open ?: throw IOException("cannot read ${node.name}")
                    open().use { it.copyTo(zip) }
                }
                zip.closeArchiveEntry()
            }
            zip.finish()
        }
    }

    private fun writeTar(
        root: ArchiveNode,
        out: OutputStream,
    ) {
        TarArchiveOutputStream(out, "UTF-8").use { tar ->
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
            tar.setAddPaxHeadersForNonAsciiNames(true)
            forEach(root) { path, node ->
                val directory = node.directory
                val link = node.link
                val name = if (directory) "$path/" else path
                val flag =
                    when {
                        directory -> TarConstants.LF_DIR
                        link != null -> TarConstants.LF_SYMLINK
                        else -> TarConstants.LF_NORMAL
                    }
                val entry = TarArchiveEntry(name, flag)
                entry.setMode(
                    when {
                        directory -> node.mode.takeUnless { it == 0 } ?: MODE_DIR
                        link != null -> node.mode.takeUnless { it == 0 } ?: MODE_LINK
                        else -> node.mode.takeUnless { it == 0 } ?: MODE_FILE
                    },
                )
                if (node.modified > 0) entry.setModTime(node.modified)
                if (link != null) {
                    if (link.length > MAX_LINK) throw IOException("link target is too long: ${node.name}")
                    entry.setLinkName(link)
                    entry.setSize(0)
                } else if (!directory) {
                    val open = node.open ?: throw IOException("cannot read ${node.name}")
                    entry.setSize(node.size)
                    tar.putArchiveEntry(entry)
                    open().use { input ->
                        val copied = input.copyTo(tar)
                        if (copied != node.size) throw IOException("${node.name} changed while it was being archived")
                    }
                    tar.closeArchiveEntry()
                    return@forEach
                }
                tar.putArchiveEntry(entry)
                tar.closeArchiveEntry()
            }
        }
    }

    private fun forEach(
        root: ArchiveNode,
        visit: (String, ArchiveNode) -> Unit,
    ) {
        fun walk(
            path: String,
            node: ArchiveNode,
        ) {
            visit(path, node)
            if (node.directory) {
                for (child in node.children()) {
                    val name = child.name
                    if (name.isEmpty() || name == "." || name == ".." || '/' in name) throw IOException("invalid archive entry name: $name")
                    walk("$path/$name", child)
                }
            }
        }
        val rootName = root.name
        if (rootName.isEmpty() || '/' in rootName || rootName == "." || rootName == "..") throw IOException("invalid archive folder name")
        walk(rootName, root)
    }
}

internal fun archiveNode(
    file: File,
    name: String = file.name,
): ArchiveNode? {
    val path = file.toPath()
    val link = runCatching { if (Files.isSymbolicLink(path)) Files.readSymbolicLink(path).toString() else null }.getOrNull()
    if (link != null) {
        return ArchiveNode(
            name = name,
            link = link,
            modified = modified(path, file),
            mode = permissions(path, MODE_LINK),
        )
    }
    val directory = runCatching { Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) }.getOrDefault(file.isDirectory)
    val regular = runCatching { Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) }.getOrDefault(file.isFile)
    if (!directory && !regular) return null
    val modified = modified(path, file)
    if (directory) {
        val children: () -> List<ArchiveNode> = {
            file.listFiles().orEmpty().sortedBy { it.name }.mapNotNull { archiveNode(it, it.name) }
        }
        return ArchiveNode(
            name = name,
            directory = true,
            modified = modified,
            mode = permissions(path, MODE_DIR),
            children = children,
        )
    }
    return ArchiveNode(
        name = name,
        size = file.length(),
        modified = modified,
        mode = permissions(path, if (file.canExecute()) MODE_DIR else MODE_FILE),
        open = { file.inputStream() },
    )
}

private fun modified(
    path: Path,
    file: File,
): Long = runCatching { Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toMillis() }.getOrDefault(file.lastModified())

private fun permissions(
    path: Path,
    fallback: Int,
): Int {
    val mode =
        runCatching { Files.getAttribute(path, "unix:mode", LinkOption.NOFOLLOW_LINKS) as Number }
            .getOrNull()
            ?.toInt()
    return mode?.and(PERMISSIONS)?.takeIf { it != 0 } ?: fallback
}
