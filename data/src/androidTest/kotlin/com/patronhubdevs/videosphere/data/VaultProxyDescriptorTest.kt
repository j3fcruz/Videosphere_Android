package com.patronhubdevs.videosphere.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.videosphere.core.repository.VaultResult
import com.patronhubdevs.videosphere.data.db.AppDatabase
import com.patronhubdevs.videosphere.data.vault.VaultKeyManager
import com.patronhubdevs.videosphere.data.vault.VaultRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.util.Random

/**
 * F-03 groundwork: checks the Android side of vault playback - that `StorageManager.openProxyFileDescriptor` serves
 * correct plaintext with random access - WITHOUT LibVLC. Passing this does NOT show that LibVLC can play from it;
 * that needs the manual procedure in DEVICE_TEST_VAULT.md on a physical device. NOT RUN in the authoring environment.
 */
@RunWith(AndroidJUnit4::class)
class VaultProxyDescriptorTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var keys: VaultKeyManager
    private lateinit var vault: VaultRepositoryImpl

    @Before fun setUp() {
        File(ctx.filesDir, "vault").deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        keys = VaultKeyManager(ctx).also { it.destroy() }
        vault = VaultRepositoryImpl(ctx, db.userDao(), keys)
    }

    @After fun tearDown() { keys.destroy(); File(ctx.filesDir, "vault").deleteRecursively(); db.close() }

    @Test fun proxyDescriptorServesCorrectPlaintextWithRandomAccess() = runBlocking {
        assertEquals(VaultResult.Ok, vault.setUp("correct horse".toCharArray()))
        val plain = ByteArray(700_000).also { Random(11).nextBytes(it) }   // ~11 chunks of 64 KiB
        val src = File(ctx.cacheDir, "proxy_src.bin").apply { writeBytes(plain) }
        assertEquals(VaultResult.Ok, vault.importVideo(Uri.fromFile(src).toString(), "p.mp4"))
        src.delete()
        val id = db.userDao().vaultIds().single()

        val (pfd, close) = vault.openPlaintextDescriptor(id)
        try {
            FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                assertEquals("proxy size must equal plaintext size", plain.size.toLong(), pfd.statSize)
                // sequential head, jump into the middle, jump backwards, tail across a chunk boundary, then EOF
                for ((pos, len) in listOf(0L to 4096, 350_000L to 70_000, 65_530L to 20, 100L to 3000, 699_000L to 1_000)) {
                    val buf = ByteBuffer.allocate(len)
                    ch.position(pos)
                    var read = 0
                    while (read < len) { val n = ch.read(buf); if (n < 0) break; read += n }
                    assertEquals("read at $pos", len, read)
                    assertArrayEquals("bytes at $pos", plain.copyOfRange(pos.toInt(), pos.toInt() + len), buf.array())
                }
                ch.position(plain.size.toLong())
                assertEquals("EOF", -1, ch.read(ByteBuffer.allocate(16)))
            }
        } finally { close() }

        val stats = vault.lastProxyStats
        assertNotNull(stats)
        val snap = stats!!.snapshot()
        assertTrue("reads recorded: ${snap.summary()}", snap.reads > 0)
        assertEquals("no read errors: ${snap.summary()}", 0L, snap.errors)
        assertTrue("backward seek exercised: ${snap.summary()}", snap.backwardSeeks > 0)
    }
}
