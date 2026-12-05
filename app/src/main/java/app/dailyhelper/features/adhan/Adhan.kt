package app.dailyhelper.features.adhan

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.dailyhelper.R
import app.dailyhelper.core.Prefs
import app.dailyhelper.features.prayer.Prayer
import app.dailyhelper.features.prayer.PrayerLocation
import app.dailyhelper.features.prayer.PrayerScheduler
import app.dailyhelper.features.prayer.PrayerSilentFeature
import app.dailyhelper.features.prayer.PrayerTimesCalculator
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

/**
 * Adhan at prayer time and a reminder notification shortly before each prayer.
 * Both use the exact adhan times (not the silent-mode delay) and need the prayer feature switched on.
 */
object Adhan {
    const val PREF_ADHAN = "adhan_enabled"
    const val PREF_ADHAN_PRAYERS = "adhan_prayers"
    const val PREF_ADHAN_SOUND = "adhan_sound_uri"
    const val PREF_FAJR_SOUND = "adhan_fajr_sound_uri"
    const val PREF_ADHAN_VOLUME = "adhan_volume"
    const val PREF_ADHAN_LENGTH = "adhan_length"   // "0" = full, otherwise seconds
    const val PREF_REMINDER = "prayer_reminder_enabled"
    const val PREF_REMINDER_MINUTES = "prayer_reminder_minutes"
    const val PREF_REMINDER_PRAYERS = "prayer_reminder_prayers"

    private const val ACTION_ADHAN = "app.dailyhelper.adhan.PLAY"
    private const val ACTION_REMIND = "app.dailyhelper.adhan.REMIND"
    private const val EXTRA_PRAYER = "prayer"
    private const val EXTRA_TIME = "time"
    private const val CHANNEL_REMIND = "prayer_reminders"

    private val allKeys = Prayer.entries.map { it.name }.toSet()

    fun adhanOn(c: Context) = Prefs.get(c).getBoolean(PREF_ADHAN, false)
    fun reminderOn(c: Context) = Prefs.get(c).getBoolean(PREF_REMINDER, false)
    fun reminderMinutes(c: Context) = Prefs.intFromString(c, PREF_REMINDER_MINUTES, 10, 1..120)
    fun lengthSeconds(c: Context) = Prefs.get(c).getString(PREF_ADHAN_LENGTH, "0")?.toIntOrNull() ?: 0
    fun volume(c: Context) = Prefs.get(c).getInt(PREF_ADHAN_VOLUME, 80).coerceIn(0, 100)
    private fun adhanPrayers(c: Context) = Prefs.get(c).getStringSet(PREF_ADHAN_PRAYERS, allKeys) ?: allKeys
    private fun reminderPrayers(c: Context) = Prefs.get(c).getStringSet(PREF_REMINDER_PRAYERS, allKeys) ?: allKeys

    /** Sound for [prayer]: the Fajr sound if one is chosen, else the main adhan sound, else null (phone's alarm sound). */
    fun soundFor(c: Context, prayer: Prayer?): Uri? {
        val p = Prefs.get(c)
        val fajr = if (prayer == Prayer.FAJR) p.getString(PREF_FAJR_SOUND, null) else null
        return (fajr ?: p.getString(PREF_ADHAN_SOUND, null))?.let(Uri::parse)
    }

    /** The adhan that comes with the app (first 15 seconds of the Haram Makki adhan). */
    fun builtInUri(c: Context): Uri = Uri.parse("android.resource://${c.packageName}/${R.raw.adhan_default}")

    fun displayName(c: Context, uri: Uri?): String? = uri?.let {
        runCatching {
            c.contentResolver.query(it, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cur -> if (cur.moveToFirst()) cur.getString(0) else null }
        }.getOrNull() ?: it.lastPathSegment
    }

    private data class Event(val prayer: Prayer, val at: Long, val prayerTime: Long)

    private fun next(c: Context, now: Long, filter: Set<String>, offsetMs: Long): Event? {
        val loc = PrayerLocation.resolve(c)
        val today = LocalDate.now()
        for (d in 0L..2L) {
            val times = PrayerTimesCalculator.timesFor(c, today.plusDays(d), loc.lat, loc.lng)
            times.entries.filter { it.key.name in filter }
                .map { Event(it.key, it.value.time - offsetMs, it.value.time) }
                .firstOrNull { it.at > now }?.let { return it }
        }
        return null
    }

    private fun pending(c: Context, action: String, e: Event?): PendingIntent {
        val i = Intent(c, AdhanReceiver::class.java).setAction(action)
        if (e != null) i.putExtra(EXTRA_PRAYER, e.prayer.name).putExtra(EXTRA_TIME, e.prayerTime)
        val code = if (action == ACTION_ADHAN) 1005 else 1006
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun scheduleNext(c: Context) {
        cancel(c)
        if (!PrayerSilentFeature.isEnabled(c)) return
        val now = System.currentTimeMillis()
        if (adhanOn(c)) next(c, now, adhanPrayers(c), 0)?.let {
            PrayerScheduler.setExact(c, it.at, pending(c, ACTION_ADHAN, it))
        }
        if (reminderOn(c)) next(c, now, reminderPrayers(c), reminderMinutes(c) * 60_000L)?.let {
            PrayerScheduler.setExact(c, it.at, pending(c, ACTION_REMIND, it))
        }
    }

    fun cancel(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        am.cancel(pending(c, ACTION_ADHAN, null))
        am.cancel(pending(c, ACTION_REMIND, null))
    }

    /** Plays the adhan now (used by the alarm and by the "Test adhan" button). */
    fun play(c: Context, prayer: Prayer?) {
        val i = Intent(c, AdhanService::class.java).putExtra(EXTRA_PRAYER, prayer?.name)
        ContextCompat.startForegroundService(c, i)
    }

    private fun remind(c: Context, prayer: Prayer, time: Long) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REMIND, c.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_HIGH),
        )
        val name = PrayerScheduler.labelOf(c, prayer, java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
        val minutes = ((time - System.currentTimeMillis() + 30_000) / 60_000).toInt().coerceAtLeast(1)
        val n = NotificationCompat.Builder(c, CHANNEL_REMIND)
            .setSmallIcon(R.drawable.ic_mosque)
            .setContentTitle(c.getString(R.string.reminder_title, name, minutes))
            .setContentText(c.getString(R.string.reminder_text, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(time))))
            .setAutoCancel(true)
            .setTimeoutAfter(minutes * 60_000L + 60_000L)
            .build()
        try { NotificationManagerCompat.from(c).notify(4100 + prayer.ordinal, n) } catch (_: SecurityException) {}
    }

    class AdhanReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val prayer = intent.getStringExtra(EXTRA_PRAYER)?.let { runCatching { Prayer.valueOf(it) }.getOrNull() }
            if (prayer != null && PrayerSilentFeature.isEnabled(context)) {
                when (intent.action) {
                    ACTION_ADHAN -> if (adhanOn(context)) runCatching { play(context, prayer) }
                    ACTION_REMIND -> if (reminderOn(context)) remind(context, prayer, intent.getLongExtra(EXTRA_TIME, 0L))
                }
            }
            scheduleNext(context)
            runCatching { app.dailyhelper.features.widget.PrayerWidget.updateAll(context) }
        }
    }
}
