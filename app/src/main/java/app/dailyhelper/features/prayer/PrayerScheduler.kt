package app.dailyhelper.features.prayer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import app.dailyhelper.core.Prefs
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/**
 * Keeps two alarms: the next silence start, and (while silent) the end of silence.
 * Each time one fires, the next one is computed again from fresh prayer times.
 */
object PrayerScheduler {
    const val ACTION_START = "app.dailyhelper.prayer.START"
    const val ACTION_END = "app.dailyhelper.prayer.END"
    const val EXTRA_PRAYER = "prayer"
    const val EXTRA_END_AT = "end_at"

    const val PREF_DURATION = "prayer_silent_minutes"         // default minutes for every prayer
    const val PREF_DELAY = "prayer_start_delay_minutes"
    const val PREF_MODE = "prayer_ringer_mode"                // "silent" or "vibrate"
    const val PREF_JUMUAH = "prayer_jumuah"
    const val PREF_JUMUAH_MINUTES = "prayer_jumuah_minutes"
    const val PREF_JUMUAH_EARLY = "prayer_jumuah_early_minutes"
    const val PREF_TARAWEEH = "ramadan_taraweeh"
    const val PREF_TARAWEEH_MINUTES = "ramadan_taraweeh_minutes"

    fun perPrayerKey(p: Prayer) = p.prefKey + "_minutes"

    /** Name to show for [p] on [date]: "Jumu'ah" for Friday's Dhuhr when Jumu'ah mode is on. */
    fun labelOf(c: Context, p: Prayer, date: LocalDate = LocalDate.now()): String =
        if (p == Prayer.DHUHR && date.dayOfWeek == DayOfWeek.FRIDAY && jumuahOn(c)) c.getString(app.dailyhelper.R.string.jumuah)
        else c.getString(p.labelRes)

    fun defaultMinutes(c: Context) = Prefs.intFromString(c, PREF_DURATION, 20, 1..240)
    fun delayMinutes(c: Context) = Prefs.intFromString(c, PREF_DELAY, 0, 0..60)
    fun wantVibrate(c: Context) = Prefs.get(c).getString(PREF_MODE, "silent") == "vibrate"
    fun isPrayerEnabled(c: Context, p: Prayer) = Prefs.get(c).getBoolean(p.prefKey, true)
    fun prayerMinutes(c: Context, p: Prayer) = Prefs.intFromString(c, perPrayerKey(p), defaultMinutes(c), 1..240)
    fun jumuahOn(c: Context) = Prefs.get(c).getBoolean(PREF_JUMUAH, true)
    fun jumuahMinutes(c: Context) = Prefs.intFromString(c, PREF_JUMUAH_MINUTES, 60, 1..240)
    fun jumuahEarly(c: Context) = Prefs.intFromString(c, PREF_JUMUAH_EARLY, 0, 0..120)
    fun taraweehOn(c: Context) = Prefs.get(c).getBoolean(PREF_TARAWEEH, true)
    fun taraweehMinutes(c: Context) = Prefs.intFromString(c, PREF_TARAWEEH_MINUTES, 60, 0..240)

    /** One planned silence: when it starts and how long it lasts, with the reason shown to the user. */
    data class Slot(val prayer: Prayer, val startAt: Long, val minutes: Int, val isJumuah: Boolean, val withTaraweeh: Boolean) {
        val endAt get() = startAt + minutes * 60_000L
    }

    fun slotsFor(context: Context, date: LocalDate): List<Slot> {
        val loc = PrayerLocation.resolve(context)
        val times = PrayerTimesCalculator.timesFor(context, date, loc.lat, loc.lng)
        val delayMs = delayMinutes(context) * 60_000L
        val friday = date.dayOfWeek == DayOfWeek.FRIDAY && jumuahOn(context)
        val ramadan = PrayerTimesCalculator.isRamadan(date)
        return times.filterKeys { isPrayerEnabled(context, it) }.map { (p, t) ->
            when {
                p == Prayer.DHUHR && friday ->
                    Slot(p, t.time - jumuahEarly(context) * 60_000L, jumuahMinutes(context) + jumuahEarly(context), true, false)
                p == Prayer.ISHA && ramadan && taraweehOn(context) ->
                    Slot(p, t.time + delayMs, prayerMinutes(context, p) + taraweehMinutes(context), false, true)
                else -> Slot(p, t.time + delayMs, prayerMinutes(context, p), false, false)
            }
        }
    }

    /** Next enabled silence whose start is after [now]. */
    fun nextUpcoming(context: Context, now: Long = System.currentTimeMillis()): Slot? {
        val today = LocalDate.now(ZoneId.systemDefault())
        for (offset in 0L..2L) {
            slotsFor(context, today.plusDays(offset)).firstOrNull { it.startAt > now }?.let { return it }
        }
        return null
    }

    fun todayTimes(context: Context): Map<Prayer, Date> {
        val loc = PrayerLocation.resolve(context)
        return PrayerTimesCalculator.timesFor(context, LocalDate.now(), loc.lat, loc.lng)
    }

    fun scheduleNext(context: Context) {
        cancel(context, ACTION_START)
        if (!PrayerSilentFeature.isEnabled(context)) return
        val next = nextUpcoming(context) ?: return
        setAlarm(context, ACTION_START, next.startAt) {
            putExtra(EXTRA_PRAYER, next.prayer.name)
            putExtra(EXTRA_END_AT, next.endAt)
        }
    }

    fun scheduleEnd(context: Context, at: Long) = setAlarm(context, ACTION_END, at) {}

    fun cancelAll(context: Context) {
        cancel(context, ACTION_START)
        cancel(context, ACTION_END)
    }

    private fun pending(context: Context, action: String, extras: Intent.() -> Unit): PendingIntent {
        val intent = Intent(context, PrayerAlarmReceiver::class.java).setAction(action).apply(extras)
        val code = if (action == ACTION_START) 1001 else 1002
        return PendingIntent.getBroadcast(
            context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun setAlarm(context: Context, action: String, at: Long, extras: Intent.() -> Unit) =
        setExact(context, at, pending(context, action, extras))

    fun setExact(context: Context, at: Long, pi: PendingIntent) {
        val am = context.getSystemService(AlarmManager::class.java)
        if (canExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun cancel(context: Context, action: String) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context, action) {})
    }

    fun canExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
}
