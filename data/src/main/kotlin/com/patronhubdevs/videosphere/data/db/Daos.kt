package com.patronhubdevs.videosphere.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

data class FolderRow(
    val folderKey: String,
    val folderName: String,
    val videoCount: Int,
    val totalBytes: Long,
    val origin: String,
    val isHidden: Boolean,
)

@Dao
abstract class VideoDao {
    @RawQuery(observedEntities = [VideoEntity::class, HiddenEntity::class])
    abstract fun observe(query: SupportSQLiteQuery): Flow<List<VideoEntity>>

    @Query(
        """SELECT * FROM videos
           WHERE folderKey NOT IN (SELECT key FROM hidden) AND uri NOT IN (SELECT key FROM hidden)
           ORDER BY dateModifiedSec DESC LIMIT :limit""",
    )
    abstract fun observeRecent(limit: Int): Flow<List<VideoEntity>>

    @Query(
        """SELECT v.folderKey AS folderKey, v.folderName AS folderName, COUNT(*) AS videoCount,
                  SUM(v.sizeBytes) AS totalBytes, v.origin AS origin,
                  (v.folderKey IN (SELECT key FROM hidden)) AS isHidden
           FROM videos v GROUP BY v.folderKey ORDER BY v.folderName COLLATE NOCASE""",
    )
    abstract fun observeFolders(): Flow<List<FolderRow>>

    @Query("SELECT * FROM videos WHERE uri = :uri")
    abstract suspend fun get(uri: String): VideoEntity?

    @Query("SELECT * FROM videos WHERE sourceRoot = :root")
    abstract suspend fun bySourceRoot(root: String): List<VideoEntity>

    @Query("SELECT * FROM videos WHERE origin = 'SAF' AND durationMs = 0 LIMIT :limit")
    abstract suspend fun needingMetadata(limit: Int): List<VideoEntity>

    @Query("SELECT COUNT(*) FROM videos")
    abstract suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM videos WHERE origin = 'SAF' AND durationMs = 0")
    abstract suspend fun countNeedingMetadata(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(rows: List<VideoEntity>)

    @Query("DELETE FROM videos WHERE origin = 'MEDIA_STORE'")
    abstract suspend fun deleteMediaStore()

    @Query("DELETE FROM videos WHERE sourceRoot = :root")
    abstract suspend fun deleteByRoot(root: String)

    @Transaction
    open suspend fun replaceMediaStore(rows: List<VideoEntity>) {
        deleteMediaStore()
        upsert(rows)
    }

    @Transaction
    open suspend fun replaceRoot(root: String, rows: List<VideoEntity>) {
        deleteByRoot(root)
        upsert(rows)
    }

    @Query("UPDATE videos SET durationMs = :duration, width = :w, height = :h WHERE uri = :uri")
    abstract suspend fun updateMetadata(uri: String, duration: Long, w: Int, h: Int)
}

@Dao
abstract class UserDao {
    // favorites
    @Query("SELECT uri FROM favorites")
    abstract fun observeFavoriteUris(): Flow<List<String>>

    @Query(
        """SELECT v.* FROM videos v JOIN favorites f ON f.uri = v.uri
           WHERE v.folderKey NOT IN (SELECT key FROM hidden) AND v.uri NOT IN (SELECT key FROM hidden)
           ORDER BY f.addedAt DESC""",
    )
    abstract fun observeFavorites(): Flow<List<VideoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun addFavorite(f: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE uri = :uri")
    abstract suspend fun removeFavorite(uri: String)

    // history
    @Query("SELECT * FROM history ORDER BY lastPlayedAt DESC LIMIT :limit")
    abstract fun observeHistory(limit: Int): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE completed = 0 AND positionMs > 0 ORDER BY lastPlayedAt DESC LIMIT :limit")
    abstract fun observeContinueWatching(limit: Int): Flow<List<HistoryEntity>>

    @Query("SELECT positionMs FROM history WHERE uri = :uri AND completed = 0")
    abstract suspend fun savedPosition(uri: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertHistory(h: HistoryEntity)

    @Query("DELETE FROM history WHERE uri = :uri")
    abstract suspend fun deleteHistory(uri: String)

    @Query("DELETE FROM history")
    abstract suspend fun clearHistory()

    // playlists
    @Query(
        """SELECT p.id AS id, p.name AS name, p.createdAt AS createdAt,
                  (SELECT COUNT(*) FROM playlist_items i WHERE i.playlistId = p.id) AS itemCount
           FROM playlists p ORDER BY p.createdAt DESC""",
    )
    abstract fun observePlaylists(): Flow<List<PlaylistRow>>

    @Query(
        """SELECT v.* FROM videos v JOIN playlist_items i ON i.uri = v.uri
           WHERE i.playlistId = :id AND v.folderKey NOT IN (SELECT key FROM hidden) AND v.uri NOT IN (SELECT key FROM hidden)
           ORDER BY i.position""",
    )
    abstract fun observePlaylistVideos(id: Long): Flow<List<VideoEntity>>

    @Insert
    abstract suspend fun insertPlaylist(p: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    abstract suspend fun renamePlaylist(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    abstract suspend fun deletePlaylistRow(id: Long)

    @Query("DELETE FROM playlist_items WHERE playlistId = :id")
    abstract suspend fun deletePlaylistItems(id: Long)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_items WHERE playlistId = :id")
    abstract suspend fun nextPosition(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertPlaylistItem(i: PlaylistItemEntity)

    @Query("DELETE FROM playlist_items WHERE playlistId = :id AND uri = :uri")
    abstract suspend fun deletePlaylistItem(id: Long, uri: String)

    @Transaction
    open suspend fun deletePlaylist(id: Long) {
        deletePlaylistItems(id)
        deletePlaylistRow(id)
    }

    @Transaction
    open suspend fun addToPlaylist(id: Long, uri: String) {
        insertPlaylistItem(PlaylistItemEntity(id, uri, nextPosition(id)))
    }

    // hidden
    @Query("SELECT * FROM hidden ORDER BY label COLLATE NOCASE")
    abstract fun observeHidden(): Flow<List<HiddenEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun hide(h: HiddenEntity)

    @Query("DELETE FROM hidden WHERE key = :key")
    abstract suspend fun unhide(key: String)

    // saf roots
    @Query("SELECT * FROM saf_roots ORDER BY label COLLATE NOCASE")
    abstract fun observeSafRoots(): Flow<List<SafRootEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun addSafRoot(r: SafRootEntity)

    @Query("SELECT * FROM saf_roots")
    abstract suspend fun safRoots(): List<SafRootEntity>

    @Query("DELETE FROM saf_roots WHERE treeUri = :uri")
    abstract suspend fun removeSafRoot(uri: String)

    // vault
    @Query("SELECT * FROM vault_items ORDER BY addedAt DESC")
    abstract fun observeVault(): Flow<List<VaultItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertVaultItem(v: VaultItemEntity)

    @Query("DELETE FROM vault_items WHERE id = :id")
    abstract suspend fun deleteVaultItem(id: String)

    @Query("SELECT id FROM vault_items")
    abstract suspend fun vaultIds(): List<String>

    @Query("DELETE FROM vault_items")
    abstract suspend fun clearVault()
}

data class PlaylistRow(val id: Long, val name: String, val createdAt: Long, val itemCount: Int)
