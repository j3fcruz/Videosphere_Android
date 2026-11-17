package com.patronhubdevs.videosphere.data.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Key hierarchy for the private vault:
 *
 *   passphrase --PBKDF2-HMAC-SHA256 (600k iters, random salt)--> KEK
 *   random 256-bit DEK --AES-GCM(KEK)--> inner blob --AES-GCM(Android Keystore key)--> key.bin
 *
 * The Keystore layer binds the wrapped key to this device (hardware-backed where available), so an exfiltrated
 * key.bin cannot be brute-forced offline. The passphrase layer means the device alone is not enough either.
 *
 * KDF note: Argon2id would be preferable to PBKDF2 but needs a native library dependency; PBKDF2 ships in the
 * platform. This is a deliberate trade-off documented in ARCHITECTURE.md / LICENSES.md.
 * The DEK lives in memory while unlocked; the JVM cannot guarantee zeroisation of key bytes on lock().
 */
class VaultKeyManager(context: Context) {
    private val file = File(context.filesDir, "vault/key.bin")
    private val random = SecureRandom()

    @Volatile private var dek: SecretKey? = null

    val exists: Boolean get() = file.exists()
    val isUnlocked: Boolean get() = dek != null

    fun requireKey(): SecretKey = dek ?: throw IllegalStateException("Vault is locked")

    sealed interface Outcome {
        data object Ok : Outcome
        data object WrongPassphrase : Outcome
        data class Error(val message: String) : Outcome
    }

    fun setUp(passphrase: CharArray): Outcome {
        if (exists) return Outcome.Error("Vault already exists")
        return try {
            val salt = ByteArray(SALT).also(random::nextBytes)
            val newDek = ByteArray(32).also(random::nextBytes)
            val kek = derive(passphrase, salt)
            val inner = gcmEncrypt(kek, newDek)
            val outer = keystoreEncrypt(inner)
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "key.bin.tmp")
            tmp.writeBytes(byteArrayOf(VERSION) + salt + outer)
            if (!tmp.renameTo(file)) throw IllegalStateException("Could not write key file")
            dek = SecretKeySpec(newDek, "AES")
            newDek.fill(0)
            Outcome.Ok
        } catch (e: Exception) {
            file.delete()
            Outcome.Error(e.message ?: "Vault setup failed")
        }
    }

    fun unlock(passphrase: CharArray): Outcome {
        if (!exists) return Outcome.Error("Vault has not been set up")
        return try {
            val raw = file.readBytes()
            if (raw.size < 1 + SALT + 12 + 16 || raw[0] != VERSION) return Outcome.Error("Unsupported key file")
            val salt = raw.copyOfRange(1, 1 + SALT)
            val outer = raw.copyOfRange(1 + SALT, raw.size)
            val inner = try {
                keystoreDecrypt(outer)
            } catch (e: GeneralSecurityException) {
                return Outcome.Error("Device key unavailable (was the screen lock or device reset?)")
            }
            val kek = derive(passphrase, salt)
            val key = try {
                gcmDecrypt(kek, inner)
            } catch (e: AEADBadTagException) {
                return Outcome.WrongPassphrase
            }
            dek = SecretKeySpec(key, "AES")
            key.fill(0)
            Outcome.Ok
        } catch (e: Exception) {
            Outcome.Error(e.message ?: "Unlock failed")
        }
    }

    fun lock() {
        dek = null
    }

    /** Crypto-erase: deleting the key file makes every vault file permanently unreadable. */
    fun destroy() {
        dek = null
        file.delete()
        runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(ALIAS) }
    }

    fun encryptString(s: String): String =
        Base64.encodeToString(gcmEncrypt(requireKey(), s.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)

    fun decryptString(b64: String): String = try {
        String(gcmDecrypt(requireKey(), Base64.decode(b64, Base64.NO_WRAP)), Charsets.UTF_8)
    } catch (_: Exception) {
        "Unreadable item"
    }

    // --- primitives ----------------------------------------------------------------------------

    private fun derive(passphrase: CharArray, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(passphrase, salt, ITERATIONS, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    /** Output: iv(12) || ciphertext+tag. */
    private fun gcmEncrypt(key: SecretKey, plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also(random::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        return iv + c.doFinal(plain)
    }

    private fun gcmDecrypt(key: SecretKey, blob: ByteArray): ByteArray {
        require(blob.size > 12 + 16) { "Blob too short" }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob.copyOfRange(0, 12)))
        }
        return c.doFinal(blob, 12, blob.size - 12)
    }

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun keystoreEncrypt(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, keystoreKey()) }
        return c.iv + c.doFinal(plain) // Keystore generates the IV for us
    }

    private fun keystoreDecrypt(blob: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
        }
        return c.doFinal(blob, 12, blob.size - 12)
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "videosphere_vault_wrap_v1"
        const val VERSION: Byte = 1
        const val SALT = 16
        const val ITERATIONS = 600_000
    }
}
