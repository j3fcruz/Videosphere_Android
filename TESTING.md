# Testing

## Honest status
| Suite | Where | Written | Run | Result |
|---|---|---|---|---|
| `VaultCryptoTest` (5: round trip incl. chunk boundaries/empty, random access, tamper, wrong key/truncation, chunk swap) | `core` | yes | yes (JVM) | **pass** |
| `VideoQueryBuilderTest` (5) | `data/src/test` | yes | yes (JVM) | **pass** |
| `UriPolicyTest` (8), `SecureWindowPolicyTest` (3), `VaultReconcilerTest` (14: verify, plan, interrupted import, missing file, orphan, idempotence, crash-between-steps, in-flight, diagnostics) | `core` | yes | yes (JVM, sandbox, JUnitCore) | **pass** (25 tests; run with the 5 VaultCryptoTest = 30) |
| `AuthManagerTest` (15: master password, PIN create/verify/wrong/lockout/disable/change/remove, biometric availability/success/failure/cancel/lockout/invalidation, fallback, restart persistence, reset) | `core` | yes | yes (JVM) | **pass** (see total below) |
| `VaultQuickUnlockInstrumentedTest` (4: PIN unlocks the same DEK, seal needs unlocked vault, password change keeps PIN, legacy vault unchanged) | `data` androidTest | yes | **no** (needs device/emulator) | - |
| `IntegrityTest` (19: strict manifest validation, installed-app verification states) | `core` | yes | yes (JVM) | **pass** |
| `tools/test_integrity.py` (17: validator, parsers, generator and verifier end-to-end with SIMULATED apksigner/aapt2) | tools | yes | yes (Python) | **pass** (stubs, not real SDK tools) |
| `AboutInfoTest` (6: https link validation, copyright, per-version notes) | `core` | yes | yes (JVM, sandbox, JUnitCore) | **pass** (6 tests; 36 total with the other JVM-run suites) |
| `VaultRecoveryInstrumentedTest` (7), `VaultProxyDescriptorTest` (1) | `data/androidTest` | yes | **no** (no device) | - |
| `ExternalIntentAndSecureWindowTest` (5) | `app/androidTest` | yes | **no** (no device) | - |
| `PlaybackCoordinatorTest` (10), `SmallLogicTest` (6) | `core` | yes | **no** - needs `kotlinx-coroutines-test` (unavailable offline) | - |
| Ad hoc coordinator script (10 checks) | scratch only | n/a | yes | pass - not part of the repo's suite |
| `DatabaseAndRepositoryTest`, `StorageAccessTest`, `VaultInstrumentedTest` | `data/androidTest` | yes | **no** (no SDK/device) | - |
| `EnginePlaybackTest`, `EngineErrorAndFallbackTest`, `CompatibilityMatrixTest` | `media-engine/androidTest` | yes | **no** | - |
| `ManifestPermissionTest`, `PlayerLifecycleTest` | `app/androidTest` | yes | **no** | - |

Tests were not "fixed until they pass" against code they were never run on: expect failures and compile errors on first execution, and treat each as a real finding.

## Run
```bash
./gradlew :core:test :data:testDebugUnitTest          # JVM
tools/generate_samples.sh                              # needs ffmpeg
tools/push_samples.sh com.patronhubdevs.videosphere.engine.test   # sample dir for engine tests
tools/push_samples.sh com.patronhubdevs.videosphere.debug         # sample dir for app tests
./gradlew :data:connectedDebugAndroidTest :media-engine:connectedDebugAndroidTest :app:connectedDebugAndroidTest
adb pull /sdcard/Android/data/com.patronhubdevs.videosphere.engine.test/files/samples/results ./device-results
```
Samples are read from instrumentation arg `samplesDir` or `<app external files>/samples`. On Android 11+ scoped storage can block reads of non-media files (the `.srt` fixtures); if tests skip with "sample missing", pass `-Pandroid.testInstrumentationRunnerArguments.samplesDir=<path the app can read>`. Tests use `Assume`, so a missing sample **skips** rather than fails - check the skipped count, a green run with many skips proves little.

## Requirement -> test map
| Requirement | Test |
|---|---|
| Unit / repository / database | `DatabaseAndRepositoryTest`, `VideoQueryBuilderTest` |
| Playback-engine integration | `EnginePlaybackTest` (real LibVLC) |
| Permission tests | `StorageAccessTest`, `ManifestPermissionTest`, `tools/check_merged_manifest.sh` |
| Storage access | `StorageAccessTest` (MediaStore insert + scan). **SAF tree scanning has no automated test** - needs a user-granted tree; test manually |
| Playback lifecycle | `PlayerLifecycleTest`, `EnginePlaybackTest.lifecycleReleaseThenReuse...`, `PlaybackCoordinatorTest.release...` |
| Rotation and PiP | `PlayerLifecycleTest` (needs a PiP-capable device, unlocked screen) |
| Subtitles | `SubtitleMatcher` (SmallLogicTest), `EnginePlaybackTest.embedded...` / `externalSubtitles...` |
| Decoder fallback | `PlaybackCoordinatorTest` (policy), `EngineErrorAndFallbackTest` (real decoders) |
| Corrupt / unsupported / partial files | `EngineErrorAndFallbackTest` |
| Codec/container matrix | `CompatibilityMatrixTest` -> CSV -> CODEC_COMPATIBILITY.md |

## Manual checks no automated test covers (do on a physical device)
Gestures (brightness/volume/seek/double-tap/pinch), screen lock, sleep timer wall-clock behaviour, background audio + notification actions (Android 13+ notification permission flow), open-with and share from other apps, SAF folder add/remove, subtitle auto-detect in an added folder, **vault playback through the proxy file descriptor** (highest technical risk: depends on LibVLC reading a proxy fd; if it fails the fallback design is a bounded decrypting local server or an encrypted-cache approach - do not decrypt to plain files), TalkBack navigation, tablet/foldable layouts, a 10k+ video library for scroll/startup performance, battery drain during long playback.
