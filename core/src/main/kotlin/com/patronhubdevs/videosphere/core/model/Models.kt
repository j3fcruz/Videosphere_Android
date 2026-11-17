package com.patronhubdevs.videosphere.core.model

enum class MediaOrigin { MEDIA_STORE, SAF, VAULT, EXTERNAL }

data class Video(
    val uri: String,
    val displayName: String,
    val folderKey: String,
    val folderName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val dateModifiedSec: Long,
    val width: Int,
    val height: Int,
    val mimeType: String?,
    val origin: MediaOrigin,
) {
    val extension: String get() = displayName.substringAfterLast('.', "").lowercase()
    val resolutionLabel: String? get() = if (width > 0 && height > 0) "${width}x$height" else null
}

data class VideoFolder(
    val key: String,
    val name: String,
    val videoCount: Int,
    val totalBytes: Long,
    val origin: MediaOrigin,
    val isHidden: Boolean,
)

data class Playlist(val id: Long, val name: String, val itemCount: Int, val createdAt: Long)

data class HistoryEntry(
    val uri: String,
    val displayName: String,
    val lastPlayedAt: Long,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
) {
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

enum class HiddenKind { FOLDER, VIDEO }

data class HiddenItem(val key: String, val kind: HiddenKind, val label: String)

data class SafRoot(val treeUri: String, val label: String)

data class VaultItem(val id: String, val name: String, val sizeBytes: Long, val addedAt: Long)

data class RefreshResult(
    val videoCount: Int = 0,
    val permissionDenied: Boolean = false,
    /** SAF videos whose duration/resolution have not been read yet; call refresh again to continue. */
    val pendingMetadata: Int = 0,
    val errors: List<String> = emptyList(),
)

enum class SortField { NAME, SIZE, DATE, DURATION }
enum class SortDirection { ASC, DESC }
data class SortOrder(val field: SortField = SortField.DATE, val direction: SortDirection = SortDirection.DESC)

data class LibraryQuery(
    val search: String = "",
    val sort: SortOrder = SortOrder(),
    val folderKey: String? = null,
    /** Only meaningful with [folderKey]: lets the user open a folder they hid. */
    val includeHidden: Boolean = false,
)
