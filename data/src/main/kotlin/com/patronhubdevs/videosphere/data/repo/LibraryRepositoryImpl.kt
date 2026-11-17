package com.patronhubdevs.videosphere.data.repo

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.sqlite.db.SimpleSQLiteQuery
import com.patronhubdevs.videosphere.core.model.LibraryQuery
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.model.RefreshResult
import com.patronhubdevs.videosphere.core.model.SafRoot
import com.patronhubdevs.videosphere.core.model.Video
import com.patronhubdevs.videosphere.core.model.VideoFolder
import com.patronhubdevs.videosphere.core.repository.LibraryRepository
import com.patronhubdevs.videosphere.data.db.AppDatabase
import com.patronhubdevs.videosphere.data.db.VideoQueryBuilder
import com.patronhubdevs.videosphere.data.db.toDomain
import com.patronhubdevs.videosphere.data.db.SafRootEntity
import com.patronhubdevs.videosphere.data.db.toEntity
import com.patronhubdevs.videosphere.data.scan.MediaStoreScanner
import com.patronhubdevs.videosphere.data.scan.MetadataReader
import com.patronhubdevs.videosphere.data.scan.SafScanner
import com.patronhubdevs.videosphere.data.scan.StoragePermission
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LibraryRepositoryImpl(
    private val db: AppDatabase,
    private val resolver: ContentResolver,
    private val permission: StoragePermission,
    private val mediaStore: MediaStoreScanner,
    private val saf: SafScanner,
    private val metadata: MetadataReader,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : LibraryRepository {
    private val videos = db.videoDao()
    private val user = db.userDao()
    private val refreshLock = Mutex()

    override fun observeVideos(query: LibraryQuery): Flow<List<Video>> {
        val built = VideoQueryBuilder.build(query)
        return videos.observe(SimpleSQLiteQuery(built.sql, built.args.toTypedArray()))
            .map { rows -> rows.map { it.toDomain() } }
    }

    override fun observeFolders(): Flow<List<VideoFolder>> =
        videos.observeFolders().map { rows -> rows.map { it.toDomain() } }

    override fun observeRecentlyAdded(limit: Int): Flow<List<Video>> =
        videos.observeRecent(limit).map { rows -> rows.map { it.toDomain() } }

    override fun observeSafRoots(): Flow<List<SafRoot>> =
        user.observeSafRoots().map { rows -> rows.map { it.toDomain() } }

    override suspend fun refresh(): RefreshResult = refreshLock.withLock {
        withContext(io) {
            val errors = mutableListOf<String>()
            var denied = false

            val msRows = if (permission.hasVideoAccess()) {
                try { mediaStore.scan() } catch (e: Exception) { errors += "MediaStore: ${e.message}"; null }
            } else {
                denied = true
                emptyList() // permission revoked/never granted: drop stale MediaStore rows
            }
            if (msRows != null) videos.replaceMediaStore(msRows.map { it.toEntity() })

            for (root in user.safRoots()) {
                try {
                    val tree = Uri.parse(root.treeUri)
                    val previous = videos.bySourceRoot(root.treeUri).associateBy { it.uri }
                    val fresh = saf.scan(tree, root.label).map { v ->
                        val old = previous[v.uri]
                        // Keep already-read metadata if the file is unchanged, so refresh is cheap.
                        if (old != null && old.sizeBytes == v.sizeBytes && old.dateModifiedSec == v.dateModifiedSec) {
                            v.copy(durationMs = old.durationMs, width = old.width, height = old.height)
                        } else v
                    }
                    videos.replaceRoot(root.treeUri, fresh.map { it.toEntity(root.treeUri) })
                } catch (e: Exception) {
                    errors += "${root.label}: ${e.message}"
                }
            }
            RefreshResult(
                videoCount = videos.countAll(),
                permissionDenied = denied,
                pendingMetadata = videos.countNeedingMetadata(),
                errors = errors,
            )
        }
    }

    override suspend fun enrichMetadata(batch: Int): Int = withContext(io) {
        for (row in videos.needingMetadata(batch)) {
            val meta = metadata.read(row.uri)
            // -1 marks "tried, unreadable" so it is not retried on every pass.
            if (meta == null || meta.durationMs <= 0) videos.updateMetadata(row.uri, -1, 0, 0)
            else videos.updateMetadata(row.uri, meta.durationMs, meta.width, meta.height)
        }
        videos.countNeedingMetadata()
    }

    override suspend fun getVideo(uri: String): Video? = withContext(io) { videos.get(uri)?.toDomain() }

    override suspend fun addSafRoot(treeUri: String, label: String) {
        user.addSafRoot(SafRootEntity(treeUri, label))
    }

    override suspend fun removeSafRoot(treeUri: String) {
        withContext(io) {
            videos.deleteByRoot(treeUri)
            user.removeSafRoot(treeUri)
        }
    }

    override suspend fun describeExternal(uri: String): Video = withContext(io) {
        videos.get(uri)?.let { return@withContext it.toDomain() }
        val parsed = Uri.parse(uri)
        var name: String? = null
        var size = 0L
        try {
            resolver.query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c: Cursor ->
                    if (c.moveToFirst()) {
                        name = c.getString(0)
                        size = if (c.isNull(1)) 0 else c.getLong(1)
                    }
                }
        } catch (_: Exception) {
        }
        val display = name ?: parsed.lastPathSegment?.substringAfterLast('/') ?: "Video"
        val meta = metadata.read(uri)
        Video(
            uri = uri, displayName = display, folderKey = "external", folderName = "Opened with VideoSphere",
            sizeBytes = size, durationMs = meta?.durationMs?.coerceAtLeast(0) ?: 0,
            dateModifiedSec = System.currentTimeMillis() / 1000,
            width = meta?.width ?: 0, height = meta?.height ?: 0,
            mimeType = runCatching { resolver.getType(parsed) }.getOrNull(),
            origin = MediaOrigin.EXTERNAL,
        )
    }

    /** Human label for a freshly granted SAF tree (falls back to the document id). */
    companion object {
        fun labelFor(resolver: ContentResolver, tree: Uri): String {
            val docId = DocumentsContract.getTreeDocumentId(tree)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
            return try {
                resolver.query(docUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            } catch (_: Exception) {
                null
            } ?: docId.substringAfterLast(':').ifBlank { "Storage" }
        }
    }
}
