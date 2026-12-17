# Building Voxora

## Toolchain versions

The project intentionally uses a toolchain compatible with the Debian setup already prepared for the Android MVP:

| Tool | Version |
|---|---|
| JDK | 17+ (JDK 21 is fine) |
| Gradle | 8.9 |
| Android Gradle Plugin | 8.7.2 |
| Kotlin Multiplatform | 2.1.21 |
| Compose Multiplatform | 1.8.2 |
| Android SDK Platform | 35 |
| Android Build Tools | 35.0.0 |
| Android NDK | 27.0.12077973 |
| Rust | stable |
| Rust Android target | aarch64-linux-android |
| cargo-ndk | current stable |

These versions are pinned deliberately so that the already-installed Gradle 8.9 / SDK 35 / NDK 27 environment can be reused. Do not independently upgrade one plugin without checking the Kotlin/Gradle/AGP compatibility matrix.

## Debian: environment variables

```bash
cat > ~/.voxora-android-env <<'ENV'
export ANDROID_HOME="$HOME/Android/Sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.0.12077973"
export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
export PATH="$HOME/.cargo/bin:$HOME/.local/bin:$ANDROID_HOME/platform-tools:$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin:$PATH"
ENV
source ~/.voxora-android-env
```

Required SDK packages:

```bash
android --sdk="$ANDROID_HOME" sdk install \
  platform-tools \
  platforms/android-35 \
  build-tools/35.0.0 \
  ndk/27.0.12077973
```

Required Rust components:

```bash
rustup toolchain install stable
rustup target add aarch64-linux-android
cargo install cargo-ndk --locked
```

## Fetch assets

```bash
./scripts/fetch_assets.sh
```

The script requires `curl`, `git`, `gzip`, `sha1sum`/`git hash-object`, and network access to GitHub. It uses `curl -4` because some networks resolve Google's/GitHub's CDN over IPv6 incorrectly.

## Android APK

```bash
./scripts/build-android.sh
```

The native bridge is compiled from inside `native/` because `cargo-ndk` expects the current directory to contain the crate manifest:

```bash
cd native
cargo ndk -t arm64-v8a -o ../androidApp/src/main/jniLibs build --release
cd ..
gradle --no-daemon :androidApp:assembleDebug
```

Install on a connected ARM64 phone:

```bash
adb install -r dist/voxora-android-arm64-debug.apk
```

## Linux desktop DEB

Install packaging dependencies on Debian:

```bash
sudo apt update
sudo apt install -y \
  build-essential pkg-config curl git unzip zip \
  fakeroot libasound2-dev libfreetype6-dev libfontconfig1-dev \
  libx11-dev libxext-dev libxrender-dev libxtst-dev libxi-dev
```

Then build:

```bash
./scripts/build-linux.sh
```

The Rust library is copied to `assets/native/linux-x64/libvoxora_core.so`; `scripts/stage-desktop-resources.sh` stages models and native libraries into the JVM classpath resource directory before packaging. The launcher extracts the JNI library to a temporary file and loads it with `System.load`.

Install the resulting package:

```bash
sudo apt install ./dist/voxora_*.deb
```

## Windows desktop MSI / EXE

Build on Windows x86_64 with JDK 17+, Rust stable (MSVC toolchain), Gradle 8.9, and WiX Toolset installed for MSI packaging.

In PowerShell from the repository root:

```powershell
bash scripts/fetch_assets.sh
./scripts/build-windows.ps1
```

The native library is copied to `assets/native/windows-x64/voxora_core.dll` and packaged as a desktop resource. The app extracts and loads it at runtime.

## Audio notes

- Android: `AudioRecord`, `VOICE_RECOGNITION`, mono PCM16 at 16 kHz.
- Desktop: Java Sound `TargetDataLine`, mono PCM16 at 16 kHz. Linux audio input requires a working ALSA/PipeWire/PulseAudio-compatible Java Sound mixer.
- File import: uncompressed PCM or IEEE float WAV only, locally decoded and resampled to mono 16 kHz.

## GitHub Actions

The workflow stages the model archives as a short-lived artifact once, then builds Android, Linux and Windows on their native runners. This avoids compiling desktop installers on the user's Debian machine. A tag `vX.Y.Z` creates a GitHub Release after all three jobs succeed.
