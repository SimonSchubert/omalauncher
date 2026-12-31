package dev.omalauncher.linux

import dev.omalauncher.storage.FileFailure
import dev.omalauncher.storage.FileFault
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

data class GuestEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val isLink: Boolean,
    val size: Long,
    val modified: Long,
    val children: Int?,
)

/**
 * Guest symlinks are absolute guest paths (/bin -> usr/bin, /etc/localtime -> /usr/share/zoneinfo/...), so they're
 * resolved here against the rootfs rather than by the host, which would escape it. Changes never follow links:
 * deleting a link removes the link, not what it points to.
 */
class GuestFs(
    private val hostOf: (String) -> File,
    private val guestOf: (File) -> String? = { null },
    private val inside: (File) -> Boolean = { true },
) {
    fun normalize(path: String): String {
        val out = ArrayDeque<String>()
        for (part in path.split('/')) {
            when (part) {
                "", "." -> {}
                ".." -> out.removeLastOrNull()
                else -> out.addLast(part)
            }
        }
        return "/" + out.joinToString("/")
    }

    fun parent(path: String): String? = if (path == "/") null else normalize("$path/..")

    fun child(
        dir: String,
        name: String,
    ) = normalize("$dir/$name")

    fun resolve(
        path: String,
        followLast: Boolean = true,
    ): String {
        val pending = ArrayDeque(normalize(path).split('/').filter { it.isNotEmpty() })
        var current = ""
        var hops = 0
        while (pending.isNotEmpty()) {
            val part = pending.removeFirst()
            if (part == "..") {
                current = current.substringBeforeLast('/', "")
                continue
            }
            val candidate = "$current/$part"
            val host = hostOf(candidate).toPath()
            val follow = followLast || pending.isNotEmpty()
            if (follow && Files.isSymbolicLink(host)) {
                // Like the kernel's ELOOP: left unfollowed, Android would follow the link itself, out of the rootfs.
                if (++hops > 40) throw IOException("too many levels of symbolic links: $path")
                val link = Files.readSymbolicLink(host).toString()
                val target = prootHardLink(link) ?: link
                if (target.startsWith("/")) current = ""
                target.split('/').filter { it.isNotEmpty() && it != "." }.asReversed().forEach(pending::addFirst)
            } else {
                current = candidate
            }
        }
        return current.ifEmpty { "/" }
    }

    private fun prootHardLink(target: String): String? = File(target).takeIf { it.isAbsolute && it.name.startsWith(PROOT_HARD_LINK) }?.let(guestOf)

    fun contentOf(file: File): File {
        val link = file.toPath()
        if (!Files.isSymbolicLink(link)) return file
        val target = prootHardLink(Files.readSymbolicLink(link).toString()) ?: return file
        return runCatching { host(target) }.getOrNull()?.takeIf { it.isFile } ?: file
    }

    /**
     * The Android file for a guest path, symlinks resolved in the guest. It's never one the guest
     * can't see, like the launcher's own files: a link swapped in after [resolve] fails here.
     */
    fun host(
        path: String,
        followLast: Boolean = true,
    ): File {
        val file = hostOf(resolve(path, followLast))
        val real = (if (followLast) file else file.parentFile)?.canonicalFile
        if (real != null && !inside(real)) throw FileFailure(FileFault.OutsideLinux, path)
        return file
    }

    fun isDir(path: String) = runCatching { host(path).isDirectory }.getOrDefault(false)

    fun list(
        dir: String,
        showHidden: Boolean,
    ): List<GuestEntry> {
        val base = resolve(dir)
        val names = hostOf(base).list().orEmpty()
        return names
            .filter { showHidden || !it.startsWith('.') }
            .map { name ->
                val path = child(base, name)
                val self = hostOf(path)
                val isLink = Files.isSymbolicLink(self.toPath())
                val target = if (isLink) runCatching { host(path) }.getOrNull() else self
                val isDir = target?.isDirectory == true
                GuestEntry(
                    name = name,
                    path = path,
                    isDir = isDir,
                    isLink = isLink,
                    size = if (isDir) 0 else target?.length() ?: 0,
                    modified = target?.lastModified() ?: 0,
                    children = if (isDir) target?.list()?.count { showHidden || !it.startsWith('.') } else null,
                )
            }.sortedWith(compareBy<GuestEntry>({ !it.isDir }, { it.name.lowercase() }))
    }

    fun mkdir(
        dir: String,
        name: String,
    ): String {
        checkName(name)
        val path = child(dir, name)
        if (!host(path, followLast = false).mkdir()) throw FileFailure(FileFault.CantCreate, name)
        return path
    }

    fun createFile(
        dir: String,
        name: String,
    ): String {
        checkName(name)
        val path = child(dir, name)
        try {
            Files.createFile(host(path, followLast = false).toPath())
        } catch (e: FileAlreadyExistsException) {
            throw FileFailure(FileFault.Exists, name)
        }
        return path
    }

    fun rename(
        path: String,
        name: String,
    ): String {
        checkName(name)
        val target = child(parent(path) ?: "/", name)
        val dest = host(target, followLast = false)
        if (Files.exists(dest.toPath(), LinkOption.NOFOLLOW_LINKS)) throw FileFailure(FileFault.Exists, name)
        Files.move(host(path, followLast = false).toPath(), dest.toPath())
        return target
    }

    fun delete(path: String) = deleteHost(host(path, followLast = false))

    private fun deleteHost(file: File) {
        val p = file.toPath()
        if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) file.listFiles()?.forEach(::deleteHost)
        Files.deleteIfExists(p)
    }

    fun paste(
        paths: List<String>,
        dir: String,
        move: Boolean,
    ) {
        val destDir = resolve(dir)
        for (path in paths) {
            val src = host(path, followLast = false)
            val srcResolved = resolve(path, followLast = false)
            if (destDir == srcResolved || destDir.startsWith("$srcResolved/")) throw FileFailure(FileFault.IntoItself)
            val name = freeName(destDir, src.name)
            val dest = host(child(destDir, name), followLast = false)
            if (move) {
                if (parent(srcResolved) == destDir) continue
                runCatching { Files.move(src.toPath(), dest.toPath()) }.getOrElse {
                    copyHost(src, dest)
                    deleteHost(src)
                }
            } else {
                copyHost(src, dest)
            }
        }
    }

    fun freeName(
        dir: String,
        name: String,
    ): String = copyName(name) { Files.exists(hostOf(child(dir, it)).toPath(), LinkOption.NOFOLLOW_LINKS) }

    private fun copyHost(
        src: File,
        dest: File,
    ) {
        val p = contentOf(src).toPath()
        when {
            Files.isSymbolicLink(p) -> Files.createSymbolicLink(dest.toPath(), Files.readSymbolicLink(p))
            Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS) -> {
                dest.mkdir()
                src.listFiles()?.forEach { copyHost(it, File(dest, it.name)) }
            }
            else -> Files.copy(p, dest.toPath(), StandardCopyOption.COPY_ATTRIBUTES, LinkOption.NOFOLLOW_LINKS)
        }
    }

    private fun checkName(name: String) {
        if (name.isBlank() || '/' in name || name == "." || name == "..") throw FileFailure(FileFault.InvalidName)
    }

    private companion object {
        const val PROOT_HARD_LINK = ".l2s."
    }
}

fun canonicalGuestPath(
    host: File,
    canonicalMounts: List<Pair<String, File>>,
): String? {
    val real = File(host.parentFile?.canonicalFile ?: return null, host.name)
    val (guest, dir) = canonicalMounts.firstOrNull { (_, dir) -> real.startsWith(dir) } ?: return null
    return guest + "/" + real.relativeTo(dir).path
}

fun copyName(
    name: String,
    taken: (String) -> Boolean,
): String {
    if (!taken(name)) return name
    val stem = name.substringBeforeLast('.').takeIf { '.' in name && !name.startsWith('.') } ?: name
    val ext = if (stem == name) "" else "." + name.substringAfterLast('.')
    return generateSequence(1) { it + 1 }
        .map { n -> if (n == 1) "$stem (copy)$ext" else "$stem (copy $n)$ext" }
        .first { !taken(it) }
}
