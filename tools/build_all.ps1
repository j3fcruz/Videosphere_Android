# Runs every build task independently, logs each, and writes BUILD_STATUS.md from the REAL exit codes.
# Usage (repo root):  powershell -ExecutionPolicy Bypass -File tools\build_all.ps1
$ErrorActionPreference = 'Continue'
$logs = Join-Path $PWD 'build-logs'; New-Item -ItemType Directory -Force $logs | Out-Null
$tasks = @('clean','assembleDebug','test','lint','assembleRelease','bundleRelease',
           'compileDebugAndroidTestKotlin')   # instrumentation tests: compile only; no device run here
$rows = @()
foreach ($t in $tasks) {
  $log = Join-Path $logs ("$t.log")
  # cmd.exe redirection: PowerShell's *> wraps/truncates lines at console width, which cut the compiler errors.
  cmd /c ".\gradlew.bat $t --continue --console=plain > `"$log`" 2>&1"
  $code = $LASTEXITCODE
  $errs = (Get-Content $log -ErrorAction SilentlyContinue | Where-Object { $_ -match '^e: |error:|FAILED|What went wrong|Execution failed|> ' } | Select-Object -First 40) -join "`n"
  $rows += [pscustomobject]@{ Task=$t; Exit=$code; Result=$(if($code -eq 0){'SUCCESS'}else{'FAILED'}); Errors=$errs }
  Write-Host "$t -> exit $code"
}
$devices = (& adb devices 2>$null | Select-String -Pattern "`tdevice$").Count
$out = @("# BUILD_STATUS (generated $(Get-Date -Format s) by tools\build_all.ps1)","","| Task | Exit | Result |","|---|---|---|")
$rows | ForEach-Object { $out += "| $($_.Task) | $($_.Exit) | $($_.Result) |" }
$out += "","Connected devices: $devices (connected*AndroidTest NOT RUN by this script).",""
foreach ($r in $rows | Where-Object Exit -ne 0) { $out += "## $($r.Task) errors (first 40 relevant lines, untruncated; full text in build-logs)","``````",$r.Errors,"``````","" }
$out += "## Artifacts"
Get-ChildItem -Recurse app\build\outputs -Include *.apk,*.aab -ErrorAction SilentlyContinue |
  ForEach-Object { $out += "- $($_.FullName.Substring($PWD.Path.Length+1)) ($($_.Length) bytes, sha256 $((Get-FileHash $_.FullName).Hash.ToLower()))" }
$out | Set-Content -Encoding utf8 BUILD_STATUS.md
Write-Host "Wrote BUILD_STATUS.md; logs in build-logs\"
