package com.voxora.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.TargetDataLine
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

internal class DesktopPlatform : VoxoraPlatform {
    private val bridge = NativeBridge()
    @Volatile private var recording = false
    private var line: TargetDataLine? = null
    private var captureThread: Thread? = null

    override suspend fun loadModels(): String = withContext(Dispatchers.IO) {
        val asr = resource("/models/en-fa.tzf.gz")
        val vad = resource("/models/silero_vad.onnx.gz")
        val paragraph = resource("/models/tinypar.tpar.gz")
        bridge.nativeLoadModels(asr, vad, paragraph)
    }

    private fun resource(path: String): ByteArray =
        DesktopPlatform::class.java.getResourceAsStream(path)?.use { it.readBytes() }
            ?: error("Bundled resource not found: $path")

    override fun startSession(languageCodes: String): String = bridge.nativeStartSession(languageCodes)
    override fun pushAudio(samples16kMono: FloatArray): String = bridge.nativePushAudio(samples16kMono)
    override fun finishSession(): String = bridge.nativeFinishSession()
    override fun transcribeFile(samples16kMono: FloatArray, languageCodes: String): String =
        bridge.nativeTranscribeFile(samples16kMono, languageCodes)

    override suspend fun startMicrophone(onPcm: (FloatArray) -> Unit): Boolean = withContext(Dispatchers.IO) {
        check(!recording) { "Microphone is already recording." }
        val sampleRate = listOf(16_000, 48_000, 44_100, 22_050).firstOrNull { rate ->
            val candidate = pcmFormat(rate)
            AudioSystem.isLineSupported(DataLine.Info(TargetDataLine::class.java, candidate))
        } ?: error("No supported mono PCM microphone format was found.")
        val format = pcmFormat(sampleRate)
        val info = DataLine.Info(TargetDataLine::class.java, format)
        val target = AudioSystem.getLine(info) as TargetDataLine
        target.open(format, 640 * 2 * 4)
        target.start()
        line = target
        recording = true
        captureThread = Thread({
            val bytes = ByteArray(640 * 2)
            val resampler = StreamingLinearResampler(sampleRate)
            try {
                while (recording) {
                    val count = target.read(bytes, 0, bytes.size)
                    if (count > 1) {
                        val sourceSamples = FloatArray(count / 2)
                        for (i in sourceSamples.indices) {
                            val low = bytes[i * 2].toInt() and 0xff
                            val high = bytes[i * 2 + 1].toInt()
                            val value = (high shl 8) or low
                            sourceSamples[i] = value.toShort() / 32768.0f
                        }
                        val pcm16k = resampler.process(sourceSamples)
                        if (pcm16k.isNotEmpty()) onPcm(pcm16k)
                    }
                }
            } finally {
                runCatching { target.stop() }
                target.close()
                line = null
                recording = false
            }
        }, "voxora-desktop-audio").apply { isDaemon = true; start() }
        true
    }

    override suspend fun stopMicrophone() = withContext(Dispatchers.IO) {
        recording = false
        runCatching { line?.stop() }
        line?.close()
        captureThread?.join(2_000)
        captureThread = null
        line = null
    }

    override suspend fun pickWavFile(): ByteArray? {
        val chooser = JFileChooser().apply {
            dialogTitle = "Open WAV audio"
            fileFilter = FileNameExtensionFilter("WAV audio (*.wav)", "wav")
            isAcceptAllFileFilterUsed = false
        }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return null
        return withContext(Dispatchers.IO) { chooser.selectedFile.readBytes() }
    }

    override fun copyToClipboard(text: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }

    override fun release() {
        recording = false
        runCatching { line?.stop() }
        runCatching { line?.close() }
        bridge.nativeRelease()
    }

    private fun pcmFormat(rate: Int) = AudioFormat(rate.toFloat(), 16, 1, true, false)
}

/** Streaming linear resampler; carries interpolation state across microphone read boundaries. */
private class StreamingLinearResampler(private val sourceRate: Int) {
    private var sourcePosition = 0L
    private var nextOutputPosition = 0.0
    private var previousSample: Float? = null

    fun process(input: FloatArray): FloatArray {
        if (sourceRate == 16_000) return input
        if (input.isEmpty()) return FloatArray(0)

        val start = sourcePosition
        val end = start + input.size
        val output = ArrayList<Float>()
        val step = sourceRate.toDouble() / 16_000.0

        while (true) {
            val leftIndex = kotlin.math.floor(nextOutputPosition).toLong()
            val rightIndex = leftIndex + 1
            if (rightIndex >= end) break

            val left = if (leftIndex < start) {
                previousSample ?: input.first()
            } else {
                input[(leftIndex - start).toInt()]
            }
            val right = input[(rightIndex - start).toInt()]
            val fraction = (nextOutputPosition - leftIndex).toFloat()
            output += left + (right - left) * fraction
            nextOutputPosition += step
        }

        sourcePosition = end
        previousSample = input.last()
        return output.toFloatArray()
    }
}
