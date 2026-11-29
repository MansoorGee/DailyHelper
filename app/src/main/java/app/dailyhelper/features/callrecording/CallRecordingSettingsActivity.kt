package app.dailyhelper.features.callrecording

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import app.dailyhelper.R
import app.dailyhelper.ui.SettingsHostActivity

class CallRecordingSettingsActivity : SettingsHostActivity() {
    override val titleRes = R.string.feature_calls_title
    override fun createFragment() = CallRecordingSettingsFragment()
    override fun onFeatureChanged() {
        (supportFragmentManager.findFragmentById(R.id.settings_container) as? CallRecordingSettingsFragment)?.refresh()
    }
}

class CallRecordingSettingsFragment : PreferenceFragmentCompat() {
    private val host get() = requireActivity() as CallRecordingSettingsActivity

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_calls, rootKey)

        findPreference<SwitchPreferenceCompat>(CallRecordingFeature.key)!!.setOnPreferenceChangeListener { _, v ->
            host.enabler.setEnabled(CallRecordingFeature, v as Boolean)
            false
        }
        findPreference<Preference>("call_recordings")!!.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), RecordingsActivity::class.java)); true
        }
        findPreference<Preference>("call_accessibility")!!.setOnPreferenceClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }; true
        }
        findPreference<Preference>("call_builtin")!!.setOnPreferenceClickListener {
            runCatching { startActivity(Intent(TelecomManager.ACTION_SHOW_CALL_SETTINGS)) }
                .onFailure { runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) } }
            true
        }
    }

    override fun onResume() { super.onResume(); refresh() }

    fun refresh() {
        if (!isAdded) return
        val ctx = requireContext()
        findPreference<SwitchPreferenceCompat>(CallRecordingFeature.key)?.apply {
            isChecked = CallRecordingFeature.isEnabled(ctx)
            summary = CallRecordingFeature.statusText(ctx)
        }
        findPreference<Preference>("call_accessibility")?.summary = getString(
            if (CallRecordAccessibilityService.isEnabled(ctx)) R.string.helper_on else R.string.helper_off_summary,
        )
        findPreference<Preference>("call_builtin")?.apply {
            title = getString(if (CallRecordingFeature.isSamsung()) R.string.builtin_samsung_title else R.string.builtin_title)
            summary = getString(if (CallRecordingFeature.isSamsung()) R.string.builtin_samsung_summary else R.string.builtin_summary)
        }
        findPreference<Preference>("call_recordings")?.summary =
            getString(R.string.status_recordings, RecordingStore.list(ctx).size)
    }
}
