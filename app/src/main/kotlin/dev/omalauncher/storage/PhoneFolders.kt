package dev.omalauncher.storage

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CancellationException

/**
 * For Android's pickers: the phone's own storage among their places from the start. Android 10 otherwise shows only
 * Downloads and the like, with the storage behind "show internal storage" in the picker's menu.
 */
internal fun Intent.showingStorage(): Intent = putExtra("android.provider.extra.SHOW_ADVANCED", true).putExtra("android.content.extra.SHOW_ADVANCED", true)

/** Android's storage provider names a document "primary:Pictures/Trips". Linux has no path to a memory card. */
internal fun storagePathOf(
    authority: String?,
    id: String,
): String? = id.takeIf { authority == "com.android.externalstorage.documents" && it.startsWith("primary:") }?.removePrefix("primary:")?.trim('/')

/**
 * Not links, which a phone folder can't hold and Android would follow on its own paths rather than Linux's; nor
 * pipes and the like, which would never finish reading.
 */
internal fun copiesOut(file: File) = !Files.isSymbolicLink(file.toPath()) && (file.isDirectory || file.isFile)

internal fun freeFile(
    dir: File,
    name: String,
): File {
    if (!File(dir, name).exists()) return File(dir, name)
    val stem = name.substringBeforeLast('.').takeIf { '.' in name && !name.startsWith('.') } ?: name
    val ext = if (stem == name) "" else "." + name.substringAfterLast('.')
    return generateSequence(2) { it + 1 }.map { File(dir, "$stem ($it)$ext") }.first { !it.exists() }
}

internal fun saveWhole(
    dir: File,
    name: String,
    write: (File) -> Unit,
): File {
    val temp = File.createTempFile(".copy-", ".part", dir)
    try {
        write(temp)
        val dest = freeFile(dir, name)
        if (!temp.renameTo(dest)) throw IOException("cannot save $name")
        return dest
    } catch (e: Throwable) {
        temp.delete()
        throw e
    }
}

/**
 * Makes [dest] safe to copy to from the phone: a link there goes, rather than being followed by Android on its own
 * paths to anywhere, the launcher's files too; so does a pipe or the like, which writing to would block on.
 */
internal fun clearForCopy(dest: File) {
    if (Files.isSymbolicLink(dest.toPath()) || (dest.exists() && !dest.isFile && !dest.isDirectory)) dest.delete()
}

/**
 * Android keeps a folder picker's grant across restarts and updates until it's taken back here, or the app is
 * uninstalled. proot can't mount a content uri, so Linux reaches them through `omalauncher`.
 *
 * The grants themselves are the list: nothing is saved.
 */
class PhoneFolders(
    private val context: Context,
) {
    class Folder(
        val name: String,
        val tree: Uri,
        val root: Doc,
        val storagePath: String?,
    )

    class Doc(
        val tree: Uri,
        val id: String,
        val name: String,
        val path: String,
        val isDir: Boolean,
        val size: Long,
        val modified: Long,
    ) {
        val uri: Uri get() = DocumentsContract.buildDocumentUriUsingTree(tree, id)
    }

    private val resolver get() = context.contentResolver

    var changes by mutableIntStateOf(0)
        private set

    @WorkerThread
    fun folders(): List<Folder> {
        val taken = HashSet<String>()
        return resolver.persistedUriPermissions
            .filter { it.isReadPermission && it.isWritePermission && DocumentsContract.isTreeUri(it.uri) }
            .sortedBy { it.persistedTime }
            .mapNotNull { grant ->
                val tree = grant.uri
                val id = DocumentsContract.getTreeDocumentId(tree)
                val root = runCatching { doc(tree, id, "") }.getOrNull() ?: return@mapNotNull null
                val name = numbered(root.name, taken).also { taken += it }
                Folder(name, tree, root.copyAs(name), storagePathOf(tree.authority, id))
            }
    }

    fun add(tree: Uri) {
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        changes++
    }

    fun remove(folder: Folder) {
        runCatching { resolver.releasePersistableUriPermission(folder.tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        changes++
    }

    fun find(
        path: String,
        folders: List<Folder> = folders(),
    ): Doc? {
        val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || ".." in parts) return null
        var doc = folders.firstOrNull { it.name == parts[0] }?.root ?: return null
        for (part in parts.drop(1)) doc = child(doc, part) ?: return null
        return doc
    }

    fun list(dir: Doc): List<Doc> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(dir.tree, dir.id)
        val docs = ArrayList<Doc>()
        query(uri)?.use { c -> while (c.moveToNext()) docs += c.doc(dir.tree, dir.path) }
        return docs.sortedWith(compareBy<Doc>({ !it.isDir }, { it.name.lowercase() }))
    }

    fun child(
        dir: Doc,
        name: String,
    ): Doc? = list(dir).firstOrNull { it.name == name }

    fun mkdir(
        dir: Doc,
        name: String,
    ): Doc = create(dir, name, Document.MIME_TYPE_DIR)

    fun createFile(
        dir: Doc,
        name: String,
    ): Doc = create(dir, name, mimeOf(name) ?: "application/octet-stream")

    /** Providers rename a new file whose name is taken. */
    private fun create(
        dir: Doc,
        name: String,
        mime: String,
    ): Doc {
        checkName(name)
        if (child(dir, name) != null) throw FileFailure(FileFault.Exists, name)
        val uri = DocumentsContract.createDocument(resolver, dir.uri, mime, name) ?: throw FileFailure(FileFault.CantCreate, name)
        val doc = doc(dir.tree, DocumentsContract.getDocumentId(uri), dir.path)
        // Some providers give a new file the extension of its type (notes → notes.txt): it keeps the name it was given.
        return if (doc.name != name && !doc.isDir) rename(doc, name) else doc
    }

    fun rename(
        doc: Doc,
        name: String,
    ): Doc {
        checkName(name)
        if (doc.name == name) return doc
        val parent = doc.path.substringBeforeLast('/')
        val uri = DocumentsContract.renameDocument(resolver, doc.uri, name) ?: doc.uri
        return doc(doc.tree, DocumentsContract.getDocumentId(uri), parent)
    }

    fun delete(doc: Doc) {
        if (!DocumentsContract.deleteDocument(resolver, doc.uri)) throw FileFailure(FileFault.CantDelete, doc.name)
    }

    fun openInput(doc: Doc): InputStream = resolver.openInputStream(doc.uri) ?: throw FileNotFoundException(doc.path)

    fun copyIn(
        doc: Doc,
        dest: File,
    ) {
        clearForCopy(dest)
        if (doc.isDir) {
            if (!dest.isDirectory && !dest.mkdirs()) throw FileFailure(FileFault.CantCreate, dest.name)
            // A name no folder can hold would put the copy somewhere else in Linux.
            for (c in list(doc)) if (c.name.isNotBlank() && '/' !in c.name && c.name != "." && c.name != "..") copyIn(c, File(dest, c.name))
        } else {
            (resolver.openInputStream(doc.uri) ?: throw FileNotFoundException(doc.path)).use { input ->
                dest.outputStream().use { input.copyTo(it) }
            }
            if (doc.modified > 0) dest.setLastModified(doc.modified)
        }
    }

    fun copyOut(
        src: File,
        dir: Doc,
        name: String = src.name,
        contentOf: (File) -> File = { it },
    ): Doc {
        checkName(name)
        if (!src.isDirectory && !src.isFile) throw FileFailure(FileFault.NotCopyable, src.name)
        val there = child(dir, name)
        if (src.isDirectory) {
            if (there != null && !there.isDir) throw IOException("${there.path} is a file")
            val folder = there ?: mkdir(dir, name)
            for (c in src.listFiles().orEmpty()) contentOf(c).takeIf(::copiesOut)?.let { copyOut(it, folder, c.name, contentOf) }
            return folder
        }
        if (there?.isDir == true) throw IOException("${there.path} is a folder")
        val doc = there ?: createFile(dir, name)
        src.inputStream().use { input ->
            (resolver.openOutputStream(doc.uri, "wt") ?: throw FileNotFoundException(doc.path)).use { input.copyTo(it) }
        }
        return doc
    }

    fun copyIn(
        uri: Uri,
        dir: File,
        stopped: () -> Boolean = { false },
    ): File {
        val name = nameOf(uri)
        return saveWhole(dir, name) { temp ->
            (resolver.openInputStream(uri) ?: throw FileNotFoundException(name)).use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        if (stopped()) throw CancellationException("copying $name stopped")
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                    }
                }
            }
        }
    }

    fun writeShared(
        text: CharSequence,
        dir: File,
    ): File {
        val moment = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        return saveWhole(dir, "shared-$moment.txt") { it.writeText(text.toString()) }
    }

    private fun nameOf(uri: Uri): String =
        query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME))?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            ?.substringAfterLast('/')?.takeIf { it.isNotBlank() && it != "." && it != ".." } ?: "file"

    private fun doc(
        tree: Uri,
        id: String,
        parent: String,
    ): Doc = query(DocumentsContract.buildDocumentUriUsingTree(tree, id))?.use { c -> if (c.moveToFirst()) c.doc(tree, parent) else null } ?: throw FileNotFoundException(id)

    private fun query(
        uri: Uri,
        columns: Array<String> = COLUMNS,
    ): Cursor? = resolver.query(uri, columns, null, null, null)

    private fun Cursor.doc(
        tree: Uri,
        parent: String,
    ): Doc {
        val name = getString(1).orEmpty()
        return Doc(
            tree = tree,
            id = getString(0),
            name = name,
            path = if (parent.isEmpty()) name else "$parent/$name",
            isDir = getString(2) == Document.MIME_TYPE_DIR,
            // A folder's is the provider's own business (4096 for a directory's inode).
            size = if (isNull(3) || getString(2) == Document.MIME_TYPE_DIR) 0 else getLong(3),
            modified = if (isNull(4)) 0 else getLong(4),
        )
    }

    private fun Doc.copyAs(name: String) = Doc(tree, id, name, name, isDir, size, modified)

    private companion object {
        val COLUMNS =
            arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE,
                Document.COLUMN_LAST_MODIFIED,
            )

        fun checkName(name: String) {
            if (name.isBlank() || '/' in name || name == "." || name == "..") throw FileFailure(FileFault.InvalidName)
        }
    }
}

internal fun numbered(
    name: String,
    taken: Set<String>,
): String = if (name !in taken) name else generateSequence(2) { it + 1 }.map { "$name $it" }.first { it !in taken }
