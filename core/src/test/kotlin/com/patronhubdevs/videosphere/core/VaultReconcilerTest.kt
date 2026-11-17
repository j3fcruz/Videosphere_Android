package com.patronhubdevs.videosphere.core

import com.patronhubdevs.videosphere.core.vault.ProxyReadStats
import com.patronhubdevs.videosphere.core.vault.SeekableSource
import com.patronhubdevs.videosphere.core.vault.VaultCrypto
import com.patronhubdevs.videosphere.core.vault.VaultReconciler
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Plan + verification logic, plus an in-memory "filesystem" that applies plans the way VaultRepositoryImpl does. */
class VaultReconcilerTest {
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val otherKey: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val id1 = "11111111-1111-4111-8111-111111111111"
    private val id2 = "22222222-2222-4222-8222-222222222222"
    private val id3 = "33333333-3333-4333-8333-333333333333"
    private val now = 10_000_000L

    private fun enc(size: Int, k: SecretKey = key, chunk: Int = 4096): ByteArray {
        val out = ByteArrayOutputStream()
        VaultCrypto.encrypt(ByteArrayInputStream(ByteArray(size) { (it * 31).toByte() }), out, k, size.toLong(), chunk)
        return out.toByteArray()
    }

    private fun src(b: ByteArray) = object : SeekableSource {
        override val size = b.size.toLong()
        override fun readAt(position: Long, dst: ByteArray, off: Int, len: Int): Int {
            if (position >= b.size) return -1
            val n = minOf(len, b.size - position.toInt()); System.arraycopy(b, position.toInt(), dst, off, n); return n
        }
    }

    /** In-memory directory + DB with the same apply-steps as the repository. */
    private class Vault(val key: SecretKey) {
        val files = HashMap<String, ByteArray>()
        val mtime = HashMap<String, Long>()
        val rows = HashMap<String, String>() // id -> name
        val inFlight = HashSet<String>()
        fun reconcile(now: Long, verify: (ByteArray) -> Long?): VaultReconciler.Report {
            val plan = VaultReconciler.plan(files.keys, rows.keys, inFlight, now) { mtime[it] ?: 0 }
            var adopted = 0; var unverified = 0
            for (id in plan.orphanCandidates) {
                val bytes = files["$id.vsv"]!!
                if (verify(bytes) != null) { rows[id] = "Recovered ${id.take(8)}"; adopted++ } else unverified++
            }
            plan.danglingRowIds.forEach { rows.remove(it) }
            plan.staleTempFiles.forEach { files.remove(it); mtime.remove(it) }
            return VaultReconciler.Report(adopted, plan.danglingRowIds.size, plan.staleTempFiles.size, unverified)
        }
    }

    private fun vault() = Vault(key)
    private fun Vault.recon(now: Long = this@VaultReconcilerTest.now) = reconcile(now) { VaultReconciler.verify(src(it), key) }

    // ---- verify() ----------------------------------------------------------------------------------------------

    @Test fun `verify accepts complete files including empty and multi chunk`() {
        assertEquals(0L, VaultReconciler.verify(src(enc(0)), key))
        assertEquals(100L, VaultReconciler.verify(src(enc(100)), key))
        assertEquals(20_000L, VaultReconciler.verify(src(enc(20_000)), key))
    }

    @Test fun `verify rejects wrong key truncation garbage and tampering`() {
        val good = enc(20_000)
        assertNull(VaultReconciler.verify(src(good), otherKey))
        assertNull(VaultReconciler.verify(src(good.copyOf(good.size - 1)), key))          // truncated tail
        assertNull(VaultReconciler.verify(src(good + byteArrayOf(0)), key))                // trailing junk
        assertNull(VaultReconciler.verify(src(ByteArray(10)), key))                        // shorter than header
        assertNull(VaultReconciler.verify(src(ByteArray(5000) { 7 }), key))                // not a vault file
        val flippedFirst = good.copyOf().also { it[VaultCrypto.HEADER_SIZE + 3] = (it[VaultCrypto.HEADER_SIZE + 3] + 1).toByte() }
        assertNull(VaultReconciler.verify(src(flippedFirst), key))
        val flippedLast = good.copyOf().also { it[it.size - 2] = (it[it.size - 2] + 1).toByte() }
        assertNull(VaultReconciler.verify(src(flippedLast), key))
    }

    // ---- plan() ------------------------------------------------------------------------------------------------

    @Test fun `consistent state yields an empty plan`() {
        val p = VaultReconciler.plan(listOf("$id1.vsv", "$id2.vsv", "key.bin"), setOf(id1, id2), emptySet(), now) { 0 }
        assertTrue(p.isEmpty)
        assertEquals(listOf("key.bin"), p.ignoredFiles)
    }

    @Test fun `orphans dangling rows and stale temps are identified`() {
        val p = VaultReconciler.plan(
            listOf("$id1.vsv", "$id2.vsv", "$id3.vsv.tmp"), setOf(id1, "44444444-4444-4444-8444-444444444444"),
            emptySet(), now,
        ) { 0 }
        assertEquals(listOf(id2), p.orphanCandidates)
        assertEquals(listOf("44444444-4444-4444-8444-444444444444"), p.danglingRowIds)
        assertEquals(listOf("$id3.vsv.tmp"), p.staleTempFiles)
    }

    @Test fun `in-flight imports and fresh temps are never touched`() {
        val names = listOf("$id1.vsv", "$id1.vsv.tmp", "$id2.vsv.tmp")
        val p = VaultReconciler.plan(names, emptySet(), setOf(id1), now) { now - 1_000 } // id2 temp is 1 s old
        assertTrue(p.orphanCandidates.isEmpty())
        assertTrue(p.staleTempFiles.isEmpty())
        // an in-flight id whose file is not on disk yet must not make a dangling row either
        assertTrue(VaultReconciler.plan(emptyList(), setOf(id3), setOf(id3), now) { 0 }.danglingRowIds.isEmpty())
    }

    @Test fun `foreign and malformed names are ignored and never planned for deletion`() {
        val p = VaultReconciler.plan(
            listOf("key.bin", "../evil.vsv", "notauuid.vsv", "notauuid.vsv.tmp", "$id1.vsv.bak", "README"),
            emptySet(), emptySet(), now,
        ) { 0 }
        assertTrue(p.isEmpty)
        assertEquals(6, p.ignoredFiles.size)
    }

    // ---- behaviour against an in-memory vault ------------------------------------------------------------------

    @Test fun `interrupted import after rename but before DB insert is recovered and still plays`() {
        val v = vault()
        val plain = enc(10_000)
        v.files["$id1.vsv"] = plain             // renamed, but the process died before the row was written
        val r = v.recon()
        assertEquals(1, r.adopted)
        assertTrue(id1 in v.rows)
        assertTrue("recovered item gets a neutral placeholder name", v.rows[id1]!!.startsWith("Recovered 11111111"))
        assertArrayEquals("file bytes untouched", plain, v.files["$id1.vsv"])
        assertEquals(10_000L, VaultReconciler.verify(src(v.files["$id1.vsv"]!!), key))
    }

    @Test fun `interrupted import before rename leaves a stale temp that is cleaned only after the grace period`() {
        val v = vault()
        v.files["$id1.vsv.tmp"] = ByteArray(500); v.mtime["$id1.vsv.tmp"] = now - 5_000
        assertFalse(v.recon().changedAnything)                  // too fresh: could still be written
        assertTrue("$id1.vsv.tmp" in v.files)
        val r = v.recon(now + VaultReconciler.TEMP_GRACE_MS)
        assertEquals(1, r.removedStaleTemps)
        assertTrue(v.files.isEmpty())
    }

    @Test fun `missing file leaves only a dangling row which is removed`() {
        val v = vault(); v.rows[id1] = "Holiday.mp4"
        val r = v.recon()
        assertEquals(1, r.removedDanglingRows)
        assertTrue(v.rows.isEmpty())
    }

    @Test fun `unverifiable orphan is kept on disk and not adopted`() {
        val v = vault()
        v.files["$id1.vsv"] = enc(8_000, otherKey)        // encrypted under a different key
        v.files["$id2.vsv"] = enc(8_000).let { it.copyOf(it.size - 10) } // truncated copy
        val r = v.recon()
        assertEquals(0, r.adopted)
        assertEquals(2, r.unverifiedOrphans)
        assertEquals(setOf("$id1.vsv", "$id2.vsv"), v.files.keys)   // never deleted
        assertTrue(v.rows.isEmpty())
    }

    @Test fun `repeated reconciliation is idempotent`() {
        val v = vault()
        v.files["$id1.vsv"] = enc(3_000)                              // orphan -> adopt
        v.rows[id2] = "gone.mp4"                                       // dangling
        v.files["$id3.vsv.tmp"] = ByteArray(10); v.mtime["$id3.vsv.tmp"] = 0 // stale temp
        v.files["44444444-4444-4444-8444-444444444444.vsv"] = ByteArray(100) // unverifiable orphan
        val first = v.recon()
        assertEquals(VaultReconciler.Report(1, 1, 1, 1), first)
        val filesAfter = v.files.toMap(); val rowsAfter = v.rows.toMap()
        repeat(3) {
            val again = v.recon()
            assertFalse("no further change on run ${it + 2}", again.changedAnything)
            assertEquals(1, again.unverifiedOrphans)
            assertEquals(filesAfter.keys, v.files.keys)
            assertEquals(rowsAfter, v.rows)
        }
    }

    @Test fun `crash between any two apply steps converges on the next run`() {
        // Simulate a crash after each prefix of the apply steps by only performing that prefix, then a full run.
        for (stop in 0..3) {
            val v = vault()
            v.files["$id1.vsv"] = enc(2_000); v.rows[id2] = "gone"; v.files["$id3.vsv.tmp"] = ByteArray(4); v.mtime["$id3.vsv.tmp"] = 0
            val plan = VaultReconciler.plan(v.files.keys, v.rows.keys, emptySet(), now) { v.mtime[it] ?: 0 }
            if (stop >= 1) plan.orphanCandidates.forEach { v.rows[it] = "Recovered" }
            if (stop >= 2) plan.danglingRowIds.forEach { v.rows.remove(it) }
            if (stop >= 3) plan.staleTempFiles.forEach { v.files.remove(it) }
            v.recon()
            assertEquals("stop=$stop", setOf(id1), v.rows.keys)
            assertEquals("stop=$stop", setOf("$id1.vsv"), v.files.keys)
        }
    }

    @Test fun `in-flight import is not adopted by a concurrent reconcile`() {
        val v = vault()
        v.files["$id1.vsv"] = enc(2_000); v.inFlight += id1   // renamed, row insert pending
        assertFalse(v.recon().changedAnything)
        assertTrue(v.rows.isEmpty())
        v.inFlight -= id1; v.rows[id1] = "Real name.mp4"        // the import finished normally
        assertFalse(v.recon().changedAnything)
        assertEquals("Real name.mp4", v.rows[id1])
    }

    // ---- diagnostics -------------------------------------------------------------------------------------------

    @Test fun `proxy stats count reads seeks and errors without content`() {
        var t = 1_000L
        val s = ProxyReadStats { t++ }
        s.onOpen(1_000)
        s.onRead(0, 100, 100); s.onRead(100, 100, 100)      // sequential
        s.onRead(900, 100, 100)                              // forward jump
        s.onRead(0, 100, 100)                                // backward seek
        s.onRead(1_000, 100, 0)                              // EOF
        s.onError("IOException at offset 5")
        s.onRelease()
        val x = s.snapshot()
        assertEquals(5, x.reads); assertEquals(400, x.bytes); assertEquals(1, x.errors); assertEquals(1, x.eofReads)
        assertEquals(1, x.backwardSeeks); assertEquals(3, x.nonSequentialReads); assertEquals(1_000, x.maxOffset)
        assertTrue(x.released); assertNotNull(x.lastError)
        assertTrue(x.summary().contains("reads=5"))
    }
}
