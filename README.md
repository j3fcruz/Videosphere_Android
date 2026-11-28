# PatronHubDevs VideoSphere

Offline, private, native Android video player. Publisher: **PatronHubDevs IT Services** · package `com.patronhubdevs.videosphere` · Kotlin, Jetpack Compose + Material 3, LibVLC engine, Room, DataStore, Hilt.

> **Status: source-complete, NOT yet built or run.**
> This codebase was written in an environment with no Android SDK, no access to Google Maven / Maven Central / the Gradle Plugin Portal, and no device.
> It has therefore **never been compiled as an Android project, never been installed, and no playback has been verified**.
> See [Verification status](#verification-status) for exactly what was and was not checked. Expect to fix compile errors on the first connected build.

## What it does
Library (MediaStore + Storage Access Framework, folders, grid/list, search, sort, favourites, playlists, history, continue watching, hidden items, thumbnails with memory+disk cache), a full-screen LibVLC player (speed 0.25-4x, audio/subtitle tracks, external subtitles, subtitle/audio delay, aspect/zoom/crop, brightness/volume/seek/double-tap/pinch gestures, A-B repeat, sleep timer, frame step, orientation lock, screen lock, PiP, opt-in background audio, hardware/software decoder choice with automatic one-shot software fallback), an optional encrypted vault unlocked by Master Password, PIN or biometrics (see SECURITY.md), release-manifest import and verification (see INTEGRITY.md), a Security Center, a left dashboard panel, open-with/share intents, Dark/Light/AMOLED themes, phone + tablet layouts.

## Privacy by construction
- No `INTERNET`/network permissions (explicitly removed in the manifest; `ManifestPermissionTest` and `tools/check_merged_manifest.sh` guard the merged result).
- No analytics, ads, accounts or telemetry. Backup and device-transfer are disabled so history and vault material never leave the device.
- Only media-read permissions; no all-files access. Folders can be added via the system picker with no permission at all.
- Foreground service only exists while background audio (opt-in, off by default) is active.

## Layout
| Module | Purpose |
|---|---|
| `core` | Pure Kotlin/JVM: models, `PlayerEngine` abstraction, `PlaybackCoordinator`, A-B repeat, sleep timer, subtitle matcher, vault crypto, repository interfaces. No Android, no LibVLC. |
| `media-engine` | `LibVlcPlayerEngine` - the only code that touches LibVLC. |
| `data` | Room, scanners (MediaStore/SAF), repositories, DataStore settings, thumbnails, vault key management. |
| `app` | Compose UI, Hilt wiring, `PlayerActivity` (PiP/orientation), `PlaybackService`. |

The brief listed 13 modules. This project uses 4 on purpose (per the later instruction not to create modules to inflate structure); packages inside them follow the same boundaries. See ARCHITECTURE.md.

## Documents
[BUILDING.md](BUILDING.md) · [ARCHITECTURE.md](ARCHITECTURE.md) · [CODEC_COMPATIBILITY.md](CODEC_COMPATIBILITY.md) · [TESTING.md](TESTING.md) · [LICENSES.md](LICENSES.md) · [CHANGELOG.md](CHANGELOG.md)

## Verification status
| Item | Status |
|---|---|
| `core` compiles (Kotlin 2.0.21 compiler bundled with Gradle 8.14.3, coroutines 1.6.4) | **Verified** |
| `VaultCryptoTest` (5) + `VideoQueryBuilderTest` (5) run on JVM | **Verified, 10/10 pass** |
| Ad hoc coordinator checks (resume, one-shot fallback, no fallback loop, auto-advance, private history, A-B, release) with an unconfined dispatcher | **Verified (10 checks pass)**; they are scratch checks, not the committed suite |
| `PlaybackCoordinatorTest`, `SmallLogicTest` (committed, use `kotlinx-coroutines-test`) | Written; **not run** (library unavailable offline) |
| Query SQL (search escaping, hidden filtering, sorting) executed against real SQLite | **Verified** (5 queries) |
| ffmpeg sample set: 46 probe-valid files + 5 deliberately damaged | **Verified** (`ffprobe`) |
| Syntax-level compiler pass over `app`, `data`, `media-engine` | **0 parser errors**; semantic errors cannot be assessed without the Android SDK |
| Gradle sync / assemble / lint / unit + instrumented tests for Android modules | **NOT RUN** |
| Playback of any file, PiP, rotation, vault playback, background audio, permissions flow on a device | **NOT RUN** |
| Dependency versions in `gradle/libs.versions.toml` (incl. LibVLC coordinates) | **UNVERIFIED** |
| Target SDK vs current Google Play requirement | **UNVERIFIED** |
| LibVLC licence/native-library audit | **NOT PERFORMED** (needs the artifact) |
| Release APK / AAB | **NOT PRODUCED** |
