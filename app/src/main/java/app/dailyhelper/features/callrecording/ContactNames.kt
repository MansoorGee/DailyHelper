package app.dailyhelper.features.callrecording

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/** Looks up a contact's name from a phone number (needs the Contacts permission). */
object ContactNames {
    private val cache = mutableMapOf<String, String?>()

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun lookup(context: Context, number: String?): String? {
        if (number.isNullOrBlank() || number == "unknown" || !hasPermission(context)) return null
        return cache.getOrPut(number) {
            // Try the number as recorded, then the other common Saudi/international forms.
            variants(number).firstNotNullOfOrNull { n ->
                runCatching {
                    val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(n))
                    context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }.getOrNull()
            }
        }
    }

    /** 0582808192 -> also +966582808192 and 00966582808192; +966... -> also 0... */
    private fun variants(number: String): List<String> {
        val d = number.filter { it.isDigit() || it == '+' }
        val out = linkedSetOf(number, d)
        when {
            d.startsWith("+966") -> { out += "0" + d.drop(4); out += "00966" + d.drop(4) }
            d.startsWith("00966") -> { out += "+966" + d.drop(5); out += "0" + d.drop(5) }
            d.startsWith("05") && d.length == 10 -> { out += "+966" + d.drop(1); out += "00966" + d.drop(1) }
            d.startsWith("5") && d.length == 9 -> { out += "+966$d"; out += "0$d" }
        }
        return out.filter { it.isNotBlank() }
    }

    fun clearCache() = cache.clear()
}
