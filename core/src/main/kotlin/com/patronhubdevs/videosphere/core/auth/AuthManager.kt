package com.patronhubdevs.videosphere.core.auth

enum class PinCheck { OK, WRONG, UNAVAILABLE }

/** Implemented by the data layer on top of the existing vault key hierarchy (see VaultKeyManager). */
interface QuickUnlockOps {
    /** True while the vault key is in memory, i.e. the user has authenticated in this process. */
    val vaultUnlocked: Boolean
    /** Checks the Master Password without changing lock state. */
    fun verifyMasterPassword(password: CharArray): Boolean
    /** Protects the (already unlocked) vault key for PIN unlock. Never derives the vault key from the PIN. */
    fun pinSeal(pin: CharArray): Boolean
    /** On OK the vault is unlocked. */
    fun pinUnseal(pin: CharArray): PinCheck
    fun pinRemove()
    fun biometricRemove()
}

data class AuthPrefs(
    val pinEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    /** Set when the OS invalidated the biometric key (e.g. a fingerprint was added). Needs Master Password to re-enable. */
    val biometricInvalidated: Boolean = false,
    val throttle: ThrottleState = ThrottleState(),
    val passwordFailures: Int = 0,
    val lastUnlockMs: Long = 0L,
)

interface AuthStore { fun load(): AuthPrefs; fun save(p: AuthPrefs) }

enum class BiometricAvailability { AVAILABLE, NOT_ENROLLED, NO_HARDWARE, TEMPORARILY_UNAVAILABLE, LOCKED_OUT, UNSUPPORTED }
enum class UnlockMethod { MASTER_PASSWORD, PIN, BIOMETRIC }

sealed interface BiometricEvent {
    data object Succeeded : BiometricEvent
    data object Rejected : BiometricEvent        // one non-matching attempt; the system keeps the prompt open
    data object Cancelled : BiometricEvent       // user dismissed / chose the fallback
    data class Lockout(val permanent: Boolean) : BiometricEvent
    data object KeyInvalidated : BiometricEvent  // enrollment changed
    data object Unavailable : BiometricEvent
}

sealed interface PinSetResult {
    data object Ok : PinSetResult
    data class Invalid(val problem: PinPolicy.Problem) : PinSetResult
    data object Mismatch : PinSetResult
    data object NotAuthenticated : PinSetResult
    data object Failed : PinSetResult
}

sealed interface PinUnlockResult {
    data object Unlocked : PinUnlockResult
    data class Wrong(val attemptsLeft: Int, val lockedForMs: Long) : PinUnlockResult
    data class Throttled(val remainingMs: Long) : PinUnlockResult
    /** Too many failures, or PIN not set: only the Master Password works now. */
    data object UseMasterPassword : PinUnlockResult
    data object Unavailable : PinUnlockResult
}

/**
 * Policy layer for Master Password / PIN / biometric unlock. Synchronous and free of Android types so it is unit-testable.
 * The Master Password is never disabled. Changing any setting requires the vault to be unlocked (= authenticated),
 * and removing the PIN additionally re-verifies the Master Password.
 */
class AuthManager(
    private val ops: QuickUnlockOps,
    private val store: AuthStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun prefs(): AuthPrefs = store.load()
    private fun update(f: (AuthPrefs) -> AuthPrefs) = store.save(f(store.load()))

    fun methods(avail: BiometricAvailability): List<UnlockMethod> {
        val p = prefs()
        return buildList {
            add(UnlockMethod.MASTER_PASSWORD)
            if (p.pinEnabled && !AttemptThrottle.pinDisabled(p.throttle)) add(UnlockMethod.PIN)
            if (p.biometricEnabled && !p.biometricInvalidated && avail == BiometricAvailability.AVAILABLE) add(UnlockMethod.BIOMETRIC)
        }
    }

    fun pinRemainingMs(): Long = AttemptThrottle.remainingMs(prefs().throttle, now())

    /** After the vault was destroyed (all key material deleted): forget every method and counter. */
    fun resetAll() = store.save(AuthPrefs())

    // ---- Master Password ----
    fun onMasterPasswordSuccess() = update { it.copy(throttle = ThrottleState(), passwordFailures = 0, lastUnlockMs = now()) }
    fun onMasterPasswordFailure() = update { it.copy(passwordFailures = it.passwordFailures + 1) }

    // ---- PIN ----
    /** Creates or changes the PIN. Requires an authenticated (unlocked) vault. */
    fun setPin(pin: CharArray, confirm: CharArray): PinSetResult {
        if (!ops.vaultUnlocked) return PinSetResult.NotAuthenticated
        PinPolicy.validate(pin)?.let { return PinSetResult.Invalid(it) }
        if (!pin.contentEquals(confirm)) return PinSetResult.Mismatch
        if (!ops.pinSeal(pin)) return PinSetResult.Failed
        update { it.copy(pinEnabled = true, throttle = ThrottleState()) }
        return PinSetResult.Ok
    }

    /** Disables the PIN after the Master Password is verified. Biometrics and the Master Password are untouched. */
    fun removePin(masterPassword: CharArray): Boolean {
        if (!ops.vaultUnlocked || !ops.verifyMasterPassword(masterPassword)) return false
        ops.pinRemove()
        update { it.copy(pinEnabled = false, throttle = ThrottleState()) }
        return true
    }

    fun unlockWithPin(pin: CharArray): PinUnlockResult {
        val p = prefs()
        if (!p.pinEnabled) return PinUnlockResult.UseMasterPassword
        if (AttemptThrottle.pinDisabled(p.throttle)) return PinUnlockResult.UseMasterPassword
        val wait = AttemptThrottle.remainingMs(p.throttle, now())
        if (wait > 0) return PinUnlockResult.Throttled(wait)
        return when (ops.pinUnseal(pin)) {
            PinCheck.OK -> { update { it.copy(throttle = ThrottleState(), lastUnlockMs = now()) }; PinUnlockResult.Unlocked }
            PinCheck.UNAVAILABLE -> PinUnlockResult.Unavailable
            PinCheck.WRONG -> {
                val t = AttemptThrottle.onFailure(p.throttle, now())
                update { it.copy(throttle = t) }
                if (AttemptThrottle.pinDisabled(t)) PinUnlockResult.UseMasterPassword
                else PinUnlockResult.Wrong(AttemptThrottle.attemptsBeforeDisable(t), AttemptThrottle.remainingMs(t, now()))
            }
        }
    }

    // ---- Biometrics ----
    /** Call after the biometric key was successfully created and the vault key sealed to it. Requires an unlocked vault. */
    fun onBiometricEnrolled(): Boolean {
        if (!ops.vaultUnlocked) return false
        update { it.copy(biometricEnabled = true, biometricInvalidated = false) }
        return true
    }

    fun disableBiometric(): Boolean {
        if (!ops.vaultUnlocked) return false
        ops.biometricRemove()
        update { it.copy(biometricEnabled = false, biometricInvalidated = false) }
        return true
    }

    /** Returns the user-facing outcome for a biometric prompt result. PIN and Master Password stay available in every case. */
    fun onBiometricEvent(e: BiometricEvent): String? = when (e) {
        BiometricEvent.Succeeded -> { update { it.copy(lastUnlockMs = now()) }; null }
        BiometricEvent.Rejected -> "Fingerprint or face not recognised."
        BiometricEvent.Cancelled -> null
        is BiometricEvent.Lockout ->
            if (e.permanent) "Biometrics are locked on this device. Use your PIN or Master Password."
            else "Too many attempts. Try again later, or use your PIN or Master Password."
        BiometricEvent.KeyInvalidated -> {
            ops.biometricRemove()
            update { it.copy(biometricEnabled = false, biometricInvalidated = true) }
            "Your device's biometrics changed, so biometric unlock was turned off. Unlock with your Master Password, then enable it again in Security Center."
        }
        BiometricEvent.Unavailable -> "Biometric unlock is not available right now."
    }
}
