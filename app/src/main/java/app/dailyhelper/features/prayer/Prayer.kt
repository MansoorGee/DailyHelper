package app.dailyhelper.features.prayer

import app.dailyhelper.R

enum class Prayer(val prefKey: String, val labelRes: Int) {
    FAJR("prayer_fajr", R.string.prayer_fajr),
    DHUHR("prayer_dhuhr", R.string.prayer_dhuhr),
    ASR("prayer_asr", R.string.prayer_asr),
    MAGHRIB("prayer_maghrib", R.string.prayer_maghrib),
    ISHA("prayer_isha", R.string.prayer_isha),
}
