package app.dailyhelper.ui

import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import app.dailyhelper.R
import app.dailyhelper.core.Feature
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Shared flow for switching a feature on: ask for runtime permissions, then point the
 * user to any special system access still missing. Create it as an Activity field.
 */
class FeatureEnabler(private val activity: AppCompatActivity, private val onChanged: () -> Unit) {
    private var pending: Feature? = null

    private val launcher = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { pending?.let { finishEnable(it) }; pending = null }

    fun setEnabled(feature: Feature, enabled: Boolean) {
        if (!enabled) {
            feature.setEnabled(activity, false)
            onChanged()
            return
        }
        val missing = feature.requiredPermissions(activity).filterNot(::granted)
        if (missing.isEmpty()) {
            finishEnable(feature)
        } else {
            pending = feature
            launcher.launch(missing.toTypedArray())
        }
    }

    private fun finishEnable(feature: Feature) {
        val deniedCritical = feature.criticalPermissions(activity).filterNot(::granted)
        if (deniedCritical.isNotEmpty()) {
            Toast.makeText(activity, R.string.permission_needed, Toast.LENGTH_LONG).show()
            onChanged()
            return
        }
        feature.setEnabled(activity, true)
        onChanged()
        showSpecialAccess(feature)
    }

    /** Lists system settings the user still has to allow; tapping one opens it. */
    fun showSpecialAccess(feature: Feature) {
        val missing = feature.missingSpecialAccess(activity)
        if (missing.isEmpty()) return
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.access_title)
            .setItems(missing.map { activity.getString(it.labelRes) }.toTypedArray()) { _, i ->
                runCatching { activity.startActivity(missing[i].intent) }
            }
            .setNegativeButton(R.string.later, null)
            .show()
    }

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(activity, p) == PackageManager.PERMISSION_GRANTED
}
