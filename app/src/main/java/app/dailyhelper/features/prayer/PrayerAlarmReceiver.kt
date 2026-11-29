package app.dailyhelper.features.prayer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.dailyhelper.features.widget.PrayerWidget

class PrayerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        app.dailyhelper.core.RingerWorkService.dispatch(this, context, app.dailyhelper.core.RingerWorkService.TARGET_PRAYER, intent)

    companion object {
    fun handle(context: Context, intent: Intent) {
        when (intent.action) {
            PrayerScheduler.ACTION_START -> {
                if (PrayerSilentFeature.isEnabled(context)) {
                    val prayer = intent.getStringExtra(PrayerScheduler.EXTRA_PRAYER)
                        ?.let { runCatching { Prayer.valueOf(it) }.getOrNull() }
                    val endAt = intent.getLongExtra(PrayerScheduler.EXTRA_END_AT, 0L)
                    if (prayer != null && PrayerScheduler.isPrayerEnabled(context, prayer)) {
                        val minutes = if (endAt > System.currentTimeMillis()) {
                            ((endAt - System.currentTimeMillis()) / 60_000L).toInt().coerceAtLeast(1)
                        } else {
                            PrayerScheduler.prayerMinutes(context, prayer)
                        }
                        PrayerSilentFeature.startSilence(context, prayer, minutes)
                    }
                }
                PrayerScheduler.scheduleNext(context)
                PrayerWidget.updateAll(context)
            }
            PrayerScheduler.ACTION_END -> PrayerSilentFeature.endSilence(context)
            PrayerNotifier.ACTION_RESTORE_NOW -> PrayerSilentFeature.soundOnNow(context)
        }
    }
}
}
