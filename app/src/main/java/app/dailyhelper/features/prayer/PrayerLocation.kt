package app.dailyhelper.features.prayer

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import app.dailyhelper.R
import app.dailyhelper.core.Prefs

/** Where prayer times are calculated for: a chosen city, or the phone's location. */
object PrayerLocation {
    const val PREF_MODE = "prayer_location"     // "auto" or a city key
    const val MODE_AUTO = "auto"
    private const val PREF_AUTO_LAT = "prayer_auto_lat"
    private const val PREF_AUTO_LNG = "prayer_auto_lng"

    data class Resolved(val lat: Double, val lng: Double, val label: String, val isAuto: Boolean)

    fun isAuto(context: Context) = Prefs.get(context).getString(PREF_MODE, "jeddah") == MODE_AUTO

    fun resolve(context: Context): Resolved {
        val prefs = Prefs.get(context)
        val mode = prefs.getString(PREF_MODE, "jeddah")
        if (mode == MODE_AUTO) {
            refreshFromLastKnown(context)
            if (prefs.contains(PREF_AUTO_LAT)) {
                val lat = prefs.getFloat(PREF_AUTO_LAT, 0f).toDouble()
                val lng = prefs.getFloat(PREF_AUTO_LNG, 0f).toDouble()
                return Resolved(lat, lng, context.getString(R.string.location_near, Cities.nearest(lat, lng).displayName(context)), true)
            }
            // No fix yet: fall back to the default city until one arrives.
            val c = Cities.default
            return Resolved(c.lat, c.lng, context.getString(R.string.location_waiting, c.displayName(context)), true)
        }
        val city = Cities.byKey(mode) ?: CustomCities.all(context).firstOrNull { it.key == mode } ?: Cities.default
        return Resolved(city.lat, city.lng, city.displayName(context), false)
    }

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Stores the freshest location the phone already knows, without turning on GPS. */
    @SuppressLint("MissingPermission")
    fun refreshFromLastKnown(context: Context) {
        if (!hasPermission(context)) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        val best = lm.getProviders(true)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (best != null) store(context, best)
    }

    /** Asks for one fresh location fix (used while the app is open), then calls [onDone]. */
    @SuppressLint("MissingPermission")
    fun requestFresh(context: Context, onDone: () -> Unit) {
        if (!hasPermission(context)) { onDone(); return }
        val lm = context.getSystemService(LocationManager::class.java) ?: run { onDone(); return }
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (provider == null) { onDone(); return }
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                lm.getCurrentLocation(provider, null, context.mainExecutor) { loc ->
                    if (loc != null) store(context, loc)
                    onDone()
                }
            } else {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(provider, { loc -> store(context, loc); onDone() }, context.mainLooper)
            }
        } catch (e: Exception) {
            onDone()
        }
    }

    fun hasFine(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** One precise fix (GPS first), for saving a mosque. Passes null if none could be found. */
    @SuppressLint("MissingPermission")
    fun requestFreshPrecise(context: Context, onDone: (Location?) -> Unit) {
        if (!hasFine(context)) { onDone(null); return }
        val lm = context.getSystemService(LocationManager::class.java) ?: run { onDone(null); return }
        val provider = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            ?: run { onDone(null); return }
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                lm.getCurrentLocation(provider, null, context.mainExecutor) { onDone(it) }
            } else {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(provider, { onDone(it) }, context.mainLooper)
            }
        } catch (e: Exception) {
            onDone(null)
        }
    }

    private fun store(context: Context, loc: Location) {
        Prefs.get(context).edit()
            .putFloat(PREF_AUTO_LAT, loc.latitude.toFloat())
            .putFloat(PREF_AUTO_LNG, loc.longitude.toFloat())
            .apply()
    }
}
