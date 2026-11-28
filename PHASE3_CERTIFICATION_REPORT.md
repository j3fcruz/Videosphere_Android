# VideoSphere — Phase 3 release-certification workbook

**Decision: NOT YET CERTIFIABLE.** No release candidate exists, nothing below has been executed on a device, and this document was prepared by the code's author (not an independent party). Every row is NOT RUN or BLOCKED unless an evidence column says otherwise. Do not read any row as a pass.

## A. Candidate identity and scope
| Field | Value |
|---|---|
| Application ID (release) / debug | `com.patronhubdevs.videosphere` / `com.patronhubdevs.videosphere.debug` |
| Source | Git `master` `4c09689`; branch `phase2-hardening` `44c1881` |
| Artifact / SHA-256 | **NONE** (no release APK/AAB has been built; debug APK exists only on the maintainer's machine, hash unrecorded) |
| Signing certificate fingerprint | **NONE** (no keystore configured) |
| versionCode / versionName | NOT RECORDED (check `app/build.gradle.kts`) |
| Defined scope to certify | offline local video playback, library, vault; arm64 phones, API 26–36; sideload/Play unspecified |
| Devices tested | **none** |

## B. Build provenance (what is known)
Gradle 8.14.3 wrapper, AGP 8.12.0, Kotlin 2.2.0, KSP 2.2.0-2.0.2, Hilt 2.57, Room 2.7.2, Compose BOM 2025.08.00, LibVLC `libvlc-all:3.6.0`, compile/target SDK 36, min 26. Evidence: `:app:compileDebugKotlin` and `assembleDebug` BUILD SUCCESSFUL on the maintainer's Windows machine (reported, logs not reviewed by me). Not recorded: JDK version, dependency lock state (none exists), wrapper checksum (not pinned), reproducibility of the APK (never compared).

## C–F. Test plan (all NOT RUN)
Record for each run: build SHA-256, device model/API, procedure, observed result, evidence path. Severity applies to a FAIL.

### Provenance and static
| ID | Objective | Procedure | Expected | Status |
|---|---|---|---|---|
| P-01 | Record build identity | `git rev-parse HEAD; .\gradlew.bat --version; java -version; Get-FileHash <apk> -Algorithm SHA256` | all values captured | NOT RUN |
| P-02 | Reproducibility | build release twice on a clean checkout, compare unsigned APK contents (`apkdiff` or zip entry hashes) | identical or explained diff | NOT RUN |
| P-03 | Signing identity | `apksigner verify --print-certs <apk>`; compare fingerprint with the owner's record | matches; not the debug key | BLOCKED (no keystore) |
| S-01 | Lint | `.\gradlew.bat lint` (release has `abortOnError=true`) | 0 errors | NOT RUN |
| S-02 | Merged manifest | inspect `app\build\intermediates\merged_manifests\release\...`; `tools\check_merged_manifest.sh` | no INTERNET/ACCESS_NETWORK_STATE/ACCESS_WIFI_STATE; exported only MainActivity + PlayerActivity | NOT RUN (source manifest read: matches) |
| S-03 | R8 | `assembleRelease`; check `mapping.txt`, launch release APK | no missing-class crash | NOT RUN |
| S-04 | Secrets | `git grep -nE "BEGIN (RSA\|PRIVATE)\|password\|secret"`; unzip APK and grep | none | PARTIAL: source grep clean at `4c09689`; APK not scanned |
| S-05 | Debug/release separation | release APK: `aapt2 dump badging` → not debuggable, no `.debug` suffix, no `VaultProxy` logging | as stated | NOT RUN |
| S-06 | Dependency/licence | `gradlew :app:dependencies`; LGPL/LibVLC notice review | documented | NOT RUN (LICENSES.md says audit not performed) |

### Functional and device matrix
Devices to cover (minimum): API 26 (min), API 29, API 33, API 34/35, API 36 (target); one 32-bit-only ARM if supported; phone + tablet; two densities; one low-RAM (≤3 GB) device. **Emulator results do not count for codec/hardware-decoder or PiP claims.**
| ID | Objective | Procedure | Expected | Status |
|---|---|---|---|---|
| F-01 | Install / first run | `adb install -r`; launch; deny/grant media permission; partial photo access on API 34+ | no crash; empty states correct | NOT RUN |
| F-02 | Library scan | MediaStore with 1k+ videos; add SAF folder; hide/unhide folder | list correct, search/sort work | NOT RUN |
| F-03 | Playback MP4/MKV | play `samples\generated` set (`tools\push_samples.sh`) | renders + audio; record per-file result in CODEC_COMPATIBILITY.md | NOT RUN |
| F-04 | HW → SW fallback | file the HW decoder rejects | one fallback, playback continues | NOT RUN |
| F-05 | Resume / history | play 30 s, kill app, reopen | resumes within ~1 s; private history off writes nothing | NOT RUN |
| F-06 | Subtitles | SRT/ASS sibling auto-load, external pick, delay, style | shown; styling honoured or degraded without crash | NOT RUN |
| F-07 | Rotation / process death | rotate during play; `adb shell am kill`; return from Recents | playback state preserved/recovered | NOT RUN |
| F-08 | PiP | enter/leave PiP, play/pause action, rotate | window state correct, no leak | NOT RUN |
| F-09 | Background audio | enable setting, press Home, lock screen, notification controls; Android 13+ notification permission denied | plays or stops cleanly; no FGS crash | NOT RUN |
| F-10 | A-B repeat / sleep timer / speed | each feature | behaves per spec | NOT RUN |
| F-11 | Upgrade / reinstall | install build N, add data (favourites, vault), `adb install -r` build N+1, then uninstall/reinstall | data kept on upgrade; clean after uninstall | NOT RUN |
| F-12 | Low storage / low memory | fill storage, `am send-trim-memory`; play large file | graceful error, no data loss | NOT RUN |
| F-13 | Locale / font / sizes | RTL locale, 200 % font, tablet, foldable if available | no clipping/crash | NOT RUN |
| F-14 | Frame step | tap "Next frame" | "not supported" shown (LibVLC 3.6.0 has no API) | NOT RUN |

### Component and data security
| ID | Objective | Procedure | Expected | Status |
|---|---|---|---|---|
| X-01 | URI allow-list | `ExternalIntentAndSecureWindowTest`; `adb shell am start -a android.intent.action.VIEW -d "http://x/a.mp4" -n <pkg>/.player.PlayerActivity` and `file:///data/...` | rejected, toast, activity closes, no playback | NOT RUN (test written, never executed) |
| X-02 | URI grant handling | open `content://` from a file manager with/without grant | works with grant; SecurityException handled without crash | NOT RUN |
| X-03 | Intent spoofing / task hijack | malicious app sending crafted VIEW/SEND to `PlayerActivity`; check `taskAffinity`/`singleTask` | no hijack, no data exposure | NOT RUN |
| X-04 | Exported components | `adb shell dumpsys package <pkg>` | only 2 exported activities, service not exported | NOT RUN |
| X-05 | PendingIntents | code review done (all IMMUTABLE); runtime check of PiP action | works, immutable | PARTIAL (static only) |
| D-01 | FLAG_SECURE | vault UI and vault playback: screenshot + Recents | blocked/blank; normal videos NOT blocked | NOT RUN |
| D-02 | Vault crypto round trip | `VaultInstrumentedTest`, `VaultProxyDescriptorTest` | pass on device Keystore | NOT RUN |
| D-03 | Vault recovery | `VaultRecoveryInstrumentedTest`; kill app mid-import | orphan adopted / temp cleaned | NOT RUN |
| D-04 | **Vault playback via proxy fd (F-03)** | `DEVICE_TEST_VAULT.md` | video renders, seeks, no errors | NOT RUN — unknown whether LibVLC can do this |
| D-05 | Backup/extraction | `adb backup`/Auto Backup extraction check; manifest has `allowBackup=false` + extraction rules | no app data leaves device | NOT RUN |
| D-06 | Plaintext leakage | after vault use, search `files/`, `cache/`, external storage for decrypted media or names | none (note: subtitle copies are plaintext in `cache/subs` for non-vault videos) | NOT RUN |
| D-07 | Logs | `adb logcat` during all flows | no names, paths of vault items, keys | NOT RUN |
| D-08 | Deletion | delete vault item / erase vault; check files and DB | gone; secure-overwrite not guaranteed on flash (documented) | NOT RUN |
| D-09 | Key handling | wrong passphrase ×N, lock, process kill, lock-screen change | no unlock without passphrase; behaviour documented | NOT RUN |
| N-01 | Network absence | merged manifest, `adb shell dumpsys connectivity`/traffic stats, proxy capture | zero network use | NOT RUN (design: permissions removed) |

**Not applicable (no feature exists):** login/session/refresh, accounts, biometrics, WebView, providers, API/TLS/pinning, WorkManager. If any is added later these gates must be re-opened.

### Performance and reliability (define device and N before measuring)
| ID | Metric | Method | Status |
|---|---|---|---|
| R-01 | Cold/warm start | `adb shell am start -W` ×10, median/p90, per device | NOT RUN |
| R-02 | Frame rendering/jank | `dumpsys gfxinfo` during library scroll + playback | NOT RUN |
| R-03 | Memory / leak | repeated open/close ×50 with LeakCanary or `dumpsys meminfo`; native heap growth | NOT RUN |
| R-04 | Battery | 1 h playback screen-off audio vs screen-on, `batterystats` | NOT RUN |
| R-05 | APK/AAB size | per-ABI + universal sizes, `bundletool` | NOT RUN (note `useLegacyPackaging=true` enlarges APKs; 16 KB page-size compatibility of LibVLC `.so` unverified) |
| R-06 | Corrupted media / DB | damaged samples (in `samples\generated`), truncated file mid-play | graceful error | NOT RUN |

### Accessibility and privacy
| ID | Objective | Status |
|---|---|---|
| A-01 | TalkBack: labels on all icon buttons, focus order, player controls reachable | NOT RUN |
| A-02 | Contrast (dark/light/AMOLED), touch targets ≥48 dp, font scaling | NOT RUN |
| A-03 | Permission rationale text and data-safety declaration ("no data collected") match behaviour | NOT RUN |

## Release gates
| Gate | Status |
|---|---|
| No unresolved Critical security/data-loss issue | **UNKNOWN** — no testing; none identified by static review |
| High findings fixed or risk-accepted by an owner | **NOT MET** — F-03 (vault playback unproven) and F-07 (release path) open; no owner has accepted anything |
| Sensitive flows have tested authn/authz | N/A (no accounts); vault passphrase flow untested on device |
| Release variant free of debug features/secrets | **UNVERIFIED** — no release variant built |
| Signing identity and provenance verified | **NOT MET** |
| Upgrade, backup/restore, recovery tested | **NOT MET** |
| Required device/API support evidenced | **NOT MET** (zero devices) |
| Crash/ANR monitoring, support and rollback ownership | **NOT MET** (no crash reporting by design; no owner defined) |

## G–J
- **Failed:** nothing has failed because nothing has run. **Blocked:** P-03 (keystore), all device rows (no device in the authoring environment). **Untested:** everything in the tables above.
- **Known limitations:** no frame stepping (library API absent); PBKDF2 not Argon2id; no secure erase on flash; orphan names unrecoverable; RMVB/RM unsampled; LibVLC/codec licensing and patents unaudited.
- **Distribution readiness:** none. No Play Store review has occurred and none is implied; no MASVS assessment has been done.
- **Decision: NOT YET CERTIFIABLE.** Path to a reviewable candidate: (1) clean `assembleDebug` + `test` + `lint` on the final commit; (2) signed release build with a locally held keystore; (3) execute P/S/F/X/D rows on at least API 26, 33 and 36 physical devices; (4) resolve or formally accept F-03; (5) an independent tester signs off the filled workbook.

## Delta certification review - candidate 0.2.0 (build 4)
Scope: re-validation of the changed candidate; not a repeat of the full Phase 3 matrix. Earlier sections stand except where superseded here.

**A. Candidate identity.** versionName 0.2.0, versionCode 4, source commit `5890ff7` (docs commit `c1dbaec`), source zip sha256 `56a088ae4e2e896aba225a9e4d96ef4844a532acb2cc70d58cf58e3bc768e488` (git archive of 5890ff7). **No APK/AAB exists for this candidate**, so there is no artifact hash, signing fingerprint or mapping file.
**B. Provenance.** Toolchain as in the Phase 3 report (Gradle 8.14.3, AGP 8.12.0, Kotlin 2.2.0). New dependencies `androidx.biometric` 1.1.0 and `androidx.fragment` 1.8.8 are unresolved/unverified; no dependency lock or verification metadata.

| ID | Objective | Procedure | Result | Evidence |
|---|---|---|---|---|
| D-01 | Core logic (auth, About, URI, secure-window, reconciler, crypto) | JVM JUnitCore, Kotlin 2.0.21 compiler, sandbox | **PASS** 51/51 | session log, 2026-11-17 |
| D-02 | Android compile of app/data after 0.1.1-0.2.0 | `gradlew :app:compileDebugKotlin` | **BLOCKED** (no Android SDK/network) | - |
| D-03 | test / lint / assembleDebug / assembleRelease / bundleRelease | `tools\release_evidence.ps1` on Windows | **NOT RUN** | - |
| D-04 | Merged manifest permissions (expect USE_BIOMETRIC merge) | `tools/check_merged_manifest.sh` | **NOT RUN** | - |
| D-05 | PIN/biometric/lock screen on a real device, incl. enrolment invalidation | DEVICE_TEST_VAULT.md checklist | **NOT RUN** | - |
| D-06 | Vault upgrade: existing vault opens after upgrade; Master Password change keeps files | instrumented `VaultQuickUnlockInstrumentedTest` + device | **NOT RUN** (tests written, never executed) | - |
| D-07 | Vault playback via proxy fd (F-03) | device | **OPEN / NOT RUN** | - |
| D-08 | Play-after-end replay, Private-vault chip, dashboard drawer, About screen | device | **NOT RUN** (earlier screenshots predate these fixes) | - |
| D-09 | Backup/restore | `allowBackup=false`, extraction rules; nothing to restore | static only, **NOT TESTED** | manifest |
| D-10 | Accessibility (TalkBack, font scale), performance, low-memory, API 26/36 matrix | device | **NOT RUN** | - |

**D. Security/privacy (static review only).** No new exported components; no credential logging in auth code; FLAG_SECURE on lock/vault/Security Center; PIN throttled and disabled after 10 failures; PIN strength limited against an attacker with app-level code execution (SECURITY.md). Pen-test: not performed.
**G. Failed/blocked/untested.** Everything except D-01. **H. Accepted risks.** None authorised by an owner. **I. Distribution.** No signed artifact, no crash/ANR monitoring, no rollback owner, no privacy policy published; website download correctly shows "Coming Soon".
Release gates: signing/provenance, device/API evidence, upgrade/recovery and F-03 gates are all unmet.

**J. Decision: NOT YET CERTIFIABLE** (defined scope: 0.2.0 build 4, any variant, any device).
