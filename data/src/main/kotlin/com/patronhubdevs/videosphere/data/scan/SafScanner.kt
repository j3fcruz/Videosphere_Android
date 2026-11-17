package com.patronhubdevs.videosphere.data.scan

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import com.patronhubdevs.videosphere.core.format.MediaExtensions
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.model.Video

/** Walks a Storage Access Framework tree the user granted. Metadata (duration) is filled in lazily later. */
class SafScanner(private val resolver: ContentResolver) {

    class Entry(val docId: String, val name: String, val mime: String?, val size: Long, val modifiedMs: Long)

    fun scan(treeUri: Uri, rootLabel: String, maxDepth: Int = 12): List<Video> {
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val out = ArrayList<Video>()
        walk(treeUri, rootDocId, rootLabel, 0, maxDepth, out)
        return out
    }

    private fun walk(tree: Uri, parentId: String, parentName: String, depth: Int, maxDepth: Int, out: MutableList<Video>) {
        if (depth > maxDepth) return
        for (e in list(tree, parentId)) {
            if (e.mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                walk(tree, e.docId, e.name, depth + 1, maxDepth, out)
            } else if (isVideo(e)) {
                out += Video(
                    uri = DocumentsContract.buildDocumentUriUsingTree(tree, e.docId).toString(),
                    displayName = e.name,
                    folderKey = "saf:$tree#$parentId",
                    folderName = parentName,
                    sizeBytes = e.size,
                    durationMs = 0,
                    dateModifiedSec = e.modifiedMs / 1000,
                    width = 0,
                    height = 0,
                    mimeType = e.mime,
                    origin = MediaOrigin.SAF,
                )
            }
        }
    }

    /** Lists the direct children of a document in a tree. Public so subtitle lookup can reuse it. */
    fun list(tree: Uri, parentDocId: String): List<Entry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val out = ArrayList<Entry>()
        try {
            resolver.query(children, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    out += Entry(
                        docId = c.getString(0),
                        name = c.getString(1) ?: continue,
                        mime = c.getString(2),
                        size = if (c.isNull(3)) 0 else c.getLong(3),
                        modifiedMs = if (c.isNull(4)) 0 else c.getLong(4),
                    )
                }
            }
        } catch (_: SecurityException) {
            // Grant revoked or folder removed: treat as empty so a refresh never crashes.
        } catch (_: IllegalArgumentException) {
        }
        return out
    }

    private fun isVideo(e: Entry) =
        e.mime?.startsWith("video/") == true || MediaExtensions.isVideoFileName(e.name)
}
