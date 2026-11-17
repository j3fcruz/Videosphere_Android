# Dumps the REAL public API of the resolved libvlc-all AAR so media-engine code can be checked against it.
$aar = Get-ChildItem -Recurse "$env:USERPROFILE\.gradle\caches\modules-2" -Filter 'libvlc-all-*.aar' | Select-Object -First 1
if (-not $aar) { throw 'libvlc-all AAR not in Gradle cache; run .\gradlew.bat :media-engine:compileDebugKotlin first' }
$tmp = Join-Path $env:TEMP 'libvlc-aar'; Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
Expand-Archive $aar.FullName $tmp
Expand-Archive (Join-Path $tmp 'classes.jar') (Join-Path $tmp 'classes') -ErrorAction SilentlyContinue
if (-not (Test-Path "$tmp\classes")) { Copy-Item "$tmp\classes.jar" "$tmp\classes.zip"; Expand-Archive "$tmp\classes.zip" "$tmp\classes" }
$out = 'libvlc-api.txt'; '' | Set-Content $out
foreach ($c in 'org.videolan.libvlc.MediaPlayer','org.videolan.libvlc.Media','org.videolan.libvlc.LibVLC','org.videolan.libvlc.interfaces.IVLCVout','org.videolan.libvlc.MediaPlayer$Event') {
  & javap -public -cp "$tmp\classes" $c | Add-Content $out
}
"AAR: $($aar.FullName)" | Add-Content $out
Write-Host "Wrote $out"
