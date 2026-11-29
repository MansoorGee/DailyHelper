package app.dailyhelper.features.callrecording

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.dailyhelper.R

/** Fallback recorder used when the accessibility helper is off (works on Android 8-9, maybe more). */
class CallRecordingService : Service() {
    companion object {
        const val EXTRA_INCOMING = "incoming"
        const val EXTRA_NUMBER = "number"
        private const val CHANNEL = "call_recording"
        private const val ID = 3001
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_calls), NotificationManager.IMPORTANCE_LOW),
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_call_record)
            .setContentTitle(getString(R.string.notif_recording))
            .setOngoing(true)
            .setSilent(true)
            .build()
        try {
            val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            ServiceCompat.startForeground(this, ID, n, type)
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        val ok = CallRecorder.startRecording(
            this,
            intent?.getBooleanExtra(EXTRA_INCOMING, false) ?: false,
            intent?.getStringExtra(EXTRA_NUMBER),
        )
        if (!ok) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        CallRecorder.stopRecording(this, CallTracker.number)
        super.onDestroy()
    }
}
