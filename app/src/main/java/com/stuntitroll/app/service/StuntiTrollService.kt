package com.stuntitroll.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.stuntitroll.app.MainActivity
import com.stuntitroll.app.R
import com.stuntitroll.app.audio.CaptureEngine
import com.stuntitroll.app.audio.ClipPlayer
import com.stuntitroll.app.audio.ClipRepository
import com.stuntitroll.app.model.Clip
import com.stuntitroll.app.overlay.OverlayController
import com.stuntitroll.app.util.Prefs

/**
 * One foreground service that owns everything that needs to keep running
 * while the app isn't on screen: the playback-capture ring buffer, the
 * floating overlay, and clip playback. Keeping it to a single service means
 * a single ongoing notification instead of several.
 */
class StuntiTrollService : Service() {

    private lateinit var repo: ClipRepository
    private lateinit var player: ClipPlayer
    private lateinit var overlay: OverlayController
    private lateinit var prefs: Prefs

    private var captureEngine: CaptureEngine? = null
    private var mediaProjection: MediaProjection? = null

    override fun onCreate() {
        super.onCreate()
        repo = ClipRepository(this)
        player = ClipPlayer()
        overlay = OverlayController(this)
        prefs = Prefs(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_STOP -> {
                stopEverything()
                return START_NOT_STICKY
            }
            ACTION_CLIP_NOW -> doClipNow()
            ACTION_RANDOM -> player.playRandom(repo.listClips())
            ACTION_STOP_PLAYBACK -> player.stop()
            ACTION_SHOW_OVERLAY -> showOverlay()
            ACTION_HIDE_OVERLAY -> overlay.hide()
            else -> { /* re-delivered after process death with no action: just keep the notification */ }
        }
        return START_STICKY
    }

    private fun handleStart(intent: Intent) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
        startForeground(NOTIF_ID, buildNotification(), type)

        player.varyEnabled = prefs.varyEnabled

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData: Intent? = intent.getParcelableExtra(EXTRA_RESULT_DATA)
        if (resultCode != 0 && resultData != null && captureEngine?.isRunning != true) {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val projection = mpm.getMediaProjection(resultCode, resultData)
            mediaProjection = projection
            val engine = CaptureEngine(maxSeconds = prefs.bufferSeconds.coerceAtLeast(2))
            engine.start(projection) { captureEngine = null }
            captureEngine = engine
        }

        if (intent.getBooleanExtra(EXTRA_WANT_OVERLAY, false) && prefs.overlayEnabled) {
            showOverlay()
        }
    }

    private fun showOverlay() {
        if (overlay.isShowing() || !overlay.hasPermission()) return
        overlay.show(
            clips = repo.listClips(),
            onClip = OverlayController.Listener { clip -> player.play(clip) },
            onClipNow = { doClipNow() },
            onRandom = { player.playRandom(repo.listClips()) },
            onStop = { player.stop() }
        )
    }

    private fun doClipNow() {
        val engine = captureEngine ?: return
        val samples = engine.snapshotLastSeconds(prefs.bufferSeconds)
        if (samples.isEmpty()) return
        val clip = repo.saveCapturedClip(samples, engine.sampleRate())
        listener?.invoke(clip)
    }

    private fun stopEverything() {
        captureEngine?.stop()
        captureEngine = null
        mediaProjection?.stop()
        mediaProjection = null
        overlay.hide()
        player.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopEverything()
        player.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val channel = android.app.NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            android.app.NotificationManager.IMPORTANCE_LOW
        )
        NotificationManagerCompat.from(this).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun actionIntent(action: String): PendingIntent {
            val i = Intent(this, StuntiTrollService::class.java).setAction(action)
            return PendingIntent.getService(
                this, action.hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(R.drawable.ic_launcher_foreground, getString(R.string.notif_action_clip), actionIntent(ACTION_CLIP_NOW))
            .addAction(R.drawable.ic_launcher_foreground, getString(R.string.notif_action_random), actionIntent(ACTION_RANDOM))
            .addAction(R.drawable.ic_launcher_foreground, getString(R.string.notif_action_stop), actionIntent(ACTION_STOP_PLAYBACK))
            .build()
    }

    companion object {
        const val ACTION_START = "com.stuntitroll.app.action.START"
        const val ACTION_STOP = "com.stuntitroll.app.action.STOP"
        const val ACTION_CLIP_NOW = "com.stuntitroll.app.action.CLIP_NOW"
        const val ACTION_RANDOM = "com.stuntitroll.app.action.RANDOM"
        const val ACTION_STOP_PLAYBACK = "com.stuntitroll.app.action.STOP_PLAYBACK"
        const val ACTION_SHOW_OVERLAY = "com.stuntitroll.app.action.SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.stuntitroll.app.action.HIDE_OVERLAY"

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_WANT_OVERLAY = "want_overlay"

        private const val NOTIF_ID = 1
        private const val CHANNEL_ID = "stuntitroll_service"

        /** Lets the UI refresh its clip list right after a "clip now" capture. */
        @Volatile var listener: ((Clip) -> Unit)? = null
    }
}
