# BUILD_BLOCKERS — PatronHubDevs VideoSphere

Status of this source freeze: **the Android code has never been compiled, linked, installed or run.** Nothing below
has been verified on a device. Items are ordered by how early they will stop a build.

Verified in the authoring sandbox (JVM only, re-run in this pass): `:core` main sources compile with the Kotlin 2.0.21
compiler; `VaultCryptoTest` (5) and `VideoQueryBuilderTest` (5) pass under JUnit 4; a scratch (non-repo) harness of 10
coordinator checks passes. `PlaybackCoordinatorTest` (10) and `SmallLogicTest` (6) have **never been run** — they need
`kotlinx-coroutines-test`. `VideoQueryBuilder` SQL was run in SQLite; XML/TOML parse; a parser pass found no Kotlin
syntax errors in the other files. That is **not** Android compilation.

## 1. Environment limits where this was authored (not defects in the project)
| ID | Issue |
|----|-------|
| E1 | No network to Google Maven / Maven Central / services.gradle.org: `./gradlew` could not download Gradle 8.14.3 (proxy 403). No dependency was ever resolved. |
| E2 | No Android SDK, no emulator, no device. No `lint`, `assemble`, `connected*AndroidTest` was run. |
| E3 | No kotlinx-coroutines-test in sandbox: `PlaybackCoordinatorTest` and `SmallLogicTest` (16 tests) have never been executed or even compiled here. |
| E4 | ffmpeg has no RealVideo encoder, so **no RMVB/RM sample exists**. Sample matrix is 46 probe-valid + 5 deliberately damaged files (git-ignored; regenerate with `tools/generate_samples.sh`). |

## 2. Dependency and version blockers (all UNVERIFIED — first sync may fail)
Every version in `gradle/libs.versions.toml` was written from memory and never resolved.
| ID | Item | Risk / what to do |
|----|------|-------------------|
| D1 | AGP 8.12.0, Kotlin 2.2.0, KSP `2.2.0-2.0.2`, Hilt 2.57, Compose BOM 2025.08.00, Room 2.7.2, Gradle 8.14.3 | Any may not exist or be mutually incompatible. Replace with the versions Android Studio's Upgrade Assistant / Version Catalog suggests. KSP version must match the Kotlin version exactly. |
| D2 | `org.videolan.android:libvlc-all:3.6.0` | Coordinates/version unverified. This is the single most likely resolution failure. Confirm on Maven Central. |
| D3 | `compileSdk`/`targetSdk` 36 (`gradle.properties`) | Requires SDK Platform 36 and a matching AGP. Lower both if unavailable. |
| D4 | Gradle wrapper | `gradlew`, `gradlew.bat`, `gradle-wrapper.jar` and properties are present but the distribution was never downloaded. `validateDistributionUrl=true`. Verify the jar's checksum against gradle.org if you want assurance. |
| D5 | `kotlin { compilerOptions { jvmTarget } }` blocks replaced deprecated `kotlinOptions` in app/data/media-engine this pass | Needs a Kotlin plugin ≥ 2.0 on the classpath; untested. |
| D6 | Room schema export | `data/schemas/` is empty (placeholder `.gitkeep`). First successful KSP run generates `1.json`; commit it. Migration tests depend on it. |

## 3. Compilation risks (never compiled against Android APIs)
| ID | Where | Risk |
|----|-------|------|
| C1 | `media-engine/.../LibVlcPlayerEngine.kt` | Written against the LibVLC 3.x Java API from memory: `LibVLC(Context, ArrayList<String>)`, `MediaPlayer`, `Media(libVlc, FileDescriptor)`, `IVLCVout`, `setHWDecoderEnabled`, `MediaPlayer.Event.*`, track getters (`audioTracks`, `spuTracks`, `getAudioTrack`). Names/signatures may differ in the chosen version. Setters were made explicit (`setRate`, `setTime`, `setMedia`, `setAudioTrack`, `setSpuTrack`) rather than property syntax. |
| C2 | LibVLC option names | `--sub-text-scale`, `--freetype-color`, `--freetype-bold`, `--sub-margin` are unverified. The engine now retries `LibVLC(context, emptyList)` if init fails with them, so a bad option name degrades styling instead of killing playback — but then subtitle styling is silently not applied. |
| C3 | Room DAOs | `VideoDao`/`UserDao` are now `abstract class` with `abstract` query methods and `open suspend` `@Transaction` methods (interface default bodies need `-Xjvm-default` and were risky). Never processed by KSP. |
| C4 | Compose/Material3 | Icons used (`Icons.AutoMirrored.Rounded.*`, `Rounded.*`) and `FlowRow`, `HorizontalDivider`, `ListItem` APIs are version-dependent. `material-icons-extended` must be on the classpath. |
| C5 | Hilt/KSP wiring | `@AndroidEntryPoint` on `PlaybackService`, `@HiltAndroidApp`, `AppModule` bindings never processed. |
| C6 | `lint abortOnError = true` (app) | Release build will fail on any lint error (e.g. missing translations, unused resources, `ExportedActivity`, `UnspecifiedRegisterReceiverFlag`). Expect to triage on first run. |
| C7 | R8 / ProGuard | Release has `isMinifyEnabled=true`. `app/proguard-rules.pro` and `media-engine/consumer-rules.pro` keep LibVLC and Room/Hilt classes by assumption; missing rules show up only at runtime. Debug build is the first thing to try. |

## 4. API / platform behaviour needing a real device
| ID | Item |
|----|------|
| A1 | **Vault playback via `StorageManager.openProxyFileDescriptor`** — highest-risk design. Needs a `ProxyFileDescriptorCallback` that serves decrypted chunks; whether LibVLC's demuxers can seek/read through a proxy fd (and performance for large MKVs) is unverified. If it fails, fallback is decrypting to a cache file (weaker security) — not implemented. |
| A2 | `content://` opened as fd and handed to LibVLC; subtitles copied to `cacheDir` and passed as `file://`. Unverified with LibVLC. |
| A3 | Hardware decode → one-shot software fallback (`DecoderFallbackPolicy`) relies on LibVLC raising an error event rather than hanging or crashing natively. Unverified. |
| A4 | PiP: aspect ratio, `RemoteAction` broadcasts via a dynamically registered receiver (manifest `<receiver>` entry removed as redundant), surface re-attach after PiP/rotation. |
| A5 | Background audio: foreground service type `mediaPlayback`; `startForegroundService` may throw on Android 12+ when app is not in an allowed state — now caught (playback is paused instead). Android 13+ notification permission (`POST_NOTIFICATIONS`) behaviour not tested. |
| A6 | Partial photo/video access on Android 14 (`READ_MEDIA_VISUAL_USER_SELECTED`) — MediaStore rescan behaviour unverified. |
| A7 | SAF tree scanning performance and persisted-permission handling on large trees. |
| A8 | Android Keystore AES key wrapping the vault DEK — StrongBox/TEE differences, key invalidation when lock screen changes (not configured to require user auth). |
| A9 | Native resource lifecycle: `LibVLC`/`MediaPlayer`/`Media` are released in `destroyPlayer/shutdown`; leak-freedom, surface detach ordering, and no double release have been reviewed by reading only, not by running (suggest LeakCanary + repeated open/close). |

## 5. Codec / format compatibility
**No playback has been tested.** `CODEC_COMPATIBILITY.md` lists every sample as "NOT TESTED". No claim is made for H.264, HEVC, VP9, AV1, MPEG-2, RMVB, MKV, AC3/DTS/E-AC3/TrueHD, SRT/ASS/PGS, etc. RMVB/RM has no sample at all (E4). Run `CompatibilityMatrixTest` on physical devices and record results.

## 6. Licensing (audit NOT performed)
| ID | Item |
|----|------|
| L1 | LibVLC is LGPL-2.1+. Obligations (notices, ability to relink/replace the native libs, no static-linking restriction conflicts) have not been audited. `LICENSES.md` says "NOT PERFORMED". |
| L2 | The `libvlc-all` AAR bundles many third-party codecs (FFmpeg, x264? etc. — contents unverified) with their own licences and potential patent encumbrances (HEVC, AAC, AC3, DTS). Legal review needed before distribution. |
| L3 | AndroidX/Compose/Room/Hilt/Kotlin are Apache-2.0 by expectation, not verified per artifact. No SBOM was generated. |
| L4 | App licence of the project itself is not chosen. |
| L5 | `jniLibs.useLegacyPackaging = true` enlarges the APK (uncompressed .so extraction); verify store size limits and the 16 KB page-size requirement for native libs on targetSdk 35+ (LibVLC build must be 16 KB-aligned — unverified). |

## 7. Policy / release
| ID | Item |
|----|------|
| P1 | Play Console declarations: foreground service type `mediaPlayback`, media permissions (READ_MEDIA_VIDEO), data safety form ("no data collected") — not prepared. |
| P2 | Release signing: `app/build.gradle.kts` reads `keystore.properties` (git-ignored; not present). **No release APK/AAB exists.** Without it the release variant is unsigned. |
| P3 | No launcher icon artwork beyond a vector placeholder; no store assets. |

## 8. Known functional gaps (by design, not hidden)
- No Argon2id (needs a native library); PBKDF2-HMAC-SHA256 600k used instead.
- Vault originals are not deleted automatically after import.
- Chromecast/DLNA, network streams, cloud: out of scope (no INTERNET permission).
- Subtitle styling options pass through LibVLC command-line options (see C2).
- Instrumented tests (`app`, `data`, `media-engine` `androidTest`) are written but have never executed.

## 9. Changes made in this handoff pass (source-level, all unverified on Android)
1. `kotlinOptions { jvmTarget }` → `kotlin { compilerOptions { jvmTarget.set(JVM_17) } }` (app, data, media-engine).
2. Room DAOs: interface → abstract class (+ `open` transaction methods).
3. `LibVlcPlayerEngine`: explicit Java setters; init retries without custom options.
4. `PlaybackService`: always calls `startForeground` before `stopSelf` when started via `startForegroundService`.
5. `PlayerActivity`: background-audio foreground-service start wrapped; failure pauses playback.
6. Manifest: removed redundant `<receiver PipActionReceiver>` (registered at runtime) and `BROWSABLE` from the file/content VIEW filter.
7. Detail screens: `onBack()` moved from composition into `LaunchedEffect`.
8. Added `.gitattributes` (LF; CRLF for `.bat`), extended `.gitignore`, `data/schemas/.gitkeep`.

## Gradle wrapper checksum (distributionSha256Sum) - PARTIALLY VERIFIED (pinned in 0.3.2)
- Pinned: `distributionSha256Sum=bd71102213493060956ec229d946beee57158dbd89d0e62b91bca0fa2c5f3531` for `gradle-8.14.3-bin.zip` (matches the URL: bin, 8.14.3). 64 lowercase hex; HTTPS kept; wrapper jar untouched.
- Source: the official https://gradle.org/release-checksums/ page, Gradle v8.14.3, Binary-only entry (read through a page-summarising fetch tool, not by direct download). Cross-check: a third-party PR shows the same value only abbreviated (`bd711022...2c5f3531`), so first and last 8 characters agree; the full value has no second independent source.
- NOT done: the sandbox could not download the zip, so no local SHA-256 was computed and the Wrapper itself never ran with the checksum. A wrong value fails loudly on your first run.
- Your check (Windows): `.\gradlew.bat --version`. Success downloads the zip and verifies it; a "Verification of Gradle distribution failed" error means the pin is wrong, so report it and do not edit it blindly. Optionally run `tools\pin_gradle_wrapper_checksum.ps1` to re-verify against the official `.sha256` file.
