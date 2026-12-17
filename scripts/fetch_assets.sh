#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ASSET_DIR="$ROOT/assets/models"
LICENSE_DIR="$ROOT/assets/third_party"
BASE="https://raw.githubusercontent.com/dkaraush/tinyasr/main"
mkdir -p "$ASSET_DIR" "$LICENSE_DIR"

fetch_exact() {
  local name="$1" expected_size="$2" expected_blob="$3" url="$4"
  local destination="$ASSET_DIR/$name"
  if [[ -s "$destination" ]]; then
    local current_size
    current_size="$(wc -c < "$destination" | tr -d ' ')"
    if [[ "$current_size" == "$expected_size" ]] && gzip -t "$destination" 2>/dev/null; then
      local current_blob
      current_blob="$(git hash-object "$destination")"
      if [[ "$current_blob" == "$expected_blob" ]]; then
        echo "Verified existing asset: $name"
        return
      fi
    fi
    rm -f "$destination"
  fi

  echo "Fetching $name …"
  curl -4 --fail --location --retry 4 --retry-delay 2 --connect-timeout 20 "$url" -o "$destination.part"
  local actual_size
  actual_size="$(wc -c < "$destination.part" | tr -d ' ')"
  if [[ "$actual_size" != "$expected_size" ]]; then
    echo "Size mismatch for $name: expected $expected_size, got $actual_size" >&2
    rm -f "$destination.part"
    exit 1
  fi
  local actual_blob
  actual_blob="$(git hash-object "$destination.part")"
  if [[ "$actual_blob" != "$expected_blob" ]]; then
    echo "Git blob SHA mismatch for $name: expected $expected_blob, got $actual_blob" >&2
    rm -f "$destination.part"
    exit 1
  fi
  gzip -t "$destination.part"
  mv "$destination.part" "$destination"
}

# One combined recognizer for Persian and English, plus shared VAD/paragraph files.
fetch_exact "en-fa.tzf.gz" 30111631 7e05ada18689b74815f301c02157c898bbd855a5 "$BASE/models/en-fa.tzf.gz"
fetch_exact "silero_vad.onnx.gz" 1936861 a7c248644718ed29544de783889463a292995045 "$BASE/models/silero_vad.onnx.gz"
fetch_exact "tinypar.tpar.gz" 714848 32979b5bb15f2d83da7d5de3a78cd2c402d41011 "$BASE/models/tinypar.tpar.gz"

curl -4 --fail --location --retry 4 "$BASE/LICENSE" -o "$LICENSE_DIR/TINYASR-LICENSE.txt"
curl -4 --fail --location --retry 4 "https://raw.githubusercontent.com/snakers4/silero-vad/master/LICENSE" -o "$LICENSE_DIR/SILERO-VAD-LICENSE.txt"

cat > "$LICENSE_DIR/NOTICE.txt" <<'NOTICE'
Voxora uses tinyasr and bundles its model files from https://github.com/dkaraush/tinyasr.
The upstream project states that tinyasr, including models/, is licensed under GNU GPL v3 or later.
The application source is therefore provided under GPL-3.0-or-later when distributed with the engine/models.
Silero VAD is distributed under the MIT license. Review upstream notices for full attribution.
NOTICE

echo "Model assets verified."
du -h "$ASSET_DIR"/*.gz
