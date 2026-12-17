#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE="$ROOT/assets"
DEST="$ROOT/composeApp/src/desktopMain/resources"

for file in models/en-fa.tzf.gz models/silero_vad.onnx.gz models/tinypar.tpar.gz; do
  [[ -s "$SOURCE/$file" ]] || { echo "Missing asset: $SOURCE/$file (run scripts/fetch_assets.sh)" >&2; exit 1; }
done
[[ -s "$SOURCE/native/$( [[ "$(uname -s)" == MINGW* || "$(uname -s)" == MSYS* || "$(uname -s)" == CYGWIN* ]] && echo windows-x64/voxora_core.dll || echo linux-x64/libvoxora_core.so )" ]] || {
  echo "Desktop Rust library is missing. Run scripts/build-native-desktop.sh first." >&2
  exit 1
}

mkdir -p "$DEST"
rm -rf "$DEST/models" "$DEST/native" "$DEST/third_party"
cp -a "$SOURCE/models" "$DEST/models"
[[ ! -d "$SOURCE/native" ]] || cp -a "$SOURCE/native" "$DEST/native"
[[ ! -d "$SOURCE/third_party" ]] || cp -a "$SOURCE/third_party" "$DEST/third_party"
echo "Desktop resources staged in: $DEST"
