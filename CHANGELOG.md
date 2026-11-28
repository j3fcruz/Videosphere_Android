# Changelog

Every patch release: bump `vs.versionName`/`vs.versionCode` in gradle.properties, add a section here, add the matching entry
to `AboutInfo.kt (core/about)` (shown in Settings > About), then package with `tools/package_release.sh` (versioned zip names).

## 0.3.0 (build 5) - unverified on device
- Added: APK Integrity Identity v1 - canonical 13-field JSON manifest, strict validator and installed-app verifier (`core/integrity`), manual manifest import via the system file picker, private atomic storage, About > PatronHubDevs Release Integrity. See INTEGRITY.md.
- Added: `tools/release_manifest.py` (generator, signed APKs only), `tools/verify_apk.py` (independent verifier), Gradle task `generateReleaseManifest`.
- Added: new launcher icon (adaptive + legacy + round + monochrome) and Play Store 512 px icon in `store/`.
- Changed: `tools/pin_gradle_wrapper_checksum.ps1` now cross-checks gradle.org before pinning and proves verification. The checksum itself is NOT yet pinned (see BUILD_BLOCKERS.md).

## 0.2.0 (build 4) - unverified on device
- Added: PIN (6-8 digits, PBKDF2 + Keystore sealing, throttled, disabled after 10 failures) and BiometricPrompt (BIOMETRIC_STRONG + CryptoObject) unlock for the vault, alongside the Master Password. See SECURITY.md.
- Added: Security Center (status, change Master Password, PIN/biometric management, biometric availability test); lock screen.
- Added: left dashboard panel (permanent on wide screens, modal drawer on compact) replacing the bottom bar / rail; Appearance and Playback Settings pages.
- Changed: vault re-locks 30 s after the app leaves the foreground (not while a video is open).
- Dependencies: androidx.biometric 1.1.0 and androidx.fragment 1.8.8 added (not resolvable in the authoring sandbox; first Windows build must confirm).
- Vault key format and vault files unchanged; the Master Password change only re-wraps the key.

## 0.1.2 (build 3) - unverified on device
- Added: Settings > About is a full screen per PatronHubDevs About Signature 1.1: app/device/technology info, per-version
  notes grouped by kind, Official Product Website (https://videosphere.patronhubdevs.com) and Official Website
  (https://patronhubdevs.com) as HTTPS links opened in the default browser, copyright with the current year.
- Logic (links, notes, copyright) lives in `core/about/AboutInfo.kt` with JVM tests (`AboutInfoTest`, 6).

## 0.1.1 (build 2) - unverified on device
- Fixed: Play after a video ended did nothing; it now replays from the start (coordinator change, JVM-harness checked only).
- Fixed: "Private vault" chip on Home wrapped mid-word; quick actions now use a flow layout.
- Added: Settings > About shows version, build number, package, build type, Android version, LibVLC version and release notes.
- Added: versioned packaging (`tools/package_release.sh`; `release_evidence.ps1` names the FINAL zip with version and build).

## 0.1.0 - source complete
### Added
- Four-module project (`core`, `media-engine`, `data`, `app`), Gradle Kotlin DSL, version catalog, wrapper 8.14.3.
- LibVLC-backed `PlayerEngine`; coordinator with resume, one-shot software fallback, A-B repeat, sleep timer, history.
- Library (MediaStore + SAF), folders, search/sort, favourites, playlists, history, continue watching, hidden items, thumbnail cache.
- Player: gestures, tracks, external subtitles, sync, aspect/zoom, orientation, lock, PiP, opt-in background audio.
- Encrypted vault (PBKDF2 + Keystore-wrapped DEK, chunked AES-GCM, proxy-fd playback).
- Dark/Light/AMOLED themes, phone/tablet navigation.
- ffmpeg sample generator (50 files incl. damaged inputs), manifest privacy gate, test suites (see TESTING.md).
### Known gaps / not done
- Nothing has been compiled as an Android project or run on a device; all dependency versions and the LibVLC API usage are unverified.
- Seek-bar preview thumbnails, audio passthrough, vault auto-lock timer, SAF scan test, RMVB sample, licence audit, release APK/AAB.


## Phase 2 remediation (unverified on device)
- F-01: `UriPolicy` allow-list (content://, shared-storage file://) enforced in `PlayerActivity` via `UriGuard`
  (with symlink canonicalisation) and again in `SourceResolverImpl`; wrong-typed `EXTRA_STREAM` no longer crashes.
- F-02: `FLAG_SECURE` on the vault UI (`SecureScreen`) and on the player while vault content is queued
  (`PlaybackSession.secureWindowRequired`); cleared otherwise.
- F-04: `VaultReconciler` + `VaultRepository.reconcile()` (run on set-up/unlock): orphans adopted only if they
  authenticate and are never deleted, dangling rows removed, stale temp files removed after a grace period.
- F-03 (preparation only): proxy-fd read diagnostics, `VaultProxyDescriptorTest`, `DEVICE_TEST_VAULT.md`.
