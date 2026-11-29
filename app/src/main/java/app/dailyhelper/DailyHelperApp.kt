package app.dailyhelper

import android.app.Application
import app.dailyhelper.core.AppLock

class DailyHelperApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLock.install(this)
    }
}
