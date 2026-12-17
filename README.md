# Voxora

**Offline-first Persian + English speech-to-text for Android, Windows and Linux.**

Voxora uses the Rust `tinyasr` engine and the combined `en-fa.tzf` model. Recognition runs locally; audio and transcripts are not uploaded. The same Compose Multiplatform UI is shared by Android and desktop builds, while microphone/file-picker/clipboard integrations are implemented per platform.

## Targets

| Platform | Architecture | Package |
|---|---|---|
| Android | ARM64 (`arm64-v8a`) | APK |
| Windows | x86_64 | MSI + EXE |
| Linux | x86_64 | DEB |

## Current MVP

- Bundled Persian/English recognizer (`en-fa.tzf.gz`), Silero VAD and TinyPar paragraph model.
- Startup verification that the recognizer exposes both `fa` and `en`.
- Automatic (`fa,en`), Persian-only and English-only recognition modes. Auto lets tinyasr compare the two allowed language candidates; it does not bundle a separate language-identification model.
- Live microphone dictation at 16 kHz, mono.
- Import of uncompressed PCM / IEEE-float WAV, downmixed and resampled locally to 16 kHz mono.
- Editable transcript, word count, copy and clear actions.
- Android `AudioRecord`; desktop Java Sound input; desktop JNI bridge loads the platform-specific Rust library from the app resources.
- No Android `INTERNET` permission. Desktop builds make no network requests for recognition.

**Current file-import limitation:** WAV only. MP3, AAC, M4A and compressed WAV codecs are not included yet.

## Architecture

```text
Voxora
├── composeApp/       Shared Compose Multiplatform UI + desktop packaging
├── androidApp/       Android host, permissions, AudioRecord, document picker
├── native/           Rust JNI adapter + pinned tinyasr C API dependency
├── assets/           Build-time model staging (not committed)
├── scripts/          Model verification and platform build scripts
└── .github/workflows Automatic Android, Windows and Linux builds/releases
```

The Rust JNI exports deliberately use the same `com.voxora.app.NativeBridge` class name on Android and desktop. Keep the package/class and JNI method names synchronized if you refactor either bridge.

## Model assets

Large binary assets are fetched during CI/build time rather than committed to Git. Run:

```bash
./scripts/fetch_assets.sh
```

The script downloads three upstream GZIP files, verifies their exact sizes and Git blob SHAs, tests their GZIP integrity, and fetches license/notice files. The app packages the model archives inside the installer/APK; the installed application does not download them.

## Build locally on Debian 13

Use JDK 17 or newer, Gradle 8.9, Android SDK Platform 35, Build Tools 35.0.0, NDK 27.0.12077973, Rust stable, and `cargo-ndk`.

1. Set `ANDROID_HOME` and `ANDROID_NDK_HOME`.
2. Fetch model assets: `./scripts/fetch_assets.sh`
3. Android: `./scripts/build-android.sh`
4. Linux desktop: `./scripts/build-linux.sh`

The Android output is copied to `dist/voxora-android-arm64-debug.apk`. Linux packages are copied from Compose's DEB output into `dist/`.

Windows MSI/EXE packages are built on a Windows runner (or Windows host); Compose/jpackage does not cross-package native installers from Linux.

See [docs/BUILDING.md](docs/BUILDING.md) for detailed commands and platform notes. To publish the public source repository, follow [docs/PUBLISHING.md](docs/PUBLISHING.md).

## GitHub Actions

`.github/workflows/build.yml` runs three independent native jobs:

- Ubuntu + Android SDK/NDK → ARM64 debug APK.
- Ubuntu + Rust + jpackage → Linux DEB.
- Windows + Rust + WiX + jpackage → Windows MSI and EXE.

On pushes and pull requests, installers are uploaded as Actions artifacts. Pushing a tag like `v0.1.0` additionally creates a GitHub Release containing all three platform outputs. Public repositories receive the standard free GitHub Actions allowance for public open-source workflows; see GitHub's current Actions billing documentation.

## Validation status

This is the initial multiplatform migration scaffold. The source layout and CI workflows have been authored, but **the Kotlin Multiplatform/Gradle builds have not yet been executed in this environment** and no Android/Windows/Linux binary has been produced or tested here. The first GitHub Actions run is the integration test. Treat any build failure as a migration issue to fix before distributing releases.

## Licensing

Voxora is released under **GPL-3.0-or-later**; see `LICENSE` and `COPYING`. The upstream tinyasr repository states that its engine and the files in `models/` are GPL-3.0-or-later. Silero VAD is MIT-licensed. Model-training data attribution and third-party notices are downloaded into `assets/third_party/` at build time. Do not publish binaries without publishing the complete corresponding source and retaining the required notices.

Upstream engine: <https://github.com/dkaraush/tinyasr>
