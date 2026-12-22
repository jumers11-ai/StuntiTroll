package com.stuntitroll.app.audio

import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import com.stuntitroll.app.model.Clip
import kotlin.random.Random

/**
 * Plays clips out loud through the device speaker/earpiece (whatever the
 * current audio route is). There is no non-root way to feed this into
 * another app's microphone input, so - unlike the Windows original with its
 * virtual-cable routing - this relies on the phone's own mic picking the
 * sound back up acoustically during a call, same idea as holding a Bluetooth
 * speaker up to a mic.
 *
 * "Vary" mimics the original's per-play speed/tone/loudness jitter using
 * SoundPool's playback-rate control (which shifts pitch along with speed,
 * the same trade-off the desktop version makes).
 */
class ClipPlayer {

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val soundIds = mutableMapOf<String, Int>()
    private val pendingPlay = mutableMapOf<Int, Boolean>()
    private var activeStreamId: Int = 0
    var varyEnabled: Boolean = true

    init {
        soundPool.setOnLoadCompleteListener { pool, sampleId, status ->
            if (status == 0 && pendingPlay.remove(sampleId) == true) {
                playLoadedSample(pool, sampleId)
            }
        }
    }

    fun play(clip: Clip) {
        val cached = soundIds[clip.file.absolutePath]
        if (cached != null) {
            playLoadedSample(soundPool, cached)
            return
        }
        val id = soundPool.load(clip.file.absolutePath, 1)
        soundIds[clip.file.absolutePath] = id
        pendingPlay[id] = true
    }

    fun playRandom(clips: List<Clip>) {
        if (clips.isEmpty()) return
        play(clips[Random.nextInt(clips.size)])
    }

    fun stop() {
        if (activeStreamId != 0) {
            soundPool.stop(activeStreamId)
            activeStreamId = 0
        }
    }

    fun release() {
        soundPool.release()
        soundIds.clear()
        pendingPlay.clear()
    }

    private fun playLoadedSample(pool: SoundPool, sampleId: Int) {
        val rate = if (varyEnabled) 0.92f + Random.nextFloat() * 0.16f else 1.0f // ~0.92x-1.08x
        val volume = if (varyEnabled) 0.85f + Random.nextFloat() * 0.15f else 1.0f
        activeStreamId = pool.play(sampleId, volume, volume, 1, 0, rate)
    }
}
