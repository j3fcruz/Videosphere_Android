# VideoSphere — continuous engineering operating model (Phase 4)

Basis (facts from this repo): offline, no-account, privacy-first local video player; 4 Gradle modules; Kotlin/Compose/Hilt/Room/DataStore; LibVLC 3.6.0 native libs; one maintainer (PatronHubDevs); **no INTERNET permission by design**; no telemetry/ads/crash SDK; no release ever built, no device ever tested (see Phase 3). Unknowns I have not invented: release cadence, distribution channel (Play vs sideload), budget, device-population data, team size beyond one. Where a number is needed it is a **proposal to be set after measuring**, not a baseline.

Principle: tooling is added only when it earns its keep for a one-person, offline app. Each automation needs least privilege, an audit trail, a failure path and a human override; items are tiered **E** (essential now), **R** (recommended once releases exist), **D** (defer / only if triggered).

## 1. Roadmap (12–24 months, trigger-based, not date-promised)
| Window | Goal | Exit criterion |
|---|---|---|
| Months 0–1 | First certifiable candidate: clean `assembleDebug/test/lint` on CI, signed release build, wrapper checksum + dependency verification committed, device matrix run (Phase 3), F-03 decided | Phase 3 workbook filled with evidence |
| Months 1–3 | Alpha to a few real devices; fix device-specific playback failures; fill CODEC_COMPATIBILITY.md from observations only; licence/LGPL audit | licence audit signed; compat table has ≥1 physical device per claim |
| Months 3–6 | Public release in one channel with staged rollout; vitals/diagnostics path live; first dependency-update cycle executed | rollout completed or rolled back per runbook |
| Months 6–12 | Target-SDK bump to the then-current requirement (verify the Play deadline); 16 KB page-size check of LibVLC `.so` files; first Room migration rehearsal; vault key-rotation design | upgrade + migration drills pass |
| Months 12–24 | Evaluate LibVLC major upgrade; evaluate Argon2id (only if a vetted library is acceptable); Baseline Profiles/Macrobenchmark if startup data justifies; decide on modularisation (default: **no**) | ADR written for each decision |

## 2. Toolchain and dependency policy
- **Pin everything:** wrapper (+`distributionSha256Sum` via `tools\pin_gradle_wrapper_checksum.ps1`), JDK (17 via toolchain, pending approval), AGP/Kotlin/KSP/Hilt as a *set*, Compose BOM, Room. **E**
- **Upgrade rule:** change one family per PR; read the official release notes and compatibility tables (AGP↔Gradle↔JDK↔Kotlin↔KSP; Hilt↔KSP; Compose BOM↔Kotlin plugin) before bumping; require green `test lint assembleDebug` + a manual smoke on one device; never upgrade the week of a release. Cadence: AndroidX/Compose monthly review, AGP/Kotlin/KSP quarterly after the `.1` stable, security fixes out of band. **E**
- **Provenance:** only `google()` + `mavenCentral()` (already enforced with `FAIL_ON_PROJECT_REPOS`); `gradle/verification-metadata.xml` (strict mode) reviewed on every dependency change; lockfiles **D** (needs approval; churn vs benefit is low for ~20 direct deps with exact versions).
- **Inventory/SBOM:** generate a CycloneDX/SPDX SBOM per release with a Gradle plugin or Dependabot dependency graph export (evaluate which; add one, not both). **R**
- **Vulnerabilities:** GitHub Dependabot alerts + OSV-based scan in CI (report-only first, then fail on High with an expiry-dated allow-list). **R**
- **Licences:** `LICENSES.md` becomes generated-plus-reviewed; LibVLC (LGPL-2.1+) obligations and bundled-codec patent/licence review before the first public release. **E**
- **Native libs:** record ABI list, `.so` alignment (16 KB), `useLegacyPackaging` rationale (revisit; it enlarges APKs) at each LibVLC bump. **R**

## 3. CI/CD and artifact provenance
```
PR / push ──► CI (read-only token, no secrets)
              wrapper-validation → :core:test :data:testDebugUnitTest → lint → assembleDebug → upload reports
tag vX.Y.Z ─► release workflow (manual approval via protected environment)
              clean checkout of the tag → verification-metadata strict → assembleRelease + bundleRelease
              → sign (key only in the protected environment / Play App Signing upload key) → SBOM
              → record SHA-256 of AAB/APK + signing-cert fingerprint → build-provenance attestation → draft release
```
- Least privilege: PR jobs get `contents: read` only and cannot see signing material; the release job runs only from tags on the default branch, in an environment that requires manual approval.
- Signing: prefer **Play App Signing** so the upload key is the only secret held; keystore never in the repo (already git-ignored); passwords never pasted in chat/issues; separate keys for debug/upload; an offline backup of the upload key with documented custody. Key-loss and key-compromise runbooks below.
- Auditability: each release records commit, wrapper/Gradle/AGP/Kotlin/JDK versions, dependency-verification file hash, artifact hashes, cert fingerprint (template in the Phase 3 workbook).
- Failure handling: a failing release job leaves nothing published; re-runs are idempotent on the same tag. Human override: a maintainer can run the release script locally from the same tag, producing artifacts that must match CI byte-for-byte or the discrepancy is investigated (reproducibility check P-02).
- Build cache: remote cache **D** (single maintainer, cache poisoning risk > benefit); local cache fine.
- Test matrix: JVM tests always; instrumented tests on a device farm/emulators **R** for API 26/33/36 as *smoke only* — codec/PiP/hardware claims still need physical devices.

## 4. Security operations
- **PR checklist (every change):** manifest/permission diff reviewed (`tools\check_merged_manifest.sh`: must still show no network permissions; any new permission needs an ADR), exported-component diff, new dependency review, secret scan (`git grep` + a scanner in CI) **E**.
- **Threat model:** keep a one-page model (assets: user videos, vault contents/keys, history; actors: other apps via intents, malicious media files, device thief, backup extraction). Revisit on any new entry point. Largest standing risks: native demuxers parsing hostile files (keep LibVLC current), the exported `PlayerActivity`, vault key/passphrase strength.
- **Cadence:** per-release checklist; quarterly dependency/CVE review; annual external penetration test or a scoped MASVS-L1/L2 self-assessment before any "secure" marketing claim (**D** until the app has real users).
- **Fuzzing (D→R):** feed malformed samples (already generated in `samples/generated`) through the engine on a device before each LibVLC upgrade.
- **Incident runbooks** (each: detect → contain → fix → communicate → review):
  1. *Vulnerability in LibVLC or a bundled codec:* confirm exposure via SBOM → bump/patch → staged hotfix → advisory in CHANGELOG.
  2. *Vault data-loss report:* stop rollout, request redacted `VaultProxy`/reconcile report from the user, never ask for the passphrase or files, reproduce on fixtures, hotfix, document recovery steps.
  3. *Signing-key compromise/loss:* use Play key-reset path / revoke, rotate upload key, publish fingerprint change.
  4. *Bad release (crash spike):* halt rollout, ship previous build as a higher versionCode or disable the feature flag, post-mortem within a week.

## 5. Device/API compatibility strategy
- Support floor API 26 stays until usage data (Play statistics, if available) justifies raising it; target SDK follows the platform requirement with a rehearsal build one quarter ahead.
- Tiered matrix (evidence, not assumption): **T1** physical arm64 phones at API 26, 33, 36; **T2** one tablet/foldable, one low-RAM device, one 32-bit ARM if supported; **T3** emulators for smoke. A codec/PiP/background-audio claim is only written into CODEC_COMPATIBILITY.md with a device name and date.
- Watch list each platform release: foreground-service type rules, notification permission, partial media access, PiP changes, predictive back, edge-to-edge, 16 KB pages.

## 6. Data lifecycle and key governance
- **Room:** no destructive migration (already true); every schema bump ships with a migration + `MigrationTestHelper` test + committed schema JSON (v1 committed); rehearse upgrade from the oldest released version before each release.
- **Backups:** Auto Backup and device transfer remain **off** (documented); if users need portability, design an explicit, encrypted *export* (new feature, ADR first). Backup/restore drill = confirm nothing is extractable (D-05).
- **Vault keys:** hierarchy is passphrase → PBKDF2 KEK → wraps random DEK → wrapped by Keystore key. Governance: (a) passphrase *change* = re-wrap DEK only (cheap; implement); (b) Keystore key loss (new device, lock-screen reset) = vault unrecoverable by design — state this in UI and docs; (c) cipher/KDF parameter upgrades require a versioned header (existing file header carries chunk size/nonce prefix; add a format-version before changing anything); (d) never invent algorithms; use platform AES-GCM only.
- **Retention/deletion:** history and vault deletion semantics documented (no secure overwrite on flash); "private history" must write nothing (test F-05).
- **Recovery drills:** twice a year: kill during import, orphan adoption, corrupted file, wrong-key — using `VaultReconciler` tests plus a device run.

## 7. Observability without breaking the privacy promise
The app cannot phone home (no INTERNET permission) and shouldn't start without a conscious product decision. Options, in order of preference:
1. **Play vitals (crash/ANR, startup, battery, excessive wakeups)** if distributed via Play — no SDK, no new permission. Track the dashboards manually. **R**
2. **Local diagnostics + user-initiated sharing:** a "Copy diagnostic report" screen with versions, device model/API, last `ApplicationExitInfo` reasons, engine error kinds, decoder-fallback counts, vault reconcile counts — never names, paths, keys or content; user chooses where to send it. **R**
3. Debug builds: StrictMode, `VaultProxy` logging (exists), LeakCanary. **E**
4. Third-party crash SDK / analytics: **D** — would require the INTERNET permission, consent/legal basis and a changed privacy disclosure; reject unless the product's privacy promise is deliberately changed.

## 8. Metrics (thresholds are proposals; set baselines after measuring ≥3 releases)
| Metric | Source | Proposed gate | Owner | Action on breach |
|---|---|---|---|---|
| CI success rate / duration | CI history | investigate sustained failures; track median | maintainer | fix flake or build regression before next merge |
| Test flakiness | CI reruns | 0 tolerated flaky tests in required suite | maintainer | quarantine + fix within 1 sprint |
| Dependency risk age | SBOM + alerts | no High/Critical open > 14 days; no dep > 12 months behind without ADR | maintainer | upgrade or documented exception |
| Crash-free sessions, ANR rate | Play vitals / local reports | stay under Play's published bad-behaviour thresholds (verify current values); internal target set after baseline | maintainer | halt rollout, hotfix |
| Playback failure rate by codec/device | local reports, user reports | tracked per CODEC_COMPATIBILITY.md row | maintainer | fix or document unsupported |
| Startup p50/p95 | `am start -W`, Macrobenchmark (D) | measure first; regression >10 % vs previous release fails the gate | maintainer | profile, fix |
| App/AAB size per ABI | build output | regression >10 % needs a reason | maintainer | review native libs/resources |
| Battery in audio-only playback | batterystats on T1 device | measure first | maintainer | check wake locks/FGS |
| Staged-rollout health | Play console | proceed only if crash/ANR flat vs previous release | maintainer | pause/rollback |

## 9. Release, staged rollout, rollback
1. Freeze → run Phase 3 workbook subset (P, S, F-01..F-09, X, D) on T1 devices → fill evidence.
2. Tag → protected release workflow → record provenance (hashes, fingerprint).
3. Rollout 1 % → 10 % → 50 % → 100 %, each step gated on vitals for a defined soak period (set after first release); no Friday rollouts.
4. Rollback: halt rollout; users cannot be downgraded by the store, so ship the previous code with a higher `versionCode` (hotfix branch from the last good tag); data-format changes must stay backward-readable for one release, or the release is blocked.
5. Feature flags: only static, local build-config/remote-less flags (no server exists). Risky features (e.g. vault playback if F-03 stays unproven) ship disabled behind a setting.
6. Approvals: release needs the maintainer's explicit sign-off recorded in the release notes; a second reviewer is added if a collaborator exists.

## 10. Technical debt register
| ID | Item | User impact | Risk | Effort | Owner | Review |
|---|---|---|---|---|---|---|
| TD-01 | F-03 LibVLC over proxy fd unproven | vault videos may not play | High (feature) | M–L | maintainer | 2026-12-16 |
| TD-02 | Release path never run (R8, strict lint, signing) | cannot ship | High | M | maintainer | 2026-12-01 |
| TD-03 | 16 coordinator/small-logic tests never run (need coroutines-test) | silent regressions | Medium | S | maintainer | 2026-12-01 |
| TD-04 | No wrapper checksum / dependency verification / CI executed | supply-chain exposure | Medium | S | maintainer | 2026-12-01 |
| TD-05 | Licence audit (LibVLC, bundled codecs) not done | legal exposure on release | High | M | maintainer (+counsel) | before first release |
| TD-06 | PBKDF2 instead of Argon2id; no min-strength meter; no StrongBox/user-auth | weaker vault vs offline attack | Medium | M | maintainer | 2027-03-01 |
| TD-07 | Vault delete not securely wiped; orphan names unrecoverable | residual data on flash | Low–Med | — (document) | maintainer | 2027-03-01 |
| TD-08 | External "Open with" videos recorded in history | privacy expectation | Low | S | maintainer | needs product decision |
| TD-09 | Subtitle copies in `cache/subs` plaintext (non-vault) | low | Low | S | maintainer | 2027-03-01 |
| TD-10 | Frame stepping unsupported (library lacks API) | missing feature | Low | — | maintainer | on LibVLC upgrade |
| TD-11 | `useLegacyPackaging=true`, 16 KB alignment unverified | APK size / store rejection risk | Medium | S | maintainer | before targetSdk bump |
| TD-12 | No instrumented/device evidence of any kind | unknown reliability | High | M | maintainer | 2026-12-16 |
| TD-13 | RMVB/RM unsampled | unknown support | Low | S | maintainer | on request |

## 11. Ownership (one-person reality)
Hats, not people: *Release manager* (approvals, signing custody), *Security reviewer* (PR checklist, CVE cadence), *QA* (device matrix, workbook), *Build engineer* (toolchain upgrades, CI). With one maintainer, separation is by **time and process**: require a 24-hour cool-off between "release approved" and "rollout started", use checklists, and invite an external reviewer for the annual security pass and any change to vault crypto. Document a bus-factor plan: key custody, repository access, and this operating model so a successor can act.

## 12. Cost / complexity assessment
| Tier | Items | Cost | Complexity |
|---|---|---|---|
| **E (do now)** | wrapper checksum, dependency verification, CI (exists as definition), PR checklist, permission-diff check, licence audit, device matrix run, signing via Play App Signing | low money, ~days of effort | low |
| **R** | SBOM, Dependabot/OSV, local diagnostics report, Play vitals, instrumented smoke on emulators, annual external review | low–medium | medium |
| **D** | remote build cache, lockfiles, crash SDK/analytics, Macrobenchmark/Baseline Profiles, modularisation, Argon2id library, device farm | medium–high | high; adopt only on the stated trigger |

**Quality gates (merge):** JVM tests + lint + assembleDebug green; manifest/permission diff clean; no new High dependency findings. **Release gates:** Phase 3 gates all met or risk-accepted in writing by the owner; provenance recorded; rollback build identified.

Nothing in this document has been executed or measured; it is a proposal to be adopted, trimmed and baselined by the maintainer.
