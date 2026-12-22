package com.stuntitroll.app.model

import java.io.File

/**
 * One soundboard clip. Clips are plain 16-bit PCM .wav files on disk; this is
 * just the metadata the UI and the player need.
 */
data class Clip(
    val file: File,
    val name: String,
    val durationMs: Long,
    val peaks: FloatArray // small, normalized (0..1) waveform preview, one value per bucket
) {
    val id: String get() = file.name

    override fun equals(other: Any?): Boolean =
        other is Clip && other.file.absolutePath == file.absolutePath

    override fun hashCode(): Int = file.absolutePath.hashCode()
}
