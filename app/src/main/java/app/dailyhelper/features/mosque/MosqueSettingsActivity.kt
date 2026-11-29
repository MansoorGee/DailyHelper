package app.dailyhelper.features.mosque

import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import app.dailyhelper.R
import app.dailyhelper.features.prayer.PrayerLocation
import app.dailyhelper.ui.SettingsHostActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MosqueSettingsActivity : SettingsHostActivity() {
    override val titleRes = R.string.feature_mosque_title
    override fun createFragment() = MosqueSettingsFragment()
    override fun onFeatureChanged() {
        (supportFragmentManager.findFragmentById(R.id.settings_container) as? MosqueSettingsFragment)?.refresh()
    }
}

class MosqueSettingsFragment : PreferenceFragmentCompat() {
    private val host get() = requireActivity() as MosqueSettingsActivity

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_mosque, rootKey)
        findPreference<SwitchPreferenceCompat>(MosqueSilentFeature.key)!!.setOnPreferenceChangeListener { _, v ->
            host.enabler.setEnabled(MosqueSilentFeature, v as Boolean); false
        }
        findPreference<Preference>("mosque_add_here")!!.setOnPreferenceClickListener { addHere(); true }
        findPreference<EditTextPreference>(MosqueSilentFeature.PREF_MAX_MINUTES)!!.setOnBindEditTextListener {
            it.inputType = InputType.TYPE_CLASS_NUMBER
        }
        listOf(MosqueSilentFeature.PREF_RADIUS, MosqueSilentFeature.PREF_MAX_MINUTES).forEach { k ->
            findPreference<Preference>(k)!!.setOnPreferenceChangeListener { _, _ ->
                view?.post { MosqueSilentFeature.register(requireContext()); refresh() }; true
            }
        }
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun addHere() {
        val ctx = requireContext()
        if (!PrayerLocation.hasFine(ctx)) {
            host.enabler.setEnabled(MosqueSilentFeature, true)
            return
        }
        Toast.makeText(ctx, R.string.getting_location, Toast.LENGTH_SHORT).show()
        PrayerLocation.requestFreshPrecise(ctx) { loc ->
            if (!isAdded) return@requestFreshPrecise
            if (loc == null) {
                Toast.makeText(ctx, R.string.no_location, Toast.LENGTH_LONG).show(); return@requestFreshPrecise
            }
            val input = EditText(ctx).apply { hint = getString(R.string.mosque_name_hint) }
            val box = FrameLayout(ctx).apply { setPadding(48, 16, 48, 0); addView(input) }
            MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.mosque_add_title)
                .setView(box)
                .setPositiveButton(R.string.save) { _, _ ->
                    val name = input.text.toString().ifBlank { getString(R.string.mosque_default_name) }
                    MosqueStore.add(ctx, name, loc.latitude, loc.longitude)
                    MosqueSilentFeature.register(ctx)
                    refresh()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    fun refresh() {
        if (!isAdded) return
        val ctx = requireContext()
        findPreference<SwitchPreferenceCompat>(MosqueSilentFeature.key)?.apply {
            isChecked = MosqueSilentFeature.isEnabled(ctx)
            summary = MosqueSilentFeature.statusText(ctx)
        }
        val cat = findPreference<PreferenceCategory>("mosque_list")!!
        cat.removeAll()
        MosqueStore.all(ctx).forEach { m ->
            cat.addPreference(Preference(ctx).apply {
                title = m.name
                summary = String.format(java.util.Locale.US, "%.5f, %.5f", m.lat, m.lng)
                setIcon(R.drawable.ic_place)
                setOnPreferenceClickListener {
                    MaterialAlertDialogBuilder(ctx)
                        .setTitle(m.name)
                        .setMessage(R.string.mosque_delete_confirm)
                        .setPositiveButton(R.string.delete) { _, _ ->
                            MosqueStore.remove(ctx, m.id); MosqueSilentFeature.register(ctx); refresh()
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                    true
                }
            })
        }
        if (cat.preferenceCount == 0) {
            cat.addPreference(Preference(ctx).apply { summary = getString(R.string.status_no_mosques); isSelectable = false })
        }
        findPreference<EditTextPreference>(MosqueSilentFeature.PREF_MAX_MINUTES)?.summary =
            getString(R.string.mosque_max_summary, MosqueSilentFeature.maxMinutes(ctx))
    }
}
