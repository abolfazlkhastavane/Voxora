package com.voxora.app

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.content.Context
import com.voxora.app.VoxoraPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class AndroidPlatform(private val activity: MainActivity) : VoxoraPlatform {
    private val bridge = NativeBridge()
    @Volatile private var recording = false
    private var recorder: AudioRecord? = null
    private var captureThread: Thread? = null

    override suspend fun loadModels(): String = withContext(Dispatchers.IO) {
        val asr = readAsset("models/en-fa.tzf.gz")
        val vad = readAsset("models/silero_vad.onnx.gz")
        val paragraph = readAsset("models/tinypar.tpar.gz")
        bridge.nativeLoadModels(asr, vad, paragraph)
    }

    private fun readAsset(path: String): ByteArray = activity.assets.open(path).use { input ->
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }

    override fun startSession(languageCodes: String): String = bridge.nativeStartSession(languageCodes)

    override fun pushAudio(samples16kMono: FloatArray): String = bridge.nativePushAudio(samples16kMono)

    override fun finishSession(): String = bridge.nativeFinishSession()

    override fun transcribeFile(samples16kMono: FloatArray, languageCodes: String): String =
        bridge.nativeTranscribeFile(samples16kMono, languageCodes)

    override suspend fun startMicrophone(onPcm: (FloatArray) -> Unit): Boolean {
        if (!activity.ensureMicrophonePermission()) return false
        return withContext(Dispatchers.IO) {
            check(!recording) { "Microphone is already recording." }
            val sampleRate = 16_000
            val minimum = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            require(minimum > 0) { "The device does not expose a usable 16 kHz microphone input." }
            val audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimum * 2, 640 * 4),
            )
            check(audioRecord.state == AudioRecord.STATE_INITIALIZED) {
                audioRecord.release()
                "Could not initialize the microphone."
            }
            audioRecord.startRecording()
            recorder = audioRecord
            recording = true
            captureThread = Thread({
                val shorts = ShortArray(640)
                try {
                    while (recording) {
                        val count = audioRecord.read(shorts, 0, shorts.size, AudioRecord.READ_BLOCKING)
                        if (count > 0) {
                            val floats = FloatArray(count) { index -> shorts[index] / 32768.0f }
                            onPcm(floats)
                        } else if (count < 0) {
                            throw IllegalStateException("AudioRecord read failed: $count")
                        }
                    }
                } catch (_: Throwable) {
                    // The view receives processing failures through the engine calls; recorder shutdown remains safe.
                } finally {
                    runCatching { audioRecord.stop() }
                    audioRecord.release()
                    recorder = null
                    recording = false
                }
            }, "voxora-android-audio").apply { isDaemon = true; start() }
            true
        }
    }

    override suspend fun stopMicrophone() {
        withContext(Dispatchers.IO) {
            recording = false
            runCatching { recorder?.stop() }
            captureThread?.join(2_000)
            captureThread = null
            recorder = null
        }
    }

    override suspend fun pickWavFile(): ByteArray? = activity.pickWavFile()

    override fun copyToClipboard(text: String) = activity.copyText(text)

    override fun release() {
        recording = false
        runCatching { recorder?.stop() }
        bridge.nativeRelease()
    }
}
