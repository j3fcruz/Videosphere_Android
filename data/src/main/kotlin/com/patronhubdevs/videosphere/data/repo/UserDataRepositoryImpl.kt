package com.patronhubdevs.videosphere.data.repo

import com.patronhubdevs.videosphere.core.model.HiddenItem
import com.patronhubdevs.videosphere.core.model.HiddenKind
import com.patronhubdevs.videosphere.core.model.HistoryEntry
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.model.Playlist
import com.patronhubdevs.videosphere.core.model.Video
import com.patronhubdevs.videosphere.core.playback.ProgressStore
import com.patronhubdevs.videosphere.core.playback.QueueItem
import com.patronhubdevs.videosphere.core.repository.UserDataRepository
import com.patronhubdevs.videosphere.data.db.FavoriteEntity
import com.patronhubdevs.videosphere.data.db.HiddenEntity
import com.patronhubdevs.videosphere.data.db.HistoryEntity
import com.patronhubdevs.videosphere.data.db.PlaylistEntity
import com.patronhubdevs.videosphere.data.db.UserDao
import com.patronhubdevs.videosphere.data.db.toDomain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class UserDataRepositoryImpl(
    private val dao: UserDao,
    private val now: () -> Long = System::currentTimeMillis,
) : UserDataRepository {
    override fun observeFavoriteUris(): Flow<Set<String>> = dao.observeFavoriteUris().map { it.toSet() }
    override fun observeFavorites(): Flow<List<Video>> = dao.observeFavorites().map { r -> r.map { it.toDomain() } }

    override suspend fun setFavorite(uri: String, favorite: Boolean) {
        if (favorite) dao.addFavorite(FavoriteEntity(uri, now())) else dao.removeFavorite(uri)
    }

    override fun observeHistory(limit: Int): Flow<List<HistoryEntry>> =
        dao.observeHistory(limit).map { r -> r.map { it.toDomain() } }

    override fun observeContinueWatching(limit: Int): Flow<List<HistoryEntry>> =
        dao.observeContinueWatching(limit).map { r -> r.map { it.toDomain() } }

    override suspend fun removeHistory(uri: String) = dao.deleteHistory(uri)
    override suspend fun clearHistory() = dao.clearHistory()

    override fun observePlaylists(): Flow<List<Playlist>> = dao.observePlaylists().map { r -> r.map { it.toDomain() } }
    override fun observePlaylistVideos(playlistId: Long): Flow<List<Video>> =
        dao.observePlaylistVideos(playlistId).map { r -> r.map { it.toDomain() } }

    override suspend fun createPlaylist(name: String): Long {
        require(name.isNotBlank()) { "Playlist name must not be blank" }
        return dao.insertPlaylist(PlaylistEntity(name = name.trim(), createdAt = now()))
    }

    override suspend fun renamePlaylist(id: Long, name: String) {
        require(name.isNotBlank()) { "Playlist name must not be blank" }
        dao.renamePlaylist(id, name.trim())
    }

    override suspend fun deletePlaylist(id: Long) = dao.deletePlaylist(id)
    override suspend fun addToPlaylist(id: Long, uri: String) = dao.addToPlaylist(id, uri)
    override suspend fun removeFromPlaylist(id: Long, uri: String) = dao.deletePlaylistItem(id, uri)

    override fun observeHidden(): Flow<List<HiddenItem>> = dao.observeHidden().map { r -> r.map { it.toDomain() } }
    override suspend fun hide(key: String, kind: HiddenKind, label: String) = dao.hide(HiddenEntity(key, kind.name, label))
    override suspend fun unhide(key: String) = dao.unhide(key)
}

/** Writes resume positions / history. Vault playback is never recorded. */
class RoomProgressStore(
    private val dao: UserDao,
    private val now: () -> Long = System::currentTimeMillis,
) : ProgressStore {
    override suspend fun savedPosition(uri: String): Long? = dao.savedPosition(uri)

    override suspend fun record(item: QueueItem, positionMs: Long, durationMs: Long, completed: Boolean) {
        if (item.origin == MediaOrigin.VAULT) return
        dao.upsertHistory(HistoryEntity(item.key, item.title, now(), positionMs, durationMs, completed))
    }
}
