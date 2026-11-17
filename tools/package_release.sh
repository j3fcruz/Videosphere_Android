#!/usr/bin/env bash
# Builds the versioned source zip + git bundle + checksums for the CURRENT patch version.
# Version comes from gradle.properties (vs.versionName / vs.versionCode) - the single source of truth.
# Refuses to package if: tree is dirty, AboutInfo.kt has no entry, or CHANGELOG.md has no section for this version.
set -euo pipefail
cd "$(dirname "$0")/.."
ver=$(sed -n 's/^vs.versionName=//p' gradle.properties)
code=$(sed -n 's/^vs.versionCode=//p' gradle.properties)
[ -n "$ver" ] && [ -n "$code" ] || { echo "version missing in gradle.properties"; exit 1; }
git diff --quiet && git diff --cached --quiet || { echo "REFUSED: uncommitted changes"; exit 1; }
grep -q "\"$ver\" to listOf" core/src/main/kotlin/com/patronhubdevs/videosphere/core/about/AboutInfo.kt || { echo "REFUSED: no ReleaseNotes entry for $ver"; exit 1; }
grep -q "^## $ver" CHANGELOG.md || { echo "REFUSED: no CHANGELOG section for $ver"; exit 1; }
out=${1:-dist}; mkdir -p "$out"
name="PatronHubDevs-VideoSphere-v$ver-build$code"
git archive --format=zip --prefix=PatronHubDevs-VideoSphere/ -o "$out/$name-source.zip" HEAD
git bundle create "$out/$name.bundle" --all >/dev/null 2>&1
( cd "$out" && sha256sum "$name-source.zip" "$name.bundle" > "$name.sha256" && unzip -tq "$name-source.zip" >/dev/null )
echo "commit $(git rev-parse --short HEAD)"; cat "$out/$name.sha256"
