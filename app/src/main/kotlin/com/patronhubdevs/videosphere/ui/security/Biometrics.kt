package com.patronhubdevs.videosphere.ui.security

import android.content.Context
import android.content.ContextWrapper
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.patronhubdevs.videosphere.core.auth.BiometricAvailability
import com.patronhubdevs.videosphere.core.auth.BiometricEvent
import javax.crypto.Cipher

/** Thin wrapper over AndroidX BiometricPrompt (BIOMETRIC_STRONG + CryptoObject). No custom camera or face code. */
object Biometrics {
    fun availability(context: Context): BiometricAvailability =
        when (BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NOT_ENROLLED
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricAvailability.NO_HARDWARE
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricAvailability.TEMPORARILY_UNAVAILABLE
            else -> BiometricAvailability.UNSUPPORTED
        }

    fun describe(a: BiometricAvailability) = when (a) {
        BiometricAvailability.AVAILABLE -> "Strong biometric authentication is available on this device."
        BiometricAvailability.NOT_ENROLLED -> "This device supports biometrics but none is enrolled. Add a fingerprint or face in Android settings."
        BiometricAvailability.NO_HARDWARE -> "This device has no strong biometric hardware."
        BiometricAvailability.TEMPORARILY_UNAVAILABLE -> "Biometric hardware is temporarily unavailable. Try again later."
        BiometricAvailability.LOCKED_OUT -> "Biometrics are locked out. Unlock the device with its screen lock first."
        BiometricAvailability.UNSUPPORTED -> "Strong biometric authentication is not supported or needs a system update."
    }

    fun Context.findFragmentActivity(): FragmentActivity? {
        var c: Context? = this
        while (c is ContextWrapper) { if (c is FragmentActivity) return c; c = c.baseContext }
        return null
    }

    fun mapError(code: Int): BiometricEvent = when (code) {
        BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED -> BiometricEvent.Cancelled
        BiometricPrompt.ERROR_LOCKOUT -> BiometricEvent.Lockout(false)
        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> BiometricEvent.Lockout(true)
        else -> BiometricEvent.Unavailable
    }

    fun isKeyInvalidated(t: Throwable) = t is KeyPermanentlyInvalidatedException

    /** [onSuccess] receives the cipher that is now authorised for exactly one operation. */
    fun prompt(
        activity: FragmentActivity, title: String, subtitle: String, negative: String, cipher: Cipher,
        onSuccess: (Cipher) -> Unit, onEvent: (BiometricEvent) -> Unit,
    ) {
        val cb = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val c = result.cryptoObject?.cipher
                if (c == null) onEvent(BiometricEvent.Unavailable) else onSuccess(c)
            }
            override fun onAuthenticationFailed() = onEvent(BiometricEvent.Rejected)
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onEvent(mapError(errorCode))
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title).setSubtitle(subtitle).setNegativeButtonText(negative)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), cb).authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }
}
