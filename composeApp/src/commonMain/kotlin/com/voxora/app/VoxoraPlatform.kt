package com.voxora.app

/** Platform boundary: the UI and recognition workflow are shared; microphone, file picker and clipboard are native. */
interface VoxoraPlatform {
    /** Loads the bundled model archives and returns tinyasr's metadata JSON. */
    suspend fun loadModels(): String

    fun startSession(languageCodes: String): String
    fun pushAudio(samples16kMono: FloatArray): String
    fun finishSession(): String
    fun transcribeFile(samples16kMono: FloatArray, languageCodes: String): String

    /** Requests microphone permission where necessary, then starts 16 kHz mono capture. */
    suspend fun startMicrophone(onPcm: (FloatArray) -> Unit): Boolean
    suspend fun stopMicrophone()

    /** Returns the selected WAV file's bytes, or null when the user cancels. */
    suspend fun pickWavFile(): ByteArray?
    fun copyToClipboard(text: String)
    fun release()
}
