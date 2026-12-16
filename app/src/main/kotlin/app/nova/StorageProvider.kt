package app.nova

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import app.nova.core.common.FileOps
import java.io.File
import java.io.FileNotFoundException

/**
 * Lists FellasFile in the system file chooser (open, save and pick-folder requests from other apps).
 * Only the system may call it (MANAGE_DOCUMENTS) and it never leaves shared storage.
 */
class StorageProvider : DocumentsProvider() {
    private val root: File get() = Environment.getExternalStorageDirectory().canonicalFile

    private val rootColumns = arrayOf(
        Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_FLAGS, Root.COLUMN_ICON,
    )
    private val documentColumns = arrayOf(
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
    )

    override fun onCreate() = true

    private fun inside(file: File): Boolean = file.path == root.path || file.path.startsWith(root.path + File.separator)

    /** A document id is the canonical path; anything outside shared storage is refused. */
    private fun fileFor(id: String): File {
        val file = File(id).canonicalFile
        if (!inside(file) || !file.exists()) throw FileNotFoundException("Not found")
        return file
    }

    private fun mime(file: File): String = if (file.isDirectory) {
        Document.MIME_TYPE_DIR
    } else {
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
    }

    private fun add(cursor: MatrixCursor, file: File) {
        var flags = 0
        if (file.isDirectory) {
            flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
        } else {
            flags = flags or Document.FLAG_SUPPORTS_WRITE
        }
        if (file != root) flags = flags or Document.FLAG_SUPPORTS_DELETE
        cursor.newRow()
            .add(Document.COLUMN_DOCUMENT_ID, file.path)
            .add(Document.COLUMN_DISPLAY_NAME, file.name)
            .add(Document.COLUMN_MIME_TYPE, mime(file))
            .add(Document.COLUMN_SIZE, if (file.isDirectory) null else file.length())
            .add(Document.COLUMN_LAST_MODIFIED, file.lastModified())
            .add(Document.COLUMN_FLAGS, flags)
    }

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val cursor = MatrixCursor(rootColumns)
        cursor.newRow()
            .add(Root.COLUMN_ROOT_ID, "shared")
            .add(Root.COLUMN_DOCUMENT_ID, root.path)
            .add(Root.COLUMN_TITLE, context?.getString(R.string.app_name))
            .add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD or Root.FLAG_LOCAL_ONLY)
            .add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
        MatrixCursor(documentColumns).also { add(it, fileFor(documentId)) }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor {
        val cursor = MatrixCursor(documentColumns)
        fileFor(parentDocumentId).listFiles().orEmpty()
            .filter { !it.name.startsWith(".") && inside(it.canonicalFile) }
            .forEach { add(cursor, it) }
        return cursor
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean =
        File(documentId).canonicalPath.startsWith(File(parentDocumentId).canonicalPath + File.separator)

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
        ParcelFileDescriptor.open(fileFor(documentId), ParcelFileDescriptor.parseMode(mode))

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val parent = fileFor(parentDocumentId)
        if (!FileOps.isValidName(displayName)) throw FileNotFoundException("Invalid name")
        val target = FileOps.uniqueTarget(parent, displayName)
        val made = if (mimeType == Document.MIME_TYPE_DIR) target.mkdir() else target.createNewFile()
        if (!made) throw FileNotFoundException("Cannot create")
        return target.path
    }

    /** Another app's delete goes to the app trash, so it can be undone. */
    override fun deleteDocument(documentId: String) {
        val file = fileFor(documentId)
        if (file == root) throw FileNotFoundException("Cannot delete storage")
        app.nova.core.common.Trash(File(root, TRASH_DIR)).put(file)
    }
}
