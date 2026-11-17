package com.patronhubdevs.videosphere.engine

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.SurfaceView
import com.patronhubdevs.videosphere.core.engine.AspectMode
import com.patronhubdevs.videosphere.core.engine.EngineError
import com.patronhubdevs.videosphere.core.engine.MediaSource
import com.patronhubdevs.videosphere.core.engine.PlaybackStatus
import com.patronhubdevs.videosphere.core.engine.PlayerEngine
import com.patronhubdevs.videosphere.core.engine.PlayerState
import com.patronhubdevs.videosphere.core.engine.TrackInfo
import com.patronhubdevs.videosphere.core.model.DecoderMode
import com.patronhubdevs.videosphere.core.model.SubtitleStyle
import com.patronhubdevs.videosphere.core.playback.PlaybackCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import java.util.Locale

/**
 * LibVLC-backed [PlayerEngine].
 *
 * UNVERIFIED: written against the LibVLC Android 3.x Java API from memory without access to the
 * artifact (no network when authored). Method/constant names must be confirmed on the first connected
 * build; see BUILDING.md. All public methods must be called from the main thread.
 *
 * Design notes
 *  - LibVLC instance options are fixed at creation, so subtitle style changes recreate the instance on the
 *    next [load] (not mid-playback). Decoder mode is per-Media and applied on every load.
 *  - The video surface is optional: with no surface attached (background audio, PiP teardown) playback continues
 *    audio-only; attaching one later resumes video output.
 *  - Content URIs are NOT opened here. The app resolves them to a file descriptor ([MediaSource.DescriptorSource])
 *    because LibVLC's own handling of content:// is not something this project relies on.
 */
class LibVlcPlayerEngine(context: Context) : PlayerEngine, PlaybackCoordinator.ErrorSink {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var libVlc: LibVLC? = null
    private var player: MediaPlayer? = null
    private var media: Media? = null
    private var closeSource: (() -> Unit)? = null
    private var surface: SurfaceView? = null
    private var windowW = 0
    private var windowH = 0
    private var style = SubtitleStyle()
    private var appliedStyle: SubtitleStyle? = null
    private var decoderMode = DecoderMode.AUTO
    private var released = false

    // --- lifecycle -----------------------------------------------------------------------------

    private fun ensurePlayer(): MediaPlayer {
        val existing = player
        if (existing != null && appliedStyle == style) return existing
        destroyPlayer()
        val vlc = try {
            LibVLC(appContext, buildOptions(style))
        } catch (first: Throwable) {
            // Subtitle-style option names are unverified against the LibVLC build in use. Retry with no extra options so
            // an unknown option can never make the whole engine unusable; styling then silently falls back to defaults.
            try {
                LibVLC(appContext, ArrayList<String>())
            } catch (t: Throwable) {
                fail(EngineError.Kind.ENGINE_INIT_FAILED, "LibVLC failed to initialise: ${t.message}")
                throw IllegalStateException("LibVLC init failed", t)
            }
        }
        val mp = MediaPlayer(vlc)
        mp.setEventListener { ev ->
            // LibVLC delivers events on its own thread; copy values then hop to main.
            val type = ev.type
            val time = ev.timeChanged
            val length = ev.lengthChanged
            val buffering = ev.buffering
            val seekable = ev.seekable
            main.post { if (!released && player === mp) onEvent(type, time, length, buffering, seekable) }
        }
        libVlc = vlc
        player = mp
        appliedStyle = style
        attachSurfaceIfAny()
        return mp
    }

    private fun buildOptions(s: SubtitleStyle): ArrayList<String> = arrayListOf(
        "--audio-time-stretch",
        "--sub-text-scale=${s.sizePercent}",
        "--freetype-color=${String.format(Locale.US, "0x%06X", s.colorArgb and 0xFFFFFF)}",
        "--sub-margin=${s.bottomMarginPercent}",
    ).also { if (s.bold) it += "--freetype-bold" }

    private fun destroyPlayer() {
        player?.let {
            it.setEventListener(null)
            runCatching { it.stop() }
            runCatching { it.vlcVout.detachViews() }
        }
        media?.release()
        media = null
        player?.release()
        player = null
        libVlc?.release()
        libVlc = null
        appliedStyle = null
        runCatching { closeSource?.invoke() }
        closeSource = null
    }

    override fun release() {
        // Deliberately reusable: a later load() recreates native objects.
        destroyPlayer()
        _state.value = PlayerState(decoderMode = decoderMode)
    }

    /** Permanently shut the engine down (Application teardown). */
    fun shutdown() {
        released = true
        main.removeCallbacksAndMessages(null)
        destroyPlayer()
    }

    // --- surface -------------------------------------------------------------------------------

    fun attachSurface(view: SurfaceView) {
        surface = view
        attachSurfaceIfAny()
    }

    fun detachSurface(view: SurfaceView? = null) {
        if (view != null && view !== surface) return
        player?.vlcVout?.let { if (it.areViewsAttached()) it.detachViews() }
        surface = null
    }

    /** Call whenever the video surface changes size so scaling modes stay correct. */
    fun setWindowSize(width: Int, height: Int) {
        windowW = width
        windowH = height
        player?.vlcVout?.setWindowSize(width, height)
        applyVideoLayout()
    }

    private fun attachSurfaceIfAny() {
        val view = surface ?: return
        val vout = player?.vlcVout ?: return
        if (vout.areViewsAttached()) vout.detachViews()
        vout.setVideoView(view)
        vout.attachViews()
        if (windowW > 0 && windowH > 0) vout.setWindowSize(windowW, windowH)
        applyVideoLayout()
    }

    // --- playback ------------------------------------------------------------------------------

    override fun load(source: MediaSource, startPositionMs: Long, autoPlay: Boolean) {
        if (released) return
        val mp = try { ensurePlayer() } catch (_: IllegalStateException) { return }
        val vlc = libVlc ?: return
        mp.stop()
        media?.release()
        runCatching { closeSource?.invoke() }
        closeSource = null

        val m = try {
            when (source) {
                is MediaSource.UriSource -> Media(vlc, Uri.parse(source.uri))
                is MediaSource.DescriptorSource -> {
                    closeSource = source.onClose
                    Media(vlc, source.descriptor)
                }
            }
        } catch (t: Throwable) {
            fail(EngineError.Kind.SOURCE_UNAVAILABLE, "Cannot open media: ${t.message}")
            return
        }
        when (decoderMode) {
            DecoderMode.AUTO -> m.setHWDecoderEnabled(true, false)
            DecoderMode.HARDWARE -> m.setHWDecoderEnabled(true, true)
            DecoderMode.SOFTWARE -> m.setHWDecoderEnabled(false, false)
        }
        if (startPositionMs > 0) {
            m.addOption(":start-time=${String.format(Locale.US, "%.3f", startPositionMs / 1000.0)}")
        }
        media = m
        mp.setMedia(m)
        _state.value = PlayerState(
            status = PlaybackStatus.OPENING,
            positionMs = startPositionMs,
            decoderMode = decoderMode,
            speed = _state.value.speed,
            aspectMode = _state.value.aspectMode,
            zoom = _state.value.zoom,
            audioDelayMs = _state.value.audioDelayMs,
            subtitleDelayMs = _state.value.subtitleDelayMs,
            softwareFallbackActive = decoderMode == DecoderMode.SOFTWARE && _state.value.softwareFallbackActive,
        )
        if (autoPlay) mp.play()
        mp.setRate(_state.value.speed)
        applyVideoLayout()
    }

    override fun play() { player?.play() }
    override fun pause() { player?.let { if (it.isPlaying) it.pause() } }
    override fun stop() { player?.stop() }

    override fun seekTo(positionMs: Long) {
        val mp = player ?: return
        mp.setTime(positionMs.coerceAtLeast(0))
        _state.value = _state.value.copy(positionMs = positionMs.coerceAtLeast(0))
    }

    override fun setSpeed(speed: Float) {
        val s = speed.coerceIn(0.25f, 4f)
        player?.setRate(s)
        _state.value = _state.value.copy(speed = s)
    }

    override fun selectAudioTrack(id: Int) {
        player?.setAudioTrack(id)
        _state.value = _state.value.copy(selectedAudioId = id)
    }

    override fun selectSubtitleTrack(id: Int?) {
        player?.setSpuTrack(id ?: -1)
        _state.value = _state.value.copy(selectedSubtitleId = id)
    }

    override fun addExternalSubtitle(uri: String): Boolean {
        val mp = player ?: return false
        val ok = mp.addSlave(IMedia.Slave.Type.Subtitle, Uri.parse(uri), true)
        if (ok) main.postDelayed({ refreshTracks() }, 300)
        return ok
    }

    override fun setAudioDelayMs(delayMs: Long) {
        player?.setAudioDelay(delayMs * 1000) // LibVLC uses microseconds
        _state.value = _state.value.copy(audioDelayMs = delayMs)
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        player?.setSpuDelay(delayMs * 1000)
        _state.value = _state.value.copy(subtitleDelayMs = delayMs)
    }

    override fun setAspectMode(mode: AspectMode) {
        _state.value = _state.value.copy(aspectMode = mode)
        applyVideoLayout()
    }

    override fun setZoom(zoom: Float) {
        _state.value = _state.value.copy(zoom = zoom.coerceIn(1f, 4f))
        applyVideoLayout()
    }

    override fun stepFrame(): Boolean {
        // Verified by a real compile (Windows build, 2026-11-16): the LibVLC Java MediaPlayer in libvlc-all 3.6.0 has no
        // nextFrame(). Frame stepping is therefore reported as unsupported rather than faked with a timed seek.
        return false
    }

    override fun setDecoderMode(mode: DecoderMode) {
        decoderMode = mode
        val s = _state.value
        // Switching to SOFTWARE right after an ERROR is the coordinator's automatic fallback; flag it for the UI.
        val fallback = mode == DecoderMode.SOFTWARE &&
            (s.status == PlaybackStatus.ERROR || s.softwareFallbackActive)
        _state.value = s.copy(decoderMode = mode, softwareFallbackActive = fallback)
    }

    override fun setSubtitleStyle(style: SubtitleStyle) {
        this.style = style // applied on next load()
    }

    override fun reportError(error: EngineError) = fail(error.kind, error.message)

    // --- internals -----------------------------------------------------------------------------

    private fun onEvent(type: Int, time: Long, length: Long, buffering: Float, seekable: Boolean) {
        val mp = player ?: return
        val s = _state.value
        when (type) {
            MediaPlayer.Event.Opening -> _state.value = s.copy(status = PlaybackStatus.OPENING)
            MediaPlayer.Event.Buffering -> _state.value = s.copy(
                bufferingPercent = buffering,
                status = when {
                    buffering < 100f -> PlaybackStatus.BUFFERING
                    mp.isPlaying -> PlaybackStatus.PLAYING
                    else -> PlaybackStatus.PAUSED
                },
            )
            MediaPlayer.Event.Playing -> {
                _state.value = s.copy(status = PlaybackStatus.PLAYING, error = null)
                refreshTracks()
                applyVideoLayout()
            }
            MediaPlayer.Event.Paused -> _state.value = s.copy(status = PlaybackStatus.PAUSED)
            MediaPlayer.Event.Stopped ->
                if (s.status != PlaybackStatus.ENDED && s.status != PlaybackStatus.ERROR) {
                    _state.value = s.copy(status = PlaybackStatus.IDLE)
                }
            MediaPlayer.Event.EndReached -> _state.value = s.copy(status = PlaybackStatus.ENDED)
            MediaPlayer.Event.EncounteredError -> fail(
                EngineError.Kind.PLAYBACK_FAILED,
                "This file could not be played (unsupported, corrupted or incomplete).",
            )
            MediaPlayer.Event.TimeChanged -> _state.value = s.copy(positionMs = time)
            MediaPlayer.Event.LengthChanged -> _state.value = s.copy(durationMs = length)
            MediaPlayer.Event.SeekableChanged -> _state.value = s.copy(isSeekable = seekable)
            MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESDeleted -> refreshTracks()
            MediaPlayer.Event.Vout -> { refreshVideoSize(); applyVideoLayout() }
        }
    }

    private fun refreshTracks() {
        val mp = player ?: return
        val audio = mp.audioTracks.orEmpty().filter { it.id >= 0 }.map { TrackInfo(it.id, it.name) }
        val subs = mp.spuTracks.orEmpty().filter { it.id >= 0 }.map { TrackInfo(it.id, it.name) }
        _state.value = _state.value.copy(
            audioTracks = audio,
            subtitleTracks = subs,
            selectedAudioId = mp.audioTrack.takeIf { it >= 0 },
            selectedSubtitleId = mp.spuTrack.takeIf { it >= 0 },
        )
        refreshVideoSize()
    }

    private fun refreshVideoSize() {
        val track = player?.currentVideoTrack ?: return
        if (track.width > 0 && track.height > 0) {
            _state.value = _state.value.copy(videoWidth = track.width, videoHeight = track.height)
        }
    }

    /** Maps [AspectMode]/zoom onto LibVLC's aspect-ratio string + scale factor. */
    private fun applyVideoLayout() {
        val mp = player ?: return
        val s = _state.value
        val vw = s.videoWidth
        val vh = s.videoHeight
        var scale = 0f // 0 = LibVLC fit-to-window
        when (s.aspectMode) {
            AspectMode.FIT -> mp.setAspectRatio(null)
            AspectMode.ORIGINAL -> { mp.setAspectRatio(null); scale = 1f }
            AspectMode.FILL -> mp.setAspectRatio(if (windowW > 0 && windowH > 0) "$windowW:$windowH" else null)
            AspectMode.RATIO_16_9 -> mp.setAspectRatio("16:9")
            AspectMode.RATIO_4_3 -> mp.setAspectRatio("4:3")
            AspectMode.CROP -> {
                mp.setAspectRatio(null)
                if (vw > 0 && vh > 0 && windowW > 0 && windowH > 0) {
                    scale = maxOf(windowW.toFloat() / vw, windowH.toFloat() / vh)
                }
            }
        }
        if (s.zoom > 1f) {
            val base = if (scale > 0f) scale
            else if (vw > 0 && vh > 0 && windowW > 0 && windowH > 0) minOf(windowW.toFloat() / vw, windowH.toFloat() / vh)
            else 0f
            if (base > 0f) scale = base * s.zoom
        }
        mp.setScale(scale)
    }

    private fun fail(kind: EngineError.Kind, message: String) {
        _state.value = _state.value.copy(
            status = PlaybackStatus.ERROR,
            error = EngineError(kind, message),
        )
    }
}
