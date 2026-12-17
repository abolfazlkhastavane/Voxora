#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT/native"
cargo build --release
mkdir -p "$ROOT/assets/native"
case "$(uname -s)" in
  Linux*)
    mkdir -p "$ROOT/assets/native/linux-x64"
    cp target/release/libvoxora_core.so "$ROOT/assets/native/linux-x64/libvoxora_core.so"
    ;;
  MINGW*|MSYS*|CYGWIN*)
    mkdir -p "$ROOT/assets/native/windows-x64"
    cp target/release/voxora_core.dll "$ROOT/assets/native/windows-x64/voxora_core.dll"
    ;;
  *)
    echo "Unsupported desktop build host: $(uname -s)" >&2
    exit 1
    ;;
esac
