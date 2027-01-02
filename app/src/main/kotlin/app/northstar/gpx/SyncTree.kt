package app.northstar.gpx

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

/** The files and folders in the sync folder ([SyncFolder]), each known by its id. Android's in the app, a folder in memory in the tests. */
internal interface SyncTree {
    class Child(val id: String, val name: String, val isDir: Boolean, val size: Long, val modifiedMs: Long)

    /** The rider's permission is still there. */
    val readable: Boolean
    fun children(parentId: String): List<Child>
    /** Creates a folder or file and returns its id. */
    fun create(parentId: String, name: String, dir: Boolean): String
    fun read(id: String): InputStream
    /** Replaces the content. */
    fun write(id: String): OutputStream
    /** Returns the id, which may be another one then. */
    fun rename(id: String, name: String): String
}

/** The folder [tree] from Android's folder picker. */
internal class DocumentTree(private val resolver: ContentResolver, private val tree: Uri) : SyncTree {
    override val readable get() = resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }

    override fun children(parentId: String): List<SyncTree.Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val cols = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        return requireNotNull(resolver.query(uri, cols, null, null, null)) { "cannot list $parentId" }.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    add(SyncTree.Child(c.getString(0), name, c.getString(2) == Document.MIME_TYPE_DIR, if (c.isNull(3)) 0 else c.getLong(3), if (c.isNull(4)) 0 else c.getLong(4)))
                }
            }
        }
    }

    override fun create(parentId: String, name: String, dir: Boolean): String {
        val uri = DocumentsContract.createDocument(resolver, uri(parentId), if (dir) Document.MIME_TYPE_DIR else MIME_ANY, name)
        return DocumentsContract.getDocumentId(requireNotNull(uri) { "cannot create $name" })
    }

    override fun read(id: String): InputStream = requireNotNull(resolver.openInputStream(uri(id))) { "cannot open $id" }

    override fun write(id: String): OutputStream = OnDisk(requireNotNull(resolver.openOutputStream(uri(id), "wt")) { "cannot write $id" })

    override fun rename(id: String, name: String): String =
        DocumentsContract.renameDocument(resolver, uri(id), name)?.let(DocumentsContract::getDocumentId) ?: id

    private fun uri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    /** Closed only when the content is on the storage: a tablet wired to the ignition loses its power without warning. */
    private class OnDisk(private val out: OutputStream) : OutputStream() {
        override fun write(b: Int) = out.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        override fun flush() = out.flush()
        override fun close() {
            out.use {
                it.flush()
                runCatching { (it as? FileOutputStream)?.fd?.sync() } // some apps hand over a pipe, which has nothing to sync
            }
        }
    }

    private companion object {
        /** Keeps the file name exactly as given (a typed MIME type may make providers add an extension). */
        const val MIME_ANY = "application/octet-stream"
    }
}
