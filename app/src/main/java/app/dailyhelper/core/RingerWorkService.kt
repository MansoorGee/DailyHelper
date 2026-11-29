package app.dailyhelper.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.dailyhelper.R
import app.dailyhelper.features.mosque.MosqueSilentFeature
import app.dailyhelper.features.prayer.PrayerAlarmReceiver

/**
 * Samsung (and some other phones) quietly ignore ringer and Do Not Disturb changes made by an app
 * that is only running in the background. So alarm and geofence work runs inside a short
 * foreground service, which counts as the app being active, for the few seconds it takes.
 */
class RingerWorkService : Service() {
    companion object {
        private const val TAG = "RingerWork"
        private const val EXTRA_WORK = "work"
        private const val EXTRA_TARGET = "target"
        const val TARGET_PRAYER = "prayer"
        const val TARGET_MOSQUE = "mosque"
        private const val CHANNEL = "ringer_work"
        private const val ID = 2009

        /** From a receiver: run [work] in the foreground service, or right here if Android refuses. */
        fun dispatch(receiver: BroadcastReceiver, context: Context, target: String, work: Intent) {
            val app = context.applicationContext
            val svc = Intent(app, RingerWorkService::class.java)
                .putExtra(EXTRA_WORK, work)
                .putExtra(EXTRA_TARGET, target)
            try {
                androidx.core.content.ContextCompat.startForegroundService(app, svc)
            } catch (e: Exception) {
                Log.w(TAG, "Foreground service not allowed, running in background", e)
                val pending = receiver.goAsync()
                Thread { try { run(app, target, work) } finally { pending.finish() } }.start()
            }
        }

        private fun run(context: Context, target: String, work: Intent) {
            when (target) {
                TARGET_PRAYER -> PrayerAlarmReceiver.handle(context, work)
                TARGET_MOSQUE -> MosqueSilentFeature.handleGeofence(context, work)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_ringer_work), NotificationManager.IMPORTANCE_MIN),
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mosque)
            .setContentTitle(getString(R.string.ringer_work_title))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .build()
        try {
            val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else 0
            ServiceCompat.startForeground(this, ID, n, type)
        } catch (e: Exception) {
            Log.w(TAG, "startForeground failed", e)
        }
        @Suppress("DEPRECATION")
        val work = intent?.getParcelableExtra<Intent>(EXTRA_WORK)
        val target = intent?.getStringExtra(EXTRA_TARGET)
        Thread {
            try {
                if (work != null && target != null) run(applicationContext, target, work)
            } catch (e: Exception) {
                Log.e(TAG, "Work failed", e)
            } finally {
                stopSelf(startId)
            }
        }.start()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) { stopSelf(startId) } // shortService time limit (3 minutes)
}
