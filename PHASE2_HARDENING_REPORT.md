# Phase 2 hardening — plan, changes, status (branch `phase2-hardening`)

Baseline re-validated before changes: audit findings F-01/F-02/F-04 were already remediated on `master` (`90c3832`, source-level, JVM-tested, **not** device-tested); F-03 open. This pass covers the remaining Gradle/integrity and hygiene items. Nothing here was built by me (no SDK/network in the authoring sandbox); `assembleDebug` on the maintainer's machine remains the first check.

## 1. Plan and priority
| # | Item | Risk | Status |
|---|---|---|---|
| 1 | Stale version-catalog header, stale PipActionReceiver KDoc (F-10) | none | done |
| 2 | Deprecated `Icons.Rounded.Sort/NavigateNext` → `AutoMirrored` (F-11) | low (compile) | done, uncompiled |
| 3 | CI workflow (test + assembleDebug + lint, no secrets, no signing) (F-06) | low | added, never run |
| 4 | Wrapper checksum pin script (F-06) | needs network | script only |
| 5 | Dependency verification metadata (F-06) | trust-on-first-use decision | script only |
| 6 | Do not record external "Open with" videos in history (F-09) | **changes product behaviour** | **needs approval** |
| 7 | Pin JDK via `jvmToolchain(17)` | may force a JDK download / break local setups | **needs approval** |
| 8 | Dependency locking | large lockfile churn with every bump | **needs approval** |
| 9 | Vault: longer minimum passphrase / strength meter (F-05) | UX + data-format-neutral | **needs approval** |
| 10 | Keystore key: StrongBox / user-auth requirement (F-05) | **changes key format; existing vaults** | **needs approval + migration plan** |
| 11 | R8/lint first run triage (F-07) | unknown until run | blocked on a build |

No change was made to application ID, permissions, signing, data formats, migrations or release channels.

## 2. Before / after
- Version-catalog header claimed all versions unverified; it now states they resolved and compiled on one Windows machine and what that does and does not prove.
- `PipActionReceiver` comment said it is declared in the manifest (it was removed from it); corrected.
- Two deprecated icons replaced by their documented AutoMirrored equivalents (compiler warning text named them).
- `.github/workflows/build.yml`: read-only token permission, Temurin 17, wrapper validation action, `:core:test :data:testDebugUnitTest assembleDebug lint`, uploads reports. Action versions are tag-pinned (`@v4`); pinning to commit SHAs is a recommended follow-up. **Not run; action availability not verified.**
- `tools/pin_gradle_wrapper_checksum.ps1` fetches gradle.org's published SHA-256 for the pinned distribution and appends `distributionSha256Sum` (I did not guess the value). `tools/write_dependency_verification.ps1` runs `--write-verification-metadata sha256`.

## 3. Changed files
`gradle/libs.versions.toml`, `app/.../player/PlayerActivity.kt` (comment), `app/.../player/PlayerScreen.kt`, `app/.../ui/library/VideosScreen.kt` (icon imports), `.github/workflows/build.yml`, `tools/pin_gradle_wrapper_checksum.ps1`, `tools/write_dependency_verification.ps1`, `PHASE2_HARDENING_REPORT.md`.

## 4. Results
| Check | Result |
|---|---|
| JVM tests (core, from master) | 30 run / 30 pass (sandbox, JUnitCore) — unchanged by this branch |
| Android compile, lint, assemble, instrumented | **NOT RUN by me**; maintainer's `assembleDebug` of `1c47288`-era source succeeded |
| Dependency reports / manifest merger / APK inspection | NOT RUN |
| Git diff review | only the files above; no secrets, no generated files |

## 5. Dependency / Gradle version changes
None. Gradle 8.14.3, AGP 8.12.0, Kotlin 2.2.0, KSP 2.2.0-2.0.2, Hilt 2.57, Room 2.7.2, Compose BOM 2025.08.00, LibVLC 3.6.0 unchanged.

## 6. Data migration and rollback
No data or schema change (Room schema v1 unchanged; vault format unchanged). Rollback: `git checkout master` or revert the branch commit; nothing persisted depends on it.

## 7. Remaining risks / accepted exceptions
F-03 (LibVLC over proxy fd) unverified; release/R8/lint never run; no wrapper checksum or verification metadata until items 4–5 are executed and reviewed; LibVLC and bundled codec licensing un-audited; no on-device test of any kind.

## 8. Scorecard (assessment, not certification) and release checklist
Unchanged from the Phase 1 addendum except Build integrity 55→58 (catalog/doc accuracy, CI definition) — no new evidence of runtime behaviour. Release decision: **NOT READY**. Checklist: [ ] `assembleDebug` on this branch [ ] `test` [ ] `lint` [ ] pin wrapper checksum [ ] verification metadata reviewed+committed [ ] release build with a locally held keystore [ ] device run of DEVICE_TEST_VAULT.md [ ] licence audit [ ] approvals for items 6–10.

## 9. Delta revalidation after 0.1.1 - 0.2.0 (commit 5890ff7) - no code changed by this review
Revalidated against the repository (git diff, manifest, build files); not re-audited from scratch.

| Workstream | Revalidated finding |
|---|---|
| Gradle integrity | Wrapper/AGP/Kotlin unchanged. **Two new catalog entries**: androidx.biometric 1.1.0, androidx.fragment 1.8.8 (fixed versions, no dynamic ranges, centralised in the catalog). Not resolvable in the sandbox, so compatibility with Gradle 8.14.3 / AGP 8.12.0 / compileSdk 36 is **unverified** until the first Windows build. No dependency-verification metadata exists yet (`gradle/` holds only the catalog and wrapper), so these artifacts are not checksum-pinned. |
| Component security | Manifest source unchanged since the Phase 2 security commit: INTERNET / network-state permissions still removed, three `exported` attributes explicit, backup disabled. No new components. About screen opens two constant HTTPS URLs via ACTION_VIEW (no user input). |
| **Permissions (needs your approval)** | `androidx.biometric` normally merges `USE_BIOMETRIC` (and `USE_FINGERPRINT` on older APIs) into the merged manifest. This is a permission change that the source manifest does not show. Not verified: `tools\check_merged_manifest.sh` / `aapt2 dump permissions` must be run on a real build. Both are normal permissions, no user prompt. If you do not want one of them, add `tools:node="remove"` after reviewing the effect on biometric availability. |
| Storage/crypto | Vault key format and files unchanged. New: `vault/pin.bin`, `vault/bio.bin` (DEK sealed by Keystore keys), SharedPreferences `vs_auth` (non-secret counters). Backup stays disabled, so none of it is backed up. Details and limits in SECURITY.md. |
| UI/privacy | FLAG_SECURE on lock screen, vault and Security Center; no credential logging in the auth code (grep found no Log/println there). |
| Tests | +15 AuthManagerTest, +6 AboutInfoTest (JVM, pass; 51 total with earlier suites). 4 instrumented vault-unlock tests written, **never run**. |
| Build/lint/release | NOT RUN by me (no Android SDK or network). |

Rollback: revert 5890ff7 to remove unlock methods and the dashboard; vault files are unaffected because the format did not change. If the user already enabled a PIN/biometric then rolls back, the leftover `pin.bin`/`bio.bin` are ignored.
Scorecard: unchanged (no new runtime evidence). Release decision: **NOT READY**.
