#!/usr/bin/env bash
# Static privacy gate for CI: fails if the MERGED release manifest requests anything outside the allow-list.
# Run after: ./gradlew :app:processReleaseMainManifest
set -euo pipefail
M="$(find "$(dirname "$0")/../app/build" -path '*merged_manifests/release*' -name AndroidManifest.xml 2>/dev/null | head -1)"
[ -n "$M" ] || { echo "merged manifest not found - build first"; exit 2; }
ALLOWED='READ_MEDIA_VIDEO READ_MEDIA_VISUAL_USER_SELECTED READ_EXTERNAL_STORAGE FOREGROUND_SERVICE FOREGROUND_SERVICE_MEDIA_PLAYBACK POST_NOTIFICATIONS DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
bad=0
for p in $(grep -oE 'uses-permission[^>]*android:name="[^"]+"' "$M" | grep -oE 'name="[^"]+"' | cut -d'"' -f2); do
  short="${p##*.}"
  if ! grep -qw "$short" <<<"$ALLOWED"; then echo "UNEXPECTED PERMISSION: $p"; bad=1; fi
done
grep -q 'android.permission.INTERNET' "$M" && { echo "INTERNET present in merged manifest"; bad=1; }
[ $bad -eq 0 ] && echo "merged manifest permissions OK ($M)"
exit $bad
