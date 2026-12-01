package app.dailyhelper.features.prayer

import android.icu.util.IslamicCalendar
import android.icu.util.ULocale
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/**
 * Prayer times with the official Umm Al-Qura University method, as used by the
 * ummulqura.org.sa calendar: Fajr at 18.5° below the horizon, Isha a fixed
 * 90 minutes after Maghrib (120 minutes during Ramadan), Asr by the standard (Shafi'i) shadow.
 * Calculated on the phone, so no internet connection is needed.
 */
object PrayerTimesCalculator {

    const val PREF_METHOD = "prayer_method"
    const val PREF_ASR = "prayer_asr_method"   // "standard" or "hanafi"

    fun timesFor(context: android.content.Context, date: LocalDate, lat: Double, lng: Double): Map<Prayer, Date> {
        val prefs = app.dailyhelper.core.Prefs.get(context)
        val method = runCatching { CalculationMethod.valueOf(prefs.getString(PREF_METHOD, "UMM_AL_QURA")!!) }
            .getOrDefault(CalculationMethod.UMM_AL_QURA)
        val params = method.parameters.apply {
            madhab = if (prefs.getString(PREF_ASR, "standard") == "hanafi") Madhab.HANAFI else Madhab.SHAFI
            // Umm Al-Qura: Isha is 120 minutes after Maghrib during Ramadan instead of 90.
            if (method == CalculationMethod.UMM_AL_QURA && isRamadan(date)) ishaInterval = 120
        }
        val pt = PrayerTimes(
            Coordinates(lat, lng),
            DateComponents(date.year, date.monthValue, date.dayOfMonth),
            params,
        )
        return linkedMapOf(
            Prayer.FAJR to pt.fajr,
            Prayer.DHUHR to pt.dhuhr,
            Prayer.ASR to pt.asr,
            Prayer.MAGHRIB to pt.maghrib,
            Prayer.ISHA to pt.isha,
        )
    }

    /** True if [date] falls in Ramadan on the Umm Al-Qura Hijri calendar. */
    fun isRamadan(date: LocalDate): Boolean = try {
        val cal = IslamicCalendar(ULocale("en@calendar=islamic-umalqura"))
        cal.calculationType = IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
        cal.timeInMillis = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        cal.get(IslamicCalendar.MONTH) == IslamicCalendar.RAMADAN
    } catch (e: Exception) {
        false
    }
}
