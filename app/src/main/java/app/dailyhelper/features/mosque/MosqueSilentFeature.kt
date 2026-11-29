package app.dailyhelper.features.mosque

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import app.dailyhelper.R
import app.dailyhelper.core.BatteryAccess
import app.dailyhelper.core.Feature
import app.dailyhelper.core.Prefs
import app.dailyhelper.core.SpecialAccess
import app.dailyhelper.features.prayer.PrayerNotifier
import app.dailyhelper.features.prayer.PrayerScheduler
import app.dailyhelper.features.prayer.RingerController
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

/** Silent while the phone is inside a saved mosque, at any time of day. Uses Google Play geofencing. */
object MosqueSilentFeature : Feature {
    override val key = "feature_mosque_silent"
    override val titleRes = R.string.feature_mosque_title
    override val descriptionRes = R.string.feature_mosque_desc
    override val iconRes = R.drawable.ic_place
    override val settingsActivity = MosqueSettingsActivity::class.java

    const val PREF_RADIUS = "mosque_radius_m"
    const val PREF_MAX_MINUTES = "mosque_max_minutes"
    private const val TAG = "MosqueSilent"
    private const val ACTION_TIMEOUT = "app.dailyhelper.mosque.TIMEOUT"

    fun radius(c: Context) = Prefs.get(c).getString(PREF_RADIUS, "100")?.toFloatOrNull() ?: 100f
    fun maxMinutes(c: Context) = Prefs.intFromString(c, PREF_MAX_MINUTES, 120, 10..600)

    override fun requiredPermissions(context: Context) = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT == 29) add(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun criticalPermissions(context: Context) = listOf(Manifest.permission.ACCESS_FINE_LOCATION)

    override fun missingSpecialAccess(context: Context): List<SpecialAccess> = buildList {
        BatteryAccess.specialAccess(context)?.let { add(it) }
        if (Build.VERSION.SDK_INT >= 29 && !granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            add(
                SpecialAccess(
                    R.string.access_background_location,
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)),
                ),
            )
        }
        if (!RingerController.hasDndAccess(context)) {
            add(SpecialAccess(R.string.access_dnd, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)))
        }
    }

    override fun statusText(context: Context): String? {
        if (RingerController.isActive(context, RingerController.REASON_MOSQUE)) return context.getString(R.string.status_in_mosque)
        val n = MosqueStore.all(context).size
        return if (n == 0) context.getString(R.string.status_no_mosques) else context.getString(R.string.status_mosques, n)
    }

    override fun onEnabled(context: Context) = register(context)
    override fun onDisabled(context: Context) {
        unregister(context)
        leave(context)
    }
    override fun onSystemReschedule(context: Context) = register(context) // geofences are cleared on reboot
    override fun onAppOpened(context: Context) {} // re-registering would re-trigger "arrived" while inside

    private fun granted(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED

    private fun geofenceIntent(context: Context): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(context, 5001, Intent(context, MosqueGeofenceReceiver::class.java), flags)
    }

    @SuppressLint("MissingPermission")
    fun register(context: Context) {
        val client = LocationServices.getGeofencingClient(context)
        client.removeGeofences(geofenceIntent(context))
        val mosques = MosqueStore.all(context)
        if (!isEnabled(context) || mosques.isEmpty() || !granted(context, Manifest.permission.ACCESS_FINE_LOCATION)) return
        val fences = mosques.take(100).map {
            Geofence.Builder()
                .setRequestId(it.id)
                .setCircularRegion(it.lat, it.lng, radius(context))
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                .setNotificationResponsiveness(60_000)
                .build()
        }
        val req = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofences(fences)
            .build()
        client.addGeofences(req, geofenceIntent(context))
            .addOnFailureListener { Log.w(TAG, "Could not add geofences", it) }
    }

    private fun unregister(context: Context) {
        LocationServices.getGeofencingClient(context).removeGeofences(geofenceIntent(context))
    }

    private fun timeoutIntent(context: Context) = PendingIntent.getBroadcast(
        context, 1004, Intent(context, MosqueGeofenceReceiver::class.java).setAction(ACTION_TIMEOUT),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun enter(context: Context) {
        val end = System.currentTimeMillis() + maxMinutes(context) * 60_000L
        RingerController.silence(context, RingerController.REASON_MOSQUE, end, PrayerScheduler.wantVibrate(context))
        PrayerScheduler.setExact(context, end, timeoutIntent(context)) // in case the "leave" event never comes
        PrayerNotifier.refresh(context)
    }

    fun leave(context: Context) = app.dailyhelper.core.offMain {
        context.getSystemService(AlarmManager::class.java).cancel(timeoutIntent(context))
        RingerController.release(context, RingerController.REASON_MOSQUE)
        PrayerNotifier.refresh(context)
    }

    class MosqueGeofenceReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) =
            app.dailyhelper.core.RingerWorkService.dispatch(this, context, app.dailyhelper.core.RingerWorkService.TARGET_MOSQUE, intent)
    }

    fun handleGeofence(context: Context, intent: Intent) {
        if (intent.action == ACTION_TIMEOUT) { leave(context); return }
        if (!isEnabled(context)) return
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> enter(context)
            Geofence.GEOFENCE_TRANSITION_EXIT -> leave(context)
        }
    }
}
