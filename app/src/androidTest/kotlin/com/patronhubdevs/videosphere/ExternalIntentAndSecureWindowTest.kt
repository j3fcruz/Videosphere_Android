package com.patronhubdevs.videosphere

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.playback.QueueItem
import com.patronhubdevs.videosphere.player.PlaybackSession
import com.patronhubdevs.videosphere.player.PlayerActivity
import com.patronhubdevs.videosphere.ui.components.SecureWindow
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * F-01 / F-02 regression tests on a real device or emulator. NOT RUN in the authoring environment.
 * They use unplayable placeholder sources on purpose: they assert window flags and intent handling, not playback.
 */
@RunWith(AndroidJUnit4::class)
class ExternalIntentAndSecureWindowTest {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Entry { fun session(): PlaybackSession }

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val session get() = EntryPointAccessors.fromApplication(ctx, Entry::class.java).session()

    @Before fun before() { inst.runOnMainSync { session.close() } }
    @After fun after() { inst.runOnMainSync { session.close() } }

    private fun view(uri: String) = Intent(ctx, PlayerActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(uri))

    private fun waitUntil(timeoutMs: Long = 6_000, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { if (cond()) return true; Thread.sleep(100) }
        return cond()
    }

    // ---- F-01 --------------------------------------------------------------------------------------------------

    @Test fun rejectedSchemesNeverOpenASessionAndTheActivityCloses() {
        val bad = listOf(
            "http://example.com/a.mp4", "rtsp://example.com/live", "smb://host/share/a.mkv",
            "file:///data/data/${ctx.packageName}/files/vault/key.bin", "file:///storage/emulated/0/../../../data/x",
            "vault:123e4567-e89b-12d3-a456-426614174000", "content://user@evil/x",
        )
        for (u in bad) {
            val a = inst.startActivitySync(view(u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertTrue("activity should finish for $u", waitUntil { a.isFinishing || a.isDestroyed })
            assertNull("no session may be opened for $u", session.coordinator.value)
        }
    }

    @Test fun malformedSendExtraDoesNotCrash() {
        val i = Intent(ctx, PlayerActivity::class.java).setAction(Intent.ACTION_SEND)
            .putExtra(Intent.EXTRA_STREAM, "not-a-uri").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val a = inst.startActivitySync(i)
        assertTrue(waitUntil { a.isFinishing || a.isDestroyed })
        assertNull(session.coordinator.value)
    }

    // ---- F-02 --------------------------------------------------------------------------------------------------

    private fun flagSet(sc: ActivityScenario<PlayerActivity>): Boolean {
        var v = false; sc.onActivity { v = SecureWindow.isSecure(it.window) }; return v
    }

    @Test fun vaultPlaybackSetsFlagSecure_survivesRotation_andIsClearedForOrdinaryVideo() {
        inst.runOnMainSync { session.open(listOf(QueueItem("vault:placeholder", "x", MediaOrigin.VAULT)), 0) }
        // No intent data: the activity attaches to the already-open session instead of finishing.
        ActivityScenario.launch<PlayerActivity>(Intent(ctx, PlayerActivity::class.java)).use { sc ->
            assertTrue("FLAG_SECURE for vault content", waitUntil { flagSet(sc) })

            sc.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Thread.sleep(800)
            assertTrue("flag survives rotation", flagSet(sc))
            sc.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            Thread.sleep(800)
            assertTrue("flag survives rotation back", flagSet(sc))

            inst.runOnMainSync { session.open(listOf(QueueItem("content://media/external/video/media/1", "y", MediaOrigin.MEDIA_STORE)), 0) }
            assertTrue("flag cleared for ordinary video", waitUntil { !flagSet(sc) })
        }
    }

    @Test fun flagIsClearedWhenSessionCloses() {
        inst.runOnMainSync { session.open(listOf(QueueItem("vault:placeholder", "x", MediaOrigin.VAULT)), 0) }
        ActivityScenario.launch<PlayerActivity>(Intent(ctx, PlayerActivity::class.java)).use { sc ->
            assertTrue(waitUntil { flagSet(sc) })
            inst.runOnMainSync { session.close() }
            assertTrue(waitUntil { !flagSet(sc) || sc.state == Lifecycle.State.DESTROYED })
        }
    }

    @Test fun secureWindowHelperTogglesTheFlag() {
        inst.runOnMainSync { session.open(listOf(QueueItem("content://media/external/video/media/1", "y", MediaOrigin.MEDIA_STORE)), 0) }
        ActivityScenario.launch<PlayerActivity>(Intent(ctx, PlayerActivity::class.java)).use { sc ->
            sc.onActivity { SecureWindow.apply(it.window, true) }
            assertTrue(flagSet(sc))
            sc.onActivity { SecureWindow.apply(it.window, false) }
            assertFalse(flagSet(sc))
        }
    }
}
