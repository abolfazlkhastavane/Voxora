package com.voxora.app

import kotlin.math.floor

/** Minimal common-code WAV decoder: PCM 8/16/24/32-bit and IEEE float32, downmixed to mono 16 kHz. */
object WavDecoder {
    fun decode(bytes: ByteArray, targetRate: Int = 16_000): FloatArray {
        require(bytes.size >= 44) { "The selected file is too small to be a WAV file." }
        require(ascii(bytes, 0, 4) == "RIFF" && ascii(bytes, 8, 4) == "WAVE") {
            "For this first multiplatform build, import an uncompressed WAV file."
        }

        var offset = 12
        var format = 0
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var blockAlign = 0
        var dataOffset = -1
        var dataLength = 0

        while (offset + 8 <= bytes.size) {
            val id = ascii(bytes, offset, 4)
            val length = leUInt(bytes, offset + 4).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val start = offset + 8
            if (length < 0 || start.toLong() + length > bytes.size) break
            when (id) {
                "fmt " -> {
                    require(length >= 16) { "Invalid WAV format chunk." }
                    format = leUShort(bytes, start)
                    channels = leUShort(bytes, start + 2)
                    sampleRate = leUInt(bytes, start + 4).toInt()
                    blockAlign = leUShort(bytes, start + 12)
                    bitsPerSample = leUShort(bytes, start + 14)
                }
                "data" -> {
                    dataOffset = start
                    dataLength = length
                    break
                }
            }
            offset = start + length + (length and 1)
        }

        require(format == 1 || format == 3) { "Only PCM and IEEE-float WAV are supported." }
        require(channels in 1..8) { "Unsupported WAV channel count: $channels" }
        require(sampleRate in 8_000..192_000) { "Unsupported WAV sample rate: $sampleRate" }
        require(bitsPerSample in setOf(8, 16, 24, 32)) { "Unsupported WAV bit depth: $bitsPerSample" }
        require(format != 3 || bitsPerSample == 32) { "Only 32-bit IEEE-float WAV is supported." }
        require(dataOffset >= 0 && dataLength > 0) { "WAV data chunk was not found." }

        val bytesPerSample = bitsPerSample / 8
        val minimumAlign = channels * bytesPerSample
        val align = if (blockAlign >= minimumAlign) blockAlign else minimumAlign
        val frames = dataLength / align
        require(frames > 0) { "The WAV file contains no audio samples." }

        val mono = FloatArray(frames)
        var cursor = dataOffset
        for (frame in 0 until frames) {
            var sum = 0.0
            for (channel in 0 until channels) {
                val sampleOffset = cursor + channel * bytesPerSample
                sum += readSample(bytes, sampleOffset, format, bitsPerSample)
            }
            mono[frame] = (sum / channels).toFloat().coerceIn(-1f, 1f)
            cursor += align
        }
        return resample(mono, sampleRate, targetRate)
    }

    private fun readSample(bytes: ByteArray, offset: Int, format: Int, bits: Int): Double {
        if (format == 3) {
            val raw = leUInt(bytes, offset).toInt()
            return Float.fromBits(raw).toDouble().takeIf { it.isFinite() } ?: 0.0
        }
        return when (bits) {
            8 -> ((bytes[offset].toInt() and 0xff) - 128) / 128.0
            16 -> (leUShort(bytes, offset).toShort().toInt() / 32768.0)
            24 -> {
                var value = (bytes[offset].toInt() and 0xff) or
                    ((bytes[offset + 1].toInt() and 0xff) shl 8) or
                    ((bytes[offset + 2].toInt() and 0xff) shl 16)
                if ((value and 0x800000) != 0) value = value or -0x1000000
                value / 8388608.0
            }
            32 -> leUInt(bytes, offset).toInt() / 2147483648.0
            else -> 0.0
        }
    }

    private fun resample(input: FloatArray, sourceRate: Int, targetRate: Int): FloatArray {
        if (sourceRate == targetRate) return input
        val outputSize = (input.size.toLong() * targetRate / sourceRate).toInt().coerceAtLeast(1)
        val output = FloatArray(outputSize)
        val ratio = sourceRate.toDouble() / targetRate
        for (i in output.indices) {
            val position = i * ratio
            val left = floor(position).toInt().coerceIn(0, input.lastIndex)
            val right = (left + 1).coerceAtMost(input.lastIndex)
            val fraction = (position - left).toFloat()
            output[i] = input[left] + (input[right] - input[left]) * fraction
        }
        return output
    }

    private fun ascii(bytes: ByteArray, offset: Int, count: Int): String =
        buildString(count) { for (i in 0 until count) append(bytes[offset + i].toInt().toChar()) }

    private fun leUShort(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)

    private fun leUInt(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xff) or
            ((bytes[offset + 1].toLong() and 0xff) shl 8) or
            ((bytes[offset + 2].toLong() and 0xff) shl 16) or
            ((bytes[offset + 3].toLong() and 0xff) shl 24)
}
