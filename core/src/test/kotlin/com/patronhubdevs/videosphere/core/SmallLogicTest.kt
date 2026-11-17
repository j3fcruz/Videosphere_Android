package com.patronhubdevs.videosphere.core

import com.patronhubdevs.videosphere.core.format.MediaExtensions
import com.patronhubdevs.videosphere.core.format.TimeFormat
import com.patronhubdevs.videosphere.core.playback.AbRepeatController
import com.patronhubdevs.videosphere.core.playback.PlaybackQueue
import com.patronhubdevs.videosphere.core.playback.QueueItem
import com.patronhubdevs.videosphere.core.playback.SleepTimer
import com.patronhubdevs.videosphere.core.playback.SubtitleMatcher
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SmallLogicTest {
    @Test fun `clock formatting`() {
        assertEquals("0:00", TimeFormat.clock(-5))
        assertEquals("1:23", TimeFormat.clock(83_000))
        assertEquals("1:02:03", TimeFormat.clock(3_723_000))
    }

    @Test fun `extension detection`() {
        assertTrue(MediaExtensions.isVideoFileName("A.MKV"))
        assertTrue(MediaExtensions.isVideoFileName("x.rmvb"))
        assertFalse(MediaExtensions.isVideoFileName("x.txt"))
        assertTrue(MediaExtensions.isSubtitleFileName("x.SRT"))
    }

    @Test fun `subtitle matching`() {
        val files = listOf("Movie.srt", "Movie.en.srt", "Movie_fr.ass", "Moviesequel.srt", "Movie 2.srt", "Other.srt", "Movie.mkv", "movie.vtt")
        val m = SubtitleMatcher.matches("Movie.mkv", files)
        assertEquals(listOf("Movie.srt", "movie.vtt", "Movie.en.srt", "Movie_fr.ass"), m)
    }

    @Test fun `queue navigation`() {
        val q = PlaybackQueue()
        q.set(listOf("a", "b", "c").map { QueueItem(it, it, MediaOrigin.SAF) }, 1)
        assertTrue(q.hasNext && q.hasPrevious)
        assertEquals("c", q.moveNext()?.key)
        assertNull(q.moveNext())
        assertEquals("b", q.movePrevious()?.key)
        q.set(emptyList(), 5)
        assertNull(q.current)
    }

    @Test fun `ab repeat phases and escape`() {
        val ab = AbRepeatController()
        ab.mark(1_000)
        assertEquals(AbRepeatController.Phase.A_SET, ab.state.value.phase)
        ab.mark(1_100) // too short, ignored
        assertEquals(AbRepeatController.Phase.A_SET, ab.state.value.phase)
        ab.mark(5_000)
        assertEquals(AbRepeatController.Phase.ACTIVE, ab.state.value.phase)
        assertNull(ab.onPosition(4_000))
        assertEquals(1_000L, ab.onPosition(5_050))
        assertNull(ab.onPosition(9_000)) // user seeked far past B: loop dropped
        assertEquals(AbRepeatController.Phase.OFF, ab.state.value.phase)
    }

    @Test fun `sleep timer fires once and can be cancelled`() = runTest {
        var fired = 0
        val t = SleepTimer(this) { fired++ }
        t.start(3_000)
        advanceTimeBy(2_500)
        assertEquals(1_000L, t.remainingMs.value)
        advanceTimeBy(1_000)
        assertEquals(1, fired)
        assertNull(t.remainingMs.value)
        t.start(10_000)
        t.cancel()
        advanceTimeBy(20_000)
        assertEquals(1, fired)
    }
}
