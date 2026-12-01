package app.dailyhelper.features.prayer

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class City(
    val key: String, val name: String, val lat: Double, val lng: Double,
    val nameAr: String, val nameUr: String,
) {
    /** Name in the language the app is shown in. */
    fun displayName(context: android.content.Context): String =
        when (context.resources.configuration.locales[0].language) {
            "ar" -> nameAr
            "ur" -> nameUr
            else -> name
        }
}

/** Saudi cities offered in the city picker (coordinates of the city centre). */
object Cities {
    val all = listOf(
        City("jeddah", "Jeddah", 21.4858, 39.1925, "جدة", "جدہ"),
        City("makkah", "Makkah", 21.4225, 39.8262, "مكة المكرمة", "مکہ مکرمہ"),
        City("madinah", "Madinah", 24.4672, 39.6112, "المدينة المنورة", "مدینہ منورہ"),
        City("riyadh", "Riyadh", 24.7136, 46.6753, "الرياض", "ریاض"),
        City("dammam", "Dammam", 26.4207, 50.0888, "الدمام", "دمام"),
        City("khobar", "Al Khobar", 26.2172, 50.1971, "الخبر", "الخبر"),
        City("dhahran", "Dhahran", 26.2361, 50.0393, "الظهران", "ظہران"),
        City("jubail", "Al Jubail", 27.0046, 49.6460, "الجبيل", "جبیل"),
        City("ahsa", "Al Ahsa (Hofuf)", 25.3833, 49.5864, "الأحساء (الهفوف)", "الاحساء (ہفوف)"),
        City("taif", "Taif", 21.2703, 40.4158, "الطائف", "طائف"),
        City("yanbu", "Yanbu", 24.0895, 38.0618, "ينبع", "ینبع"),
        City("rabigh", "Rabigh", 22.7986, 39.0349, "رابغ", "رابغ"),
        City("tabuk", "Tabuk", 28.3838, 36.5550, "تبوك", "تبوک"),
        City("buraidah", "Buraidah", 26.3260, 43.9750, "بريدة", "بریدہ"),
        City("unaizah", "Unaizah", 26.0843, 43.9935, "عنيزة", "عنیزہ"),
        City("hail", "Hail", 27.5114, 41.7208, "حائل", "حائل"),
        City("abha", "Abha", 18.2164, 42.5053, "أبها", "ابہا"),
        City("khamis", "Khamis Mushait", 18.3000, 42.7333, "خميس مشيط", "خمیس مشیط"),
        City("jazan", "Jazan", 16.8892, 42.5511, "جازان", "جازان"),
        City("najran", "Najran", 17.5656, 44.2289, "نجران", "نجران"),
        City("baha", "Al Baha", 20.0129, 41.4677, "الباحة", "الباحہ"),
        City("arar", "Arar", 30.9753, 41.0381, "عرعر", "عرعر"),
        City("sakaka", "Sakaka", 29.9697, 40.2064, "سكاكا", "سکاکا"),
        City("hafar", "Hafar Al Batin", 28.4328, 45.9708, "حفر الباطن", "حفر الباطن"),
        City("qatif", "Qatif", 26.5196, 50.0115, "القطيف", "قطیف"),
    )

    val default: City get() = all.first { it.key == "jeddah" }

    fun byKey(key: String?): City? = all.firstOrNull { it.key == key }

    fun nearest(lat: Double, lng: Double): City = all.minBy { distanceKm(lat, lng, it.lat, it.lng) }

    fun distanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }
}

/** Cities the user added by name from anywhere in the world (stored on the phone). */
object CustomCities {
    private const val KEY = "custom_cities"
    const val PREFIX = "custom:"

    fun all(context: android.content.Context): List<City> {
        val arr = runCatching { org.json.JSONArray(app.dailyhelper.core.Prefs.get(context).getString(KEY, "[]")) }
            .getOrDefault(org.json.JSONArray())
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            val name = o.getString("name")
            City(o.getString("key"), name, o.getDouble("lat"), o.getDouble("lng"), name, name)
        }
    }

    fun add(context: android.content.Context, name: String, lat: Double, lng: Double): City {
        val c = City(PREFIX + java.util.UUID.randomUUID().toString().take(8), name, lat, lng, name, name)
        save(context, all(context) + c)
        return c
    }

    fun remove(context: android.content.Context, key: String) = save(context, all(context).filterNot { it.key == key })

    private fun save(context: android.content.Context, list: List<City>) {
        val arr = org.json.JSONArray()
        list.forEach { arr.put(org.json.JSONObject().put("key", it.key).put("name", it.name).put("lat", it.lat).put("lng", it.lng)) }
        app.dailyhelper.core.Prefs.get(context).edit().putString(KEY, arr.toString()).apply()
    }
}
