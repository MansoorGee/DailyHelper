package app.dailyhelper.features.callrecording

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import app.dailyhelper.R
import app.dailyhelper.core.Feature
import app.dailyhelper.core.SpecialAccess

object CallRecordingFeature : Feature {
    override val key = "feature_call_recording"
    override val titleRes = R.string.feature_calls_title
    override val descriptionRes = R.string.feature_calls_desc
    override val iconRes = R.drawable.ic_call_record
    override val settingsActivity = CallRecordingSettingsActivity::class.java

    override fun requiredPermissions(context: Context): List<String> = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.READ_CALL_LOG)       // gives us the phone number for the file name
        add(Manifest.permission.READ_CONTACTS)       // shows contact names on recordings
        if (Build.VERSION.SDK_INT < 29) add(Manifest.permission.WRITE_EXTERNAL_STORAGE) // copy to Music
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun criticalPermissions(context: Context) =
        listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE)

    override fun missingSpecialAccess(context: Context): List<SpecialAccess> = buildList {
        app.dailyhelper.core.BatteryAccess.specialAccess(context)?.let { add(it) }
        // Since Android 10 a normal app is not allowed to use the microphone in the background
        // during a call. An enabled accessibility service is the accepted workaround for sideloaded apps.
        if (Build.VERSION.SDK_INT >= 29 && !CallRecordAccessibilityService.isEnabled(context)) {
            add(SpecialAccess(R.string.access_accessibility, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
        }
    }

    override fun statusText(context: Context): String? {
        val count = RecordingStore.list(context).size
        val helper = Build.VERSION.SDK_INT < 29 || CallRecordAccessibilityService.isEnabled(context)
        return if (!isEnabled(context)) {
            context.getString(R.string.status_recordings, count)
        } else if (!helper) {
            context.getString(R.string.status_helper_off)
        } else {
            context.getString(R.string.status_recordings, count)
        }
    }

    override fun onEnabled(context: Context) = RecordingStore.cleanup(context)
    override fun onSystemReschedule(context: Context) = RecordingStore.cleanup(context)
    override fun onDisabled(context: Context) = CallRecorder.stop(context)

    fun isSamsung() = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
}
