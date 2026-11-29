package app.dailyhelper.features.callrecording

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager

/**
 * Follows the phone state: RINGING -> OFFHOOK is an incoming call, IDLE -> OFFHOOK is outgoing,
 * back to IDLE means the call ended. Android sends this broadcast twice when we can read the
 * call log (once without the number), so every step is safe to repeat.
 */
class CallStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        if (!CallRecordingFeature.isEnabled(context)) return
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
            TelephonyManager.EXTRA_STATE_RINGING -> CallTracker.onRinging(number)
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                CallTracker.onOffHook(number)
                CallRecorder.start(context, CallTracker.incoming, CallTracker.number)
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                CallRecorder.stop(context)
                CallTracker.reset()
            }
        }
    }
}

/** In-memory state of the current call. */
object CallTracker {
    var incoming = false; private set
    var number: String? = null; private set
    private var ringing = false

    fun onRinging(n: String?) { ringing = true; if (!n.isNullOrBlank()) number = n }
    fun onOffHook(n: String?) { if (!n.isNullOrBlank()) number = n; incoming = ringing }
    fun reset() { ringing = false; incoming = false; number = null }
}
