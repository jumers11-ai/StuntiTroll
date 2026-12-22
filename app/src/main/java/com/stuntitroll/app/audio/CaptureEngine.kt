package com.stuntitroll.app.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.util.Log

/**
 * Keeps a rolling buffer of "what you hear" using Android's public Audio
 * Playback Capture API (minSdk 29), the closest non-root equivalent of the
 * WASAPI loopback capture the Windows original uses.
 *
 * Important platform limit, not an app choice: Android deliberately refuses
 * to let AudioPlaybackCaptureConfiguration capture audio tagged
 * USAGE_VOICE_COMMUNICATION - i.e. phone calls and VOIP voice chat, which is
 * exactly the category a Discord voice call's incoming audio normally falls
 * into. That carve-out exists specifically to stop apps from recording calls
 * without the other party's knowledge, and there is no non-root way around
 * it. This class still captures whatever IS capturable (music, game audio,
 * and some apps' voice/video playback that isn't marked as a call), but
 * whether a given call's audio is includable depends on how that app tags
 * its stream, not on anything configurable here.
 */
class CaptureEngine(
    private val sampleRate: Int = 48000,
    maxSeconds: Int = 30
) {
    private val capacity = sampleRate * maxSeconds
    private val ring = ShortArray(capacity)
    private var writePos = 0
    private var filled = false
    private val lock = Any()

    private var audioRecord: AudioRecord? = null
    private var captureThread: Thread? = null
    @Volatile private var running = false
    private var projectionCallback: MediaProjection.Callback? = null

    val isRunning: Boolean get() = running

    @SuppressLint("MissingPermission") // RECORD_AUDIO is checked by the caller before start()
    fun start(mediaProjection: MediaProjection, onStopped: () -> Unit) {
        if (running) return

        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                stop()
                onStopped()
            }
        }
        mediaProjection.registerCallback(callback, null)
        projectionCallback = callback

        val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .addMatchingUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .build()

        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val record = try {
            AudioRecord.Builder()
                .setAudioFormat(format)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .setBufferSizeInBytes(minBuf * 4)
                .build()
        } catch (e: UnsupportedOperationException) {
            Log.w(TAG, "Playback capture unavailable on this device/OS version", e)
            null
        }

        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            Log.w(TAG, "AudioRecord failed to initialize for playback capture")
            return
        }

        audioRecord = record
        running = true
        record.startRecording()

        captureThread = Thread({
            val chunk = ShortArray(2048)
            while (running) {
                val n = record.read(chunk, 0, chunk.size)
                if (n > 0) writeToRing(chunk, n)
            }
        }, "stuntitroll-capture").apply { start() }
    }

    fun stop() {
        running = false
        captureThread?.let { t ->
            try { t.join(500) } catch (_: InterruptedException) {}
        }
        captureThread = null
        try {
            audioRecord?.stop()
        } catch (_: IllegalStateException) {
        }
        audioRecord?.release()
        audioRecord = null
    }

    private fun writeToRing(data: ShortArray, len: Int) {
        synchronized(lock) {
            for (i in 0 until len) {
                ring[writePos] = data[i]
                writePos = (writePos + 1) % capacity
                if (writePos == 0) filled = true
            }
        }
    }

    /** Copies out the last [seconds] (clamped to what's buffered), oldest-first. */
    fun snapshotLastSeconds(seconds: Int): ShortArray {
        synchronized(lock) {
            val available = if (filled) capacity else writePos
            val wanted = (seconds * sampleRate).coerceAtMost(available)
            if (wanted <= 0) return ShortArray(0)
            val out = ShortArray(wanted)
            val start = (writePos - wanted + capacity) % capacity
            for (i in 0 until wanted) {
                out[i] = ring[(start + i) % capacity]
            }
            return out
        }
    }

    fun sampleRate(): Int = sampleRate

    companion object {
        private const val TAG = "CaptureEngine"
    }
}
