package app.dailyhelper.features.qibla

import android.content.Context
import app.dailyhelper.R
import app.dailyhelper.core.Feature

/** A tool rather than a background task, so it has no on/off switch. */
object QiblaFeature : Feature {
    override val key = "feature_qibla"
    override val titleRes = R.string.feature_qibla_title
    override val descriptionRes = R.string.feature_qibla_desc
    override val iconRes = R.drawable.ic_compass
    override val settingsActivity = QiblaActivity::class.java
    override val hasToggle = false
    override fun onEnabled(context: Context) {}
    override fun onDisabled(context: Context) {}
}
