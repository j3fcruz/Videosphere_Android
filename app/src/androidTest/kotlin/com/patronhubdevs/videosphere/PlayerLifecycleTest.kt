package com.patronhubdevs.videosphere

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.patronhubdevs.videosphere.core.engine.PlaybackStatus
import com.patronhubdevs.videosphere.player.PlaybackSession
import com.patronhubdevs.videosphere.player.PlayerActivity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Real-device lifecycle tests: open-with, rotation, PiP, background/foreground. Needs samples (tools/push_samples.sh)
 * readable by the app (see TESTING.md for the scoped-storage note) and, for rotation, an unlocked screen.
 */
@RunWith(AndroidJUnit4::class)
class PlayerLifecycleTest {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface SessionEntry { fun session(): PlaybackSession }

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val session get() = EntryPointAccessors.fromApplication(ctx, SessionEntry::class.java).session()

    private fun sample(): File {
        val dir = InstrumentationRegistry.getArguments().getString("samplesDir")?.let(::File)
            ?: File(ctx.getExternalFilesDir(null), "samples")
        return File(dir, "mp4_h264_aac.mp4").also { assumeTrue("sample missing: $it", it.exists()) }
    }

    private fun viewIntent() = Intent(ctx, PlayerActivity::class.java)
        .setAction(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(sample()), "video/mp4")

    private fun awaitPlaying(timeoutMs: Long = 15_000): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (session.engine.state.value.status == PlaybackStatus.PLAYING) return true
            Thread.sleep(100)
        }
        return false
    }

    @Before fun setUp() { device.setOrientationNatural(); device.wakeUp() }
    @After fun tearDown() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { session.close() }
        device.unfreezeRotation(); device.setOrientationNatural()
    }

    @Test fun openWithStartsPlayback() {
        ActivityScenario.launch<PlayerActivity>(viewIntent()).use {
            assertTrue("playback should start", awaitPlaying())
            assertNotNull(session.coordinator.value)
        }
    }

    @Test fun rotationKeepsTheSamePlaybackSessionRunning() {
        ActivityScenario.launch<PlayerActivity>(viewIntent()).use {
            assertTrue(awaitPlaying())
            val coordinator = session.coordinator.value
            repeat(3) {
                device.setOrientationLeft(); Thread.sleep(700)
                device.setOrientationNatural(); Thread.sleep(700)
            }
            assertSame("rotation must not recreate the coordinator (no restart)", coordinator, session.coordinator.value)
            assertTrue(session.engine.state.value.status == PlaybackStatus.PLAYING || session.engine.state.value.status == PlaybackStatus.BUFFERING)
        }
    }

    @Test fun pictureInPictureEntersAndKeepsPlaying() {
        ActivityScenario.launch<PlayerActivity>(viewIntent()).use { scenario ->
            assertTrue(awaitPlaying())
            assumeTrue(ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE))
            var inPip = false
            scenario.onActivity { it.enterPip() }
            Thread.sleep(1500)
            scenario.onActivity { inPip = it.isInPictureInPictureMode }
            assertTrue("activity should be in PiP", inPip)
            assertEquals(PlaybackStatus.PLAYING, session.engine.state.value.status)
        }
    }

    @Test fun leavingWithoutBackgroundAudioPausesAndClosingReleasesTheSession() {
        ActivityScenario.launch<PlayerActivity>(viewIntent()).use { scenario ->
            assertTrue(awaitPlaying())
            device.pressHome(); Thread.sleep(1500)
            assertTrue("background audio is off by default, so playback pauses", session.engine.state.value.status != PlaybackStatus.PLAYING)
            scenario.onActivity { it.closePlayer() }
        }
        Thread.sleep(800)
        assertNull("closing the player must release the session", session.coordinator.value)
    }
}
