package com.patronhubdevs.videosphere.core

import com.patronhubdevs.videosphere.core.auth.*
import org.junit.Assert.*
import org.junit.Test

private class FakeOps(var password: String = "correct horse") : QuickUnlockOps {
    override var vaultUnlocked = false
    var pin: String? = null
    var bioKey = false
    override fun verifyMasterPassword(password: CharArray) = String(password) == this.password
    override fun pinSeal(pin: CharArray): Boolean { this.pin = String(pin); return true }
    override fun pinUnseal(pin: CharArray): PinCheck = when {
        this.pin == null -> PinCheck.UNAVAILABLE
        String(pin) == this.pin -> { vaultUnlocked = true; PinCheck.OK }
        else -> PinCheck.WRONG
    }
    override fun pinRemove() { pin = null }
    override fun biometricRemove() { bioKey = false }
}

private class MemStore : AuthStore {
    var p = AuthPrefs()
    override fun load() = p
    override fun save(p: AuthPrefs) { this.p = p }
}

class AuthManagerTest {
    private var t = 1_000_000L
    private val ops = FakeOps()
    private val store = MemStore()
    private fun mgr() = AuthManager(ops, store) { t }
    private fun c(s: String) = s.toCharArray()
    private fun withPin(pin: String = "482916"): AuthManager {
        val m = mgr(); ops.vaultUnlocked = true
        assertEquals(PinSetResult.Ok, m.setPin(c(pin), c(pin))); ops.vaultUnlocked = false; return m
    }

    @Test fun `master password success resets state and is always an available method`() {
        val m = mgr(); m.onMasterPasswordFailure(); m.onMasterPasswordFailure()
        assertEquals(2, m.prefs().passwordFailures)
        m.onMasterPasswordSuccess()
        assertEquals(0, m.prefs().passwordFailures); assertEquals(t, m.prefs().lastUnlockMs)
        assertTrue(UnlockMethod.MASTER_PASSWORD in m.methods(BiometricAvailability.NO_HARDWARE))
    }

    @Test fun `pin creation needs authentication, valid pin and matching confirmation`() {
        val m = mgr()
        assertEquals(PinSetResult.NotAuthenticated, m.setPin(c("482916"), c("482916")))
        ops.vaultUnlocked = true
        assertEquals(PinSetResult.Invalid(PinPolicy.Problem.TOO_SHORT), m.setPin(c("48291"), c("48291")))
        assertEquals(PinSetResult.Invalid(PinPolicy.Problem.TOO_LONG), m.setPin(c("482916375"), c("482916375")))
        assertEquals(PinSetResult.Invalid(PinPolicy.Problem.ALL_SAME), m.setPin(c("111111"), c("111111")))
        assertEquals(PinSetResult.Invalid(PinPolicy.Problem.SEQUENCE), m.setPin(c("123456"), c("123456")))
        assertEquals(PinSetResult.Invalid(PinPolicy.Problem.NOT_DIGITS), m.setPin(c("48291a"), c("48291a")))
        assertEquals(PinSetResult.Mismatch, m.setPin(c("482916"), c("482917")))
        assertFalse(m.prefs().pinEnabled); assertNull(ops.pin)
        assertEquals(PinSetResult.Ok, m.setPin(c("48291637"), c("48291637")))
        assertTrue(m.prefs().pinEnabled)
    }

    @Test fun `correct pin unlocks and wrong pin does not`() {
        val m = withPin()
        assertEquals(PinUnlockResult.Unlocked, m.unlockWithPin(c("482916"))); assertTrue(ops.vaultUnlocked)
        ops.vaultUnlocked = false
        val r = m.unlockWithPin(c("000001"))
        assertTrue(r is PinUnlockResult.Wrong); assertFalse(ops.vaultUnlocked)
        assertEquals(1, m.prefs().throttle.failures)
    }

    @Test fun `pin lockout escalates, blocks even the correct pin, expires with time`() {
        val m = withPin()
        repeat(4) { assertTrue(m.unlockWithPin(c("000001")) is PinUnlockResult.Wrong) }
        val fifth = m.unlockWithPin(c("000001")) as PinUnlockResult.Wrong
        assertEquals(30_000L, fifth.lockedForMs)
        val blocked = m.unlockWithPin(c("482916"))
        assertTrue(blocked is PinUnlockResult.Throttled); assertFalse(ops.vaultUnlocked)
        t += 30_001
        assertEquals(PinUnlockResult.Unlocked, m.unlockWithPin(c("482916")))
        assertEquals(0, m.prefs().throttle.failures)
    }

    @Test fun `ten failures disable the pin until the master password is used`() {
        val m = withPin()
        repeat(10) { m.unlockWithPin(c("000001")); t += 4_000_000 }
        assertEquals(PinUnlockResult.UseMasterPassword, m.unlockWithPin(c("482916")))
        assertFalse(ops.vaultUnlocked)
        assertFalse(UnlockMethod.PIN in m.methods(BiometricAvailability.AVAILABLE))
        m.onMasterPasswordSuccess()
        assertTrue(UnlockMethod.PIN in m.methods(BiometricAvailability.AVAILABLE))
        assertEquals(PinUnlockResult.Unlocked, m.unlockWithPin(c("482916")))
    }

    @Test fun `clock moved backwards cannot extend a lockout beyond its delay`() {
        val m = withPin(); repeat(5) { m.unlockWithPin(c("000001")) }
        t -= 10_000_000
        assertTrue(m.pinRemainingMs() <= 30_000L)
    }

    @Test fun `pin change replaces the old pin`() {
        val m = withPin("482916"); ops.vaultUnlocked = true
        assertEquals(PinSetResult.Ok, m.setPin(c("739204"), c("739204"))); ops.vaultUnlocked = false
        assertTrue(m.unlockWithPin(c("482916")) is PinUnlockResult.Wrong)
        assertEquals(PinUnlockResult.Unlocked, m.unlockWithPin(c("739204")))
    }

    @Test fun `pin removal needs the master password and keeps biometrics`() {
        val m = withPin(); ops.vaultUnlocked = true; m.onBiometricEnrolled()
        assertFalse(m.removePin(c("wrong"))); assertTrue(m.prefs().pinEnabled)
        assertTrue(m.removePin(c("correct horse")))
        assertFalse(m.prefs().pinEnabled); assertNull(ops.pin); assertTrue(m.prefs().biometricEnabled)
        ops.vaultUnlocked = false
        assertEquals(PinUnlockResult.UseMasterPassword, m.unlockWithPin(c("482916")))
        ops.vaultUnlocked = false; assertFalse(m.removePin(c("correct horse"))) // locked: cannot change settings
    }

    @Test fun `biometric availability controls offered methods`() {
        val m = mgr(); ops.vaultUnlocked = true; m.onBiometricEnrolled()
        BiometricAvailability.entries.forEach { a ->
            assertEquals(a == BiometricAvailability.AVAILABLE, UnlockMethod.BIOMETRIC in m.methods(a))
            assertTrue(UnlockMethod.MASTER_PASSWORD in m.methods(a))
        }
    }

    @Test fun `biometric success failure cancel and lockout`() {
        val m = mgr()
        assertNull(m.onBiometricEvent(BiometricEvent.Succeeded)); assertEquals(t, m.prefs().lastUnlockMs)
        assertNotNull(m.onBiometricEvent(BiometricEvent.Rejected))
        assertNull(m.onBiometricEvent(BiometricEvent.Cancelled))
        assertTrue(m.onBiometricEvent(BiometricEvent.Lockout(true))!!.contains("PIN or Master Password"))
        assertNotNull(m.onBiometricEvent(BiometricEvent.Lockout(false)))
        assertFalse(m.prefs().biometricInvalidated) // none of these change settings
    }

    @Test fun `biometric enrollment invalidation turns biometrics off but keeps password and pin`() {
        val m = withPin(); ops.vaultUnlocked = true; m.onBiometricEnrolled(); ops.bioKey = true
        val msg = m.onBiometricEvent(BiometricEvent.KeyInvalidated)
        assertTrue(msg!!.contains("Master Password"))
        assertFalse(m.prefs().biometricEnabled); assertTrue(m.prefs().biometricInvalidated); assertFalse(ops.bioKey)
        assertFalse(UnlockMethod.BIOMETRIC in m.methods(BiometricAvailability.AVAILABLE))
        assertTrue(m.prefs().pinEnabled)
        m.onBiometricEnrolled() // after Master Password unlock the user re-enables it
        assertTrue(m.prefs().biometricEnabled); assertFalse(m.prefs().biometricInvalidated)
    }

    @Test fun `disabling biometrics does not disable pin or password and needs authentication`() {
        val m = withPin(); ops.vaultUnlocked = true; m.onBiometricEnrolled()
        ops.vaultUnlocked = false; assertFalse(m.disableBiometric()); assertTrue(m.prefs().biometricEnabled)
        ops.vaultUnlocked = true; assertTrue(m.disableBiometric())
        assertFalse(m.prefs().biometricEnabled); assertTrue(m.prefs().pinEnabled)
    }

    @Test fun `settings survive an app restart (new manager over the same store)`() {
        val m = withPin(); ops.vaultUnlocked = true; m.onBiometricEnrolled(); repeat(2) { ops.vaultUnlocked = false; m.unlockWithPin(c("000001")) }
        val restarted = mgr()
        assertTrue(restarted.prefs().pinEnabled); assertTrue(restarted.prefs().biometricEnabled)
        assertEquals(2, restarted.prefs().throttle.failures)
        assertFalse(ops.vaultUnlocked) // restart never unlocks by itself
    }

    @Test fun `pin policy table`() {
        assertNull(PinPolicy.validate(c("493017"))); assertNull(PinPolicy.validate(c("49301726")))
        assertEquals(PinPolicy.Problem.SEQUENCE, PinPolicy.validate(c("987654")))
    }

    @Test fun `reset after vault destruction forgets every method and counter`() {
        val m = withPin(); m.onBiometricEnrolled(); m.onMasterPasswordFailure()
        m.resetAll()
        assertEquals(AuthPrefs(), mgr().prefs())
    }
}
