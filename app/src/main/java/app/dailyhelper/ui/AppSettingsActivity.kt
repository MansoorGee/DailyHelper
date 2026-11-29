package app.dailyhelper.ui

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.preference.ListPreference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import app.dailyhelper.R
import app.dailyhelper.core.AppLock

/** App-wide settings: language and app lock. */
class AppSettingsActivity : SettingsHostActivity() {
    override val titleRes = R.string.app_settings
    override fun createFragment() = AppSettingsFragment()
}

class AppSettingsFragment : PreferenceFragmentCompat() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_app, rootKey)

        findPreference<ListPreference>("app_language")!!.apply {
            value = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore('-').ifEmpty { "system" }
            setOnPreferenceChangeListener { _, v ->
                val tags = if (v == "system") "" else v as String
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags))
                true
            }
        }

        findPreference<SwitchPreferenceCompat>(AppLock.PREF)!!.setOnPreferenceChangeListener { _, v ->
            if (v == true && !AppLock.canUse(requireContext())) {
                Toast.makeText(requireContext(), R.string.lock_needs_screen_lock, Toast.LENGTH_LONG).show()
                false
            } else {
                if (v == true) AppLock.markUnlocked()
                true
            }
        }
    }
}
