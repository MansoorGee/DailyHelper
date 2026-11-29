package app.dailyhelper.features.callrecording

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import app.dailyhelper.core.Prefs
import java.io.File

/**
 * Records the active call to an .m4a file.
 *
 * Reality check: Android 9+ only lets system apps capture the call's audio stream (VOICE_CALL).
 * We therefore try sources in order of what works best for a normal app. On most phones this
 * records your own voice clearly and the other side faintly, unless the speaker is on.
 */
object CallRecorder {
    private const val TAG = "CallRecorder"
    const val PREF_SOURCE = "call_audio_source"      // auto | voice_call | communication | recognition | mic
    const val PREF_SPEAKER = "call_auto_speaker"

    private var recorder: MediaRecorder? = null
    private var file: File? = null

    val isRecording get() = recorder != null

    fun start(context: Context, incoming: Boolean, number: String?) {
        if (recorder != null) return
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT < 29 || CallRecordAccessibilityService.isRunning) {
            // The accessibility service keeps our process allowed to use the microphone.
            startRecording(app, incoming, number)
        } else {
            // No helper: try a foreground service. Android 14+ may refuse this from the background.
            val i = Intent(app, CallRecordingService::class.java)
                .putExtra(CallRecordingService.EXTRA_INCOMING, incoming)
                .putExtra(CallRecordingService.EXTRA_NUMBER, number)
            runCatching { ContextCompat.startForegroundService(app, i) }
                .onFailure { Log.w(TAG, "Could not start recording service", it) }
        }
    }

    fun stop(context: Context) {
        stopRecording(context.applicationContext, CallTracker.number)
        runCatching { context.stopService(Intent(context, CallRecordingService::class.java)) }
    }

    internal fun startRecording(context: Context, incoming: Boolean, number: String?): Boolean {
        if (recorder != null) return true
        val out = RecordingStore.newFile(context, incoming, number)
        for (source in sourcesToTry(context)) {
            val r = newRecorder(context)
            try {
                r.setAudioSource(source)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioChannels(1)
                r.setAudioSamplingRate(44_100)
                r.setAudioEncodingBitRate(96_000)
                r.setOutputFile(out.absolutePath)
                r.prepare()
                r.start()
                recorder = r
                file = out
                Log.i(TAG, "Recording with source $source to ${out.name}")
                if (Prefs.get(context).getBoolean(PREF_SPEAKER, false)) turnOnSpeaker(context)
                return true
            } catch (e: Exception) {
                Log.w(TAG, "Source $source failed", e)
                runCatching { r.reset() }
                r.release()
                out.delete()
            }
        }
        return false
    }

    internal fun stopRecording(context: Context, number: String?) {
        val r = recorder ?: return
        if (Build.VERSION.SDK_INT >= 31 && Prefs.get(context).getBoolean(PREF_SPEAKER, false)) {
            runCatching { context.getSystemService(AudioManager::class.java).clearCommunicationDevice() }
        }
        recorder = null
        val f = file
        file = null
        try {
            r.stop()
        } catch (e: RuntimeException) {
            f?.delete() // stopped before any audio was captured
        } finally {
            r.release()
        }
        // The number sometimes arrives after recording started; put it in the file name.
        val digits = number?.filter { it.isDigit() || it == '+' }.orEmpty()
        var finalFile = f
        if (f != null && f.exists() && f.name.endsWith("_unknown.m4a") && digits.isNotEmpty()) {
            val renamed = File(f.parentFile, f.name.replace("_unknown.m4a", "_$digits.m4a"))
            if (f.renameTo(renamed)) finalFile = renamed
        }
        if (finalFile != null && finalFile.exists()) RecordingStore.onFinished(context, finalFile)
    }

    private fun sourcesToTry(context: Context): List<Int> {
        val best = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC,
        )
        return when (Prefs.get(context).getString(PREF_SOURCE, "auto")) {
            "voice_call" -> listOf(MediaRecorder.AudioSource.VOICE_CALL) + best
            "communication" -> listOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC)
            "recognition" -> listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
            "mic" -> listOf(MediaRecorder.AudioSource.MIC)
            else -> best
        }
    }

    @Suppress("DEPRECATION")
    private fun newRecorder(context: Context) =
        if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()

    /** Best effort: some phones ignore this for apps that are not the dialer. */
    private fun turnOnSpeaker(context: Context) {
        Handler(Looper.getMainLooper()).postDelayed({
            val am = context.getSystemService(AudioManager::class.java)
            try {
                if (Build.VERSION.SDK_INT >= 31) {
                    am.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                        ?.let { am.setCommunicationDevice(it) }
                } else {
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = true
                }
            } catch (e: Exception) {
                Log.w(TAG, "Speaker on failed", e)
            }
        }, 1500)
    }
}
