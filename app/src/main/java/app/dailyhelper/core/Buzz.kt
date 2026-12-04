package app.dailyhelper.core

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * A short vibration so you can feel when prayer silence starts (one long buzz)
 * and when the sound comes back (two short buzzes). Uses the alarm category so
 * it still vibrates while the phone is on Silent or Do Not Disturb.
 */
object Buzz {
    const val PREF = "prayer_vibrate_cue"

    fun enabled(c: Context) = Prefs.get(c).getBoolean(PREF, true)

    fun silenceStarted(c: Context) { if (enabled(c)) buzz(c, longArrayOf(0, 600)) }
    fun silenceEnded(c: Context) { if (enabled(c)) buzz(c, longArrayOf(0, 200, 150, 200)) }

    private fun buzz(c: Context, pattern: LongArray) = runCatching {
        val v = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)
        if (!v.hasVibrator()) return@runCatching
        val effect = VibrationEffect.createWaveform(pattern, -1)
        if (Build.VERSION.SDK_INT >= 33) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }
}
