package app.dailyhelper.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.Menu
import android.view.MenuItem
import app.dailyhelper.core.Feature
import app.dailyhelper.core.FeatureRegistry
import app.dailyhelper.databinding.ActivityMainBinding
import app.dailyhelper.databinding.ItemFeatureBinding
import app.dailyhelper.features.widget.PrayerWidget
import app.dailyhelper.R

/** Home screen: one card per feature, each with its own on/off switch. */
class MainActivity : BaseActivity() {
    private lateinit var b: ActivityMainBinding
    private val enabler = FeatureEnabler(this) { render() }
    private val cards = mutableMapOf<String, ItemFeatureBinding>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        b.aboutVersion.text = getString(R.string.about_version, packageManager.getPackageInfo(packageName, 0).versionName ?: "")
        FeatureRegistry.all.forEach { addCard(it) }
        askNotificationsOnce()
    }

    private val notifLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) {}

    /** Asks for Notifications a single time; after that only the features that need it ask. */
    private fun askNotificationsOnce() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val prefs = app.dailyhelper.core.Prefs.get(this)
        if (prefs.getBoolean("asked_notifications", false)) return
        prefs.edit().putBoolean("asked_notifications", true).apply()
        val p = android.Manifest.permission.POST_NOTIFICATIONS
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, p) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notifLauncher.launch(p)
        }
    }

    override fun onResume() {
        super.onResume()
        // Re-arm in case access was just granted in system settings.
        FeatureRegistry.all.filter { it.isEnabled(this) }.forEach { it.onAppOpened(this) }
        PrayerWidget.updateAll(this)
        render()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, R.string.app_settings).setIcon(R.drawable.ic_settings)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == 1) { startActivity(Intent(this, AppSettingsActivity::class.java)); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun addCard(f: Feature) {
        val c = ItemFeatureBinding.inflate(layoutInflater, b.container, true)
        c.icon.setImageResource(f.iconRes)
        c.title.setText(f.titleRes)
        c.description.setText(f.descriptionRes)
        c.toggle.setOnClickListener { enabler.setEnabled(f, c.toggle.isChecked) }
        val open = View.OnClickListener { f.settingsActivity?.let { startActivity(Intent(this, it)) } }
        c.settings.setOnClickListener(open)
        c.card.setOnClickListener(open)
        c.settings.visibility = if (f.settingsActivity == null) View.GONE else View.VISIBLE
        if (!f.hasToggle) {
            c.toggle.visibility = View.GONE
            c.settings.setText(R.string.open)
        }
        cards[f.key] = c
    }

    private fun render() {
        FeatureRegistry.all.forEach { f ->
            val c = cards[f.key] ?: return@forEach
            if (!f.hasToggle) return@forEach
            c.toggle.isChecked = f.isEnabled(this)
            val status = f.statusText(this)
            c.status.text = status
            c.status.visibility = if (status.isNullOrBlank()) View.GONE else View.VISIBLE
            val missing = if (f.isEnabled(this)) f.missingSpecialAccess(this) else emptyList()
            c.warning.visibility = if (missing.isEmpty()) View.GONE else View.VISIBLE
            c.warning.setOnClickListener { enabler.showSpecialAccess(f) }
        }
    }
}
