package app.dailyhelper.features.widget

import app.dailyhelper.features.prayer.PrayerScheduler
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import app.dailyhelper.R
import app.dailyhelper.features.prayer.Prayer
import app.dailyhelper.features.prayer.PrayerLocation
import app.dailyhelper.features.prayer.PrayerTimesCalculator
import app.dailyhelper.ui.MainActivity
import java.text.DateFormat
import java.time.LocalDate

/** Home screen widget: today's five times and a live countdown to the next prayer. */
class PrayerWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = updateAll(context)
    override fun onEnabled(context: Context) = updateAll(context)
    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(refreshIntent(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) updateAll(context)
    }

    companion object {
        private const val ACTION_REFRESH = "app.dailyhelper.widget.REFRESH"

        private val rowIds = mapOf(
            Prayer.FAJR to (R.id.w_fajr_name to R.id.w_fajr_time),
            Prayer.DHUHR to (R.id.w_dhuhr_name to R.id.w_dhuhr_time),
            Prayer.ASR to (R.id.w_asr_name to R.id.w_asr_time),
            Prayer.MAGHRIB to (R.id.w_maghrib_name to R.id.w_maghrib_time),
            Prayer.ISHA to (R.id.w_isha_name to R.id.w_isha_time),
        )

        private fun refreshIntent(context: Context) = PendingIntent.getBroadcast(
            context, 6001, Intent(context, PrayerWidget::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PrayerWidget::class.java))
            if (ids.isEmpty()) return

            val loc = PrayerLocation.resolve(context)
            val today = LocalDate.now()
            val times = PrayerTimesCalculator.timesFor(context, today, loc.lat, loc.lng)
            val now = System.currentTimeMillis()
            val todayNext = times.entries.firstOrNull { it.value.time > now }
            val next = todayNext
                ?: PrayerTimesCalculator.timesFor(context, today.plusDays(1), loc.lat, loc.lng).entries.first()
            val nextDate = if (todayNext != null) today else today.plusDays(1)
            val fmt = DateFormat.getTimeInstance(DateFormat.SHORT)

            val v = RemoteViews(context.packageName, R.layout.widget_prayer)
            v.setTextViewText(R.id.w_city, loc.label)
            v.setTextViewText(R.id.w_next, context.getString(R.string.widget_next, PrayerScheduler.labelOf(context, next.key, nextDate)))
            // Chronometer counts down by itself, so the widget needs no update every minute.
            v.setChronometer(R.id.w_countdown, SystemClock.elapsedRealtime() + (next.value.time - now), null, true)
            v.setChronometerCountDown(R.id.w_countdown, true)
            for ((p, t) in times) {
                val (nameId, timeId) = rowIds.getValue(p)
                v.setTextViewText(nameId, PrayerScheduler.labelOf(context, p, today))
                v.setTextViewText(timeId, fmt.format(t))
                val bold = p == next.key && times[p] == next.value
                val color = if (bold) 0xFFFFD54F.toInt() else 0xDDFFFFFF.toInt()
                v.setTextColor(nameId, color)
                v.setTextColor(timeId, color)
            }
            v.setOnClickPendingIntent(
                R.id.w_root,
                PendingIntent.getActivity(context, 6002, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
            manager.updateAppWidget(ids, v)

            // Refresh again just after the next prayer (and so also after midnight via Fajr).
            context.getSystemService(AlarmManager::class.java)
                .set(AlarmManager.RTC, next.value.time + 1_000, refreshIntent(context))
        }
    }
}
