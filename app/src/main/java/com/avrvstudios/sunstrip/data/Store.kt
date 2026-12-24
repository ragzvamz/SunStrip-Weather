package com.avrvstudios.sunstrip.data

import android.content.Context
import androidx.core.content.edit
import com.avrvstudios.sunstrip.widget.Appearance
import com.avrvstudios.sunstrip.widget.Style
import org.json.JSONArray
import org.json.JSONObject

/** [names] holds the name in each of [Places.LANGUAGES], empty where none is known. */
data class Place(val name: String?, val lat: Double, val lon: Double, val names: List<String> = emptyList(),
    /** The city around an area, with its names, or null if the place is itself a town. */
    val city: String? = null, val cityNames: List<String> = emptyList()) {
    fun label(language: String): String? = names.getOrNull(Places.LANGUAGES.indexOf(language))?.ifEmpty { null } ?: name
    fun cityLabel(language: String): String? = cityNames.getOrNull(Places.LANGUAGES.indexOf(language))?.ifEmpty { null } ?: city
}

enum class Trigger { AUTO, BACKUP, TAP, BUTTON, SETUP }
enum class Outcome { OK, OFFLINE, SERVER, REGION }
data class Attempt(val at: Long, val trigger: Trigger, val outcome: Outcome)

/** Everything the app remembers. It stays on this phone and is left out of backups. */
class Store(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("sunstrip", Context.MODE_PRIVATE)

    private fun JSONObject.list(k: String) = optJSONArray(k)?.let { n -> (0 until n.length()).map(n::getString) } ?: emptyList()

    var place: Place?
        get() = p.getString("place", null)?.let { JSONObject(it) }
            ?.let { Place(it.optString("name").ifEmpty { null }, it.getDouble("lat"), it.getDouble("lon"), it.list("names"), it.optString("city").ifEmpty { null }, it.list("cityNames")) }
        set(v) = p.edit(commit = true) {
            putString("place", v?.let { JSONObject().put("name", it.name ?: "").put("lat", it.lat).put("lon", it.lon).put("names", JSONArray(it.names)).put("city", it.city ?: "").put("cityNames", JSONArray(it.cityNames)).toString() })
        }

    var everyMinutes: Int
        get() = p.getInt("every", 60)
        set(v) = p.edit(commit = true) { putInt("every", v) }

    var style: Style
        get() = Style.entries.firstOrNull { it.name == p.getString("style", null) } ?: Style.GLASS
        set(v) = p.edit(commit = true) { putString("style", v.name) }
    var appearance: Appearance
        get() = Appearance.entries.firstOrNull { it.name == p.getString("appearance", null) } ?: Appearance.SYSTEM
        set(v) = p.edit(commit = true) { putString("appearance", v.name) }
    /** Celsius until chosen. Many phones in India are set to US English, so the region is no guide. */
    var fahrenheit: Boolean
        get() = p.getBoolean("fahrenheit", false)
        set(v) = p.edit(commit = true) { putBoolean("fahrenheit", v) }
    var showPm: Boolean
        get() = p.getBoolean("pm", true)
        set(v) = p.edit(commit = true) { putBoolean("pm", v) }
    var showAqi: Boolean
        get() = p.getBoolean("aqi", true)
        set(v) = p.edit(commit = true) { putBoolean("aqi", v) }
    var calendar: Boolean
        get() = p.getBoolean("calendar", false)
        set(v) = p.edit(commit = true) { putBoolean("calendar", v) }
    /** "en", "hi", "te", "kn", "ta" or "ml". Empty follows the phone. */
    var language: String
        get() = p.getString("language", "")!!
        set(v) = p.edit(commit = true) { putString("language", v) }

    /** The last good reply. A damaged copy counts as none. */
    val weather: Weather? get() = raw?.let { runCatching { Weather.parse(it) }.getOrNull() }
    val raw: String? get() = p.getString("weather", null)
    val updatedAt: Long get() = p.getLong("updated", 0)

    fun saveWeather(text: String, now: Long) = p.edit(commit = true) { putString("weather", text); putLong("updated", now) }
    fun clearWeather() = p.edit(commit = true) { remove("weather"); remove("updated") }

    val history: List<Attempt>
        get() = runCatching {
            JSONArray(p.getString("history", "[]")).let { a ->
                (0 until a.length()).map { a.getJSONArray(it) }.map {
                    Attempt(it.getLong(0), Trigger.valueOf(it.getString(1)), Outcome.valueOf(it.getString(2)))
                }
            }
        }.getOrDefault(emptyList())

    /** Newest first. 200 entries cover a week of hourly refreshes. */
    fun log(a: Attempt) {
        val list = JSONArray()
        (listOf(a) + history).take(200).forEach { list.put(JSONArray().put(it.at).put(it.trigger.name).put(it.outcome.name)) }
        p.edit(commit = true) { putString("history", list.toString()) }
    }
}

object Freshness {
    /** Older than three hours, or twice the interval if that is longer. */
    fun isOld(updatedAt: Long, everyMinutes: Int, now: Long) = now - updatedAt > maxOf(3 * 3600, everyMinutes * 120)

    /** How many gaps between good refreshes were at most a quarter longer than chosen: 75 minutes for 1 hour. */
    fun onTime(history: List<Attempt>, everyMinutes: Int): Pair<Int, Int> {
        val gaps = history.filter { it.outcome == Outcome.OK }.map { it.at }.zipWithNext { new, old -> new - old }
        return gaps.count { it <= everyMinutes * 75 } to gaps.size
    }
}
