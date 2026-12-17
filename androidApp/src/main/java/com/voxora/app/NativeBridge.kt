package com.voxora.app

/** JNI facade. The Rust exports keep this package/class name on Android and desktop. */
internal class NativeBridge {
    external fun nativeLoadModels(asrGzip: ByteArray, vadGzip: ByteArray, paragraphGzip: ByteArray): String
    external fun nativeStartSession(language: String): String
    external fun nativePushAudio(samples: FloatArray): String
    external fun nativeFinishSession(): String
    external fun nativeTranscribeFile(samples: FloatArray, language: String): String
    external fun nativeRelease()

    companion object {
        init {
            System.loadLibrary("voxora_core")
        }
    }
}
