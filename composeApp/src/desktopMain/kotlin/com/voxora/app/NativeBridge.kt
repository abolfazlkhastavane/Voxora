package com.voxora.app

import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Desktop JNI facade. Keep this package and class name in sync with native/src/lib.rs exports. */
internal class NativeBridge {
    external fun nativeLoadModels(asrGzip: ByteArray, vadGzip: ByteArray, paragraphGzip: ByteArray): String
    external fun nativeStartSession(language: String): String
    external fun nativePushAudio(samples: FloatArray): String
    external fun nativeFinishSession(): String
    external fun nativeTranscribeFile(samples: FloatArray, language: String): String
    external fun nativeRelease()

    companion object {
        init { DesktopNativeLibrary.load() }
    }
}

private object DesktopNativeLibrary {
    @Volatile private var loaded = false

    @Synchronized
    fun load() {
        if (loaded) return
        val os = System.getProperty("os.name").lowercase()
        val arch = System.getProperty("os.arch").lowercase()
        require(arch == "amd64" || arch == "x86_64") {
            "This desktop build currently supports x86_64 only (detected $arch)."
        }
        val (resource, suffix) = when {
            os.contains("win") -> "/native/windows-x64/voxora_core.dll" to ".dll"
            os.contains("linux") -> "/native/linux-x64/libvoxora_core.so" to ".so"
            else -> error("Unsupported desktop operating system: $os")
        }
        val stream = NativeBridge::class.java.getResourceAsStream(resource)
            ?: error("Native engine not bundled: $resource. Build the Rust desktop library before packaging.")
        val file = Files.createTempFile("voxora-core-", suffix)
        stream.use { input -> Files.copy(input, file, StandardCopyOption.REPLACE_EXISTING) }
        file.toFile().deleteOnExit()
        System.load(file.toAbsolutePath().toString())
        loaded = true
    }
}
