package app.dailyhelper.features.prayer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.dailyhelper.R
import app.dailyhelper.core.BatteryAccess
import app.dailyhelper.core.Feature
import app.dailyhelper.core.SpecialAccess
import app.dailyhelper.features.widget.PrayerWidget
import java.text.DateFormat
import java.util.Date

object PrayerSilentFeature : Feature {
    override val key = "feature_prayer_silent"
    override val titleRes = R.string.feature_prayer_title
    override val descriptionRes = R.string.feature_prayer_desc
    override val iconRes = R.drawable.ic_mosque
    override val settingsActivity = PrayerSettingsActivity::class.java

    override fun requiredPermissions(context: Context): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        if (PrayerLocation.isAuto(context)) add(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    override fun criticalPermissions(context: Context): List<String> = emptyList()

    override fun statusText(context: Context): String? {
        val fmt = DateFormat.getTimeInstance(DateFormat.SHORT)
        if (RingerController.isActive(context, RingerController.REASON_PRAYER)) {
            val p = RingerController.activePrayer(context)?.let { PrayerScheduler.labelOf(context, it) } ?: ""
            return context.getString(R.string.status_silent_now, p, fmt.format(Date(RingerController.endAt(context))))
        }
        if (!isEnabled(context)) return null
        val next = PrayerScheduler.nextUpcoming(context) ?: return null
        val loc = PrayerLocation.resolve(context)
        val name = if (next.isJumuah) context.getString(R.string.jumuah) else context.getString(next.prayer.labelRes)
        return context.getString(R.string.status_next_prayer, name, fmt.format(Date(next.startAt)), loc.label)
    }

    override fun missingSpecialAccess(context: Context): List<SpecialAccess> = buildList {
        BatteryAccess.specialAccess(context)?.let { add(it) }
        if (!RingerController.hasDndAccess(context)) {
            add(SpecialAccess(R.string.access_dnd, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)))
        }
        if (!PrayerScheduler.canExact(context) && Build.VERSION.SDK_INT >= 31) {
            add(
                SpecialAccess(
                    R.string.access_exact_alarm,
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName)),
                ),
            )
        }
    }

    override fun onEnabled(context: Context) {
        PrayerScheduler.scheduleNext(context)
        RamadanReminders.scheduleNext(context)
        app.dailyhelper.features.adhan.Adhan.scheduleNext(context)
    }

    override fun onDisabled(context: Context) {
        PrayerScheduler.cancelAll(context)
        RamadanReminders.cancel(context)
        app.dailyhelper.features.adhan.Adhan.cancel(context)
        endSilence(context)
    }

    override fun onSystemReschedule(context: Context) {
        if (RingerController.isActive(context, RingerController.REASON_PRAYER)) {
            val end = RingerController.endAt(context)
            if (end <= System.currentTimeMillis()) endSilence(context) else PrayerScheduler.scheduleEnd(context, end)
        }
        PrayerScheduler.scheduleNext(context)
        RamadanReminders.scheduleNext(context)
        app.dailyhelper.features.adhan.Adhan.scheduleNext(context)
    }

    /** Settings changed (city, minutes, per-prayer switches...): recompute the next alarms. */
    fun onSettingsChanged(context: Context) {
        if (isEnabled(context)) {
            PrayerScheduler.scheduleNext(context)
            RamadanReminders.scheduleNext(context)
        app.dailyhelper.features.adhan.Adhan.scheduleNext(context)
        }
        PrayerWidget.updateAll(context)
    }

    fun startSilence(context: Context, prayer: Prayer, minutes: Int = PrayerScheduler.prayerMinutes(context, prayer)) {
        val endAt = System.currentTimeMillis() + minutes * 60_000L
        RingerController.silence(context, RingerController.REASON_PRAYER, endAt, PrayerScheduler.wantVibrate(context), prayer)
        PrayerScheduler.scheduleEnd(context, RingerController.endAt(context))
        PrayerNotifier.refresh(context)
        app.dailyhelper.core.Buzz.silenceStarted(context)
    }

    fun endSilence(context: Context) = app.dailyhelper.core.offMain {
        val wasOn = RingerController.isActive(context, RingerController.REASON_PRAYER)
        RingerController.release(context, RingerController.REASON_PRAYER)
        PrayerNotifier.refresh(context)
        if (wasOn) app.dailyhelper.core.Buzz.silenceEnded(context)
    }

    /** "Sound on now" from the notification: ends every reason at once. */
    fun soundOnNow(context: Context) = app.dailyhelper.core.offMain {
        RingerController.restoreNow(context)
        PrayerNotifier.hide(context)
    }
}
