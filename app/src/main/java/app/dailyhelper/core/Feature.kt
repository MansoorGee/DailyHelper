package app.dailyhelper.core

import android.app.Activity
import android.content.Context

/**
 * One switchable capability of the app. To add a new task later, implement this
 * interface and register it in [FeatureRegistry]; the home screen picks it up automatically.
 */
interface Feature {
    /** Stable key, also used as the preference key of the feature's master switch. */
    val key: String
    val titleRes: Int
    val descriptionRes: Int
    val iconRes: Int

    /** False for tools (like the Qibla compass) that only open a screen and have no on/off switch. */
    val hasToggle: Boolean get() = true

    /** Screen with the feature's own options, or null if it has none. */
    val settingsActivity: Class<out Activity>?

    /** Runtime permissions the feature needs before it can be switched on. */
    fun requiredPermissions(context: Context): List<String> = emptyList()

    /** Of [requiredPermissions], the ones without which the feature cannot work at all. */
    fun criticalPermissions(context: Context): List<String> = requiredPermissions(context)

    /** One line for the home screen card, e.g. "Next: Asr at 3:15 PM". */
    fun statusText(context: Context): String? = null

    /** Special access (Do Not Disturb, exact alarms, accessibility...) still missing, as user-facing steps. */
    fun missingSpecialAccess(context: Context): List<SpecialAccess> = emptyList()

    fun isEnabled(context: Context): Boolean = Prefs.get(context).getBoolean(key, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        Prefs.get(context).edit().putBoolean(key, enabled).apply()
        if (enabled) onEnabled(context) else onDisabled(context)
    }

    fun onEnabled(context: Context)
    fun onDisabled(context: Context)

    /** Called on boot, app update, time or time zone change, so alarms can be set again. */
    fun onSystemReschedule(context: Context) {}

    /** Called each time the home screen is shown, to re-arm alarms if access was just granted. */
    fun onAppOpened(context: Context) = onSystemReschedule(context)
}

/** A system setting the user must grant by hand, with the intent that opens it. */
data class SpecialAccess(val labelRes: Int, val intent: android.content.Intent)
