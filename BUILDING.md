# Building

## Prerequisites
JDK 17+ (21 is fine), Android SDK (platform matching `vs.compileSdk`, build-tools, platform-tools), network access to `dl.google.com`, `maven.google.com`, Maven Central and the Gradle Plugin Portal for the first build. Gradle wrapper (8.14.3) is included.

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew :core:test                 # pure-JVM tests
./gradlew assembleDebug              # debug APKs (per-ABI + universal)
./gradlew lint testDebugUnitTest
```

## First connected build checklist (do this before anything else)
Every version below was chosen **without being able to resolve it**; none is verified.
1. **LibVLC coordinates and version.** `libs.versions.toml` uses `org.videolan.android:libvlc-all:3.6.0`. Confirm on Maven Central that this artifact and version exist, and read its POM for the licence and transitive dependencies. If the version is wrong, change `libvlc`.
2. **AGP / Kotlin / KSP / Hilt / Room / Compose BOM** are mutually constrained (AGP <-> Gradle <-> Kotlin <-> KSP <-> Hilt). If sync fails, move them together to a known-good set from the official release notes. KSP's version must be `<kotlin>-<ksp>`.
3. **`vs.compileSdk` / `vs.targetSdk` = 36** in `gradle.properties`. Check Google Play's *current* "target API level requirements" page; raise `targetSdk` if required, then re-test (behaviour changes: foreground-service types, PiP, notification permission, edge-to-edge).
4. **LibVLC Java API.** `LibVlcPlayerEngine` was written from memory of the 3.x API (`LibVLC`, `MediaPlayer`, `Media`, `IVLCVout`, `IMedia.Slave.Type`, event constants, `setHWDecoderEnabled`, `addSlave`, `nextFrame`, `currentVideoTrack`, `audioTracks`/`spuTracks`). Fix any compile errors against the real API; do not change the `PlayerEngine` interface to fit.
5. **LibVLC option names** for subtitle style (`--sub-text-scale`, `--freetype-color`, `--freetype-bold`, `--sub-margin`) are unverified. An invalid option may make `LibVLC(...)` throw; the engine reports that as `ENGINE_INIT_FAILED`. Verify on a device, remove what is not accepted, and update the Settings help text.
6. **Merged manifest.** Run `./gradlew :app:processReleaseMainManifest && tools/check_merged_manifest.sh`. LibVLC may contribute permissions; the manifest removes network ones, anything else must be reviewed.
7. `./gradlew :data:kspDebugKotlin` generates the Room schema into `data/schemas/`. Commit it (needed for migrations).

## Release
```bash
# keystore.properties (git-ignored), next to settings.gradle.kts:
# storeFile=release.jks  storePassword=...  keyAlias=...  keyPassword=...
./gradlew assembleRelease bundleRelease
```
Without `keystore.properties` the release APK is **unsigned**. The AAB is what Play expects; Play re-signs with the app-signing key you enrol. Keep the upload keystore backed up and out of git.
R8 is on for release (`proguard-rules.pro` keeps LibVLC's JNI-facing classes). Smoke-test the minified build on a device; a missing keep rule would crash at LibVLC init, not at build time.

## Device tests
See TESTING.md.
