package com.patronhubdevs.videosphere.ui.security

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.videosphere.core.auth.*
import com.patronhubdevs.videosphere.core.repository.VaultResult
import com.patronhubdevs.videosphere.data.vault.VaultKeyManager
import com.patronhubdevs.videosphere.data.vault.VaultRepositoryImpl
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.crypto.Cipher
import javax.inject.Inject

data class AuthUi(
    val prefs: AuthPrefs = AuthPrefs(),
    val biometric: BiometricAvailability = BiometricAvailability.UNSUPPORTED,
    val pinWaitMs: Long = 0,
    val message: String? = null,
    val busy: Boolean = false,
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val auth: AuthManager,
    private val vault: VaultRepositoryImpl,
    private val keys: VaultKeyManager,
) : ViewModel() {
    private val _ui = MutableStateFlow(AuthUi(prefs = auth.prefs()))
    val ui: StateFlow<AuthUi> = _ui.asStateFlow()

    val vaultInitialized get() = vault.isInitialized
    val unlocked get() = vault.unlocked
    fun methods() = auth.methods(_ui.value.biometric)

    fun refresh(availability: BiometricAvailability) {
        _ui.value = _ui.value.copy(prefs = auth.prefs(), biometric = availability, pinWaitMs = auth.pinRemainingMs())
    }
    fun tick() { _ui.value = _ui.value.copy(prefs = auth.prefs(), pinWaitMs = auth.pinRemainingMs()) }
    fun clearMessage() { _ui.value = _ui.value.copy(message = null) }
    private fun say(m: String?) { _ui.value = _ui.value.copy(prefs = auth.prefs(), pinWaitMs = auth.pinRemainingMs(), message = m, busy = false) }

    fun unlockWithPassword(pw: CharArray) = viewModelScope.launch {
        _ui.value = _ui.value.copy(busy = true)
        val r = vault.unlock(pw); pw.fill('\u0000')
        when (r) {
            VaultResult.Ok -> { auth.onMasterPasswordSuccess(); say(null) }
            VaultResult.WrongPassphrase -> { auth.onMasterPasswordFailure(); say("Wrong Master Password.") }
            is VaultResult.Failed -> say(r.message)
        }
    }

    fun unlockWithPin(pin: CharArray) = viewModelScope.launch {
        _ui.value = _ui.value.copy(busy = true)
        val r = withContext(Dispatchers.Default) { auth.unlockWithPin(pin) }
        pin.fill('\u0000')
        if (r == PinUnlockResult.Unlocked) vault.onKeyUnlockedExternally()
        say(when (r) {
            PinUnlockResult.Unlocked -> null
            is PinUnlockResult.Wrong -> if (r.lockedForMs > 0) "Wrong PIN. Try again in ${r.lockedForMs / 1000} s."
                else "Wrong PIN. ${r.attemptsLeft} attempts left before the PIN is disabled."
            is PinUnlockResult.Throttled -> "Too many attempts. Try again in ${r.remainingMs / 1000 + 1} s."
            PinUnlockResult.UseMasterPassword -> "PIN unavailable. Use your Master Password."
            PinUnlockResult.Unavailable -> "PIN unlock is unavailable on this device right now. Use your Master Password."
        })
    }

    // ---- biometric unlock ----
    /** Null when the key was invalidated or is unusable; the message is already published. */
    fun biometricUnlockCipher(): Cipher? = try { keys.biometricUnlockCipher() } catch (t: Throwable) {
        if (Biometrics.isKeyInvalidated(t)) say(auth.onBiometricEvent(BiometricEvent.KeyInvalidated))
        else say(auth.onBiometricEvent(BiometricEvent.Unavailable))
        null
    }
    fun biometricUnlockSucceeded(c: Cipher) = viewModelScope.launch {
        if (keys.biometricUnlockFinish(c)) { auth.onBiometricEvent(BiometricEvent.Succeeded); vault.onKeyUnlockedExternally(); say(null) }
        else say(auth.onBiometricEvent(BiometricEvent.Unavailable))
    }
    fun biometricEvent(e: BiometricEvent) = say(auth.onBiometricEvent(e))

    // ---- settings (all require an unlocked vault; AuthManager enforces it) ----
    fun biometricEnrollCipher(): Cipher? = try { keys.biometricEnrollCipher() } catch (_: Exception) { say("Could not prepare biometric unlock."); null }
    fun biometricEnrollSucceeded(c: Cipher) {
        if (keys.biometricEnrollFinish(c) && auth.onBiometricEnrolled()) say("Biometric unlock enabled.") else say("Could not enable biometric unlock.")
    }
    fun disableBiometric() = say(if (auth.disableBiometric()) "Biometric unlock disabled." else "Unlock the vault first.")

    fun setPin(pin: CharArray, confirm: CharArray) = viewModelScope.launch {
        _ui.value = _ui.value.copy(busy = true)
        val r = withContext(Dispatchers.Default) { auth.setPin(pin, confirm) }
        pin.fill('\u0000'); confirm.fill('\u0000')
        say(when (r) {
            PinSetResult.Ok -> "PIN saved."
            is PinSetResult.Invalid -> PinPolicy.message(r.problem)
            PinSetResult.Mismatch -> "The two PINs do not match."
            PinSetResult.NotAuthenticated -> "Unlock the vault first."
            PinSetResult.Failed -> "Could not save the PIN."
        })
    }

    fun removePin(masterPassword: CharArray) = viewModelScope.launch {
        _ui.value = _ui.value.copy(busy = true)
        val ok = withContext(Dispatchers.Default) { auth.removePin(masterPassword) }
        masterPassword.fill('\u0000')
        say(if (ok) "PIN removed." else "Master Password incorrect, or the vault is locked.")
    }

    fun changeMasterPassword(old: CharArray, new: CharArray, confirm: CharArray) = viewModelScope.launch {
        if (!new.contentEquals(confirm)) { say("The new passwords do not match."); return@launch }
        _ui.value = _ui.value.copy(busy = true)
        val r = vault.changeMasterPassword(old, new)
        old.fill('\u0000'); new.fill('\u0000'); confirm.fill('\u0000')
        say(when (r) {
            VaultResult.Ok -> "Master Password changed. Your vault files were not modified."
            VaultResult.WrongPassphrase -> "Current Master Password is wrong."
            is VaultResult.Failed -> r.message
        })
    }
}
