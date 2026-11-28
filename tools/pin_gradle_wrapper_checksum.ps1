# Pins distributionSha256Sum in gradle\wrapper\gradle-wrapper.properties ONLY after the official value is cross-checked.
# Run from the repo root on a machine with internet access. Changes nothing else (no Gradle/AGP/Kotlin/JDK change).
#   1. downloads the official <distributionUrl>.sha256 from services.gradle.org (HTTPS)
#   2. cross-checks it against the value printed on https://gradle.org/release-checksums/ for the SAME version and type
#   3. if the distribution zip is in the local Gradle cache, hashes it and compares
#   4. writes distributionSha256Sum, then proves the Wrapper really verifies it (controlled wrong-checksum test)
$ErrorActionPreference = 'Stop'
$props = 'gradle\wrapper\gradle-wrapper.properties'
$url = (Select-String -Path $props -Pattern '^distributionUrl=(.+)$').Matches[0].Groups[1].Value -replace '\\:', ':'
if ($url -notmatch '^https://services\.gradle\.org/distributions/gradle-([0-9.]+)-(bin|all)\.zip$') { throw "Unexpected distributionUrl: $url" }
$ver = $Matches[1]; $type = $Matches[2]
$official = (Invoke-WebRequest -UseBasicParsing "$url.sha256").Content.Trim().ToLower()
if ($official -notmatch '^[0-9a-f]{64}$') { throw "Unexpected checksum response: $official" }

$page = (Invoke-WebRequest -UseBasicParsing 'https://gradle.org/release-checksums/').Content
$onPage = $page.ToLower().Contains($official)
Write-Host "official (services.gradle.org): $official"
Write-Host "listed on gradle.org/release-checksums: $onPage"
if (-not $onPage) { throw 'Checksum NOT found on gradle.org/release-checksums - not pinning. Investigate before continuing.' }

$zip = Get-ChildItem "$env:USERPROFILE\.gradle\wrapper\dists\gradle-$ver-$type" -Recurse -Filter "gradle-$ver-$type.zip" -ErrorAction SilentlyContinue | Select-Object -First 1
if ($zip) {
  $local = (Get-FileHash $zip.FullName -Algorithm SHA256).Hash.ToLower()
  Write-Host "cached zip sha256: $local  ($($zip.FullName))"
  if ($local -ne $official) { throw 'Cached distribution does NOT match the official checksum - possible tampering. Not pinning.' }
} else { Write-Host 'No cached zip found: local comparison skipped (NOT VERIFIED locally).' }

if (Select-String -Path $props -Pattern '^distributionSha256Sum=') { throw 'distributionSha256Sum already present - compare manually' }
Add-Content -Path $props -Value "distributionSha256Sum=$official"
Write-Host "Pinned. Now proving verification with a controlled wrong checksum (expect FAILURE)..."
$orig = Get-Content $props -Raw
try {
  ($orig -replace "distributionSha256Sum=$official", ('distributionSha256Sum=' + ('0' * 64))) | Set-Content $props -NoNewline
  # Use a throw-away GRADLE_USER_HOME so the distribution is re-downloaded and actually checked.
  $env:GRADLE_USER_HOME = Join-Path $env:TEMP 'vs-gradle-verify-test'
  $out = cmd /c ".\gradlew.bat --version 2>&1" | Out-String
  if ($out -match 'Verification of Gradle distribution failed') { Write-Host 'PASS: Wrapper rejected a wrong checksum (verification is active).' }
  else { Write-Host 'FAIL/INCONCLUSIVE: wrapper did not report a verification failure:'; Write-Host $out }
} finally { $orig | Set-Content $props -NoNewline; Remove-Item Env:GRADLE_USER_HOME -ErrorAction SilentlyContinue }
Write-Host 'Restored the correct checksum. Now run: .\gradlew.bat --version'
