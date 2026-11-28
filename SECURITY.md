# VideoSphere security notes (vault, unlock methods)

Status: source-level design. **Nothing in this file has been verified on a device.** Biometric behaviour needs a physical Android device.

## Key hierarchy (unchanged vault format)
- Vault files: chunked AES-256-GCM under a random 256-bit vault key (DEK).
- Master Password: PBKDF2-HMAC-SHA256 (600,000 iterations, per-vault salt) -> key that wraps the DEK; that wrapper is wrapped again by an Android Keystore key (`vault/key.bin`).
- **Existing vaults keep working.** The key-file format and vault files were not changed or re-encrypted. Changing the Master Password only re-wraps the same DEK (atomic file replace); vault files are untouched.

## Added unlock methods (shortcuts to the same DEK)
- **PIN (6-8 digits, no all-same digits or simple sequences).** `vault/pin.bin` holds the DEK encrypted by a random, non-exportable Android Keystore AES-GCM key; the PBKDF2-HMAC-SHA256 value of the PIN (600,000 iterations, own random salt) is bound in as GCM additional data. A wrong PIN fails the GCM tag. The PIN is not stored in any form, never becomes the vault key, and is cleared from memory after use. No plaintext PIN anywhere; PINs are never logged.
- **Throttling:** failures 1-4 free; then 30 s, 1 min, 5 min, 15 min, 1 h. After 10 failures the PIN is disabled until the Master Password is used. Counters live in app-private storage (`vs_auth`).
- **Biometrics (AndroidX BiometricPrompt, BIOMETRIC_STRONG, CryptoObject):** `vault/bio.bin` holds the DEK encrypted by a Keystore key that requires a fresh strong-biometric authentication for every use and is invalidated by biometric enrolment changes. On invalidation the method turns itself off; the user unlocks with the Master Password and enables it again. No custom camera/face code. Not every device offers every biometric type; availability is queried at runtime.
- The Master Password is always available and can never be disabled. Disabling one method never disables another. Changing any setting needs an unlocked vault; removing the PIN also re-verifies the Master Password.
- After an app restart the vault is locked; nothing unlocks automatically. The vault also re-locks 30 s after the app leaves the foreground (not while a video is open).
- `FLAG_SECURE` is applied on the lock screen, vault and Security Center. `destroyEverything()` deletes key files and Keystore entries and resets all unlock settings.

## Limitations (honest)
- **PIN strength is bounded by throttling.** A 6-8 digit PIN is a small search space. The Keystore key stops offline guessing off-device, and throttling limits on-device guessing, but an attacker who can run code as the app (rooted/compromised device) can reset the counters in `vs_auth` and keep guessing. The Master Password remains the strong credential.
- Keystore hardware backing (TEE/StrongBox) depends on the device; the app does not require StrongBox.
- No independent audit or certification. If the Master Password is forgotten and no PIN/biometric method works, vault contents cannot be recovered.
- A compromised OS, screen recording by a privileged app, or a malicious accessibility service are out of scope.
- Vault playback through the proxy file descriptor (F-03) is still unproven on devices.
