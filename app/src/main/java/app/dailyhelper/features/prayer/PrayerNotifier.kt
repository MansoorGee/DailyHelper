package app.dailyhelper.features.prayer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.dailyhelper.R
import app.dailyhelper.ui.MainActivity
import java.text.DateFormat
import java.util.Date

/** Quiet notification while the phone is silenced, with a "Sound on now" button. */
object PrayerNotifier {
    const val ACTION_RESTORE_NOW = "app.dailyhelper.prayer.RESTORE_NOW"
    private const val CHANNEL = "prayer_silence"
    private const val ID = 2001

    /** Shows or updates the notification from the current silence reasons; hides it if there are none. */
    fun refresh(context: Context) {
        val reasons = RingerController.activeReasons(context)
        if (reasons.isEmpty()) { hide(context); return }
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_prayer), NotificationManager.IMPORTANCE_LOW),
        )
        val restore = PendingIntent.getBroadcast(
            context, 2002,
            Intent(context, PrayerAlarmReceiver::class.java).setAction(ACTION_RESTORE_NOW),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PendingIntent.getActivity(
            context, 2003, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val title: String
        val text: String
        if (reasons.containsKey(RingerController.REASON_PRAYER)) {
            val p = RingerController.activePrayer(context)?.let { PrayerScheduler.labelOf(context, it) } ?: ""
            val until = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(reasons.getValue(RingerController.REASON_PRAYER)))
            title = context.getString(R.string.notif_silent_title, p)
            text = context.getString(R.string.notif_silent_text, until)
        } else {
            title = context.getString(R.string.notif_mosque_title)
            text = context.getString(R.string.notif_mosque_text)
        }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_mosque)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, context.getString(R.string.notif_sound_on), restore)
            .build()
        try { NotificationManagerCompat.from(context).notify(ID, n) } catch (_: SecurityException) {}
    }

    fun hide(context: Context) = NotificationManagerCompat.from(context).cancel(ID)
}
