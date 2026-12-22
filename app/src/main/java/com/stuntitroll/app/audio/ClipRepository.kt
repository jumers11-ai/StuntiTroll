package com.stuntitroll.app.audio

import android.content.Context
import android.net.Uri
import com.stuntitroll.app.model.Clip
import com.stuntitroll.app.util.Prefs
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Where clips live on disk, and the add/rename/delete/reorder operations the
 * UI and the capture service both need. Clips are app-specific external
 * storage, no runtime storage permission required:
 * Android/data/com.stuntitroll.app/files/clips - the rough equivalent of the
 * original's %USERPROFILE%\Music\trollboard folder.
 */
class ClipRepository(private val context: Context) {

    private val prefs = Prefs(context)

    fun clipsDir(): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(base, "clips")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun listClips(): List<Clip> {
        val files = clipsDir().listFiles { f -> f.isFile && f.name.endsWith(".wav") }?.toList().orEmpty()
        val byName = files.associateBy { it.name }
        val order = prefs.clipOrderCsv.split(",").filter { it.isNotBlank() }
        val ordered = mutableListOf<File>()
        for (name in order) byName[name]?.let { ordered.add(it) }
        // Anything on disk that isn't in the saved order yet (new imports, or
        // the very first run) is appended, newest first.
        val remaining = files.filter { it.name !in order }.sortedByDescending { it.lastModified() }
        ordered.addAll(remaining)
        return ordered.mapNotNull { fileToClip(it) }
    }

    private fun fileToClip(file: File): Clip? = try {
        val wav = WavUtils.read(file)
        val durationMs = if (wav.sampleRate > 0) (wav.samples.size * 1000L) / wav.sampleRate else 0L
        Clip(
            file = file,
            name = file.nameWithoutExtension,
            durationMs = durationMs,
            peaks = WavUtils.peaks(wav.samples)
        )
    } catch (e: Exception) {
        null
    }

    /** Used by the capture service when the user taps "Clip now". */
    fun saveCapturedClip(samples: ShortArray, sampleRate: Int): Clip {
        var trimmed = WavUtils.trimSilence(samples)
        if (trimmed.isEmpty()) trimmed = samples
        val evened = WavUtils.normalize(trimmed)
        val name = "clip_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(clipsDir(), "$name.wav")
        WavUtils.write(file, evened, sampleRate)
        prependToOrder(file.name)
        return fileToClip(file)!!
    }

    /** Copies a user-picked .wav (from a SAF file picker) into the clips folder. */
    fun importClip(uri: Uri, displayName: String?): Clip? {
        val resolver = context.contentResolver
        val tempBytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val tempFile = File.createTempFile("import", ".wav", context.cacheDir)
        tempFile.writeBytes(tempBytes)
        return try {
            val wav = WavUtils.read(tempFile)
            val safeName = (displayName ?: "imported")
                .substringBeforeLast('.')
                .ifBlank { "imported" }
                .replace(Regex("[^A-Za-z0-9_\\- ]"), "_")
            var target = File(clipsDir(), "$safeName.wav")
            var i = 1
            while (target.exists()) {
                target = File(clipsDir(), "${safeName}_$i.wav")
                i++
            }
            WavUtils.write(target, wav.samples, wav.sampleRate)
            prependToOrder(target.name)
            fileToClip(target)
        } catch (e: Exception) {
            null
        } finally {
            tempFile.delete()
        }
    }

    fun rename(clip: Clip, newName: String): Clip? {
        val safeName = newName.ifBlank { clip.name }.replace(Regex("[^A-Za-z0-9_\\- ]"), "_")
        val target = File(clipsDir(), "$safeName.wav")
        if (target.exists() && target != clip.file) return null
        if (!clip.file.renameTo(target)) return null
        replaceInOrder(clip.file.name, target.name)
        return fileToClip(target)
    }

    fun delete(clip: Clip) {
        clip.file.delete()
        removeFromOrder(clip.file.name)
    }

    fun reorder(newOrderFileNames: List<String>) {
        prefs.clipOrderCsv = newOrderFileNames.joinToString(",")
    }

    private fun prependToOrder(fileName: String) {
        val current = prefs.clipOrderCsv.split(",").filter { it.isNotBlank() && it != fileName }
        prefs.clipOrderCsv = (listOf(fileName) + current).joinToString(",")
    }

    private fun removeFromOrder(fileName: String) {
        prefs.clipOrderCsv = prefs.clipOrderCsv.split(",").filter { it.isNotBlank() && it != fileName }
            .joinToString(",")
    }

    private fun replaceInOrder(oldName: String, newName: String) {
        prefs.clipOrderCsv = prefs.clipOrderCsv.split(",").map { if (it == oldName) newName else it }
            .joinToString(",")
    }
}
