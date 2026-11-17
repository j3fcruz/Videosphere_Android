package com.patronhubdevs.videosphere.core.playback

import com.patronhubdevs.videosphere.core.engine.DecoderFallbackPolicy
import com.patronhubdevs.videosphere.core.engine.EngineError
import com.patronhubdevs.videosphere.core.engine.MediaSource
import com.patronhubdevs.videosphere.core.engine.PlaybackStatus
import com.patronhubdevs.videosphere.core.engine.PlayerEngine
import com.patronhubdevs.videosphere.core.engine.PlayerState
import com.patronhubdevs.videosphere.core.model.AppSettings
import com.patronhubdevs.videosphere.core.model.DecoderMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Persistence seam so the coordinator stays free of Room/Android. */
interface ProgressStore {
    suspend fun savedPosition(uri: String): Long?
    suspend fun record(item: QueueItem, positionMs: Long, durationMs: Long, completed: Boolean)
}

data class CoordinatorState(
    val current: QueueItem? = null,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val subtitleCandidates: List<SubtitleCandidate> = emptyList(),
)

/**
 * Orchestrates one playback session: queue, resume, decoder fallback, A-B loop, sleep timer, history.
 * Thread model: every method is called on the main thread; [scope] must be a main-thread scope.
 */
class PlaybackCoordinator(
    val engine: PlayerEngine,
    private val scope: CoroutineScope,
    private val resolver: SourceResolver,
    private val subtitleFinder: SubtitleFinder,
    private val progressStore: ProgressStore,
    private val settings: () -> AppSettings,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val queue = PlaybackQueue()
    private val fallback = DecoderFallbackPolicy()
    val abRepeat = AbRepeatController()
    val sleepTimer = SleepTimer(scope) { engine.pause() }

    private val _state = MutableStateFlow(CoordinatorState())
    val state: StateFlow<CoordinatorState> = _state.asStateFlow()

    private var observeJob: Job? = null
    private var loadJob: Job? = null
    private var lastPersistAt = 0L
    private var lastKnownPosition = 0L
    private var handledEndFor: String? = null
    private var released = false

    fun start(items: List<QueueItem>, startIndex: Int) {
        check(!released) { "coordinator released" }
        queue.set(items, startIndex)
        if (observeJob == null) observeJob = scope.launch { engine.state.collect(::onEngineState) }
        loadCurrent(forcedStartMs = null)
    }

    fun next() {
        persistNow(completed = false)
        if (queue.moveNext() != null) loadCurrent(0L)
    }

    fun previous() {
        persistNow(completed = false)
        // Standard player behaviour: >3s in restarts the current item first. Read the live engine position, not the
        // last observed one, so the decision never depends on whether the state collector has run yet.
        if (engine.state.value.positionMs > RESTART_THRESHOLD_MS) {
            engine.seekTo(0)
            return
        }
        if (queue.movePrevious() != null) loadCurrent(0L)
    }

    fun togglePlayPause() {
        val s = engine.state.value
        when {
            // After the end of a file the native player cannot simply resume (the user saw a dead play button), so
            // replay by loading the current item again from the start - the same path that started it originally.
            s.status == PlaybackStatus.ENDED -> loadCurrent(forcedStartMs = 0L)
            s.isPlaying -> engine.pause()
            else -> engine.play()
        }
    }

    fun seekBy(deltaMs: Long) {
        val s = engine.state.value
        if (!s.isSeekable) return
        val target = (s.positionMs + deltaMs).coerceAtLeast(0)
        engine.seekTo(if (s.durationMs > 0) target.coerceAtMost(s.durationMs) else target)
    }

    fun changeDecoder(mode: DecoderMode) {
        engine.setDecoderMode(mode)
        fallback.reset()
        reloadCurrent()
    }

    fun addExternalSubtitle(uri: String): Boolean = engine.addExternalSubtitle(uri)

    fun toggleAbRepeat() = abRepeat.mark(engine.state.value.positionMs)

    /** Persist the current position now (call when the UI goes to the background). */
    fun saveProgress() = persistNow(completed = false)

    /** Saves progress and frees the engine. Safe to call more than once. */
    fun release() {
        if (released) return
        released = true
        persistNow(completed = false)
        sleepTimer.cancel()
        observeJob?.cancel()
        loadJob?.cancel()
        engine.release()
    }

    private fun reloadCurrent() {
        val item = queue.current ?: return
        loadCurrent(forcedStartMs = engine.state.value.positionMs.takeIf { it > 0 } ?: lastKnownPosition, item)
    }

    private fun loadCurrent(forcedStartMs: Long?, item: QueueItem? = queue.current) {
        item ?: return
        loadJob?.cancel()
        abRepeat.clear()
        handledEndFor = null
        loadJob = scope.launch {
            val s = settings()
            val start = forcedStartMs
                ?: if (s.resumePlayback) progressStore.savedPosition(item.key) ?: 0L else 0L
            val source: MediaSource = try {
                resolver.resolve(item)
            } catch (e: Exception) {
                fail(EngineError(EngineError.Kind.SOURCE_UNAVAILABLE, e.message ?: "Cannot open file"))
                return@launch
            }
            engine.setSpeed(s.defaultSpeed)
            engine.setSubtitleStyle(s.subtitleStyle)
            engine.setDecoderMode(if (fallback.fallbackActive) DecoderMode.SOFTWARE else s.decoderMode)
            engine.load(source, start, autoPlay = true)
            lastKnownPosition = start
            publish(item)
            if (s.autoLoadSubtitles) {
                val subs = runCatching { subtitleFinder.find(item) }.getOrDefault(emptyList())
                _state.value = _state.value.copy(subtitleCandidates = subs)
                subs.firstOrNull()?.let { engine.addExternalSubtitle(it.uri) }
            }
        }
    }

    private fun publish(item: QueueItem) {
        _state.value = CoordinatorState(item, queue.hasNext, queue.hasPrevious, emptyList())
    }

    private fun fail(error: EngineError) {
        // Surface through the engine state so UI has a single error source.
        (engine as? ErrorSink)?.reportError(error)
    }

    private fun onEngineState(s: PlayerState) {
        if (s.status == PlaybackStatus.PLAYING || s.status == PlaybackStatus.PAUSED) {
            lastKnownPosition = s.positionMs
        }
        if (s.status == PlaybackStatus.PLAYING) {
            abRepeat.onPosition(s.positionMs)?.let { engine.seekTo(it) }
            val t = nowMs()
            if (t - lastPersistAt >= PERSIST_INTERVAL_MS) {
                lastPersistAt = t
                persistNow(completed = false)
            }
        }
        if (s.status == PlaybackStatus.ERROR && fallback.shouldFallBack(s.decoderMode)) {
            engine.setDecoderMode(DecoderMode.SOFTWARE)
            reloadCurrent()
            return
        }
        if (s.status == PlaybackStatus.ENDED) {
            val key = queue.current?.key
            if (key != null && handledEndFor != key) {
                handledEndFor = key
                persistNow(completed = true)
                if (queue.hasNext) next()
            }
        }
    }

    private fun persistNow(completed: Boolean) {
        if (settings().privateHistory) return
        val item = queue.current ?: return
        val s = engine.state.value
        val pos = if (completed) 0L else lastKnownPosition
        val dur = s.durationMs
        // Near the very end counts as finished so Continue Watching doesn't resurrect it.
        val done = completed || (dur > 0 && lastKnownPosition >= dur - FINISHED_TAIL_MS)
        scope.launch { progressStore.record(item, if (done) 0L else pos, dur, done) }
    }

    /** Implemented by engines that can accept an error injected by the coordinator (e.g. unresolved source). */
    interface ErrorSink {
        fun reportError(error: EngineError)
    }

    companion object {
        const val PERSIST_INTERVAL_MS = 5_000L
        const val RESTART_THRESHOLD_MS = 3_000L
        const val FINISHED_TAIL_MS = 5_000L
    }
}
