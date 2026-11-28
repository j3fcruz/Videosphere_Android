# PatronHubDevs APK Integrity Identity v1 - VideoSphere

Status: **IMPLEMENTED; only the pure-Kotlin core (19 JVM tests) and the Python tooling (17 tests, with simulated apksigner/aapt2) were executed.** The Android app code, the real apksigner/aapt2 integration and the Gradle task have never been run. No signed release APK exists yet, so there is no real manifest.

## What identifies a release
| Object | What it is |
|---|---|
| APK SHA-256 | hash of the final signed APK file bytes |
| Signing certificate SHA-256 | hash of the publisher's signing certificate (identifies who signed) |
| Release manifest | JSON file listing both plus app identity; a claim, not a proof |
An APK cannot contain its own final hash (it would change the hash), so the app never displays a built-in APK hash: that value only comes from an imported manifest.

## Canonical manifest, schema v1 (exactly 13 fields)
`apkFileName, apkSha256, apkSizeBytes, applicationName, buildTimestampUtc, packageId, publisher, releaseChannel, schemaVersion, signatureScheme, signingCertSha256, versionCode, versionName` - strings except `apkSizeBytes`, `schemaVersion`, `versionCode` (integers). Hashes: 64 lowercase hex. `publisher` = `PatronHubDevs IT Services`; `releaseChannel` stable|beta|internal; `signatureScheme` v1|v2|v3|v3.1|v4; `buildTimestampUtc` like `2026-11-27T05:33:04Z`; `schemaVersion` = 1. Unknown, missing, duplicate or wrongly typed fields, other schema versions and files over 64 KiB are rejected (Kotlin `ManifestValidator`, Python `integrity_lib`).

## Release generation (after signing)
```powershell
.\gradlew.bat assembleRelease          # needs keystore.properties (kept outside git) so the APKs are signed
.\gradlew.bat generateReleaseManifest  # or: py tools\release_manifest.py --apk-dir app\build\outputs\apk\release --out release --channel stable
```
Requires Python 3 and Android SDK build-tools (`ANDROID_HOME` or `local.properties`). The script verifies each APK with `apksigner verify --verbose --print-certs` (it **refuses unsigned APKs**), reads package/version/label with `aapt2 dump badging`, hashes the exact verified file, and writes `release\<apk>.manifest.json`, `release\<apk>.report.txt`, the APK copy, and `release\release-manifest.json` (the universal APK's manifest). With ABI splits there is one manifest per APK; a manifest covers exactly one APK file.

## In the app (About > PatronHubDevs Release Integrity)
- **Import release manifest**: system file picker (`ACTION_OPEN_DOCUMENT`, `application/json`, plus `text/plain` and `application/octet-stream` because some providers mislabel `.json`). No storage permission. Cancel is harmless. The file is read (max 64 KiB), validated, previewed; only Import saves it. A valid manifest for another app can be imported for inspection but is marked INCOMPATIBLE and never verifies.
- **Storage**: private `filesDir/integrity/manifest.json` (original bytes) + `meta.properties` (name, time, hash of those bytes); atomic replace; failed replacements keep the old manifest; a corrupted or no-longer-valid stored manifest shows INVALID RELEASE MANIFEST and can be removed. Remove deletes only the private copy.
- **Verify installed application** compares: package id, version name+code, the installed signing certificate (from `PackageManager`, SHA-256 of the certificate bytes, never hardcoded), and the SHA-256 and size of the installed base APK.
- Statuses: `VERIFIED - HASH AND SIGNATURE MATCH` only when everything ran and matched; otherwise `APPLICATION ID MISMATCH`, `VERSION MISMATCH`, `SIGNATURE MISMATCH`, `HASH MISMATCH`, `PARTIALLY VERIFIED - APK HASH NOT VERIFIED` or `INCOMPLETE VERIFICATION`. Split-APK installs are always INCOMPLETE (a single-APK manifest covers one file). A debug build (`.debug` package) correctly reports an application-id mismatch against a release manifest.
- Display: no manifest = `MANIFEST NOT IMPORTED`; invalid = `INVALID RELEASE MANIFEST`; always `MANIFEST AUTHENTICITY NOT VERIFIED`.

## Trust and authenticity
Importing a JSON file does not prove PatronHubDevs issued it; anyone can write a manifest with a forged certificate fingerprint. **A detached manifest signature (.sig + embedded public key) is NOT implemented**, so the app never calls a manifest authentic. Obtain manifests only from an official channel. Stronger option for later: sign the manifest with a key kept outside the app and verify it with an embedded public key (needs an approved key and rotation plan; without it, do not claim more).

## Independent verification (no app needed)
```powershell
py tools\verify_apk.py --apk release\app-release.apk --manifest release\release-manifest.json --trusted-cert-sha256 <publisher fingerprint from a source you trust>
```
Cryptographic signature check via apksigner. `VERIFIED` requires the separately supplied trusted fingerprint (exit 0); without it the result is `NOT TRUSTED` (exit 9) because a manifest beside an APK proves nothing. Other exits: 2 manifest missing, 3 invalid manifest, 4 invalid APK, 5 app id, 6 version, 7 signature, 8 hash, 10 tools missing.

## Known limits
Hash mismatch is not proof of tampering (store re-signing, split delivery) but does mean not byte-identical. The signing certificate fingerprint of a release has not been recorded yet (no signed build exists). Reusing in another PatronHubDevs app: copy `core/integrity`, `app/.../integrity`, `IntegritySection.kt`, and `tools/{integrity_lib,release_manifest,verify_apk}.py`; change only the validator's `PUBLISHER`/package expectations if needed; schema v1 must not change.

## Troubleshooting
`BLOCKED apksigner not found` -> set `ANDROID_HOME` or `--tools-dir`. `REFUSED ... is it signed` -> create `keystore.properties` first. Windows: use `py`; if missing, install Python 3 from python.org.
