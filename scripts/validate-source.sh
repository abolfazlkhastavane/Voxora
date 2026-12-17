#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

for script in scripts/*.sh; do
  bash -n "$script"
  echo "Shell syntax OK: $script"
done

python3 -c 'import xml.etree.ElementTree as ET; ET.parse("androidApp/src/main/AndroidManifest.xml"); print("AndroidManifest.xml is valid.")'

required=(
  settings.gradle.kts
  build.gradle.kts
  composeApp/build.gradle.kts
  androidApp/build.gradle.kts
  native/Cargo.toml
  .github/workflows/build.yml
)
for file in "${required[@]}"; do
  [[ -s "$file" ]] || { echo "Missing required project file: $file" >&2; exit 1; }
done

echo "Source structure checks passed. This script does not replace Gradle/Rust compilation or device testing."
