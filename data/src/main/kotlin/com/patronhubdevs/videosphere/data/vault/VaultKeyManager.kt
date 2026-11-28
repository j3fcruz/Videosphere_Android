package com.patronhubdevs.videosphere.data.vault

import android.content.Context
import android.os.Build
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.patronhubdevs.videosphere.core.auth.PinCheck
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
    private val pinFile = File(context.filesDir, "vault/pin.bin")
    private val bioFile = File(context.filesDir, "vault/bio.bin")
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
        file.delete(); pinFile.delete(); bioFile.delete()
        runCatching {
            KeyStore.getInstance(KEYSTORE).apply { load(null) }.apply { deleteEntry(ALIAS); deleteEntry(PIN_ALIAS); deleteEntry(BIO_ALIAS) }
        }
    }

    // --- Master Password: verify / change (no vault file is re-encrypted; only the key wrapper changes) ------------

    /** Returns the DEK bytes for a correct passphrase, null for a wrong one; throws for structural/Keystore problems. */
    private fun unwrapDek(passphrase: CharArray): ByteArray? {
        val raw = file.readBytes()
        require(raw.size >= 1 + SALT + 12 + 16 && raw[0] == VERSION) { "Unsupported key file" }
        val salt = raw.copyOfRange(1, 1 + SALT)
        val inner = keystoreDecrypt(raw.copyOfRange(1 + SALT, raw.size))
        return try { gcmDecrypt(derive(passphrase, salt), inner) } catch (_: AEADBadTagException) { null }
    }

    fun verifyPassphrase(passphrase: CharArray): Boolean = exists && try {
        unwrapDek(passphrase)?.also { it.fill(0) } != null
    } catch (_: Exception) { false }

    /** Re-wraps the SAME vault key under a new passphrase. PIN/biometric seals wrap the DEK directly and stay valid. */
    fun changePassphrase(old: CharArray, new: CharArray): Outcome {
        if (!exists) return Outcome.Error("Vault has not been set up")
        return try {
            val key = unwrapDek(old) ?: return Outcome.WrongPassphrase
            val salt = ByteArray(SALT).also(random::nextBytes)
            val outer = keystoreEncrypt(gcmEncrypt(derive(new, salt), key))
            key.fill(0)
            val tmp = File(file.parentFile, "key.bin.tmp")
            tmp.writeBytes(byteArrayOf(VERSION) + salt + outer)
            // Atomic replace: the old key file stays valid until the new one is fully written.
            java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            Outcome.Ok
        } catch (e: Exception) {
            File(file.parentFile, "key.bin.tmp").delete()
            Outcome.Error(e.message ?: "Could not change the passphrase")
        }
    }

    // --- PIN: the vault key is sealed by a Keystore key AND authenticated by a PBKDF2 value of the PIN ------------
    // The PIN never becomes the vault key. A random Keystore-held AES key seals the DEK; the PIN-derived bytes are
    // GCM additional data, so decryption succeeds only with the right PIN on this device. Wrong PIN = tag failure.

    val pinSealed: Boolean get() = pinFile.exists()

    fun pinSeal(pin: CharArray): Boolean {
        val key = dek ?: return false
        return try {
            val salt = ByteArray(SALT).also(random::nextBytes)
            val aad = derivePinBytes(pin, salt)
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, plainKeystoreKey(PIN_ALIAS)); updateAAD(aad) }
            val ct = c.doFinal(key.encoded)
            aad.fill(0)
            val tmp = File(pinFile.parentFile, "pin.bin.tmp")
            tmp.writeBytes(byteArrayOf(VERSION) + salt + c.iv + ct)
            java.nio.file.Files.move(tmp.toPath(), pinFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            true
        } catch (_: Exception) { false }
    }

    /** OK unlocks the vault. WRONG only for an authentication failure; any Keystore/IO problem is UNAVAILABLE. */
    fun pinUnseal(pin: CharArray): PinCheck {
        if (!pinFile.exists()) return PinCheck.UNAVAILABLE
        return try {
            val raw = pinFile.readBytes()
            if (raw.size < 1 + SALT + 12 + 32 + 16 || raw[0] != VERSION) return PinCheck.UNAVAILABLE
            val salt = raw.copyOfRange(1, 1 + SALT)
            val iv = raw.copyOfRange(1 + SALT, 1 + SALT + 12)
            val aad = derivePinBytes(pin, salt)
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, plainKeystoreKey(PIN_ALIAS), GCMParameterSpec(128, iv)); updateAAD(aad)
            }
            aad.fill(0)
            val key = try { c.doFinal(raw, 1 + SALT + 12, raw.size - (1 + SALT + 12)) } catch (_: AEADBadTagException) { return PinCheck.WRONG }
            dek = SecretKeySpec(key, "AES"); key.fill(0)
            PinCheck.OK
        } catch (_: Exception) { PinCheck.UNAVAILABLE }
    }

    fun pinRemove() {
        pinFile.delete()
        runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(PIN_ALIAS) }
    }

    // --- Biometrics: Keystore key that needs a fresh BIOMETRIC_STRONG authentication for every use ---------------

    val biometricSealed: Boolean get() = bioFile.exists()

    /** Creates a fresh auth-bound key and returns an ENCRYPT cipher to hand to BiometricPrompt as its CryptoObject. */
    fun biometricEnrollCipher(): Cipher {
        check(dek != null) { "Vault is locked" }
        runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(BIO_ALIAS) }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val b = KeyGenParameterSpec.Builder(BIO_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
            .setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= 30) b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        else @Suppress("DEPRECATION") b.setUserAuthenticationValidityDurationSeconds(-1)
        gen.init(b.build()); gen.generateKey()
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, ks.getKey(BIO_ALIAS, null) as SecretKey) }
    }

    /** Call with the cipher returned by the authenticated prompt. */
    fun biometricEnrollFinish(cipher: Cipher): Boolean {
        val key = dek ?: return false
        return try {
            val ct = cipher.doFinal(key.encoded)
            val tmp = File(bioFile.parentFile, "bio.bin.tmp")
            tmp.writeBytes(byteArrayOf(VERSION) + cipher.iv + ct)
            java.nio.file.Files.move(tmp.toPath(), bioFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            true
        } catch (_: Exception) { runCatching { biometricRemove() }; false }
    }

    /** Throws [KeyPermanentlyInvalidatedException] when the OS invalidated the key (biometric enrollment changed). */
    fun biometricUnlockCipher(): Cipher {
        val raw = bioFile.readBytes()
        require(raw.size > 1 + 12 + 32 + 16 && raw[0] == VERSION) { "Unsupported biometric key file" }
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val key = ks.getKey(BIO_ALIAS, null) as? SecretKey ?: throw KeyPermanentlyInvalidatedException("Biometric key missing")
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw.copyOfRange(1, 13))) }
    }

    fun biometricUnlockFinish(cipher: Cipher): Boolean = try {
        val raw = bioFile.readBytes()
        val key = cipher.doFinal(raw, 13, raw.size - 13)
        dek = SecretKeySpec(key, "AES"); key.fill(0); true
    } catch (_: Exception) { false }

    fun biometricRemove() {
        bioFile.delete()
        runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(BIO_ALIAS) }
    }

    private fun derivePinBytes(pin: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin, salt, ITERATIONS, 256)
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }

    private fun plainKeystoreKey(alias: String): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build(),
        )
        return gen.generateKey()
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
        const val PIN_ALIAS = "videosphere_pin_seal_v1"
        const val BIO_ALIAS = "videosphere_bio_seal_v1"
        const val VERSION: Byte = 1
        const val SALT = 16
        const val ITERATIONS = 600_000
    }
}
