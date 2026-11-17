package com.patronhubdevs.videosphere.core

import com.patronhubdevs.videosphere.core.engine.AspectMode
import com.patronhubdevs.videosphere.core.engine.EngineError
import com.patronhubdevs.videosphere.core.engine.MediaSource
import com.patronhubdevs.videosphere.core.engine.PlaybackStatus
import com.patronhubdevs.videosphere.core.engine.PlayerEngine
import com.patronhubdevs.videosphere.core.engine.PlayerState
import com.patronhubdevs.videosphere.core.model.DecoderMode
import com.patronhubdevs.videosphere.core.model.SubtitleStyle
import com.patronhubdevs.videosphere.core.playback.PlaybackCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Test double for the PlayerEngine *interface* (used to test coordinator logic). It is not a playback
 * implementation and is never shipped; real playback is only exercised by instrumented tests with LibVLC.
 */
class FakePlayerEngine : PlayerEngine, PlaybackCoordinator.ErrorSink {
    private val _state = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = _state

    val loads = mutableListOf<Triple<MediaSource, Long, Boolean>>()
    val seeks = mutableListOf<Long>()
    val decoderModes = mutableListOf<DecoderMode>()
    var released = false
    var paused = false

    fun emit(transform: (PlayerState) -> PlayerState) {
        _state.value = transform(_state.value)
    }

    override fun load(source: MediaSource, startPositionMs: Long, autoPlay: Boolean) {
        loads += Triple(source, startPositionMs, autoPlay)
        _state.value = _state.value.copy(status = PlaybackStatus.OPENING, positionMs = startPositionMs, error = null)
    }

    override fun play() { paused = false; emit { it.copy(status = PlaybackStatus.PLAYING) } }
    override fun pause() { paused = true; emit { it.copy(status = PlaybackStatus.PAUSED) } }
    override fun stop() = emit { it.copy(status = PlaybackStatus.IDLE) }
    override fun seekTo(positionMs: Long) { seeks += positionMs; emit { it.copy(positionMs = positionMs) } }
    override fun setSpeed(speed: Float) = emit { it.copy(speed = speed) }
    override fun selectAudioTrack(id: Int) = emit { it.copy(selectedAudioId = id) }
    override fun selectSubtitleTrack(id: Int?) = emit { it.copy(selectedSubtitleId = id) }
    val externalSubs = mutableListOf<String>()
    override fun addExternalSubtitle(uri: String): Boolean { externalSubs += uri; return true }
    override fun setAudioDelayMs(delayMs: Long) = emit { it.copy(audioDelayMs = delayMs) }
    override fun setSubtitleDelayMs(delayMs: Long) = emit { it.copy(subtitleDelayMs = delayMs) }
    override fun setAspectMode(mode: AspectMode) = emit { it.copy(aspectMode = mode) }
    override fun setZoom(zoom: Float) = emit { it.copy(zoom = zoom) }
    override fun stepFrame(): Boolean = true
    override fun setDecoderMode(mode: DecoderMode) { decoderModes += mode; emit { it.copy(decoderMode = mode) } }
    override fun setSubtitleStyle(style: SubtitleStyle) {}
    override fun release() { released = true }
    override fun reportError(error: EngineError) = emit { it.copy(status = PlaybackStatus.ERROR, error = error) }
}
