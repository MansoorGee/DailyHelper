package app.dailyhelper.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Re-arms every enabled feature after reboot, app update, or a clock/time zone change. */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        FeatureRegistry.all.filter { it.isEnabled(context) }.forEach { it.onSystemReschedule(context) }
    }
}
