package app.dailyhelper.core

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL

/**
 * Optional lock: asks for fingerprint, face or the phone's PIN when the app is opened,
 * and again after it has been in the background for more than [GRACE_MS].
 */
object AppLock {
    const val PREF = "app_lock"
    const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    private const val GRACE_MS = 30_000L

    private var unlocked = false
    private var started = 0
    private var backgroundAt = 0L

    fun isOn(context: Context) = Prefs.get(context).getBoolean(PREF, false)

    fun canUse(context: Context) =
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    fun needsUnlock(context: Context) = isOn(context) && !unlocked

    fun markUnlocked() { unlocked = true }

    fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) {
                if (started++ == 0 && backgroundAt > 0 && System.currentTimeMillis() - backgroundAt > GRACE_MS) {
                    unlocked = false
                }
            }
            override fun onActivityStopped(a: Activity) {
                if (--started == 0 && !a.isChangingConfigurations) backgroundAt = System.currentTimeMillis()
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }
}
