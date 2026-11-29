package app.dailyhelper.core

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import app.dailyhelper.R

/** "Unrestricted" battery use, so the phone (Samsung especially) does not put the app to sleep. */
object BatteryAccess {
    fun isUnrestricted(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    @SuppressLint("BatteryLife")
    fun specialAccess(context: Context): SpecialAccess? {
        if (isUnrestricted(context)) return null
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName))
        return SpecialAccess(R.string.access_battery, intent)
    }
}
