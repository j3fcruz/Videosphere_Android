package com.patronhubdevs.videosphere.core

import com.patronhubdevs.videosphere.core.engine.EngineError
import com.patronhubdevs.videosphere.core.engine.MediaSource
import com.patronhubdevs.videosphere.core.engine.PlaybackStatus
import com.patronhubdevs.videosphere.core.model.AppSettings
import com.patronhubdevs.videosphere.core.model.DecoderMode
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.playback.PlaybackCoordinator
import com.patronhubdevs.videosphere.core.playback.ProgressStore
import com.patronhubdevs.videosphere.core.playback.QueueItem
import com.patronhubdevs.videosphere.core.playback.SubtitleCandidate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackCoordinatorTest {
    private class RecordingStore(var saved: Long? = null) : ProgressStore {
        val records = mutableListOf<Triple<String, Long, Boolean>>()
        override suspend fun savedPosition(uri: String) = saved
        override suspend fun record(item: QueueItem, positionMs: Long, durationMs: Long, completed: Boolean) {
            records += Triple(item.key, positionMs, completed)
        }
    }

    private fun items(n: Int) = (1..n).map { QueueItem("uri$it", "v$it.mp4", MediaOrigin.MEDIA_STORE) }

    private fun TestScope.build(
        engine: FakePlayerEngine,
        store: RecordingStore,
        settings: AppSettings = AppSettings(),
        subs: List<SubtitleCandidate> = emptyList(),
    ) = PlaybackCoordinator(
        engine = engine,
        scope = this,
        resolver = { MediaSource.UriSource(it.key) },
        subtitleFinder = { subs },
        progressStore = store,
        settings = { settings },
        nowMs = { testScheduler.currentTime },
    )

    @Test
    fun `resumes from saved position`() = runTest(StandardTestDispatcher()) {
        val engine = FakePlayerEngine()
        val c = build(engine, RecordingStore(saved = 42_000))
        c.start(items(2), 0)
        advanceUntilIdle()
        assertEquals(42_000L, engine.loads.single().second)
        c.release()
    }

    @Test
    fun `resume disabled starts from zero`() = runTest(StandardTestDispatcher()) {
        val engine = FakePlayerEngine()
        val c = build(engine, RecordingStore(saved = 42_000), AppSettings(resumePlayback = false))
        c.start(items(1), 0)
        advanceUntilIdle()
        assertEquals(0L, engine.loads.single().second)
        c.release()
    }

    @Test
    fun `auto mode falls back to software once on error`() = runTest(StandardTestDispatcher()) {
        val engine = FakePlayerEngine()
        val c = build(engine, RecordingStore())
        c.start(items(1), 0)
        advanceUntilIdle()
        assertEquals(1, engine.loads.size)

        engine.reportError(EngineError(EngineError.Kind.PLAYBACK_FAILED, "decode"))
        advanceUntilIdle()
        assertEquals("fallback reloads the media", 2, engine.loads.size)
        assertTrue(DecoderMode.SOFTWARE in engine.decoderModes)

        // A second failure must NOT loop forever.
        engine.reportError(EngineError(EngineError.Kind.PLAYBACK_FAILED, "decode"))
        advanceUntilIdle()
        assertEquals(2, engine.loads.size)
        assertEquals(PlaybackStatus.ERROR, engine.state.value.status)
        c.release()
    }

    @Test
    fun `forced hardware mode never falls back`() = runTest(StandardTestDispatcher()) {
        val engine = FakePlayerEngine()
        val c = build(engine, RecordingStore(), AppSettings(decoderMode = DecoderMode.HARDWARE))
        c.start(items(1), 0)
        advanceUntilIdle()
        engine.reportError(EngineError(EngineError.Kind.PLAYBACK_FAILED, "decode"))
        advanceUntilIdle()
        assertEquals(1, engine.loads.size)
        c.release()
    }

    @Test
    fun `advances to next item when media ends and records completion`() = runTest(StandardTestDispatcher()) {
        val engine = FakePlayerEngine()
        val store = RecordingStore()
        val c = build(engine, store)
        c.start(items(2), 0)
        advanceUntilIdle()
        engine.emit { it.copy(status = PlaybackStatus.ENDED, durationMs = 60_000, positionMs = 60_000) }
        advanceUntilIdle()
        assertEquals(2, engine.loads.size)
        assertEquals("uri2", c.state.value.current?.key)
        assertTrue(store.records.any { it.first == "uri1" && it.third })
        c.release()
    }

    @Test
    fun `private history writes nothing`() = runTest(StandardTestDispatcher()) {
        val engine = FakePlayerEngine()
        val store = RecordingStore()
        val c = build(engine, store, AppSettings(privateHistory = true))
        c.start(items(1), 0)
        advanceUntilIdle()
        engine.emit { it.copy(status = PlaybackStatus.PLAYING, positionMs = 10_000, durationMs = 60_000) }
        advanceUntilIdle()
        c.release()
        advanceUntilIdle()
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun `release frees the engine and is idempotent`() = runTest(StandardTestDispatcher()) {
        val engine = FakePlayerEngine()
        val c = build(engine, RecordingStore())
        c.start(items(1), 0)
        advanceUntilIdle()
        c.release()
        c.release()
        assertTrue(engine.released)
    }

    @Test
    fun `A-B loop seeks back to A`() = runTest(StandardTestDispatcher()) {
        val engine = FakePlayerEngine()
        val c = build(engine, RecordingStore())
        c.start(items(1), 0)
        advanceUntilIdle()
        engine.emit { it.copy(status = PlaybackStatus.PLAYING, positionMs = 10_000, durationMs = 100_000) }
        c.toggleAbRepeat()
        engine.emit { it.copy(positionMs = 20_000) }
        c.toggleAbRepeat()
        engine.emit { it.copy(positionMs = 20_100) }
        advanceUntilIdle()
        assertEquals(listOf(10_000L), engine.seeks)
        c.release()
    }

    @Test
    fun `previous restarts current item when past threshold`() = runTest(StandardTestDispatcher()) {
        val engine = FakePlayerEngine()
        val c = build(engine, RecordingStore())
        c.start(items(2), 1)
        advanceUntilIdle()
        engine.emit { it.copy(status = PlaybackStatus.PLAYING, positionMs = 30_000, durationMs = 100_000) }
        c.previous()
        advanceUntilIdle()
        assertEquals(listOf(0L), engine.seeks)
        assertEquals("uri2", c.state.value.current?.key)
        assertFalse(engine.loads.size > 1)
        c.release()
    }

    @Test
    fun `external subtitle auto-loaded when found`() = runTest(StandardTestDispatcher()) {
        val engine = FakePlayerEngine()
        val c = build(engine, RecordingStore(), subs = listOf(SubtitleCandidate("content://s/1", "v1.srt")))
        c.start(items(1), 0)
        advanceUntilIdle()
        assertEquals(listOf("content://s/1"), engine.externalSubs)
        c.release()
    }

    @Test
    fun `play after the video has ended replays it from the start`() = runTest {
        val engine = FakePlayerEngine(); val store = RecordingStore()
        val c = build(engine, store)
        c.start(items(1), 0); advanceUntilIdle()
        engine.emit { it.copy(status = PlaybackStatus.PLAYING, durationMs = 10_000, positionMs = 9_000) }
        engine.emit { it.copy(status = PlaybackStatus.ENDED, positionMs = 10_000) }
        advanceUntilIdle()
        val loadsBefore = engine.loads.size
        c.togglePlayPause(); advanceUntilIdle()
        assertEquals("ended video must be reloaded", loadsBefore + 1, engine.loads.size)
        assertEquals("from the beginning", 0L, engine.loads.last().second)
        assertTrue("and auto-play", engine.loads.last().third)
    }

    @Test
    fun `play and pause still toggle normally when not ended`() = runTest {
        val engine = FakePlayerEngine(); val c = build(engine, RecordingStore())
        c.start(items(1), 0); advanceUntilIdle()
        engine.emit { it.copy(status = PlaybackStatus.PLAYING) }
        c.togglePlayPause()
        assertTrue(engine.paused)
        val loads = engine.loads.size
        c.togglePlayPause()
        assertFalse(engine.paused)
        assertEquals(loads, engine.loads.size)
    }
}
