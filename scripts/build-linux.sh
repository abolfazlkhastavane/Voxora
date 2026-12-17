#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
if [[ ! -s assets/models/en-fa.tzf.gz || ! -s assets/models/silero_vad.onnx.gz || ! -s assets/models/tinypar.tpar.gz ]]; then
  ./scripts/fetch_assets.sh
fi
./scripts/build-native-desktop.sh
./scripts/stage-desktop-resources.sh
gradle --no-daemon :composeApp:packageDeb
mkdir -p dist
find composeApp/build/compose/binaries/main/deb -maxdepth 1 -type f -name '*.deb' -exec cp {} dist/ \;
find dist -maxdepth 1 -type f -name '*.deb' -print
