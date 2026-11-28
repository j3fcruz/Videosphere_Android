package com.patronhubdevs.videosphere.data.auth

import android.content.Context
import com.patronhubdevs.videosphere.core.auth.AuthPrefs
import com.patronhubdevs.videosphere.core.auth.AuthStore
import com.patronhubdevs.videosphere.core.auth.PinCheck
import com.patronhubdevs.videosphere.core.auth.QuickUnlockOps
import com.patronhubdevs.videosphere.core.auth.ThrottleState
import com.patronhubdevs.videosphere.data.vault.VaultKeyManager

/** Adapts the existing vault key hierarchy to the pure-Kotlin AuthManager. Adds no new key format for the vault itself. */
class VaultQuickUnlockOps(private val keys: VaultKeyManager) : QuickUnlockOps {
    override val vaultUnlocked: Boolean get() = keys.isUnlocked
    override fun verifyMasterPassword(password: CharArray) = keys.verifyPassphrase(password)
    override fun pinSeal(pin: CharArray) = keys.pinSeal(pin)
    override fun pinUnseal(pin: CharArray): PinCheck = keys.pinUnseal(pin)
    override fun pinRemove() = keys.pinRemove()
    override fun biometricRemove() = keys.biometricRemove()
}

/**
 * Non-secret authentication state (which methods are on, failure counters, last unlock time) in private app storage.
 * No PIN, password or key material is ever written here. A user (or attacker) with file access can reset counters,
 * but gains nothing against the Keystore-sealed vault key; see SECURITY.md.
 */
class SharedPrefsAuthStore(context: Context) : AuthStore {
    private val sp = context.getSharedPreferences("vs_auth", Context.MODE_PRIVATE)

    override fun load() = AuthPrefs(
        pinEnabled = sp.getBoolean("pin", false),
        biometricEnabled = sp.getBoolean("bio", false),
        biometricInvalidated = sp.getBoolean("bio_inv", false),
        throttle = ThrottleState(sp.getInt("pin_fail", 0), sp.getLong("pin_until", 0L)),
        passwordFailures = sp.getInt("pw_fail", 0),
        lastUnlockMs = sp.getLong("last_unlock", 0L),
    )

    override fun save(p: AuthPrefs) {
        sp.edit().putBoolean("pin", p.pinEnabled).putBoolean("bio", p.biometricEnabled).putBoolean("bio_inv", p.biometricInvalidated)
            .putInt("pin_fail", p.throttle.failures).putLong("pin_until", p.throttle.lockedUntilMs)
            .putInt("pw_fail", p.passwordFailures).putLong("last_unlock", p.lastUnlockMs).commit()
    }
}
