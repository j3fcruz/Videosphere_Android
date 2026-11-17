package com.patronhubdevs.videosphere.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "videos", indices = [Index("folderKey"), Index("origin"), Index("sourceRoot")])
data class VideoEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val folderKey: String,
    val folderName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val dateModifiedSec: Long,
    val width: Int,
    val height: Int,
    val mimeType: String?,
    val origin: String,
    /** SAF tree URI this row came from; empty for MediaStore rows. Used to replace a root atomically. */
    val sourceRoot: String = "",
)

@Entity(tableName = "favorites")
data class FavoriteEntity(@PrimaryKey val uri: String, val addedAt: Long)

@Entity(tableName = "history", indices = [Index("lastPlayedAt")])
data class HistoryEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val lastPlayedAt: Long,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(
    tableName = "playlist_items",
    primaryKeys = ["playlistId", "uri"],
    indices = [Index("uri")],
)
data class PlaylistItemEntity(val playlistId: Long, val uri: String, val position: Int)

@Entity(tableName = "hidden")
data class HiddenEntity(@PrimaryKey val key: String, val kind: String, val label: String)

@Entity(tableName = "saf_roots")
data class SafRootEntity(@PrimaryKey val treeUri: String, val label: String)

/** Names are stored encrypted (see VaultKeyManager) so file names do not leak while the vault is locked. */
@Entity(tableName = "vault_items")
data class VaultItemEntity(
    @PrimaryKey val id: String,
    val nameEnc: String,
    val sizeBytes: Long,
    val addedAt: Long,
)
