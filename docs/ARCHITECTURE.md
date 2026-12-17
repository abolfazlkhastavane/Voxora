# Voxora architecture notes

## Shared application layer

`composeApp/src/commonMain` owns the Compose UI, language selection, transcript state, event parsing, and WAV decoding. It depends only on the `VoxoraPlatform` interface for operations that require OS APIs.

## Platform adapters

- `androidApp` supplies Android's permission and document-picker flows, `AudioRecord`, Android assets, clipboard, and JNI bridge.
- `composeApp/src/desktopMain` supplies Java Sound microphone capture, Swing WAV picker, AWT clipboard, classpath model loading, and desktop JNI library extraction. The desktop packaging script stages verified model/native assets into `composeApp/src/desktopMain/resources/`.

## Native engine

`native/src/lib.rs` is the Rust JNI adapter around tinyasr's stable C API. The JNI symbol prefix is based on `com.voxora.app.NativeBridge`; changing that class's package or name requires updating every `Java_com_voxora_app_NativeBridge_*` export in Rust.

CI builds the same Rust crate for:

- `aarch64-linux-android` → `libvoxora_core.so` in Android `jniLibs/arm64-v8a`.
- `x86_64-unknown-linux-gnu` → Linux `libvoxora_core.so` embedded under `assets/native/linux-x64/`.
- `x86_64-pc-windows-msvc` → Windows `voxora_core.dll` embedded under `assets/native/windows-x64/`.

## Model handling

The combined `en-fa.tzf.gz` is used instead of separate Persian and English models. On load, the native engine inspects the actual language table and the UI will only become ready if both `fa` and `en` are present. The language selector maps to `fa,en`, `fa`, or `en`.

All model archives are fetched at build time and are included in each installable package. The application does not download models after installation.

## Privacy boundary

The Android manifest intentionally omits `android.permission.INTERNET`. Desktop code does not perform HTTP requests. All audio samples are passed directly from the native microphone adapter to the Rust inference engine in-process.
