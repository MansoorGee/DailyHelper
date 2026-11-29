package app.dailyhelper.core

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

object Prefs {
    fun get(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    /** Integer stored as a String by an EditTextPreference, with a fallback for empty or bad input. */
    fun intFromString(context: Context, key: String, default: Int, range: IntRange): Int =
        get(context).getString(key, null)?.trim()?.toIntOrNull()?.coerceIn(range) ?: default
}
