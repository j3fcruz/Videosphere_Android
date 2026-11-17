package com.patronhubdevs.videosphere.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.videosphere.core.repository.VaultResult
import com.patronhubdevs.videosphere.core.vault.VaultReconciler
import com.patronhubdevs.videosphere.data.db.AppDatabase
import com.patronhubdevs.videosphere.data.vault.VaultKeyManager
import com.patronhubdevs.videosphere.data.vault.VaultRepositoryImpl
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Reconciliation against the real repository, Room and Android Keystore. NOT RUN in the authoring environment. */
@RunWith(AndroidJUnit4::class)
class VaultRecoveryInstrumentedTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val dir get() = File(ctx.filesDir, "vault")
    private lateinit var db: AppDatabase
    private lateinit var keys: VaultKeyManager
    private lateinit var vault: VaultRepositoryImpl
    private val pass = "correct horse".toCharArray()

    @Before fun setUp() {
        dir.deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        keys = VaultKeyManager(ctx).also { it.destroy() }
        vault = VaultRepositoryImpl(ctx, db.userDao(), keys)
    }

    @After fun tearDown() { keys.destroy(); dir.deleteRecursively(); db.close() }

    private fun importOne(name: String, size: Int = 50_000): String = runBlocking {
        val src = File(ctx.cacheDir, "rec_${UUID.randomUUID()}.bin").apply { writeBytes(ByteArray(size) { it.toByte() }) }
        try {
            assertEquals(VaultResult.Ok, vault.importVideo(Uri.fromFile(src).toString(), name))
        } finally { src.delete() }
        db.userDao().vaultIds().single { File(dir, "$it.vsv").exists() && it !in knownIds }.also { knownIds += it }
    }
    private val knownIds = mutableSetOf<String>()

    @Test fun consistentVaultIsLeftAlone() = runBlocking {
        vault.setUp(pass); importOne("a.mp4")
        val r = vault.reconcile()
        assertFalse(r.changedAnything)
        assertEquals("a.mp4", vault.observeItems().first().single().name)
    }

    @Test fun orphanedFileIsAdoptedNotDeleted_andRepeatIsNoOp() = runBlocking {
        vault.setUp(pass); val id = importOne("a.mp4")
        db.userDao().deleteVaultItem(id)                       // simulates a crash between rename and row insert
        assertTrue(vault.observeItems().first().isEmpty())
        val r = vault.reconcile()
        assertEquals(1, r.adopted)
        val item = vault.observeItems().first().single()
        assertTrue(item.name.startsWith("Recovered "))
        assertTrue(File(dir, "$id.vsv").exists())
        assertFalse("second run must be a no-op", vault.reconcile().changedAnything)
    }

    @Test fun orphanIsAlsoAdoptedAutomaticallyOnUnlock() = runBlocking {
        vault.setUp(pass); val id = importOne("a.mp4")
        db.userDao().deleteVaultItem(id)
        vault.lock()
        assertEquals(VaultResult.Ok, vault.unlock(pass))
        assertEquals(1, vault.observeItems().first().size)
    }

    @Test fun missingFileRemovesOnlyTheRow() = runBlocking {
        vault.setUp(pass); val id = importOne("a.mp4"); val keep = importOne("b.mp4")
        File(dir, "$id.vsv").delete()
        val r = vault.reconcile()
        assertEquals(1, r.removedDanglingRows)
        assertEquals(listOf("b.mp4"), vault.observeItems().first().map { it.name })
        assertTrue(File(dir, "$keep.vsv").exists())
    }

    @Test fun staleTempIsRemovedFreshTempIsKept() = runBlocking {
        vault.setUp(pass)
        val stale = File(dir, "${UUID.randomUUID()}.vsv.tmp").apply { writeBytes(ByteArray(10)); setLastModified(System.currentTimeMillis() - 10 * 60_000) }
        val fresh = File(dir, "${UUID.randomUUID()}.vsv.tmp").apply { writeBytes(ByteArray(10)) }
        val r = vault.reconcile()
        assertEquals(1, r.removedStaleTemps)
        assertFalse(stale.exists()); assertTrue(fresh.exists())
    }

    @Test fun unverifiableOrphanIsKeptUntouched() = runBlocking {
        vault.setUp(pass)
        val junk = File(dir, "${UUID.randomUUID()}.vsv").apply { writeBytes(ByteArray(300) { 9 }) }
        val r = vault.reconcile()
        assertEquals(1, r.unverifiedOrphans); assertEquals(0, r.adopted)
        assertTrue(junk.exists()); assertTrue(vault.observeItems().first().isEmpty())
        assertEquals(1, vault.reconcile().unverifiedOrphans)    // still kept, still reported, nothing changed
        assertTrue(junk.exists())
    }

    @Test fun foreignFilesAreNeverTouched_andLockedVaultDoesNothing() = runBlocking {
        vault.setUp(pass)
        val foreign = File(dir, "notes.txt").apply { writeText("x") }
        assertFalse(vault.reconcile().changedAnything); assertTrue(foreign.exists())
        vault.lock()
        assertEquals(VaultReconciler.Report(), vault.reconcile())
    }
}
