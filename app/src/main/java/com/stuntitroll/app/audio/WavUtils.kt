package com.stuntitroll.app.audio

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Minimal, dependency-free reader/writer for 16-bit PCM mono WAV files, plus
 * the small bits of signal processing trollboard's clip pipeline needs:
 * trimming silence off the ends and evening out the volume. None of this
 * needs to be fancy - clips are a few seconds long at most.
 */
object WavUtils {

    private const val HEADER_SIZE = 44

    fun write(file: File, samples: ShortArray, sampleRate: Int) {
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(0)
            val dataSize = samples.size * 2
            val byteRate = sampleRate * 2
            val header = ByteArray(HEADER_SIZE)
            fun putAsciiLe(offset: Int, s: String) {
                for (i in s.indices) header[offset + i] = s[i].code.toByte()
            }
            fun putIntLe(offset: Int, v: Int) {
                header[offset] = (v and 0xff).toByte()
                header[offset + 1] = ((v shr 8) and 0xff).toByte()
                header[offset + 2] = ((v shr 16) and 0xff).toByte()
                header[offset + 3] = ((v shr 24) and 0xff).toByte()
            }
            fun putShortLe(offset: Int, v: Int) {
                header[offset] = (v and 0xff).toByte()
                header[offset + 1] = ((v shr 8) and 0xff).toByte()
            }

            putAsciiLe(0, "RIFF")
            putIntLe(4, 36 + dataSize)
            putAsciiLe(8, "WAVE")
            putAsciiLe(12, "fmt ")
            putIntLe(16, 16) // fmt chunk size
            putShortLe(20, 1) // PCM
            putShortLe(22, 1) // mono
            putIntLe(24, sampleRate)
            putIntLe(28, byteRate)
            putShortLe(32, 2) // block align (16-bit mono)
            putShortLe(34, 16) // bits per sample
            putAsciiLe(36, "data")
            putIntLe(40, dataSize)

            raf.write(header)
            val bytes = ByteArray(dataSize)
            for (i in samples.indices) {
                val v = samples[i].toInt()
                bytes[i * 2] = (v and 0xff).toByte()
                bytes[i * 2 + 1] = ((v shr 8) and 0xff).toByte()
            }
            raf.write(bytes)
        }
    }

    data class WavData(val samples: ShortArray, val sampleRate: Int)

    /**
     * Reads a canonical 44-byte-header PCM WAV (the layout [write] produces,
     * and what most simple exporters use). A file with extra chunks between
     * "fmt " and "data" won't parse correctly - good enough for a soundboard
     * that mostly deals in its own clips plus user-dragged-in .wav files.
     */
    fun read(file: File): WavData {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(HEADER_SIZE)
            raf.readFully(header)
            fun u16(offset: Int) =
                (header[offset].toInt() and 0xff) or ((header[offset + 1].toInt() and 0xff) shl 8)
            fun u32(offset: Int): Int =
                (header[offset].toInt() and 0xff) or
                    ((header[offset + 1].toInt() and 0xff) shl 8) or
                    ((header[offset + 2].toInt() and 0xff) shl 16) or
                    ((header[offset + 3].toInt() and 0xff) shl 24)

            val sampleRate = u32(24)
            val channels = u16(22)
            val dataSize = u32(40)
            val raw = ByteArray(dataSize)
            raf.readFully(raw)
            val frameCount = dataSize / 2 / max(1, channels)
            val samples = ShortArray(frameCount)
            if (channels <= 1) {
                for (i in 0 until frameCount) {
                    val lo = raw[i * 2].toInt() and 0xff
                    val hi = raw[i * 2 + 1].toInt()
                    samples[i] = ((hi shl 8) or lo).toShort()
                }
            } else {
                // Downmix to mono by averaging channels.
                for (i in 0 until frameCount) {
                    var sum = 0
                    for (c in 0 until channels) {
                        val base = (i * channels + c) * 2
                        val lo = raw[base].toInt() and 0xff
                        val hi = raw[base + 1].toInt()
                        sum += ((hi shl 8) or lo).toShort()
                    }
                    samples[i] = (sum / channels).toShort()
                }
            }
            return WavData(samples, sampleRate)
        }
    }

    /** Drops near-silent audio off the start and end of the clip. */
    fun trimSilence(samples: ShortArray, threshold: Int = 400): ShortArray {
        if (samples.isEmpty()) return samples
        var start = 0
        var end = samples.size - 1
        while (start < end && abs(samples[start].toInt()) < threshold) start++
        while (end > start && abs(samples[end].toInt()) < threshold) end--
        if (end <= start) return samples
        return samples.copyOfRange(start, end + 1)
    }

    /** Peak-normalizes so the loudest sample hits roughly 90% of full scale. */
    fun normalize(samples: ShortArray, targetPeak: Double = 0.9): ShortArray {
        if (samples.isEmpty()) return samples
        var peak = 1
        for (s in samples) peak = max(peak, abs(s.toInt()))
        val target = (Short.MAX_VALUE * targetPeak)
        val gain = target / peak
        if (gain <= 1.02) return samples // already loud enough, don't amplify noise
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            val v = (samples[i] * gain).roundToInt()
            out[i] = v.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /** Down-samples the waveform to [buckets] peak values in 0..1, for the UI preview. */
    fun peaks(samples: ShortArray, buckets: Int = 64): FloatArray {
        if (samples.isEmpty()) return FloatArray(buckets)
        val out = FloatArray(buckets)
        val perBucket = max(1, samples.size / buckets)
        for (b in 0 until buckets) {
            val from = b * perBucket
            val to = min(samples.size, from + perBucket)
            var peak = 0
            for (i in from until to) peak = max(peak, abs(samples[i].toInt()))
            out[b] = (peak / 32768f).coerceIn(0f, 1f)
        }
        return out
    }
}
