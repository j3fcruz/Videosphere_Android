package com.patronhubdevs.videosphere.core.repository

import com.patronhubdevs.videosphere.core.model.AppSettings
import com.patronhubdevs.videosphere.core.model.HiddenItem
import com.patronhubdevs.videosphere.core.model.HiddenKind
import com.patronhubdevs.videosphere.core.model.HistoryEntry
import com.patronhubdevs.videosphere.core.model.LibraryQuery
import com.patronhubdevs.videosphere.core.model.Playlist
import com.patronhubdevs.videosphere.core.model.RefreshResult
import com.patronhubdevs.videosphere.core.model.SafRoot
import com.patronhubdevs.videosphere.core.model.VaultItem
import com.patronhubdevs.videosphere.core.model.Video
import com.patronhubdevs.videosphere.core.model.VideoFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface LibraryRepository {
    fun observeVideos(query: LibraryQuery): Flow<List<Video>>
    fun observeFolders(): Flow<List<VideoFolder>>
    fun observeRecentlyAdded(limit: Int): Flow<List<Video>>
    fun observeSafRoots(): Flow<List<SafRoot>>

    /** Re-scans MediaStore and granted SAF trees. Never throws for missing permission; reports it instead. */
    suspend fun refresh(): RefreshResult

    /** Reads duration/resolution for up to [batch] SAF videos that lack it. Returns how many still lack it. */
    suspend fun enrichMetadata(batch: Int = 25): Int

    suspend fun getVideo(uri: String): Video?
    suspend fun addSafRoot(treeUri: String, label: String)
    suspend fun removeSafRoot(treeUri: String)

    /** Describes an arbitrary content/file URI handed to us by open-with/share without adding it to the library. */
    suspend fun describeExternal(uri: String): Video
}

interface UserDataRepository {
    fun observeFavoriteUris(): Flow<Set<String>>
    fun observeFavorites(): Flow<List<Video>>
    suspend fun setFavorite(uri: String, favorite: Boolean)

    fun observeHistory(limit: Int = 200): Flow<List<HistoryEntry>>
    fun observeContinueWatching(limit: Int = 20): Flow<List<HistoryEntry>>
    suspend fun removeHistory(uri: String)
    suspend fun clearHistory()

    fun observePlaylists(): Flow<List<Playlist>>
    fun observePlaylistVideos(playlistId: Long): Flow<List<Video>>
    suspend fun createPlaylist(name: String): Long
    suspend fun renamePlaylist(id: Long, name: String)
    suspend fun deletePlaylist(id: Long)
    suspend fun addToPlaylist(id: Long, uri: String)
    suspend fun removeFromPlaylist(id: Long, uri: String)

    fun observeHidden(): Flow<List<HiddenItem>>
    suspend fun hide(key: String, kind: HiddenKind, label: String)
    suspend fun unhide(key: String)
}

interface SettingsRepository {
    val settings: Flow<AppSettings>

    /** Synchronous snapshot of the latest value for non-suspending callers (coordinator). */
    val current: StateFlow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

sealed interface VaultResult {
    data object Ok : VaultResult
    data object WrongPassphrase : VaultResult
    data class Failed(val message: String) : VaultResult
}

interface VaultRepository {
    val isInitialized: Boolean
    val unlocked: StateFlow<Boolean>
    fun observeItems(): Flow<List<VaultItem>>
    suspend fun setUp(passphrase: CharArray): VaultResult
    suspend fun unlock(passphrase: CharArray): VaultResult
    fun lock()

    /** Encrypts a copy of [sourceUri]. The original is never modified or deleted. */
    suspend fun importVideo(sourceUri: String, displayName: String): VaultResult
    suspend fun delete(id: String)

    /** Destroys the key material and every vault file. Irreversible. */
    suspend fun destroyEverything()

    /**
     * Reconciles encrypted files with the database index (see VaultReconciler for the safety rules). Needs the vault
     * to be unlocked; returns an empty report otherwise. Idempotent and safe to call repeatedly.
     */
    suspend fun reconcile(): com.patronhubdevs.videosphere.core.vault.VaultReconciler.Report
}
