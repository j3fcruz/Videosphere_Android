package com.patronhubdevs.videosphere.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.videosphere.core.auth.PinCheck
import com.patronhubdevs.videosphere.data.vault.VaultKeyManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Real Android Keystore tests for PIN sealing and Master Password change. NOT RUN in the authoring environment.
 * Biometric sealing needs a real fingerprint/face authentication and cannot be automated here (physical-device test).
 */
@RunWith(AndroidJUnit4::class)
class VaultQuickUnlockInstrumentedTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var keys: VaultKeyManager
    private val pw = "correct horse".toCharArray()

    @Before fun setUp() { File(ctx.filesDir, "vault").deleteRecursively(); keys = VaultKeyManager(ctx).also { it.destroy() } }
    @After fun tearDown() { keys.destroy(); File(ctx.filesDir, "vault").deleteRecursively() }

    private fun fresh(): VaultKeyManager { keys.setUp(pw); return keys }

    @Test fun pinUnlocksSameVaultKeyAndWrongPinDoesNot() {
        val k = fresh(); val before = k.encryptString("hello")
        assertTrue(k.pinSeal("482916".toCharArray()))
        k.lock(); assertFalse(k.isUnlocked)
        assertEquals(PinCheck.WRONG, k.pinUnseal("000001".toCharArray())); assertFalse(k.isUnlocked)
        assertEquals(PinCheck.OK, k.pinUnseal("482916".toCharArray())); assertTrue(k.isUnlocked)
        assertEquals("hello", k.decryptString(before)) // same key: existing encrypted data stays readable
    }

    @Test fun pinSealRequiresUnlockedVaultAndRemovalDisablesIt() {
        val k = fresh(); k.lock()
        assertFalse(k.pinSeal("482916".toCharArray()))
        k.unlock(pw); assertTrue(k.pinSeal("482916".toCharArray())); k.pinRemove(); k.lock()
        assertEquals(PinCheck.UNAVAILABLE, k.pinUnseal("482916".toCharArray()))
        assertEquals(VaultKeyManager.Outcome.Ok, k.unlock(pw)) // Master Password still works
    }

    @Test fun masterPasswordChangeKeepsDataAndPinValid() {
        val k = fresh(); val blob = k.encryptString("secret"); k.pinSeal("482916".toCharArray())
        assertEquals(VaultKeyManager.Outcome.WrongPassphrase, k.changePassphrase("nope nope".toCharArray(), "new password 1".toCharArray()))
        assertEquals(VaultKeyManager.Outcome.Ok, k.changePassphrase(pw, "new password 1".toCharArray()))
        k.lock()
        assertEquals(VaultKeyManager.Outcome.WrongPassphrase, k.unlock(pw))
        assertEquals(VaultKeyManager.Outcome.Ok, k.unlock("new password 1".toCharArray()))
        assertEquals("secret", k.decryptString(blob))
        k.lock(); assertEquals(PinCheck.OK, k.pinUnseal("482916".toCharArray()))
        assertTrue(k.verifyPassphrase("new password 1".toCharArray())); assertFalse(k.verifyPassphrase(pw))
    }

    @Test fun existingVaultWithoutPinOrBiometricIsUnchanged() {
        val k = fresh(); assertFalse(k.pinSealed); assertFalse(k.biometricSealed)
        k.lock(); assertEquals(VaultKeyManager.Outcome.Ok, k.unlock(pw))
    }
}
