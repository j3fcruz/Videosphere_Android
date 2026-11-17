<#
 Executes the release-candidate build tasks IN ORDER on a Windows machine, captures complete logs, collects evidence
 (hashes, signing, manifest/badging, R8 mapping, ABIs, 16 KB alignment, test counts) and writes FINAL_BUILD_REPORT.md
 from the REAL results. A status is VERIFIED only when its command exited 0 / its condition was observed.
 Nothing is printed or stored from keystore.properties. Run from anywhere:  powershell -ExecutionPolicy Bypass -File tools\release_evidence.ps1
#>
param([switch]$SkipClean)
$ErrorActionPreference = 'Continue'
Set-Location (Split-Path $PSScriptRoot -Parent)
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$logDir = Join-Path 'build-logs' $stamp
New-Item -ItemType Directory -Force $logDir | Out-Null
$R = [System.Collections.Generic.List[string]]::new()   # report lines
function Add($s) { $script:R.Add($s) }
function Run($cmdline) { $o = (& cmd /c "$cmdline 2>&1" | Out-String).Trim(); return $o }

# ---- 1. source identity --------------------------------------------------------------------------------------------
$isGit = (Test-Path '.git') -and [bool](Get-Command git -ErrorAction SilentlyContinue)
if ($isGit) {
  $commit = (git rev-parse HEAD 2>$null | Out-String).Trim()
  $branch = (git branch --show-current 2>$null | Out-String).Trim()
  $dirty  = (git status --porcelain 2>$null | Out-String).Trim()
} else {
  # Built from an extracted archive: identity is not provable from Git. Say so instead of guessing.
  $commit = 'UNKNOWN (no .git directory; extracted archive)'
  $branch = 'UNKNOWN'
  $dirty  = 'UNKNOWN'
}
$gradleV = Run '.\gradlew.bat --version'
$javaV   = Run 'java -version'
Set-Content (Join-Path $logDir 'toolchain.txt') ($gradleV + "`r`n" + $javaV)

# ---- 2. build tasks (exact order requested) ------------------------------------------------------------------------
$tasks = @(
  @{N='clean';                              A='clean'},
  @{N=':app:compileDebugKotlin';            A=':app:compileDebugKotlin'},
  @{N='test';                               A='test --continue'},
  @{N='lint';                               A='lint --continue'},
  @{N='assembleDebug';                      A='assembleDebug'},
  @{N='assembleRelease';                    A='assembleRelease'},
  @{N='bundleRelease';                      A='bundleRelease'},
  @{N=':app:compileDebugAndroidTestKotlin'; A=':app:compileDebugAndroidTestKotlin'}
)
if ($SkipClean) { $tasks = $tasks | Where-Object { $_.N -ne 'clean' } }
$res = @{}
foreach ($t in $tasks) {
  $safe = ($t.N -replace '[^A-Za-z0-9]', '_')
  $log = Join-Path $logDir "$safe.log"
  cmd /c ".\gradlew.bat $($t.A) --console=plain > `"$log`" 2>&1"
  $code = $LASTEXITCODE
  $res[$t.N] = $code
  Write-Host ("{0,-40} exit {1}" -f $t.N, $code)
  # full, untruncated compiler errors
  Get-Content $log -ErrorAction SilentlyContinue | Where-Object { $_ -match '^e: ' } | Set-Content (Join-Path $logDir "$safe.errors.txt")
}
function St($n) { if (-not $res.ContainsKey($n)) { 'NOT TESTED' } elseif ($res[$n] -eq 0) { 'VERIFIED' } else { 'FAILED' } }

# ---- 3. test counts -----------------------------------------------------------------------------------------------
$tests = 0; $fail = 0; $err = 0; $skip = 0
Get-ChildItem -Recurse -Path . -Filter 'TEST-*.xml' -ErrorAction SilentlyContinue | Where-Object { $_.FullName -match '\\build\\test-results\\' } | ForEach-Object {
  $x = [xml](Get-Content $_.FullName)
  $tests += [int]$x.testsuite.tests; $fail += [int]$x.testsuite.failures; $err += [int]$x.testsuite.errors; $skip += [int]$x.testsuite.skipped
}

# ---- 4. artifacts, hashes -----------------------------------------------------------------------------------------
$arts = Get-ChildItem -Recurse -Path 'app\build\outputs' -Include *.apk, *.aab -ErrorAction SilentlyContinue | Sort-Object FullName
$artRows = foreach ($a in $arts) {
  $rel = (Resolve-Path -Relative $a.FullName)
  "| $rel | $($a.Length) | $((Get-FileHash $a.FullName -Algorithm SHA256).Hash.ToLower()) |"
}

# ---- 5. SDK tools ---------------------------------------------------------------------------------------------------
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { "$env:LOCALAPPDATA\Android\Sdk" }
$bt  = Get-ChildItem "$sdk\build-tools" -Directory -ErrorAction SilentlyContinue | Sort-Object { [version]($_.Name -replace '[^0-9.].*$', '') } -ErrorAction SilentlyContinue | Select-Object -Last 1
$aapt2 = if ($bt) { Join-Path $bt.FullName 'aapt2.exe' } else { $null }
$apksigner = if ($bt) { Join-Path $bt.FullName 'apksigner.bat' } else { $null }

$relApks = $arts | Where-Object { $_.Name -like '*.apk' -and $_.FullName -match '\\release\\' }
$dbgApks = $arts | Where-Object { $_.Name -like '*.apk' -and $_.FullName -match '\\debug\\' }
$aabs    = $arts | Where-Object { $_.Name -like '*.aab' }
$universalRel = $relApks | Where-Object { $_.Name -like '*universal*' } | Select-Object -First 1
if (-not $universalRel) { $universalRel = $relApks | Select-Object -First 1 }

# release identity + permissions (aapt2 badging)
$badging = $null; $badgeStatus = 'BLOCKED (no release APK or aapt2)'
if ($universalRel -and $aapt2 -and (Test-Path $aapt2)) {
  $badging = (& $aapt2 dump badging $universalRel.FullName 2>&1 | Out-String)
  Set-Content (Join-Path $logDir 'release-badging.txt') $badging
  $badgeStatus = 'VERIFIED (observed)'
}
$pkgLine = if ($badging) { ($badging -split "`n" | Where-Object { $_ -like 'package:*' } | Select-Object -First 1) } else { 'n/a' }
$perms   = if ($badging) { (($badging -split "`n" | Where-Object { $_ -like 'uses-permission*' }) -join '; ') } else { 'n/a' }
$hasNet  = if ($badging) { [bool]($badging -match 'android\.permission\.(INTERNET|ACCESS_NETWORK_STATE|ACCESS_WIFI_STATE)') } else { $null }
$debuggable = if ($badging) { [bool]($badging -match 'application-debuggable') } else { $null }

# signing (certificate fingerprints only; no secrets handled)
$signRows = @()
foreach ($a in $relApks) {
  if ($apksigner -and (Test-Path $apksigner)) {
    $o = (& $apksigner verify --print-certs $a.FullName 2>&1 | Out-String)
    $dig = ($o -split "`n" | Where-Object { $_ -match 'certificate SHA-256 digest|DOES NOT VERIFY|ERROR' }) -join ' '
    $signRows += "| $($a.Name) | $(if ($o -match 'DOES NOT VERIFY|ERROR') { 'FAILED / UNSIGNED' } else { 'VERIFIED signature' }) | $dig |"
  } else { $signRows += "| $($a.Name) | BLOCKED (apksigner not found) | |" }
}
$hasKeystoreCfg = Test-Path 'keystore.properties'   # presence only

# R8
$mapping = Get-ChildItem -Recurse 'app\build\outputs\mapping' -Filter 'mapping.txt' -ErrorAction SilentlyContinue | Select-Object -First 1
# ABIs + 16 KB
$abis = @(); $elfOut = 'BLOCKED (python not found, or no artifact)'; $elfCode = $null
Add-Type -AssemblyName System.IO.Compression.FileSystem
if ($universalRel) {
  $z = [System.IO.Compression.ZipFile]::OpenRead($universalRel.FullName)
  $abis = $z.Entries | Where-Object { $_.FullName -like 'lib/*/*.so' } | ForEach-Object { $_.FullName.Split('/')[1] } | Sort-Object -Unique
  $z.Dispose()
}
$py = Get-Command python -ErrorAction SilentlyContinue
if ($py -and ($universalRel -or $aabs)) {
  $targets = @(); if ($universalRel) { $targets += $universalRel.FullName }; if ($aabs) { $targets += ($aabs | Select-Object -First 1).FullName }
  $elfOut = (& python tools\check_elf_alignment.py @targets 2>&1 | Out-String); $elfCode = $LASTEXITCODE
  Set-Content (Join-Path $logDir 'elf-alignment.txt') $elfOut
}

# dependencies (licence review input; the review itself is manual)
cmd /c ".\gradlew.bat :app:dependencies --configuration releaseRuntimeClasspath --console=plain > `"$logDir\dependencies-release.txt`" 2>&1"

# ---- 6. report --------------------------------------------------------------------------------------------------------
$allBuild = @('test','lint','assembleDebug','assembleRelease','bundleRelease') | ForEach-Object { St $_ }
$allOk = $isGit -and (($allBuild | Where-Object { $_ -ne 'VERIFIED' }).Count -eq 0) -and ($dirty -eq '')
Add '# FINAL_BUILD_REPORT (generated by tools\release_evidence.ps1 from real command results)'
Add ''
Add "Generated: $(Get-Date -Format s). Status words: VERIFIED = observed/exit 0; FAILED = ran and failed; BLOCKED = could not run (reason given); NOT TESTED = never exercised."
Add ''
Add '## A. Source identity'
Add "- Commit: ``$commit``  Branch: ``$branch``"
Add "- Working tree: $(if (-not $isGit) { 'UNKNOWN (no Git metadata) - source identity NOT VERIFIED; compare against FILE_INVENTORY.txt' } elseif ($dirty -eq '') { 'clean' } else { 'DIRTY - build is not reproducible from the commit' })"
Add ("- Toolchain output: see $logDir\toolchain.txt")
Add ''
Add '## B. Gradle tasks'
Add '| Task | Exit | Status | Log |'
Add '|---|---|---|---|'
foreach ($t in $tasks) { $safe = ($t.N -replace '[^A-Za-z0-9]', '_'); Add "| ``.\gradlew.bat $($t.A)`` | $($res[$t.N]) | $(St $t.N) | $logDir\$safe.log |" }
Add ''
Add "JVM tests (from XML results): $tests run, $fail failures, $err errors, $skip skipped. Instrumented tests: **compiled only if `:app:compileDebugAndroidTestKotlin` is VERIFIED; NOT RUN (no device).**"
Add ''
Add '## C. Artifacts (SHA-256)'
if ($artRows) { Add '| Path | Bytes | SHA-256 |'; Add '|---|---|---|'; $artRows | ForEach-Object { Add $_ } } else { Add 'No APK/AAB found.' }
Add ''
Add '## D. Release integrity'
Add "- Package / version (aapt2 badging of release APK): $pkgLine  [$badgeStatus]"
Add "- Debuggable release? $debuggable   Network permissions present? $hasNet   Permissions: $perms"
Add "- R8 mapping file: $(if ($mapping) { 'present, ' + $mapping.Length + ' bytes (' + $mapping.FullName + ') - keep it private, needed to deobfuscate crashes' } else { 'NOT FOUND' })"
Add "- Signing config present (keystore.properties exists; contents not read): $hasKeystoreCfg"
if ($signRows) { Add '| APK | Signature | Certificate digest |'; Add '|---|---|---|'; $signRows | ForEach-Object { Add $_ } }
Add "- Bundled ABIs in release APK: $($abis -join ', ')"
$elfMsg = if ($elfCode -eq 0) { 'VERIFIED all 64-bit libs aligned' } elseif ($elfCode -eq 1) { "FAILED - see $logDir\elf-alignment.txt" } else { $elfOut }
Add ("- 16 KB page-size check (tools\check_elf_alignment.py, 64-bit libs): $elfMsg")
Add ("- Dependency list for licence review: $logDir\dependencies-release.txt (manual review; LibVLC LGPL-2.1+ obligations NOT TESTED / not audited)")
Add ''
Add '## E. Security items (code-level, see repo tests)'
Add '| ID | Implementation | Automated evidence | Device evidence |'
Add '|---|---|---|---|'
Add '| F-01 URI validation | present (UriPolicy/UriGuard/resolver) | JVM UriPolicyTest | NOT TESTED |'
Add '| F-02 FLAG_SECURE | present (SecureScreen, session flag) | JVM SecureWindowPolicyTest | NOT TESTED |'
Add '| F-04 vault reconciliation | present (VaultReconciler, repository.reconcile) | JVM VaultReconcilerTest | NOT TESTED |'
Add '| F-03 LibVLC over proxy fd | present, diagnostics only | none | **OPEN - NOT TESTED** |'
Add ''
Add '## F. Never exercised by this run'
Add 'Instrumented tests, any playback, codec compatibility, PiP, background audio, vault on device, upgrade/uninstall, performance, accessibility, Play Store readiness, licence audit.'
Add ''
Add "## G. Release-candidate verdict"
Add $(if ($allOk) { 'All required Gradle tasks exited 0 on a clean tree. This is a BUILD-COMPLETE candidate only; it is NOT release-ready until the device and licence items above are done.' } else { 'NOT a release candidate: at least one required task did not exit 0, or the tree is dirty. See section B.' })
$R | Set-Content -Encoding utf8 FINAL_BUILD_REPORT.md
Copy-Item FINAL_BUILD_REPORT.md (Join-Path $logDir 'FINAL_BUILD_REPORT.md')

# ---- 7. FINAL source zip (only from a clean, fully built commit) --------------------------------------------------
if ($allOk) {
  New-Item -ItemType Directory -Force dist | Out-Null
  $vn = ((Select-String -Path gradle.properties -Pattern '^vs.versionName=').Line -split '=')[1].Trim()
  $vc = ((Select-String -Path gradle.properties -Pattern '^vs.versionCode=').Line -split '=')[1].Trim()
  $zipName = ('PatronHubDevs-VideoSphere-v' + $vn + '-build' + $vc + '-FINAL.zip')
  $zip = ('dist\' + $zipName)
  git archive --format=zip --prefix=PatronHubDevs-VideoSphere/ -o $zip HEAD
  $h = (Get-FileHash $zip -Algorithm SHA256).Hash.ToLower()
  "$h  $zipName" | Set-Content -Encoding ascii "$zip.sha256"
  Write-Host "FINAL zip: $zip  sha256 $h"
} else { Write-Host 'FINAL zip NOT created: needs a Git checkout with a clean tree and all required tasks succeeding.' }
Write-Host "Report: FINAL_BUILD_REPORT.md   Logs: $logDir"
