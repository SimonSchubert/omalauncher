package dev.omalauncher.storage

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import dev.omalauncher.App
import dev.omalauncher.linux.GuestFs
import java.io.File
import java.io.FileNotFoundException
import java.util.Base64

internal object GuestDocIds {
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    fun encode(path: String): String = encoder.encodeToString(path.toByteArray(Charsets.UTF_8))

    fun decode(id: String): String? =
        runCatching { String(decoder.decode(id), Charsets.UTF_8) }
            .getOrNull()
            ?.takeIf { it.startsWith('/') && '\u0000' !in it }
}

class GuestDocumentsProvider : DocumentsProvider() {
    private val guest: GuestFs
        get() = (requireNotNull(context).applicationContext as App).runtime.proot.guestFs

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor =
        MatrixCursor(projection ?: ROOT_COLUMNS)

    override fun queryDocument(
        documentId: String,
        projection: Array<out String>?,
    ): Cursor {
        val (path, file) = locate(documentId)
        return docCursor(projection, listOf(row(path, file)))
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val (parentPath, parent) = locate(parentDocumentId)
        if (!parent.isDirectory) throw FileNotFoundException(parentDocumentId)
        val rows =
            guest.list(parentPath, showHidden = true).mapNotNull { entry ->
                if (entry.name.isEmpty() || entry.name == "." || entry.name == ".." || '/' in entry.name) return@mapNotNull null
                val childPath = guest.child(parentPath, entry.name)
                val child = runCatching { guest.host(childPath) }.getOrNull() ?: return@mapNotNull null
                if (!child.isDirectory && !child.isFile) return@mapNotNull null
                row(childPath, child)
            }
        return docCursor(projection, rows)
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        cancellationSignal: CancellationSignal?,
    ): ParcelFileDescriptor {
        if (mode != "r") throw UnsupportedOperationException("read-only")
        val (_, file) = locate(documentId)
        if (!file.isFile) throw FileNotFoundException(documentId)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getDocumentType(documentId: String): String {
        val (path, file) = locate(documentId)
        return mime(path, file)
    }

    override fun isChildDocument(
        parentDocumentId: String,
        documentId: String,
    ): Boolean {
        val parent = validPath(parentDocumentId) ?: return false
        val child = validPath(documentId) ?: return false
        if (parent == child) return false
        return child.startsWith(if (parent == "/") "/" else "$parent/")
    }

    private fun locate(id: String): Pair<String, File> {
        val path = validPath(id) ?: throw FileNotFoundException(id)
        val file = runCatching { guest.host(path) }.getOrElse { throw FileNotFoundException(id) }
        if (!file.exists()) throw FileNotFoundException(id)
        return path to file
    }

    private fun validPath(id: String): String? {
        val path = GuestDocIds.decode(id) ?: return null
        val normalized = guest.normalize(path)
        return path.takeIf { it == normalized }
    }

    private fun row(
        path: String,
        file: File,
    ): DocRow {
        val directory = file.isDirectory
        return DocRow(
            id = GuestDocIds.encode(path),
            name = path.substringAfterLast('/').ifEmpty { "/" },
            directory = directory,
            size = if (directory) 0 else file.length(),
            modified = file.lastModified(),
        )
    }

    private fun mime(
        path: String,
        file: File,
    ): String {
        if (file.isDirectory) return Document.MIME_TYPE_DIR
        if (!file.isFile) throw FileNotFoundException(path)
        return mimeOf(path.substringAfterLast('/')) ?: "application/octet-stream"
    }

    private fun docCursor(
        projection: Array<out String>?,
        rows: List<DocRow>,
    ): Cursor {
        val columns = projection ?: DOC_COLUMNS
        val cursor = MatrixCursor(columns)
        for (row in rows) {
            val values = arrayOfNulls<Any?>(columns.size)
            for ((index, column) in columns.withIndex()) {
                values[index] =
                    when (column) {
                        Document.COLUMN_DOCUMENT_ID -> row.id
                        Document.COLUMN_DISPLAY_NAME -> row.name
                        Document.COLUMN_MIME_TYPE -> if (row.directory) Document.MIME_TYPE_DIR else mimeOf(row.name) ?: "application/octet-stream"
                        Document.COLUMN_SIZE -> row.size
                        Document.COLUMN_LAST_MODIFIED -> row.modified
                        Document.COLUMN_FLAGS -> 0
                        else -> null
                    }
            }
            cursor.addRow(values)
        }
        return cursor
    }

    private data class DocRow(
        val id: String,
        val name: String,
        val directory: Boolean,
        val size: Long,
        val modified: Long,
    )

    companion object {
        fun authority(context: Context): String = context.packageName + ".guestdocs"

        fun uriFor(
            context: Context,
            path: String,
        ): Uri {
            val id = GuestDocIds.encode(path)
            val tree = DocumentsContract.buildTreeDocumentUri(authority(context), id)
            return DocumentsContract.buildDocumentUriUsingTree(tree, id)
        }

        private val DOC_COLUMNS =
            arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE,
                Document.COLUMN_LAST_MODIFIED,
                Document.COLUMN_FLAGS,
            )

        private val ROOT_COLUMNS =
            arrayOf(
                Root.COLUMN_ROOT_ID,
                Root.COLUMN_DOCUMENT_ID,
                Root.COLUMN_TITLE,
                Root.COLUMN_FLAGS,
                Root.COLUMN_ICON,
                Root.COLUMN_MIME_TYPES,
            )
    }
}
