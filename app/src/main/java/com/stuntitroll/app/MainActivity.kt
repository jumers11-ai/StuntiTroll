package com.stuntitroll.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.stuntitroll.app.audio.ClipPlayer
import com.stuntitroll.app.audio.ClipRepository
import com.stuntitroll.app.model.Clip
import com.stuntitroll.app.service.StuntiTrollService
import com.stuntitroll.app.ui.AppRoot
import com.stuntitroll.app.ui.theme.StuntiTrollTheme
import com.stuntitroll.app.util.Prefs
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf

class MainActivity : ComponentActivity() {

    private lateinit var repo: ClipRepository
    private lateinit var prefs: Prefs
    private val previewPlayer = ClipPlayer()

    private val clips = mutableStateListOf<Clip>()
    private val overlayPermissionGranted = mutableStateOf(false)
    private val capturePermissionGranted = mutableStateOf(false)

    private val recordAudioLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) launchProjectionRequest() }

    private val notificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* no-op either way; the service still posts a low-importance notice */ }

    private val overlaySettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshPermissionFlags() }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            capturePermissionGranted.value = true
            startCaptureService(result.resultCode, result.data!!)
        }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val displayName = queryDisplayName(uri)
            repo.importClip(uri, displayName)
            refreshClips()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = ClipRepository(this)
        prefs = Prefs(this)

        StuntiTrollService.listener = { refreshClips() }
        requestNotificationPermission()

        setContent {
            StuntiTrollTheme {
                AppRoot(
                    prefs = prefs,
                    clips = clips,
                    overlayPermissionGranted = overlayPermissionGranted.value,
                    capturePermissionGranted = capturePermissionGranted.value,
                    onConsentAccepted = { prefs.consentAccepted = true },
                    onRequestRecordAudio = { requestRecordAudioThenProjection() },
                    onRequestOverlayPermission = { requestOverlayPermission() },
                    onRequestNotificationPermission = { requestNotificationPermission() },
                    onImportWav = { importLauncher.launch(arrayOf("audio/x-wav", "audio/wav", "audio/*")) },
                    onRenameClip = { clip, name -> repo.rename(clip, name); refreshClips() },
                    onDeleteClip = { clip -> repo.delete(clip); refreshClips() },
                    onReorder = { ordered -> repo.reorder(ordered.map { it.file.name }); refreshClips() },
                    onPlayClip = { clip -> previewPlayer.play(clip) },
                    onClipNow = { serviceAction(StuntiTrollService.ACTION_CLIP_NOW) },
                    onRandom = { serviceAction(StuntiTrollService.ACTION_RANDOM) },
                    onStopPlayback = { serviceAction(StuntiTrollService.ACTION_STOP_PLAYBACK) },
                    onOverlayToggled = { enabled ->
                        prefs.overlayEnabled = enabled
                        serviceAction(if (enabled) StuntiTrollService.ACTION_SHOW_OVERLAY else StuntiTrollService.ACTION_HIDE_OVERLAY)
                    },
                    onVaryToggled = { prefs.varyEnabled = it },
                    onBufferSecondsChanged = { prefs.bufferSeconds = it }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshClips()
        refreshPermissionFlags()
        previewPlayer.varyEnabled = prefs.varyEnabled
    }

    override fun onDestroy() {
        super.onDestroy()
        previewPlayer.release()
    }

    private fun refreshClips() {
        clips.clear()
        clips.addAll(repo.listClips())
    }

    private fun refreshPermissionFlags() {
        val overlayCtl = com.stuntitroll.app.overlay.OverlayController(this)
        overlayPermissionGranted.value = overlayCtl.hasPermission()
    }

    private fun requestRecordAudioThenProjection() {
        val hasRecordAudio = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasRecordAudio) {
            launchProjectionRequest()
        } else {
            recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun launchProjectionRequest() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    private fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlaySettingsLauncher.launch(intent)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun startCaptureService(resultCode: Int, data: Intent) {
        val intent = Intent(this, StuntiTrollService::class.java)
            .setAction(StuntiTrollService.ACTION_START)
            .putExtra(StuntiTrollService.EXTRA_RESULT_CODE, resultCode)
            .putExtra(StuntiTrollService.EXTRA_RESULT_DATA, data)
            .putExtra(StuntiTrollService.EXTRA_WANT_OVERLAY, prefs.overlayEnabled)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun serviceAction(action: String) {
        ContextCompat.startForegroundService(
            this,
            Intent(this, StuntiTrollService::class.java).setAction(action)
        )
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    } catch (e: Exception) {
        null
    }
}
