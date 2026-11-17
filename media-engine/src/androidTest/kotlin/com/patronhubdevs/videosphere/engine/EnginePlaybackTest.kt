package com.patronhubdevs.videosphere.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.videosphere.core.engine.AspectMode
import com.patronhubdevs.videosphere.core.engine.PlaybackStatus
import com.patronhubdevs.videosphere.core.model.DecoderMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real LibVLC playback on a physical device. Nothing here is mocked. */
@RunWith(AndroidJUnit4::class)
class EnginePlaybackTest {
    private lateinit var h: EngineHarness

    @Before fun setUp() { h = EngineHarness() }
    @After fun tearDown() { h.release() }

    @Test fun baselineH264AacPlaysInSoftwareMode() {
        val f = EngineHarness.requireSample("mp4_h264_aac.mp4")
        h.onMain { h.engine.setDecoderMode(DecoderMode.SOFTWARE) }
        h.load(f)
        assertTrue("clock should advance (state=${h.state})", h.awaitProgress())
        assertTrue(h.state.durationMs in 4_000..6_500)
        assertTrue(h.state.isSeekable)
    }

    @Test fun hardwareAutoPlaysBaseline() {
        h.load(EngineHarness.requireSample("mp4_h264_aac.mp4"))
        assertTrue(h.awaitProgress())
    }

    @Test fun seekAndPauseResume() {
        h.load(EngineHarness.requireSample("mkv_h264_ac3.mkv"))
        assertTrue(h.awaitProgress())
        h.onMain { h.engine.seekTo(3_000) }
        assertTrue(h.await { it.positionMs in 2_500..4_500 })
        h.onMain { h.engine.pause() }
        assertTrue(h.await { it.status == PlaybackStatus.PAUSED })
        val frozen = h.state.positionMs
        Thread.sleep(800)
        assertTrue("paused clock must not run", h.state.positionMs - frozen < 300)
        h.onMain { h.engine.play() }
        assertTrue(h.await { it.status == PlaybackStatus.PLAYING })
    }

    @Test fun speedRangeIsClampedToQuarterThroughFour() {
        h.load(EngineHarness.requireSample("mp4_h264_aac.mp4"))
        assertTrue(h.awaitProgress())
        for ((req, exp) in listOf(0.1f to 0.25f, 0.25f to 0.25f, 2f to 2f, 4f to 4f, 9f to 4f)) {
            h.onMain { h.engine.setSpeed(req) }
            assertEquals(exp, h.state.speed, 0.001f)
        }
    }

    @Test fun embeddedAudioAndSubtitleTracksAreListedAndSelectable() {
        h.load(EngineHarness.requireSample("mkv_multi_audio_subs.mkv"))
        assertTrue(h.awaitProgress())
        assertTrue("2 audio tracks expected: ${h.state.audioTracks}", h.await { it.audioTracks.size >= 2 })
        assertTrue("2 subtitle tracks expected: ${h.state.subtitleTracks}", h.await { it.subtitleTracks.size >= 2 })
        val second = h.state.audioTracks[1].id
        h.onMain { h.engine.selectAudioTrack(second) }
        assertTrue(h.await { it.selectedAudioId == second })
        val sub = h.state.subtitleTracks.first().id
        h.onMain { h.engine.selectSubtitleTrack(sub) }
        assertTrue(h.await { it.selectedSubtitleId == sub })
        h.onMain { h.engine.selectSubtitleTrack(null) }
        assertTrue(h.await { it.selectedSubtitleId == null })
    }

    @Test fun externalSubtitlesLoadForEachSupportedSidecarFormat() {
        for (ext in listOf("srt", "ass", "vtt", "smi", "sub")) {
            val h2 = EngineHarness()
            try {
                h2.load(EngineHarness.requireSample("mp4_h264_aac.mp4"))
                assertTrue(h2.awaitProgress())
                val sub = EngineHarness.requireSample("mp4_h264_aac.$ext")
                var ok = false
                h2.onMain { ok = h2.engine.addExternalSubtitle(android.net.Uri.fromFile(sub).toString()) }
                assertTrue("addSlave accepted .$ext", ok)
                // Recorded, not asserted for every format: some builds lack a given demuxer. See CODEC_COMPATIBILITY.md.
                val listed = h2.await(4_000) { it.subtitleTracks.isNotEmpty() }
                println("SUBTITLE_RESULT ext=$ext listed=$listed")
                if (ext == "srt") assertTrue("SRT must work", listed)
            } finally { h2.release() }
        }
    }

    @Test fun delaysAspectAndZoomAreAppliedToState() {
        h.load(EngineHarness.requireSample("mp4_h264_aac.mp4"))
        assertTrue(h.awaitProgress())
        h.onMain { h.engine.setAudioDelayMs(250); h.engine.setSubtitleDelayMs(-500); h.engine.setAspectMode(AspectMode.CROP); h.engine.setZoom(9f) }
        assertEquals(250L, h.state.audioDelayMs); assertEquals(-500L, h.state.subtitleDelayMs)
        assertEquals(AspectMode.CROP, h.state.aspectMode); assertEquals(4f, h.state.zoom, 0.001f)
    }

    /** libvlc-all 3.6.0 exposes no frame-step API; the engine must say so honestly instead of pretending. */
    @Test fun frameStepIsReportedUnsupported() {
        h.load(EngineHarness.requireSample("mp4_h264_aac.mp4"))
        assertTrue(h.awaitProgress())
        var supported = true
        h.onMain { supported = h.engine.stepFrame() }
        org.junit.Assert.assertFalse(supported)
    }

    @Test fun lifecycleReleaseThenReuseDoesNotCrashOrLeak() {
        val f = EngineHarness.requireSample("mp4_h264_aac.mp4")
        repeat(5) {
            h.load(f)
            assertTrue("iteration $it", h.awaitProgress())
            h.onMain { h.engine.release() }
            assertEquals(PlaybackStatus.IDLE, h.state.status)
        }
    }

    @Test fun descriptorSourceIsClosedOnRelease() {
        val f = EngineHarness.requireSample("mp4_h264_aac.mp4")
        val pfd = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        var closed = false
        h.onMain {
            h.engine.load(com.patronhubdevs.videosphere.core.engine.MediaSource.DescriptorSource(pfd.fileDescriptor) { closed = true; pfd.close() }, 0, true)
        }
        assertTrue(h.awaitProgress())
        h.onMain { h.engine.release() }
        assertTrue("onClose must run when the engine releases the source", closed)
    }
}
