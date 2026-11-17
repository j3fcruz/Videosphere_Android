package com.patronhubdevs.videosphere.core

import com.patronhubdevs.videosphere.core.vault.DecryptingReader
import com.patronhubdevs.videosphere.core.vault.SeekableSource
import com.patronhubdevs.videosphere.core.vault.VaultCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Random
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class VaultCryptoTest {
    private class MemSource(val data: ByteArray) : SeekableSource {
        override val size get() = data.size.toLong()
        override fun readAt(position: Long, dst: ByteArray, off: Int, len: Int): Int {
            if (position >= data.size) return -1
            val n = minOf(len, (data.size - position).toInt())
            System.arraycopy(data, position.toInt(), dst, off, n)
            return n
        }
    }

    private fun key(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun plain(n: Int) = ByteArray(n).also { Random(7).nextBytes(it) }

    private fun enc(p: ByteArray, k: SecretKey, chunk: Int = 1024): ByteArray {
        val out = ByteArrayOutputStream()
        VaultCrypto.encrypt(ByteArrayInputStream(p), out, k, p.size.toLong(), chunk)
        return out.toByteArray()
    }

    @Test fun `round trip across chunk boundaries and empty file`() {
        val k = key()
        for (n in listOf(0, 1, 1023, 1024, 1025, 5000)) {
            val p = plain(n)
            val e = enc(p, k)
            assertEquals(VaultCrypto.readHeader(MemSource(e)).encryptedSize, e.size.toLong())
            val out = ByteArrayOutputStream()
            VaultCrypto.decrypt(MemSource(e), out, k)
            assertArrayEquals("size $n", p, out.toByteArray())
        }
    }

    @Test fun `random access reader matches plaintext`() {
        val k = key()
        val p = plain(10_000)
        val r = DecryptingReader(MemSource(enc(p, k)), k)
        val rnd = Random(1)
        repeat(50) {
            val pos = rnd.nextInt(p.size)
            val len = 1 + rnd.nextInt(3000)
            val buf = ByteArray(len)
            val got = r.readAt(pos.toLong(), buf, 0, len)
            val exp = minOf(len, p.size - pos)
            assertEquals(exp, got)
            assertArrayEquals(p.copyOfRange(pos, pos + exp), buf.copyOf(exp))
        }
        assertEquals(-1, r.readAt(p.size.toLong(), ByteArray(4), 0, 4))
    }

    @Test fun `tampered ciphertext is rejected`() {
        val k = key()
        val e = enc(plain(3000), k)
        e[VaultCrypto.HEADER_SIZE + 10] = (e[VaultCrypto.HEADER_SIZE + 10].toInt() xor 1).toByte()
        try {
            VaultCrypto.decrypt(MemSource(e), ByteArrayOutputStream(), k)
            fail("expected authentication failure")
        } catch (ex: IOException) {
            assertTrue(ex.message!!.contains("authentication"))
        }
    }

    @Test fun `wrong key and truncation are rejected`() {
        val e = enc(plain(3000), key())
        try { VaultCrypto.decrypt(MemSource(e), ByteArrayOutputStream(), key()); fail() } catch (_: IOException) {}
        try { VaultCrypto.readHeader(MemSource(e.copyOf(e.size - 5))); fail() } catch (_: IOException) {}
        try { VaultCrypto.readHeader(MemSource(ByteArray(40))); fail() } catch (_: IOException) {}
    }

    @Test fun `chunks cannot be swapped`() {
        val k = key()
        val e = enc(plain(2048), k, chunk = 1024)
        val cs = 1024 + VaultCrypto.TAG_BYTES
        val a = e.copyOfRange(VaultCrypto.HEADER_SIZE, VaultCrypto.HEADER_SIZE + cs)
        val b = e.copyOfRange(VaultCrypto.HEADER_SIZE + cs, VaultCrypto.HEADER_SIZE + 2 * cs)
        System.arraycopy(b, 0, e, VaultCrypto.HEADER_SIZE, cs)
        System.arraycopy(a, 0, e, VaultCrypto.HEADER_SIZE + cs, cs)
        try { VaultCrypto.decrypt(MemSource(e), ByteArrayOutputStream(), k); fail() } catch (_: IOException) {}
    }
}
