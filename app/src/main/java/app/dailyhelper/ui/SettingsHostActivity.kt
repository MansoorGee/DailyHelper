package app.dailyhelper.ui

import android.os.Bundle
import androidx.preference.PreferenceFragmentCompat
import app.dailyhelper.R
import app.dailyhelper.databinding.ActivitySettingsBinding

/** Base for a feature's settings screen: a toolbar plus one preference fragment. */
abstract class SettingsHostActivity : BaseActivity() {
    val enabler = FeatureEnabler(this) { onFeatureChanged() }

    abstract val titleRes: Int
    abstract fun createFragment(): PreferenceFragmentCompat
    open fun onFeatureChanged() {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(titleRes)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.settings_container, createFragment()).commit()
        }
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }
}
