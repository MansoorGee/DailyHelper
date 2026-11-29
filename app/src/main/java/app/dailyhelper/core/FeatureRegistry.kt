package app.dailyhelper.core

import app.dailyhelper.features.callrecording.CallRecordingFeature
import app.dailyhelper.features.mosque.MosqueSilentFeature
import app.dailyhelper.features.prayer.PrayerSilentFeature
import app.dailyhelper.features.qibla.QiblaFeature

/** Every feature the app offers, in the order shown on the home screen. Add new ones here. */
object FeatureRegistry {
    val all: List<Feature> = listOf(
        PrayerSilentFeature,
        MosqueSilentFeature,
        QiblaFeature,
        CallRecordingFeature,
    )

    fun byKey(key: String): Feature? = all.firstOrNull { it.key == key }
}
