package com.patronhubdevs.videosphere.ui

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.videosphere.core.model.AppSettings
import com.patronhubdevs.videosphere.core.model.HiddenItem
import com.patronhubdevs.videosphere.core.model.HiddenKind
import com.patronhubdevs.videosphere.core.model.HistoryEntry
import com.patronhubdevs.videosphere.core.model.LibraryQuery
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.model.Playlist
import com.patronhubdevs.videosphere.core.model.SafRoot
import com.patronhubdevs.videosphere.core.model.Video
import com.patronhubdevs.videosphere.core.model.VideoFolder
import com.patronhubdevs.videosphere.core.playback.QueueItem
import com.patronhubdevs.videosphere.core.playback.toQueueItem
import com.patronhubdevs.videosphere.core.repository.LibraryRepository
import com.patronhubdevs.videosphere.core.repository.SettingsRepository
import com.patronhubdevs.videosphere.core.repository.UserDataRepository
import com.patronhubdevs.videosphere.core.repository.VaultRepository
import com.patronhubdevs.videosphere.data.repo.LibraryRepositoryImpl
import com.patronhubdevs.videosphere.data.scan.StoragePermission
import com.patronhubdevs.videosphere.data.thumb.ThumbnailLoader
import com.patronhubdevs.videosphere.player.PlaybackSession
import com.patronhubdevs.videosphere.player.PlayerActivity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Single activity-scoped view model for the library screens. Lists expose `null` while the first query is
 * in flight so screens can show a loading state distinct from a genuinely empty library.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val library: LibraryRepository,
    private val user: UserDataRepository,
    private val settingsRepo: SettingsRepository,
    private val permission: StoragePermission,
    val vault: VaultRepository,
    val session: PlaybackSession,
    val thumbnails: ThumbnailLoader,
) : ViewModel() {

    val settings: StateFlow<AppSettings> =
        settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val search = MutableStateFlow("")

    val videos: StateFlow<List<Video>?> =
        combine(search.debounce(200), settings.map { it.sort }.distinctUntilChanged()) { q, s -> LibraryQuery(q, s) }
            .flatMapLatest { library.observeVideos(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val folders: StateFlow<List<VideoFolder>?> =
        library.observeFolders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val recent: StateFlow<List<Video>> =
        library.observeRecentlyAdded(20).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteUris: StateFlow<Set<String>> =
        user.observeFavoriteUris().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val favorites: StateFlow<List<Video>?> =
        user.observeFavorites().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val history: StateFlow<List<HistoryEntry>?> =
        user.observeHistory().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val continueWatching: StateFlow<List<HistoryEntry>> =
        user.observeContinueWatching().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<Playlist>?> =
        user.observePlaylists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val hidden: StateFlow<List<HiddenItem>> =
        user.observeHidden().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val safRoots: StateFlow<List<SafRoot>> =
        library.observeSafRoots().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _access = MutableStateFlow(permission.hasVideoAccess())
    val hasVideoAccess: StateFlow<Boolean> = _access.asStateFlow()
    val partialAccess: Boolean get() = permission.isPartialAccess()
    val requiredPermissions: Array<String> get() = permission.requiredPermissions()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()
    private val _pendingMetadata = MutableStateFlow(0)
    val pendingMetadata: StateFlow<Int> = _pendingMetadata.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Folder currently opened from the Folders tab (kept here so unusual folder keys never go through route strings). */
    val selectedFolder = MutableStateFlow<VideoFolder?>(null)
    val selectedPlaylist = MutableStateFlow<Playlist?>(null)

    private var refreshJob: Job? = null

    init {
        refresh() // one scan at startup; there is no background watcher.
    }

    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            _refreshing.value = true
            var pending = 0
            try {
                val r = library.refresh()
                _access.value = permission.hasVideoAccess()
                pending = r.pendingMetadata
                if (r.errors.isNotEmpty()) _messages.tryEmit("Some locations could not be read: ${r.errors.first()}")
            } catch (e: Exception) {
                _messages.tryEmit("Refresh failed: ${e.message}")
            } finally {
                _refreshing.value = false
            }
            // Metadata for SAF files is read lazily in small batches so the UI stays responsive.
            _pendingMetadata.value = pending
            while (pending > 0 && isActive) {
                pending = library.enrichMetadata()
                _pendingMetadata.value = pending
            }
        }
    }

    fun onPermissionResult() {
        _access.value = permission.hasVideoAccess()
        refresh()
    }

    fun folderVideos(folder: VideoFolder): Flow<List<Video>> =
        combine(search.debounce(200), settings.map { it.sort }.distinctUntilChanged()) { q, s ->
            LibraryQuery(search = q, sort = s, folderKey = folder.key, includeHidden = folder.isHidden)
        }.flatMapLatest { library.observeVideos(it) }

    fun playlistVideos(id: Long): Flow<List<Video>> = user.observePlaylistVideos(id)

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepo.update(transform) }
    }

    fun toggleFavorite(video: Video) {
        viewModelScope.launch { user.setFavorite(video.uri, video.uri !in favoriteUris.value) }
    }

    fun createPlaylist(name: String, thenAdd: Video? = null) {
        viewModelScope.launch {
            runCatching { user.createPlaylist(name) }
                .onSuccess { id -> thenAdd?.let { user.addToPlaylist(id, it.uri) } }
                .onFailure { _messages.tryEmit(it.message ?: "Could not create playlist") }
        }
    }

    fun renamePlaylist(id: Long, name: String) {
        viewModelScope.launch { runCatching { user.renamePlaylist(id, name) }.onFailure { _messages.tryEmit(it.message ?: "Rename failed") } }
    }

    fun deletePlaylist(id: Long) = viewModelScope.launch { user.deletePlaylist(id) }
    fun addToPlaylist(id: Long, video: Video) = viewModelScope.launch { user.addToPlaylist(id, video.uri); _messages.tryEmit("Added to playlist") }
    fun removeFromPlaylist(id: Long, video: Video) = viewModelScope.launch { user.removeFromPlaylist(id, video.uri) }

    fun hideFolder(f: VideoFolder, hide: Boolean) {
        viewModelScope.launch { if (hide) user.hide(f.key, HiddenKind.FOLDER, f.name) else user.unhide(f.key) }
    }

    fun hideVideo(v: Video) = viewModelScope.launch { user.hide(v.uri, HiddenKind.VIDEO, v.displayName); _messages.tryEmit("Hidden. Restore it in Settings → Hidden items.") }
    fun unhide(key: String) = viewModelScope.launch { user.unhide(key) }

    fun removeHistory(uri: String) = viewModelScope.launch { user.removeHistory(uri) }
    fun clearHistory() = viewModelScope.launch { user.clearHistory() }

    fun addStorageRoot(context: Context, treeUri: android.net.Uri) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val label = LibraryRepositoryImpl.labelFor(context.contentResolver, treeUri)
                library.addSafRoot(treeUri.toString(), label)
            }.onFailure { _messages.tryEmit("Could not use that folder: ${it.message}") }
            refresh()
        }
    }

    fun removeStorageRoot(context: Context, root: SafRoot) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(root.treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            library.removeSafRoot(root.treeUri)
        }
    }

    fun clearThumbnailCache() {
        thumbnails.clear()
        _messages.tryEmit("Thumbnail cache cleared")
    }

    fun play(context: Context, list: List<Video>, index: Int) {
        if (list.isEmpty()) return
        launchPlayer(context, list.map { it.toQueueItem() }, index)
    }

    fun playHistory(context: Context, entry: HistoryEntry) {
        launchPlayer(context, listOf(QueueItem(entry.uri, entry.displayName, originOf(entry.uri))), 0)
    }

    fun playVault(context: Context, items: List<QueueItem>, index: Int) = launchPlayer(context, items, index)

    private fun launchPlayer(context: Context, items: List<QueueItem>, index: Int) {
        session.open(items, index)
        context.startActivity(Intent(context, PlayerActivity::class.java))
    }

    private fun originOf(uri: String) = when {
        uri.startsWith("content://media/") -> MediaOrigin.MEDIA_STORE
        "/tree/" in uri -> MediaOrigin.SAF
        else -> MediaOrigin.EXTERNAL
    }
}
