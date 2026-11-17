package com.patronhubdevs.videosphere.core.engine

import com.patronhubdevs.videosphere.core.model.DecoderMode
import com.patronhubdevs.videosphere.core.model.SubtitleStyle
import kotlinx.coroutines.flow.StateFlow
import java.io.FileDescriptor

sealed interface MediaSource {
    data class UriSource(val uri: String) : MediaSource

    /** A seekable descriptor (e.g. a decrypting proxy descriptor). [onClose] releases whatever backs it. */
    class DescriptorSource(val descriptor: FileDescriptor, val onClose: () -> Unit) : MediaSource
}

enum class PlaybackStatus { IDLE, OPENING, BUFFERING, PLAYING, PAUSED, ENDED, ERROR }

enum class AspectMode { FIT, FILL, CROP, RATIO_16_9, RATIO_4_3, ORIGINAL }

data class TrackInfo(val id: Int, val name: String)

data class EngineError(val kind: Kind, val message: String) {
    enum class Kind { ENGINE_INIT_FAILED, SOURCE_UNAVAILABLE, PLAYBACK_FAILED }
}

data class PlayerState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferingPercent: Float = 100f,
    val speed: Float = 1f,
    val isSeekable: Boolean = false,
    val audioTracks: List<TrackInfo> = emptyList(),
    val subtitleTracks: List<TrackInfo> = emptyList(),
    val selectedAudioId: Int? = null,
    val selectedSubtitleId: Int? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val aspectMode: AspectMode = AspectMode.FIT,
    val zoom: Float = 1f,
    val audioDelayMs: Long = 0,
    val subtitleDelayMs: Long = 0,
    val decoderMode: DecoderMode = DecoderMode.AUTO,
    /** True once AUTO mode gave up on hardware decoding for the current media. */
    val softwareFallbackActive: Boolean = false,
    val error: EngineError? = null,
) {
    val isPlaying: Boolean get() = status == PlaybackStatus.PLAYING
}

/**
 * Playback abstraction. Nothing in here depends on Android or on LibVLC, so the UI, the coordinator
 * and the tests only ever see this interface. All calls must be made from the main thread.
 */
interface PlayerEngine {
    val state: StateFlow<PlayerState>

    fun load(source: MediaSource, startPositionMs: Long, autoPlay: Boolean)
    fun play()
    fun pause()
    fun stop()
    fun seekTo(positionMs: Long)
    fun setSpeed(speed: Float)
    fun selectAudioTrack(id: Int)

    /** null disables subtitles. */
    fun selectSubtitleTrack(id: Int?)
    fun addExternalSubtitle(uri: String): Boolean
    fun setAudioDelayMs(delayMs: Long)
    fun setSubtitleDelayMs(delayMs: Long)
    fun setAspectMode(mode: AspectMode)
    fun setZoom(zoom: Float)

    /** Returns false when the engine/media cannot step a single frame. */
    fun stepFrame(): Boolean
    fun setDecoderMode(mode: DecoderMode)
    fun setSubtitleStyle(style: SubtitleStyle)

    /** Frees all native resources. The engine may be reused afterwards; the next load re-creates them. */
    fun release()
}
