package app.dailyhelper.ui

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import app.dailyhelper.core.AppLock

/** Every screen of the app extends this, so the app lock covers all of them. */
abstract class BaseActivity : AppCompatActivity() {
    override fun onResume() {
        super.onResume()
        if (AppLock.needsUnlock(this)) {
            startActivity(Intent(this, LockActivity::class.java))
            overridePendingTransition(0, 0)
        }
    }
}
