package app.dailyhelper

import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.TimeZone

class UmmAlQuraTimesTest {
    private fun times(lat: Double, lng: Double, y: Int, m: Int, d: Int): List<String> {
        val p = CalculationMethod.UMM_AL_QURA.parameters.apply { madhab = Madhab.SHAFI }
        val pt = PrayerTimes(Coordinates(lat, lng), DateComponents(y, m, d), p)
        val f = SimpleDateFormat("HH:mm").apply { timeZone = TimeZone.getTimeZone("Asia/Riyadh") }
        return listOf(pt.fajr, pt.dhuhr, pt.asr, pt.maghrib, pt.isha).map { f.format(it) }
    }

    @Test fun printJeddahAndMakkah() {
        println("Jeddah 2026-11-28: " + times(21.4858, 39.1925, 2026, 11, 28))
        println("Makkah 2026-11-28: " + times(21.4225, 39.8262, 2026, 11, 28))
        println("Riyadh 2026-11-28: " + times(24.7136, 46.6753, 2026, 11, 28))
    }

    @Test fun ishaIsNinetyMinutesAfterMaghrib() {
        val p = CalculationMethod.UMM_AL_QURA.parameters
        val pt = PrayerTimes(Coordinates(21.4858, 39.1925), DateComponents(2026, 11, 28), p)
        assertEquals(90L, (pt.isha.time - pt.maghrib.time) / 60_000)
    }
}

class QiblaBearingTest {
    @Test fun jeddahFacesEast() {
        val b = app.dailyhelper.features.qibla.QiblaActivity.bearingToKaaba(21.4858, 39.1925)
        org.junit.Assert.assertTrue("was $b", b in 90.0..110.0)
    }
    @Test fun riyadhFacesWest() {
        val b = app.dailyhelper.features.qibla.QiblaActivity.bearingToKaaba(24.7136, 46.6753)
        org.junit.Assert.assertTrue("was $b", b in 235.0..250.0)
    }
}
