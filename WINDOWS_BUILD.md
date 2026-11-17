# WINDOWS_BUILD — PatronHubDevs VideoSphere

Nothing here has been run by the author. Treat any failure as expected input to `BUILD_BLOCKERS.md`.

## 1. Prerequisites
- Windows 10/11, PowerShell 5.1 or 7+
- Android Studio (current stable) with SDK Platform 36 (or lower both `vs.compileSdk`/`vs.targetSdk` in `gradle.properties`), Build-Tools, Platform-Tools
- JDK 17 (Android Studio's bundled JBR is fine)
- Internet access to `services.gradle.org`, `dl.google.com`, `maven.google.com`, `repo.maven.apache.org`
- A physical Android 8.0+ device with USB debugging (for instrumented tests / playback checks)

## 2. Verify the archive, then extract
```powershell
Set-Location $HOME\Downloads
(Get-FileHash .\PatronHubDevs-VideoSphere-Source.zip -Algorithm SHA256).Hash.ToLower()
Get-Content .\PatronHubDevs-VideoSphere-Source.zip.sha256     # hashes must match
Expand-Archive .\PatronHubDevs-VideoSphere-Source.zip -DestinationPath C:\dev
Set-Location C:\dev\PatronHubDevs-VideoSphere
# optional: confirm every file against FILE_INVENTORY.txt (path<TAB>bytes<TAB>sha256)
```
Keep the path short and without spaces.

## 3. Environment
```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:JAVA_HOME    = "C:\Program Files\Android\Android Studio\jbr"
$env:Path        += ";$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools"
java -version        # expect 17+
"sdk.dir=$($env:ANDROID_HOME -replace '\\','\\')" | Set-Content -Encoding ascii local.properties
```
`local.properties` is git-ignored.

## 4. Open in Android Studio
File ▸ Open ▸ `C:\dev\PatronHubDevs-VideoSphere` ▸ let Gradle sync. Expect to fix versions per
`BUILD_BLOCKERS.md` §2 (D1–D3) on first sync.

## 5. Command-line build
```powershell
.\gradlew.bat --version
.\gradlew.bat help
.\gradlew.bat :core:test :data:testDebugUnitTest          # JVM unit tests
.\gradlew.bat :app:assembleDebug                          # debug APK
.\gradlew.bat :app:lintDebug
```
Debug APK: `app\build\outputs\apk\debug\`.
If dependency resolution fails, run `.\gradlew.bat :app:dependencies --configuration debugRuntimeClasspath` and record the
exact failing coordinate in `BUILD_BLOCKERS.md`.

## 6. Device tests
```powershell
adb devices
.\gradlew.bat :data:connectedDebugAndroidTest :media-engine:connectedDebugAndroidTest :app:connectedDebugAndroidTest
```
Sample media: install ffmpeg/ffprobe, run `tools\generate_samples.sh` under Git Bash/WSL, then `tools\push_samples.sh`
(or `adb push samples\generated /sdcard/Movies/VideoSphereSamples`). Record results in `CODEC_COMPATIBILITY.md` — do not
mark anything as working unless it played on a named device.

## 7. Release signing, APK and AAB
Create a keystore (keep it OUT of the repo; `*.jks`/`keystore.properties` are git-ignored):
```powershell
keytool -genkeypair -v -keystore C:\keys\videosphere.jks -alias videosphere -keyalg RSA -keysize 4096 -validity 10000
@"
storeFile=C:/keys/videosphere.jks
storePassword=CHANGE_ME
keyAlias=videosphere
keyPassword=CHANGE_ME
"@ | Set-Content -Encoding ascii keystore.properties
```
Then:
```powershell
.\gradlew.bat :app:assembleRelease     # per-ABI APKs + universal -> app\build\outputs\apk\release\
.\gradlew.bat :app:bundleRelease       # AAB -> app\build\outputs\bundle\release\
```
Lint is strict (`abortOnError=true`) and R8 is enabled; expect first-run failures (C6, C7). Verify a signed APK:
```powershell
& "$env:ANDROID_HOME\build-tools\<version>\apksigner.bat" verify --verbose app\build\outputs\apk\release\<file>.apk
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## 8. Check the merged manifest has no network permissions
```powershell
bash tools/check_merged_manifest.sh
```
(or inspect `app\build\intermediates\merged_manifests\debug\...\AndroidManifest.xml` for `INTERNET`).
