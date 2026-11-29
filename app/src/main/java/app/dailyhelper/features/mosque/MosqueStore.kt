package app.dailyhelper.features.mosque

import android.content.Context
import app.dailyhelper.core.Prefs
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Mosque(val id: String, val name: String, val lat: Double, val lng: Double)

object MosqueStore {
    private const val KEY = "mosques"

    fun all(context: Context): List<Mosque> {
        val arr = runCatching { JSONArray(Prefs.get(context).getString(KEY, "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Mosque(o.getString("id"), o.getString("name"), o.getDouble("lat"), o.getDouble("lng"))
        }
    }

    private fun save(context: Context, list: List<Mosque>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("lat", it.lat).put("lng", it.lng)) }
        Prefs.get(context).edit().putString(KEY, arr.toString()).apply()
    }

    fun add(context: Context, name: String, lat: Double, lng: Double): Mosque {
        val m = Mosque(UUID.randomUUID().toString(), name, lat, lng)
        save(context, all(context) + m)
        return m
    }

    fun remove(context: Context, id: String) = save(context, all(context).filterNot { it.id == id })
}
