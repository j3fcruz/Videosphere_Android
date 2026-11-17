# Adds distributionSha256Sum to gradle-wrapper.properties using the checksum published by gradle.org for the pinned
# distribution. Review the diff before committing. Run from the repo root on a machine with internet access.
$props = 'gradle\wrapper\gradle-wrapper.properties'
$url = (Select-String -Path $props -Pattern '^distributionUrl=(.+)$').Matches[0].Groups[1].Value -replace '\\:', ':'
$sum = (Invoke-WebRequest -UseBasicParsing "$url.sha256").Content.Trim()
if ($sum -notmatch '^[0-9a-f]{64}$') { throw "Unexpected checksum response: $sum" }
if (Select-String -Path $props -Pattern '^distributionSha256Sum=') { throw 'distributionSha256Sum already present' }
Add-Content -Path $props -Value "distributionSha256Sum=$sum"
Write-Host "Pinned $url -> $sum"
