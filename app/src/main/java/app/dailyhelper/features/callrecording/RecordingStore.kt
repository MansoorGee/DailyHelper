package app.dailyhelper.features.callrecording

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import app.dailyhelper.core.Prefs
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Working copies live in the app's own folder (shown in the app's Recordings list).
 * If "Keep a copy in Music" is on, each finished recording is also copied to
 * Music/Daily Helper Calls, which stays on the phone even if the app is uninstalled.
 */
object RecordingStore {
    const val PREF_PUBLIC_COPY = "call_public_copy"
    const val PREF_KEEP_DAYS = "call_keep_days"
    private const val PUBLIC_DIR = "Daily Helper Calls"
    private const val TAG = "RecordingStore"

    fun dir(context: Context): File =
        File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "CallRecordings").apply { mkdirs() }

    fun newFile(context: Context, incoming: Boolean, number: String?): File {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val dir = if (incoming) "IN" else "OUT"
        val who = number?.filter { it.isDigit() || it == '+' }?.takeIf { it.isNotEmpty() } ?: "unknown"
        return File(dir(context), "${stamp}_${dir}_$who.m4a")
    }

    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.extension == "m4a" && f.length() > 0 }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun keepDays(context: Context) = Prefs.get(context).getString(PREF_KEEP_DAYS, "0")?.toIntOrNull() ?: 0

    /** Display name for a recording, using the contact's name when we can find it. */
    fun numberOf(f: File) = f.nameWithoutExtension.split("_").getOrNull(3)

    /** Called when a recording is finished. */
    fun onFinished(context: Context, f: File) {
        if (Prefs.get(context).getBoolean(PREF_PUBLIC_COPY, true)) copyToPublic(context, f)
        cleanup(context)
    }

    private fun copyToPublic(context: Context, f: File) {
        if (!f.exists() || f.length() == 0L) return
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, f.name)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/" + PUBLIC_DIR)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val cr = context.contentResolver
                val uri = cr.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: return
                cr.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                cr.update(uri, values, null, null)
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), PUBLIC_DIR)
                dir.mkdirs()
                f.copyTo(File(dir, f.name), overwrite = true)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not copy to Music", e)
        }
    }

    /** Deletes recordings older than the chosen number of days (0 = keep forever). */
    fun cleanup(context: Context) {
        val days = keepDays(context)
        if (days <= 0) return
        val cutoff = System.currentTimeMillis() - days * 24L * 60 * 60 * 1000
        list(context).filter { it.lastModified() < cutoff }.forEach { it.delete() }
        if (Build.VERSION.SDK_INT >= 29) {
            // Public copies this app made (only ones it still owns can be deleted).
            runCatching {
                val cr = context.contentResolver
                val uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                cr.delete(
                    uri,
                    "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Audio.Media.DATE_ADDED} < ?",
                    arrayOf("%$PUBLIC_DIR%", (cutoff / 1000).toString()),
                )
            }.onFailure { Log.w(TAG, "Public cleanup failed", it) }
        }
    }
}
