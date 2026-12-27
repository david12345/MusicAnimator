package com.musicanimator.app.audio

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.musicanimator.app.MainActivity
import com.musicanimator.app.R

/** O Android exige um serviço em primeiro plano enquanto se captura o áudio de outras apps. */
class CaptureService : Service() {
    private var projection: MediaProjection? = null

    private val callback = object : MediaProjection.Callback() {
        override fun onStop() = stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Tem de estar em primeiro plano antes de pedir a MediaProjection.
        startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)

        val consent = intent?.consent()
        if (consent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        release()
        val granted = getSystemService(MediaProjectionManager::class.java)
            .getMediaProjection(Activity.RESULT_OK, consent)
        if (granted == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        granted.registerCallback(callback, Handler(Looper.getMainLooper()))
        projection = granted
        AudioEngine.start(SourceKind.PLAYBACK) { RecordSource.playback(granted) }
        return START_NOT_STICKY
    }

    /** Fechar a app nos recentes tem de terminar a captura. */
    override fun onTaskRemoved(rootIntent: Intent?) = stopSelf()

    override fun onDestroy() {
        if (AudioEngine.kind == SourceKind.PLAYBACK) AudioEngine.stop()
        release()
        super.onDestroy()
    }

    private fun release() {
        projection?.unregisterCallback(callback)
        projection?.stop()
        projection = null
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.capture_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_bars)
            .setContentTitle(getString(R.string.capture_notification))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    @Suppress("DEPRECATION")
    private fun Intent.consent(): Intent? =
        if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(EXTRA_CONSENT, Intent::class.java)
        else getParcelableExtra(EXTRA_CONSENT)

    companion object {
        private const val CHANNEL = "capture"
        private const val EXTRA_CONSENT = "consent"

        fun start(context: Context, consent: Intent) {
            context.startForegroundService(
                Intent(context, CaptureService::class.java).putExtra(EXTRA_CONSENT, consent)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CaptureService::class.java))
        }
    }
}
