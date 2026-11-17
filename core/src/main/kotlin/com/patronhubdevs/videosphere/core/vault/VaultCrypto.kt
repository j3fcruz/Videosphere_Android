package com.patronhubdevs.videosphere.core.vault

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Random-access-friendly authenticated encryption for vault files.
 *
 * Layout: magic "VSV1" | chunkSize (int) | noncePrefix (4 bytes) | plainSize (long) | chunks...
 * Every chunk is AES-256-GCM over up to [chunkSize] plaintext bytes (+16 byte tag) with nonce =
 * noncePrefix || chunkIndex (8 bytes) and the chunk index + plainSize bound as AAD, so chunks cannot be
 * reordered, truncated or swapped between files without detection. Independent chunks let the player seek.
 */
object VaultCrypto {
    const val HEADER_SIZE = 4 + 4 + 4 + 8
    const val TAG_BYTES = 16
    const val DEFAULT_CHUNK = 64 * 1024
    private val MAGIC = byteArrayOf('V'.code.toByte(), 'S'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
    private val random = SecureRandom()

    class Header(val chunkSize: Int, val noncePrefix: ByteArray, val plainSize: Long) {
        val chunkCount: Long get() = if (plainSize == 0L) 0 else (plainSize + chunkSize - 1) / chunkSize
        fun encryptedChunkSize(index: Long): Int = plainChunkSize(index) + TAG_BYTES
        fun plainChunkSize(index: Long): Int =
            if (index < chunkCount - 1) chunkSize else (plainSize - index * chunkSize).toInt()
        fun cipherOffset(index: Long): Long = HEADER_SIZE + index * (chunkSize + TAG_BYTES).toLong()
        val encryptedSize: Long get() = HEADER_SIZE + plainSize + chunkCount * TAG_BYTES
    }

    private fun nonce(prefix: ByteArray, index: Long): ByteArray =
        ByteBuffer.allocate(12).put(prefix).putLong(index).array()

    private fun aad(index: Long, plainSize: Long): ByteArray =
        ByteBuffer.allocate(16).putLong(index).putLong(plainSize).array()

    private fun cipher(mode: Int, key: SecretKey, h: Header, index: Long): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(128, nonce(h.noncePrefix, index)))
            updateAAD(aad(index, h.plainSize))
        }

    /** Encrypts exactly [plainSize] bytes from [input]. Fails if the stream is shorter. */
    fun encrypt(input: InputStream, output: OutputStream, key: SecretKey, plainSize: Long, chunkSize: Int = DEFAULT_CHUNK) {
        require(plainSize >= 0 && chunkSize > 0)
        val prefix = ByteArray(4).also(random::nextBytes)
        val header = Header(chunkSize, prefix, plainSize)
        output.write(ByteBuffer.allocate(HEADER_SIZE).put(MAGIC).putInt(chunkSize).put(prefix).putLong(plainSize).array())
        val buf = ByteArray(chunkSize)
        for (i in 0 until header.chunkCount) {
            val n = header.plainChunkSize(i)
            readFully(input, buf, n)
            output.write(cipher(Cipher.ENCRYPT_MODE, key, header, i).doFinal(buf, 0, n))
        }
        output.flush()
    }

    fun readHeader(src: SeekableSource): Header {
        val raw = ByteArray(HEADER_SIZE)
        if (src.readAt(0, raw, 0, HEADER_SIZE) < HEADER_SIZE) throw IOException("Not a vault file")
        val bb = ByteBuffer.wrap(raw)
        val magic = ByteArray(4).also(bb::get)
        if (!magic.contentEquals(MAGIC)) throw IOException("Not a vault file")
        val chunk = bb.int
        val prefix = ByteArray(4).also(bb::get)
        val size = bb.long
        if (chunk <= 0 || chunk > 16 * 1024 * 1024 || size < 0) throw IOException("Corrupt vault header")
        return Header(chunk, prefix, size).also {
            if (src.size != it.encryptedSize) throw IOException("Vault file is truncated or corrupt")
        }
    }

    /** Reads and authenticates the chunk containing plaintext chunk [index]. Throws on tampering. */
    fun decryptChunk(src: SeekableSource, key: SecretKey, h: Header, index: Long): ByteArray {
        val enc = ByteArray(h.encryptedChunkSize(index))
        val got = src.readAt(h.cipherOffset(index), enc, 0, enc.size)
        if (got < enc.size) throw EOFException("Vault chunk $index truncated")
        return try {
            cipher(Cipher.DECRYPT_MODE, key, h, index).doFinal(enc)
        } catch (e: GeneralSecurityException) {
            throw IOException("Vault chunk $index failed authentication (wrong key or tampered file)", e)
        }
    }

    fun decrypt(src: SeekableSource, output: OutputStream, key: SecretKey) {
        val h = readHeader(src)
        for (i in 0 until h.chunkCount) output.write(decryptChunk(src, key, h, i))
        output.flush()
    }

    private fun readFully(input: InputStream, buf: ByteArray, n: Int) {
        var off = 0
        while (off < n) {
            val r = input.read(buf, off, n - off)
            if (r < 0) throw EOFException("Input ended before $n bytes were read")
            off += r
        }
    }
}

interface SeekableSource {
    val size: Long

    /** Reads up to [len] bytes at absolute [position]; returns bytes read or -1 at EOF. */
    fun readAt(position: Long, dst: ByteArray, off: Int, len: Int): Int
}

/** Plaintext view over an encrypted vault file with a one-chunk cache. Not thread-safe. */
class DecryptingReader(private val src: SeekableSource, private val key: SecretKey) {
    private val header = VaultCrypto.readHeader(src)
    private var cachedIndex = -1L
    private var cached: ByteArray = ByteArray(0)

    val plainSize: Long get() = header.plainSize

    fun readAt(position: Long, dst: ByteArray, off: Int, len: Int): Int {
        if (position >= header.plainSize || len == 0) return if (len == 0) 0 else -1
        var done = 0
        var pos = position
        while (done < len && pos < header.plainSize) {
            val idx = pos / header.chunkSize
            if (idx != cachedIndex) {
                cached = VaultCrypto.decryptChunk(src, key, header, idx)
                cachedIndex = idx
            }
            val inChunk = (pos - idx * header.chunkSize).toInt()
            val n = minOf(len - done, cached.size - inChunk)
            System.arraycopy(cached, inChunk, dst, off + done, n)
            done += n
            pos += n
        }
        return done
    }
}
