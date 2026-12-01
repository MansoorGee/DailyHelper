package app.dailyhelper.features.prayer

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.dailyhelper.R
import app.dailyhelper.core.Prefs
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

/** Suhoor (before Fajr) and iftar (before Maghrib) reminders, only during Ramadan. */
object RamadanReminders {
    const val PREF_SUHOOR = "ramadan_suhoor"
    const val PREF_SUHOOR_MINUTES = "ramadan_suhoor_minutes"
    const val PREF_IFTAR = "ramadan_iftar"
    const val PREF_IFTAR_MINUTES = "ramadan_iftar_minutes"
    private const val ACTION = "app.dailyhelper.ramadan.REMIND"
    private const val EXTRA_KIND = "kind"
    private const val EXTRA_TIME = "time"
    private const val CHANNEL = "ramadan_reminders"

    private fun suhoorOn(c: Context) = Prefs.get(c).getBoolean(PREF_SUHOOR, true)
    private fun iftarOn(c: Context) = Prefs.get(c).getBoolean(PREF_IFTAR, true)
    private fun suhoorMin(c: Context) = Prefs.intFromString(c, PREF_SUHOOR_MINUTES, 45, 0..180)
    private fun iftarMin(c: Context) = Prefs.intFromString(c, PREF_IFTAR_MINUTES, 10, 0..120)

    private data class Reminder(val kind: String, val at: Long, val prayerTime: Long)

    private fun next(context: Context, now: Long): Reminder? {
        val loc = PrayerLocation.resolve(context)
        val today = LocalDate.now()
        for (offset in 0L..40L) {   // look ahead so the first reminder of Ramadan is found
            val d = today.plusDays(offset)
            if (!PrayerTimesCalculator.isRamadan(d)) continue
            val t = PrayerTimesCalculator.timesFor(context, d, loc.lat, loc.lng)
            val list = buildList {
                if (suhoorOn(context)) t[Prayer.FAJR]?.let { add(Reminder("suhoor", it.time - suhoorMin(context) * 60_000L, it.time)) }
                if (iftarOn(context)) t[Prayer.MAGHRIB]?.let { add(Reminder("iftar", it.time - iftarMin(context) * 60_000L, it.time)) }
            }.sortedBy { it.at }
            list.firstOrNull { it.at > now }?.let { return it }
        }
        return null
    }

    private fun pending(context: Context, r: Reminder?): PendingIntent {
        val i = Intent(context, RamadanReceiver::class.java).setAction(ACTION)
        if (r != null) i.putExtra(EXTRA_KIND, r.kind).putExtra(EXTRA_TIME, r.prayerTime)
        return PendingIntent.getBroadcast(context, 1003, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun scheduleNext(context: Context) {
        cancel(context)
        if (!PrayerSilentFeature.isEnabled(context)) return
        val r = next(context, System.currentTimeMillis()) ?: return
        PrayerScheduler.setExact(context, r.at, pending(context, r))
    }

    fun cancel(context: Context) = context.getSystemService(AlarmManager::class.java).cancel(pending(context, null))

    class RamadanReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val kind = intent.getStringExtra(EXTRA_KIND)
            val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(intent.getLongExtra(EXTRA_TIME, 0L)))
            if (kind != null && PrayerSilentFeature.isEnabled(context)) {
                val nm = context.getSystemService(NotificationManager::class.java)
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, context.getString(R.string.channel_ramadan), NotificationManager.IMPORTANCE_HIGH),
                )
                val title = context.getString(if (kind == "suhoor") R.string.suhoor_title else R.string.iftar_title)
                val text = context.getString(if (kind == "suhoor") R.string.suhoor_text else R.string.iftar_text, time)
                val n = NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_mosque)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setAutoCancel(true)
                    .build()
                try { NotificationManagerCompat.from(context).notify(if (kind == "suhoor") 4001 else 4002, n) } catch (_: SecurityException) {}
            }
            scheduleNext(context)
        }
    }
}
