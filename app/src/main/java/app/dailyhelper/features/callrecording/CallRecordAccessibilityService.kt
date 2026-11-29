package app.dailyhelper.features.callrecording

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Does not read the screen. Its only job is to keep the app running with permission to use the
 * microphone during calls, which Android 10+ otherwise blocks for apps in the background.
 */
class CallRecordAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var isRunning = false
            private set

        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, CallRecordAccessibilityService::class.java).flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            return enabled.split(':').any { it.equals(me, ignoreCase = true) }
        }
    }

    override fun onServiceConnected() { isRunning = true }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { isRunning = false; super.onDestroy() }
}
