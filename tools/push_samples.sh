#!/usr/bin/env bash
# Pushes generated samples to a connected device where the instrumented tests look for them.
# Usage: tools/push_samples.sh <test-package>   e.g. com.patronhubdevs.videosphere.engine.test
set -euo pipefail
PKG="${1:?usage: push_samples.sh <package whose getExternalFilesDir the tests read>}"
SRC="$(dirname "$0")/../samples/generated"
[ -d "$SRC" ] || { echo "Run tools/generate_samples.sh first"; exit 1; }
DEST="/sdcard/Android/data/$PKG/files/samples"
adb shell mkdir -p "$DEST"
adb push "$SRC/." "$DEST/"
echo "Pushed to $DEST. Pass -Pandroid.testInstrumentationRunnerArguments.samplesDir=$DEST if tests cannot find it."
echo "Pull results afterwards: adb pull $DEST/results ./device-results"
