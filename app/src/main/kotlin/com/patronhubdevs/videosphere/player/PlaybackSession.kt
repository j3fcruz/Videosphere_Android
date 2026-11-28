package com.patronhubdevs.videosphere.player

import com.patronhubdevs.videosphere.core.playback.PlaybackCoordinator
import com.patronhubdevs.videosphere.core.playback.ProgressStore
import com.patronhubdevs.videosphere.core.playback.QueueItem
import com.patronhubdevs.videosphere.core.playback.SourceResolver
import com.patronhubdevs.videosphere.core.playback.SubtitleFinder
import com.patronhubdevs.videosphere.core.repository.SettingsRepository
import com.patronhubdevs.videosphere.di.MainScope
import com.patronhubdevs.videosphere.engine.LibVlcPlayerEngine
import com.patronhubdevs.videosphere.core.security.SecureWindowPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-scoped owner of the single active playback. It outlives PlayerActivity so audio can keep playing in the
 * background (when the user opted in) and so PiP/rotation never restart playback.
 */
@Singleton
class PlaybackSession @Inject constructor(
    val engine: LibVlcPlayerEngine,
    private val resolver: SourceResolver,
    private val subtitleFinder: SubtitleFinder,
    private val progress: ProgressStore,
    private val settings: SettingsRepository,
    @param:MainScope private val scope: CoroutineScope,
) {
    private val _coordinator = MutableStateFlow<PlaybackCoordinator?>(null)
    val coordinator: StateFlow<PlaybackCoordinator?> = _coordinator.asStateFlow()

    private val _secureWindowRequired = MutableStateFlow(false)

    /** True while decrypted vault content is (or is about to be) on screen. Set synchronously in [open] so the window
     *  is protected before the first frame is decoded. */
    val secureWindowRequired: StateFlow<Boolean> = _secureWindowRequired.asStateFlow()

    fun open(items: List<QueueItem>, startIndex: Int) {
        close()
        _secureWindowRequired.value = SecureWindowPolicy.requiresSecureWindow(items.map { it.origin })
        val c = PlaybackCoordinator(
            engine = engine,
            scope = scope,
            resolver = resolver,
            subtitleFinder = subtitleFinder,
            progressStore = progress,
            settings = { settings.current.value },
        )
        _coordinator.value = c
        c.start(items, startIndex)
    }

    /** Saves progress, frees native resources and forgets the queue. Safe when nothing is playing. */
    fun close() {
        _coordinator.value?.release()
        _coordinator.value = null
        _secureWindowRequired.value = false
    }
}
