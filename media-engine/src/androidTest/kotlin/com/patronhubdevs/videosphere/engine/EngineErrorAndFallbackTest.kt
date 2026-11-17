package com.patronhubdevs.videosphere.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.videosphere.core.engine.PlaybackStatus
import com.patronhubdevs.videosphere.core.model.DecoderMode
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EngineErrorAndFallbackTest {
    private lateinit var h: EngineHarness
    @Before fun setUp() { h = EngineHarness() }
    @After fun tearDown() { h.release() }

    private fun assertFailsGracefully(name: String) {
        h.load(EngineHarness.requireSample(name))
        // Must reach a terminal state without hanging (a stuck OPENING/BUFFERING fails this test) and without crashing.
        val terminal = setOf(PlaybackStatus.ERROR, PlaybackStatus.ENDED, PlaybackStatus.IDLE)
        val settled = h.await(20_000) { it.status in terminal }
        println("DAMAGED_RESULT file=$name status=${h.state.status} err=${h.state.error?.message}")
        assertTrue("$name did not settle: ${h.state.status}", settled)
    }

    @Test fun zeroByteFile() = assertFailsGracefully("bad_zero_bytes.mp4")
    @Test fun randomBytesInMkv() = assertFailsGracefully("bad_random_data.mkv")
    @Test fun truncatedHeader() = assertFailsGracefully("bad_truncated_header.mp4")
    @Test fun halfDownloadedMp4() = assertFailsGracefully("bad_truncated_half.mp4")

    @Test fun corruptedPayloadEitherPlaysWithGlitchesOrFailsButNeverCrashes() {
        h.load(EngineHarness.requireSample("bad_corrupt_middle.mp4"))
        assertTrue(h.await(20_000) { it.status == PlaybackStatus.ENDED || it.status == PlaybackStatus.ERROR || it.positionMs > 2_000 })
    }

    @Test fun partiallyDownloadedTransportStreamPlaysWhatIsThere() {
        h.load(EngineHarness.requireSample("partial_download.ts"))
        assertTrue(h.awaitProgress())
    }

    @Test fun missingFileReportsAnError() {
        h.onMain { h.engine.load(com.patronhubdevs.videosphere.core.engine.MediaSource.UriSource("file:///definitely/not/here.mkv"), 0, true) }
        assertTrue(h.await(15_000) { it.status == PlaybackStatus.ERROR })
        assertNotNull(h.state.error)
    }

    @Test fun softwareModePlaysHigh10WhichManyHardwareDecodersRefuse() {
        h.onMain { h.engine.setDecoderMode(DecoderMode.SOFTWARE) }
        h.load(EngineHarness.requireSample("mp4_h264_high10.mp4"))
        assertTrue("Hi10P must play via software decoding", h.awaitProgress())
    }

    @Test fun forcedHardwareOnHigh10IsReportedNotSilentlyIgnored() {
        h.onMain { h.engine.setDecoderMode(DecoderMode.HARDWARE) }
        h.load(EngineHarness.requireSample("mp4_h264_high10.mp4"))
        // Either the device decodes Hi10P in hardware (plays) or it errors; both are legitimate and are recorded.
        val outcome = h.await(20_000) { it.status == PlaybackStatus.ERROR || it.positionMs > 500 }
        println("HW_FORCED_HI10 outcome=${h.state.status} pos=${h.state.positionMs}")
        assertTrue(outcome)
    }
}
