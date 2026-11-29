package app.dailyhelper.ui

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import app.dailyhelper.R
import app.dailyhelper.core.AppLock
import app.dailyhelper.databinding.ActivityLockBinding

class LockActivity : AppCompatActivity() {
    private var showing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = ActivityLockBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.unlock.setOnClickListener { prompt() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = finishAffinity()
        })
    }

    override fun onResume() {
        super.onResume()
        if (!AppLock.needsUnlock(this)) { finish(); return }
        prompt()
    }

    private fun prompt() {
        if (showing) return
        if (!AppLock.canUse(this)) { AppLock.markUnlocked(); finish(); return } // screen lock was removed
        showing = true
        val p = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                showing = false
                AppLock.markUnlocked()
                finish()
                overridePendingTransition(0, 0)
            }
            override fun onAuthenticationError(code: Int, msg: CharSequence) { showing = false }
        })
        p.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.lock_title))
                .setSubtitle(getString(R.string.lock_subtitle))
                .setAllowedAuthenticators(AppLock.AUTHENTICATORS)
                .build(),
        )
    }
}
