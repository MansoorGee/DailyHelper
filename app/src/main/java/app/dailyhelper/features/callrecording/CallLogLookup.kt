package app.dailyhelper.features.callrecording

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Finds the call a recording belongs to in the phone's call log. Used when the number never
 * reached the app during the call, so older "Unknown number" recordings get their number back.
 */
object CallLogLookup {
    data class Match(val number: String?, val viaApp: String?)

    private val cache = mutableMapOf<String, Match?>()

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    /** Start time from the file name (yyyy-MM-dd_HH-mm-ss_...), or null. */
    fun startOf(f: File): Long? {
        val p = f.nameWithoutExtension.split("_")
        if (p.size < 2) return null
        return runCatching { SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).parse("${p[0]}_${p[1]}")?.time }.getOrNull()
    }

    fun find(context: Context, f: File): Match? {
        if (!hasPermission(context)) return null
        return cache.getOrPut(f.name) {
            val start = startOf(f) ?: return@getOrPut null
            val end = maxOf(f.lastModified(), start)
            runCatching {
                context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME),
                    "${CallLog.Calls.DATE} BETWEEN ? AND ?",
                    arrayOf((start - 120_000).toString(), (end + 5_000).toString()),
                    "${CallLog.Calls.DATE} DESC",
                )?.use { c ->
                    var best: Match? = null
                    var bestGap = Long.MAX_VALUE
                    while (c.moveToNext()) {
                        val gap = kotlin.math.abs(c.getLong(1) - start)
                        if (gap < bestGap) {
                            bestGap = gap
                            val comp = c.getString(2).orEmpty().lowercase(Locale.US)
                            val app = when {
                                "whatsapp" in comp -> "WhatsApp"
                                "telegram" in comp -> "Telegram"
                                "skype" in comp -> "Skype"
                                "botim" in comp -> "BOTIM"
                                else -> null
                            }
                            best = Match(c.getString(0)?.takeIf { it.isNotBlank() }, app)
                        }
                    }
                    best
                }
            }.getOrNull()
        }
    }

    fun clearCache() = cache.clear()
}
