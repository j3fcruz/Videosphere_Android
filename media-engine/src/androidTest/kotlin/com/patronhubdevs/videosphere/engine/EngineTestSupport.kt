package com.patronhubdevs.videosphere.engine

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.patronhubdevs.videosphere.core.engine.MediaSource
import com.patronhubdevs.videosphere.core.engine.PlaybackStatus
import com.patronhubdevs.videosphere.core.engine.PlayerState
import java.io.File

/** Helpers for driving the main-thread-only engine from instrumentation threads. */
class EngineHarness(val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext) {
    val engine = LibVlcPlayerEngine(ctx)
    private val inst = InstrumentationRegistry.getInstrumentation()

    fun onMain(block: () -> Unit) = inst.runOnMainSync(block)
    val state: PlayerState get() = engine.state.value

    fun load(file: File, startMs: Long = 0) = onMain { engine.load(MediaSource.UriSource(android.net.Uri.fromFile(file).toString()), startMs, true) }

    /** Waits until [cond] holds or [timeoutMs] passes. Returns whether it held. */
    fun await(timeoutMs: Long = 15_000, cond: (PlayerState) -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (cond(state)) return true
            Thread.sleep(50)
        }
        return cond(state)
    }

    /** True once the file is PLAYING and the clock has actually advanced (not merely "opened"). */
    fun awaitProgress(minAdvanceMs: Long = 600, timeoutMs: Long = 15_000): Boolean {
        if (!await(timeoutMs) { it.status == PlaybackStatus.PLAYING }) return false
        val start = state.positionMs
        return await(timeoutMs) { it.positionMs - start >= minAdvanceMs && it.status != PlaybackStatus.ERROR }
    }

    fun release() = onMain { engine.shutdown() }

    companion object {
        /** Sample directory: instrumentation arg `samplesDir`, else <app external files>/samples. See TESTING.md. */
        fun samplesDir(): File {
            val args = InstrumentationRegistry.getArguments()
            args.getString("samplesDir")?.let { return File(it) }
            return File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "samples")
        }

        fun requireSample(name: String): File =
            File(samplesDir(), name).also { org.junit.Assume.assumeTrue("sample $name missing in ${samplesDir()} (run tools/push_samples.sh)", it.exists()) }
    }
}
