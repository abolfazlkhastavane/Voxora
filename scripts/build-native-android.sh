#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
: "${ANDROID_NDK_HOME:=${ANDROID_NDK_ROOT:-}}"
if [[ -z "$ANDROID_NDK_HOME" ]]; then
  echo "Set ANDROID_NDK_HOME to the installed Android NDK." >&2
  exit 1
fi
cd "$ROOT/native"
cargo ndk -t arm64-v8a -o "$ROOT/androidApp/src/main/jniLibs" build --release
