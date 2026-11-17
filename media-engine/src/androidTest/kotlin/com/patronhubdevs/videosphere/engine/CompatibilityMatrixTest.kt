package com.patronhubdevs.videosphere.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.videosphere.core.model.DecoderMode
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Plays EVERY non-damaged sample in AUTO and SOFTWARE mode and writes a CSV to <samplesDir>/results/.
 * It only asserts that the run completed and the baseline subset plays; per-format results are DATA for
 * CODEC_COMPATIBILITY.md, because support legitimately varies per device. Never edit results by hand.
 */
@RunWith(AndroidJUnit4::class)
class CompatibilityMatrixTest {
    private val baseline = setOf("mp4_h264_aac.mp4", "mkv_h264_ac3.mkv", "webm_vp9_opus.webm", "ts_h264_aac.ts", "avi_xvid_mp3.avi", "mpg_mpeg2_mp2.mpg")

    @Test fun runMatrix() {
        val dir = EngineHarness.samplesDir()
        org.junit.Assume.assumeTrue("no samples in $dir", dir.isDirectory)
        val files = dir.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith("bad_") && !it.name.startsWith("partial_") && it.extension !in setOf("srt", "ass", "vtt", "smi", "sub", "csv") }
            .sortedBy { it.name }
        org.junit.Assume.assumeTrue("no media samples in $dir", files.isNotEmpty())

        val out = File(dir, "results").apply { mkdirs() }
        val csv = File(out, "matrix_${android.os.Build.MODEL.replace(' ', '_')}_api${android.os.Build.VERSION.SDK_INT}.csv")
        val rows = mutableListOf("file,mode,played,positionMs,durationMs,videoSize,audioTracks,error,device,api")
        val baselineFailures = mutableListOf<String>()
        for (mode in listOf(DecoderMode.AUTO, DecoderMode.SOFTWARE)) for (f in files) {
            val h = EngineHarness()
            try {
                h.onMain { h.engine.setDecoderMode(mode) }
                h.load(f)
                val played = h.awaitProgress(minAdvanceMs = 500, timeoutMs = 12_000)
                val s = h.state
                rows += listOf(f.name, mode, played, s.positionMs, s.durationMs, "${s.videoWidth}x${s.videoHeight}", s.audioTracks.size,
                    "\"${s.error?.message.orEmpty()}\"", "\"${android.os.Build.MODEL}\"", android.os.Build.VERSION.SDK_INT).joinToString(",")
                if (!played && f.name in baseline && mode == DecoderMode.SOFTWARE) baselineFailures += f.name
            } finally { h.release() }
        }
        csv.writeText(rows.joinToString("\n") + "\n")
        println("MATRIX_CSV ${csv.absolutePath}")
        assertTrue("baseline formats failed in software mode: $baselineFailures", baselineFailures.isEmpty())
    }
}
