#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
if [[ ! -s assets/models/en-fa.tzf.gz || ! -s assets/models/silero_vad.onnx.gz || ! -s assets/models/tinypar.tpar.gz ]]; then
  ./scripts/fetch_assets.sh
fi
./scripts/build-native-android.sh
gradle --no-daemon :androidApp:assembleDebug
mkdir -p dist
cp androidApp/build/outputs/apk/debug/androidApp-debug.apk dist/voxora-android-arm64-debug.apk
echo "Built: $ROOT/dist/voxora-android-arm64-debug.apk"
