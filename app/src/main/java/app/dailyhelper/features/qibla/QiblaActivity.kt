package app.dailyhelper.features.qibla

import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.View
import app.dailyhelper.R
import app.dailyhelper.databinding.ActivityQiblaBinding
import app.dailyhelper.features.prayer.Cities
import app.dailyhelper.features.prayer.PrayerLocation
import app.dailyhelper.ui.BaseActivity
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Compass pointing to the Kaaba from the current location (or the chosen city). */
class QiblaActivity : BaseActivity(), SensorEventListener {
    companion object {
        const val KAABA_LAT = 21.422487
        const val KAABA_LNG = 39.826206

        /** Great-circle initial bearing from (lat, lng) to the Kaaba, degrees from true north. */
        fun bearingToKaaba(lat: Double, lng: Double): Double {
            val p1 = Math.toRadians(lat)
            val p2 = Math.toRadians(KAABA_LAT)
            val dl = Math.toRadians(KAABA_LNG - lng)
            val y = sin(dl) * cos(p2)
            val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
            return (Math.toDegrees(atan2(y, x)) + 360) % 360
        }
    }

    private lateinit var b: ActivityQiblaBinding
    private lateinit var sm: SensorManager
    private var qibla = 0.0
    private var declination = 0f
    private val rot = FloatArray(9)
    private val orient = FloatArray(3)
    private var smoothed = Float.NaN

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityQiblaBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        sm = getSystemService(SensorManager::class.java)
    }

    override fun onResume() {
        super.onResume()
        PrayerLocation.requestFresh(this) { updateLocation() }
        updateLocation()
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sensor == null) {
            b.hint.setText(R.string.qibla_no_compass)
        } else {
            sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onPause() { sm.unregisterListener(this); super.onPause() }
    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    private fun updateLocation() {
        val loc = PrayerLocation.resolve(this)
        qibla = bearingToKaaba(loc.lat, loc.lng)
        declination = GeomagneticField(loc.lat.toFloat(), loc.lng.toFloat(), 0f, System.currentTimeMillis()).declination
        val km = Cities.distanceKm(loc.lat, loc.lng, KAABA_LAT, KAABA_LNG).roundToInt()
        b.info.text = getString(R.string.qibla_info, qibla.roundToInt(), km, loc.label)
    }

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rot, e.values)
        SensorManager.getOrientation(rot, orient)
        val heading = ((Math.toDegrees(orient[0].toDouble()) + declination + 360) % 360).toFloat()
        smoothed = if (smoothed.isNaN()) heading else smoothAngle(smoothed, heading, 0.15f)
        b.compass.rotation = -smoothed                  // the dial: N points to north
        b.needle.rotation = (qibla - smoothed).toFloat() // the arrow: points to the Kaaba
        val off = (((qibla - smoothed) % 360 + 540) % 360 - 180)
        b.hint.setText(if (kotlin.math.abs(off) < 5) R.string.qibla_facing else R.string.qibla_turn)
        b.check.visibility = if (kotlin.math.abs(off) < 5) View.VISIBLE else View.INVISIBLE
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) b.hint.setText(R.string.qibla_calibrate)
    }

    private fun smoothAngle(from: Float, to: Float, k: Float): Float {
        var d = to - from
        if (d > 180) d -= 360
        if (d < -180) d += 360
        return (from + d * k + 360) % 360
    }
}
