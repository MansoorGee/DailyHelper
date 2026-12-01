package app.dailyhelper.features.prayer

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import app.dailyhelper.R
import app.dailyhelper.core.Prefs
import app.dailyhelper.ui.SettingsHostActivity
import java.text.DateFormat

class PrayerSettingsActivity : SettingsHostActivity() {
    override val titleRes = R.string.feature_prayer_title
    override fun createFragment() = PrayerSettingsFragment()
    override fun onFeatureChanged() {
        (supportFragmentManager.findFragmentById(R.id.settings_container) as? PrayerSettingsFragment)?.refresh()
    }
}

class PrayerSettingsFragment : PreferenceFragmentCompat(), SharedPreferences.OnSharedPreferenceChangeListener {

    /** Which sound preference the file picker is choosing for. */
    private var pickingFor: String? = null
    private val pickAudio = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        val key = pickingFor ?: return@registerForActivityResult
        if (uri != null) {
            runCatching {
                requireContext().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Prefs.get(requireContext()).edit().putString(key, uri.toString()).apply()
            refresh()
        }
    }

    private fun chooseSound(key: String) {
        val ctx = requireContext()
        val hasOwn = Prefs.get(ctx).getString(key, null) != null
        val options = mutableListOf(getString(R.string.adhan_pick_file))
        if (hasOwn) options += getString(if (key == app.dailyhelper.features.adhan.Adhan.PREF_FAJR_SOUND) R.string.adhan_same_as_others else R.string.adhan_use_alarm)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.pref_adhan_sound)
            .setItems(options.toTypedArray()) { _, w ->
                if (w == 0) { pickingFor = key; pickAudio.launch(arrayOf("audio/*")) }
                else { Prefs.get(ctx).edit().remove(key).apply(); refresh() }
            }
            .show()
    }

    private val host get() = requireActivity() as PrayerSettingsActivity

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_prayer, rootKey)

        findPreference<SwitchPreferenceCompat>(PrayerSilentFeature.key)!!.setOnPreferenceChangeListener { _, v ->
            host.enabler.setEnabled(PrayerSilentFeature, v as Boolean)
            false // the enabler updates the stored value once permissions are sorted out
        }

        findPreference<ListPreference>(PrayerLocation.PREF_MODE)!!.apply {
            entries = arrayOf(getString(R.string.location_auto)) + Cities.all.map { it.displayName(requireContext()) }
            entryValues = arrayOf(PrayerLocation.MODE_AUTO) + Cities.all.map { it.key }
            setOnPreferenceChangeListener { _, v ->
                if (v == PrayerLocation.MODE_AUTO) {
                    // Store first so the feature asks for location permission, then fetch a fix.
                    Prefs.get(requireContext()).edit().putString(PrayerLocation.PREF_MODE, v as String).apply()
                    if (PrayerSilentFeature.isEnabled(requireContext())) host.enabler.setEnabled(PrayerSilentFeature, true)
                    PrayerLocation.requestFresh(requireContext()) { refresh(); PrayerSilentFeature.onSettingsChanged(requireContext()) }
                }
                true
            }
        }

        (listOf(
            PrayerScheduler.PREF_DURATION, PrayerScheduler.PREF_DELAY,
            PrayerScheduler.PREF_JUMUAH_MINUTES, PrayerScheduler.PREF_JUMUAH_EARLY,
            PrayerScheduler.PREF_TARAWEEH_MINUTES,
            RamadanReminders.PREF_SUHOOR_MINUTES, RamadanReminders.PREF_IFTAR_MINUTES,
            app.dailyhelper.features.adhan.Adhan.PREF_REMINDER_MINUTES,
        ) + Prayer.entries.map { PrayerScheduler.perPrayerKey(it) }).forEach { key ->
            findPreference<EditTextPreference>(key)!!.setOnBindEditTextListener {
                it.inputType = InputType.TYPE_CLASS_NUMBER
                it.setSelection(it.text.length)
            }
        }

        findPreference<Preference>("prayer_dnd_access")!!.setOnPreferenceClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
            true
        }
        val prayerNames = Prayer.entries.map { getString(it.labelRes) }.toTypedArray<CharSequence>()
        val prayerValues = Prayer.entries.map { it.name }.toTypedArray<CharSequence>()
        listOf(app.dailyhelper.features.adhan.Adhan.PREF_ADHAN_PRAYERS, app.dailyhelper.features.adhan.Adhan.PREF_REMINDER_PRAYERS).forEach { k ->
            findPreference<androidx.preference.MultiSelectListPreference>(k)!!.apply {
                entries = prayerNames
                entryValues = prayerValues
                if (!Prefs.get(requireContext()).contains(k)) values = prayerValues.map { it.toString() }.toSet()
            }
        }
        findPreference<Preference>(app.dailyhelper.features.adhan.Adhan.PREF_ADHAN_SOUND)!!.setOnPreferenceClickListener {
            chooseSound(app.dailyhelper.features.adhan.Adhan.PREF_ADHAN_SOUND); true
        }
        findPreference<Preference>(app.dailyhelper.features.adhan.Adhan.PREF_FAJR_SOUND)!!.setOnPreferenceClickListener {
            chooseSound(app.dailyhelper.features.adhan.Adhan.PREF_FAJR_SOUND); true
        }
        findPreference<Preference>("adhan_test")!!.setOnPreferenceClickListener {
            runCatching { app.dailyhelper.features.adhan.Adhan.play(requireContext(), null) }; true
        }
        findPreference<Preference>("prayer_test_now")!!.setOnPreferenceClickListener {
            val ctx = requireContext().applicationContext
            Thread {
                PrayerSilentFeature.startSilence(ctx, Prayer.DHUHR)
                activity?.runOnUiThread { refresh() }
            }.start()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        Prefs.get(requireContext()).registerOnSharedPreferenceChangeListener(this)
        if (PrayerLocation.isAuto(requireContext())) {
            PrayerLocation.requestFresh(requireContext()) { if (isAdded) refresh() }
        }
        PrayerSilentFeature.onSettingsChanged(requireContext())
        refresh()
    }

    override fun onPause() {
        Prefs.get(requireContext()).unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        if (!isAdded) return
        PrayerSilentFeature.onSettingsChanged(requireContext())
        refresh()
    }

    fun refresh() {
        if (!isAdded) return
        val ctx = requireContext()
        findPreference<SwitchPreferenceCompat>(PrayerSilentFeature.key)?.apply {
            isChecked = PrayerSilentFeature.isEnabled(ctx)
            summary = PrayerSilentFeature.statusText(ctx)
        }

        val loc = PrayerLocation.resolve(ctx)
        val fmt = DateFormat.getTimeInstance(DateFormat.SHORT)
        val delay = PrayerScheduler.delayMinutes(ctx)
        val minutes = PrayerScheduler.defaultMinutes(ctx)
        val lines = PrayerScheduler.todayTimes(ctx).map { (p, t) ->
            val on = if (PrayerScheduler.isPrayerEnabled(ctx, p)) "" else "  (" + getString(R.string.off) + ")"
            getString(p.labelRes) + "   " + fmt.format(t) + on
        }
        findPreference<Preference>("prayer_today")?.apply {
            title = getString(R.string.today_times_for, loc.label)
            summary = lines.joinToString("\n")
        }
        findPreference<EditTextPreference>(PrayerScheduler.PREF_DURATION)?.summary =
            getString(R.string.minutes_summary, minutes)
        findPreference<EditTextPreference>(PrayerScheduler.PREF_DELAY)?.summary =
            if (delay == 0) getString(R.string.delay_zero) else getString(R.string.delay_summary, delay)
        findPreference<Preference>("prayer_dnd_access")?.isVisible = !RingerController.hasDndAccess(ctx)
        fun name(m: Long) = getString(when (m.toInt()) {
            android.media.AudioManager.RINGER_MODE_SILENT -> R.string.mode_silent
            android.media.AudioManager.RINGER_MODE_VIBRATE -> R.string.mode_vibrate
            else -> R.string.mode_sound
        })
        findPreference<Preference>("prayer_last_result")?.apply {
            val r = RingerController.lastResult(ctx)
            isVisible = r != null
            if (r != null) {
                summary = getString(R.string.last_result, fmt.format(java.util.Date(r[0])), name(r[1]), name(r[2]), name(r[3]))
                if (RingerController.isActive(ctx, RingerController.REASON_PRAYER)) {
                    summary = summary.toString() + "\n" + getString(
                        R.string.restore_planned, fmt.format(java.util.Date(RingerController.endAt(ctx))),
                    )
                }
            }
        }
        findPreference<Preference>("prayer_last_restore")?.apply {
            val r = RingerController.lastRestore(ctx)
            isVisible = r != null
            if (r != null) {
                summary = getString(R.string.last_restore, fmt.format(java.util.Date(r[0])), name(r[1]), name(r[2]), name(r[3]))
            }
        }
        Prayer.entries.forEach { p ->
            findPreference<SwitchPreferenceCompat>(p.prefKey)?.title = getString(p.labelRes)
            findPreference<EditTextPreference>(PrayerScheduler.perPrayerKey(p))?.apply {
                title = getString(R.string.pref_prayer_minutes, getString(p.labelRes))
                val custom = Prefs.get(ctx).getString(key, null)?.trim()?.toIntOrNull()
                summary = if (custom == null) getString(R.string.uses_default, minutes)
                else getString(R.string.minutes_summary, PrayerScheduler.prayerMinutes(ctx, p))
                isEnabled = PrayerScheduler.isPrayerEnabled(ctx, p)
            }
        }
        findPreference<EditTextPreference>(PrayerScheduler.PREF_JUMUAH_MINUTES)?.summary =
            getString(R.string.minutes_summary, PrayerScheduler.jumuahMinutes(ctx))
        findPreference<EditTextPreference>(PrayerScheduler.PREF_JUMUAH_EARLY)?.summary =
            getString(R.string.minutes_summary, PrayerScheduler.jumuahEarly(ctx))
        findPreference<EditTextPreference>(PrayerScheduler.PREF_TARAWEEH_MINUTES)?.summary =
            getString(R.string.taraweeh_summary, PrayerScheduler.taraweehMinutes(ctx))
        findPreference<EditTextPreference>(RamadanReminders.PREF_SUHOOR_MINUTES)?.summary =
            getString(R.string.before_fajr_summary, Prefs.intFromString(ctx, RamadanReminders.PREF_SUHOOR_MINUTES, 45, 0..180))
        findPreference<EditTextPreference>(RamadanReminders.PREF_IFTAR_MINUTES)?.summary =
            getString(R.string.before_maghrib_summary, Prefs.intFromString(ctx, RamadanReminders.PREF_IFTAR_MINUTES, 10, 0..120))
        run {
            val A = app.dailyhelper.features.adhan.Adhan
            val main = A.displayName(ctx, Prefs.get(ctx).getString(A.PREF_ADHAN_SOUND, null)?.let(android.net.Uri::parse))
            findPreference<Preference>(A.PREF_ADHAN_SOUND)?.summary = main ?: getString(R.string.adhan_alarm_sound)
            val fajr = A.displayName(ctx, Prefs.get(ctx).getString(A.PREF_FAJR_SOUND, null)?.let(android.net.Uri::parse))
            findPreference<Preference>(A.PREF_FAJR_SOUND)?.summary = fajr ?: getString(R.string.adhan_same_as_others)
            findPreference<EditTextPreference>(A.PREF_REMINDER_MINUTES)?.summary =
                getString(R.string.reminder_minutes_summary, A.reminderMinutes(ctx))
            listOf(A.PREF_ADHAN_PRAYERS, A.PREF_REMINDER_PRAYERS).forEach { k ->
                findPreference<androidx.preference.MultiSelectListPreference>(k)?.let { mp ->
                    val chosen = Prayer.entries.filter { it.name in mp.values }.map { getString(it.labelRes) }
                    mp.summary = if (chosen.isEmpty()) getString(R.string.none_selected) else chosen.joinToString(", ")
                }
            }
        }
        findPreference<Preference>("ramadan_status")?.summary = getString(
            if (PrayerTimesCalculator.isRamadan(java.time.LocalDate.now())) R.string.ramadan_now else R.string.ramadan_not_now,
        )
    }
}
