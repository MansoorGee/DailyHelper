package app.dailyhelper.features.prayer

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import app.dailyhelper.core.Prefs
import org.json.JSONObject

/**
 * Silences the phone for one or more "reasons" (a prayer, being at a mosque...) and puts back
 * exactly what was there before once the last reason ends. If the user changes the ringer by
 * hand meanwhile, their choice is left alone.
 */
object RingerController {
    const val REASON_PRAYER = "prayer"
    const val REASON_MOSQUE = "mosque"
    const val PREF_AFTER = "prayer_after_mode"   // "sound" or "previous"

    private const val KEY_REASONS = "ringer_reasons"          // JSON {reason: endAtMillis}
    private const val KEY_SAVED_MODE = "prayer_saved_ringer_mode"
    private const val KEY_APPLIED_MODE = "prayer_applied_ringer_mode"
    private const val KEY_PRAYER = "prayer_silence_prayer"
    private const val KEY_LAST_RESULT = "ringer_last_result"
    private const val KEY_SAVED_RING_VOLUME = "ringer_saved_ring_volume"
    private const val KEY_SAVED_FILTER = "ringer_saved_interruption_filter"
    private const val KEY_LAST_RESTORE = "ringer_last_restore"

    private fun reasons(context: Context): MutableMap<String, Long> {
        val json = Prefs.get(context).getString(KEY_REASONS, null) ?: return mutableMapOf()
        return runCatching {
            val o = JSONObject(json)
            o.keys().asSequence().associateWith { o.getLong(it) }.toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun saveReasons(context: Context, r: Map<String, Long>) {
        Prefs.get(context).edit().putString(KEY_REASONS, JSONObject(r as Map<*, *>).toString()).apply()
    }

    fun isActive(context: Context) = reasons(context).isNotEmpty()
    fun isActive(context: Context, reason: String) = reasons(context).containsKey(reason)
    fun endAt(context: Context, reason: String = REASON_PRAYER) = reasons(context)[reason] ?: 0L
    fun activeReasons(context: Context): Map<String, Long> = reasons(context)

    fun activePrayer(context: Context): Prayer? =
        Prefs.get(context).getString(KEY_PRAYER, null)?.let { runCatching { Prayer.valueOf(it) }.getOrNull() }

    fun hasDndAccess(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    /**
     * Adds [reason] (ending at [endAt]) and makes sure the phone is silent or on vibrate.
     * Blocks for up to ~3 seconds while it checks the change really happened, so call it off the main thread.
     */
    fun silence(context: Context, reason: String, endAt: Long, wantVibrate: Boolean, prayer: Prayer? = null) {
        val am = context.getSystemService(AudioManager::class.java)
        val prefs = Prefs.get(context)
        val r = reasons(context)
        val wasActive = r.isNotEmpty()
        val current = am.ringerMode
        val ringVolumeBefore = am.getStreamVolume(AudioManager.STREAM_RING)
        val filterBefore = context.getSystemService(NotificationManager::class.java).currentInterruptionFilter

        // Silent needs Do Not Disturb access on Android 7+; without it, vibrate is the quietest we can do.
        val desired = if (!wantVibrate && hasDndAccess(context)) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_VIBRATE
        val alreadyQuiet = current == AudioManager.RINGER_MODE_SILENT ||
            (current == AudioManager.RINGER_MODE_VIBRATE && desired == AudioManager.RINGER_MODE_VIBRATE)

        var applied = if (wasActive) prefs.getInt(KEY_APPLIED_MODE, current) else current
        val nm = context.getSystemService(NotificationManager::class.java)
        val dndWasOn = filterBefore != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filterBefore != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        if (!wasActive && dndWasOn && hasDndAccess(context)) {
            // The user's own Do Not Disturb is on. It still lets some calls ring and stops the phone
            // from switching to silent, so switch it off for the prayer and put it back afterwards.
            runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
            Thread.sleep(700)
            applied = applyAndVerify(am, desired)
        } else if (!alreadyQuiet) {
            applied = applyAndVerify(am, desired)
        }

        r[reason] = maxOf(endAt, r[reason] ?: 0L)
        saveReasons(context, r)
        prefs.edit().apply {
            if (!wasActive) putInt(KEY_SAVED_MODE, current)
            if (!wasActive) putInt(KEY_SAVED_RING_VOLUME, ringVolumeBefore)
            if (!wasActive) putInt(KEY_SAVED_FILTER, filterBefore)
            putInt(KEY_APPLIED_MODE, applied)
            if (prayer != null) putString(KEY_PRAYER, prayer.name)
            putString(KEY_LAST_RESULT, "${System.currentTimeMillis()}|$current|$desired|${am.ringerMode}")
        }.apply()
    }

    /**
     * Some phones (Samsung included) apply ringer changes a moment later, and a quick read-back still
     * shows the old mode. So we set the mode, wait, check, and retry; if it still rings, we turn the
     * ring volume down to zero, which these phones treat as vibrate.
     */
    private fun applyAndVerify(am: AudioManager, desired: Int): Int {
        var mode = desired
        for (wait in longArrayOf(0, 800, 2000)) {
            if (wait > 0) Thread.sleep(wait)
            if (am.ringerMode == mode) return mode
            try {
                am.ringerMode = mode
            } catch (e: SecurityException) {
                mode = AudioManager.RINGER_MODE_VIBRATE
                runCatching { am.ringerMode = mode }
            }
        }
        Thread.sleep(500)
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return am.ringerMode
        runCatching { am.setStreamVolume(AudioManager.STREAM_RING, 0, 0) }
        Thread.sleep(300)
        return am.ringerMode
    }

    /** Last silence attempt for the settings screen: time, mode before, mode asked for, mode after. */
    fun lastResult(context: Context): List<Long>? =
        Prefs.get(context).getString(KEY_LAST_RESULT, null)?.split("|")?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 4 }

    /** Ends [reason]. When no reason is left, the ringer is put back. Returns true if it was restored. */
    fun release(context: Context, reason: String): Boolean {
        val r = reasons(context)
        if (r.remove(reason) == null) return false
        saveReasons(context, r)
        if (reason == REASON_PRAYER) Prefs.get(context).edit().remove(KEY_PRAYER).apply()
        if (r.isNotEmpty()) return false
        restoreNow(context)
        return true
    }

    /**
     * Puts the ringer back and forgets every reason. Blocks for up to ~3 seconds while it checks
     * the change really happened, so call it off the main thread.
     */
    fun restoreNow(context: Context) {
        val prefs = Prefs.get(context)
        val am = context.getSystemService(AudioManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)
        if (prefs.contains(KEY_SAVED_MODE)) {
            // "Turn sound on" (default) always ends on Sound; "previous" puts back what the phone had before.
            val saved = if (prefs.getString(PREF_AFTER, "sound") == "sound") AudioManager.RINGER_MODE_NORMAL
            else prefs.getInt(KEY_SAVED_MODE, AudioManager.RINGER_MODE_NORMAL)
            val savedFilter = prefs.getInt(KEY_SAVED_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL)
            val before = am.ringerMode
            // Ringer constants go SILENT(0) < VIBRATE(1) < NORMAL(2). Only make the phone louder,
            // never quieter, so a mode the user picked by hand during prayer is not overridden downwards.
            if (before < saved) {
                val vol = prefs.getInt(KEY_SAVED_RING_VOLUME, -1)
                for (wait in longArrayOf(0, 800, 2000)) {
                    if (wait > 0) Thread.sleep(wait)
                    if (am.ringerMode >= saved) break
                    if (saved == AudioManager.RINGER_MODE_NORMAL) {
                        // Some phones keep "silent" while the ring volume is muted or at zero.
                        runCatching { am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_UNMUTE, 0) }
                        if (am.getStreamVolume(AudioManager.STREAM_RING) == 0) {
                            // If the phone was silent before, there is no saved volume: use half of the maximum.
                            val v = if (vol > 0) vol else (am.getStreamMaxVolume(AudioManager.STREAM_RING) + 1) / 2
                            runCatching { am.setStreamVolume(AudioManager.STREAM_RING, v, 0) }
                        }
                    }
                    // On many phones "silent" is really Do Not Disturb underneath, and stays on
                    // until Do Not Disturb is switched off as well.
                    if (hasDndAccess(context) && nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) {
                        runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
                    }
                    trySet(am, saved)
                }
            }
            val vol = prefs.getInt(KEY_SAVED_RING_VOLUME, -1)
            if (saved == AudioManager.RINGER_MODE_NORMAL && vol > 0 && am.getStreamVolume(AudioManager.STREAM_RING) == 0) {
                runCatching { am.setStreamVolume(AudioManager.STREAM_RING, vol, 0) }
            }
            // If the user had their own Do Not Disturb on before the prayer, turn it back on.
            if (savedFilter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                savedFilter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN && hasDndAccess(context)
            ) {
                Thread.sleep(500)
                runCatching { nm.setInterruptionFilter(savedFilter) }
            }
            Thread.sleep(300)
            prefs.edit().putString(KEY_LAST_RESTORE, "${System.currentTimeMillis()}|$before|$saved|${am.ringerMode}").apply()
        }
        prefs.edit().remove(KEY_REASONS).remove(KEY_SAVED_RING_VOLUME).remove(KEY_SAVED_FILTER)
            .remove(KEY_SAVED_MODE).remove(KEY_APPLIED_MODE).remove(KEY_PRAYER).apply()
    }

    /** Last time the sound was put back: time, mode before, mode asked for, mode after. */
    fun lastRestore(context: Context): List<Long>? =
        Prefs.get(context).getString(KEY_LAST_RESTORE, null)?.split("|")?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 4 }

    private fun trySet(am: AudioManager, mode: Int): Int? = try {
        am.ringerMode = mode
        mode
    } catch (e: SecurityException) {
        null
    }
}
