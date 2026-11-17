package com.patronhubdevs.videosphere.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.videosphere.core.repository.VaultResult
import com.patronhubdevs.videosphere.core.vault.DecryptingReader
import com.patronhubdevs.videosphere.core.vault.SeekableSource
import com.patronhubdevs.videosphere.data.db.AppDatabase
import com.patronhubdevs.videosphere.data.vault.VaultKeyManager
import com.patronhubdevs.videosphere.data.vault.VaultRepositoryImpl
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile

/** Exercises the real Android Keystore + PBKDF2 hierarchy, which JVM tests cannot. */
@RunWith(AndroidJUnit4::class)
class VaultInstrumentedTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var keys: VaultKeyManager
    private lateinit var vault: VaultRepositoryImpl

    @Before fun setUp() {
        File(ctx.filesDir, "vault").deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        keys = VaultKeyManager(ctx)
        keys.destroy()
        vault = VaultRepositoryImpl(ctx, db.userDao(), keys)
    }

    @After fun tearDown() { keys.destroy(); File(ctx.filesDir, "vault").deleteRecursively(); db.close() }

    @Test fun setUpLockUnlockAndWrongPassphrase() = runBlocking {
        assertFalse(vault.isInitialized)
        assertEquals(VaultResult.Ok, vault.setUp("correct horse".toCharArray()))
        assertTrue(vault.isInitialized && vault.unlocked.value)
        vault.lock()
        assertFalse(vault.unlocked.value)
        assertEquals(VaultResult.WrongPassphrase, vault.unlock("wrong passphrase".toCharArray()))
        assertFalse(vault.unlocked.value)
        assertEquals(VaultResult.Ok, vault.unlock("correct horse".toCharArray()))
    }

    @Test fun importEncryptsOnDiskAndPlaintextRoundTrips() = runBlocking {
        vault.setUp("correct horse".toCharArray())
        val plain = ByteArray(300_000).also { java.util.Random(3).nextBytes(it) }
        val src = File(ctx.cacheDir, "vault_src.bin").apply { writeBytes(plain) }
        assertEquals(VaultResult.Ok, vault.importVideo(Uri.fromFile(src).toString(), "Holiday.mp4"))
        val item = vault.observeItems().first().single()
        assertEquals("Holiday.mp4", item.name)
        val stored = File(ctx.filesDir, "vault/${item.id}.vsv")
        assertTrue(stored.exists())
        assertEquals("ciphertext must not contain plaintext", -1, indexOf(stored.readBytes(), plain.copyOf(32)))
        val raf = RandomAccessFile(stored, "r")
        val reader = DecryptingReader(object : SeekableSource {
            override val size = raf.length()
            override fun readAt(position: Long, dst: ByteArray, off: Int, len: Int): Int { raf.seek(position); return raf.read(dst, off, len) }
        }, keys.requireKey())
        val out = ByteArray(plain.size); assertEquals(plain.size, reader.readAt(0, out, 0, out.size))
        assertArrayEquals(plain, out)
        raf.close(); src.delete()

        vault.lock()
        assertTrue("names are hidden while locked", vault.observeItems().first().isEmpty())
    }

    @Test fun destroyEverythingMakesDataUnrecoverable() = runBlocking {
        vault.setUp("correct horse".toCharArray())
        val src = File(ctx.cacheDir, "vault_src2.bin").apply { writeBytes(ByteArray(5000)) }
        vault.importVideo(Uri.fromFile(src).toString(), "x.mp4")
        vault.destroyEverything()
        assertFalse(vault.isInitialized)
        assertTrue(File(ctx.filesDir, "vault").listFiles().orEmpty().isEmpty())
        src.delete()
    }

    @Test fun shortPassphraseRejected() {
        try { runBlocking { vault.setUp("short".toCharArray()) }; org.junit.Assert.fail() } catch (_: IllegalArgumentException) {}
    }

    private fun indexOf(hay: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..hay.size - needle.size) {
            for (j in needle.indices) if (hay[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }
}
