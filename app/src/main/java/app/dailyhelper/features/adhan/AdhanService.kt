package app.dailyhelper.features.adhan

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.dailyhelper.R
import app.dailyhelper.features.prayer.Prayer

/** Plays the adhan once through the alarm stream (so it is heard even in silent mode), with a Stop button. */
class AdhanService : Service() {
    companion object {
        private const val CHANNEL = "adhan_playing"
        private const val ID = 4200
        private const val ACTION_STOP = "app.dailyhelper.adhan.STOP"
        const val KEY_LAST = "adhan_last_play"        // "startedAt|prayer|blockedRepeats"
        private const val REPEAT_WINDOW_MS = 15 * 60_000L

        /** Last real adhan: [startedAt, prayer ordinal, repeat starts that were blocked]. */
        fun lastPlay(c: android.content.Context): Triple<Long, Prayer, Int>? {
            val parts = app.dailyhelper.core.Prefs.get(c).getString(KEY_LAST, null)?.split("|") ?: return null
            if (parts.size != 3) return null
            val at = parts[0].toLongOrNull() ?: return null
            val prayer = runCatching { Prayer.valueOf(parts[1]) }.getOrNull() ?: return null
            return Triple(at, prayer, parts[2].toIntOrNull() ?: 0)
        }
    }

    private var player: MediaPlayer? = null
    private val handler by lazy { android.os.Handler(mainLooper) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopAll(); return START_NOT_STICKY }
        val prayer = intent?.getStringExtra("prayer")?.let { runCatching { Prayer.valueOf(it) }.getOrNull() }

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_adhan), NotificationManager.IMPORTANCE_LOW),
        )
        val stop = PendingIntent.getService(
            this, 4201, Intent(this, AdhanService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val title = prayer?.let { getString(R.string.adhan_playing, app.dailyhelper.features.prayer.PrayerScheduler.labelOf(this, it)) } ?: getString(R.string.adhan_test_playing)
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mosque)
            .setContentTitle(title)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, getString(R.string.stop), stop)
            .setDeleteIntent(stop)
            .build()
        try {
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            ServiceCompat.startForeground(this, ID, n, type)
        } catch (e: Exception) {
            Log.w("Adhan", "startForeground failed", e)
        }

        // Never start the same prayer's adhan again while it plays or just after it started.
        // A second start (e.g. the phone delivering the alarm twice) used to restart it from the beginning.
        if (prayer != null) {
            val now = System.currentTimeMillis()
            val last = lastPlay(this)
            if (last != null && last.second == prayer && now - last.first in 0 until REPEAT_WINDOW_MS) {
                Log.i("Adhan", "Ignoring repeat start for $prayer")
                app.dailyhelper.core.Prefs.get(this).edit()
                    .putString(KEY_LAST, "${last.first}|${prayer.name}|${last.third + 1}").apply()
                if (player == null) stopAll()
                return START_NOT_STICKY
            }
            app.dailyhelper.core.Prefs.get(this).edit().putString(KEY_LAST, "$now|${prayer.name}|0").commit()
        }

        handler.removeCallbacksAndMessages(null)
        player?.release()
        val uri = Adhan.soundFor(this, prayer) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val vol = Adhan.volume(this) / 100f
        player = try {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                setDataSource(this@AdhanService, uri)
                setVolume(vol, vol)
                isLooping = false
                setOnCompletionListener { stopAll() }
                setOnErrorListener { _, _, _ -> stopAll(); true }
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.w("Adhan", "Could not play $uri", e)
            stopAll()
            null
        }
        // Play only the chosen number of seconds, fading out over the last 3 seconds.
        // Safety: never play longer than 6 minutes (e.g. a looping default alarm sound).
        val limit = Adhan.lengthSeconds(this)
        if (limit > 0) {
            val fadeStart = ((limit - 3).coerceAtLeast(0)) * 1000L
            val steps = 15
            for (i in 1..steps) {
                handler.postDelayed({
                    val v = vol * (1f - i / steps.toFloat())
                    runCatching { player?.setVolume(v, v) }
                }, fadeStart + i * (3000L / steps))
            }
            handler.postDelayed({ stopAll() }, limit * 1000L + 200)
        }
        handler.postDelayed({ stopAll() }, 6 * 60_000L)
        return START_NOT_STICKY
    }

    private fun stopAll() {
        handler.removeCallbacksAndMessages(null)
        runCatching { player?.stop() }
        player?.release()
        player = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }
}
