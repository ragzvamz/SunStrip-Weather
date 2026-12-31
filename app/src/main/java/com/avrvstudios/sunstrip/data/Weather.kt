package com.avrvstudios.sunstrip.data

import org.json.JSONObject

/** The server's reply. Times are seconds since 1970, temperatures are Celsius. */
data class Weather(
    val madeAt: Long, val temp: Double, val measured: Boolean, val readAt: Long, val stationKm: Int?,
    val condition: String?, val high: Double?, val low: Double?, val rain: Rain?, val air: Air?,
    val hours: List<Hour>, val days: List<Day>, val forecastAt: Long, val credits: List<String>,
) {
    data class Rain(val now: Boolean, val startsAt: Long?, val endsAt: Long? = null)
    /** [station] is the official monitor behind the numbers, or null for an estimate. */
    data class Air(val pm25: Double?, val aqi: Int, val rating: String, val at: Long, val station: String?, val km: Int)
    data class Day(val date: String, val high: Double, val low: Double, val condition: String?, val chance: Int?)
    data class Hour(val t: Long, val temp: Double, val condition: String?, val chance: Int?)

    /** Rain news is dropped once the forecast behind it is 6 hours old. */
    fun rainAt(now: Long) = rain?.takeIf { now - madeAt < 6 * 3600 && (it.now.not() || now - madeAt < 2 * 3600) }

    companion object {
        private fun JSONObject.double(k: String) = if (isNull(k)) null else optDouble(k).takeIf { !it.isNaN() }
        private fun JSONObject.text(k: String) = if (isNull(k)) null else optString(k).ifEmpty { null }
        private fun JSONObject.obj(k: String) = if (isNull(k)) null else optJSONObject(k)

        fun parse(text: String): Weather {
            val j = JSONObject(text)
            val now = j.getJSONObject("now")
            val list = j.getJSONArray("days")
            val days = (0 until list.length()).map { list.getJSONObject(it) }
                .map { Day(it.getString("date"), it.getDouble("high"), it.getDouble("low"), it.text("condition"), it.double("chance")?.toInt()) }
            val hours = j.getJSONArray("hours")
            val credits = j.getJSONArray("credits")
            return Weather(
                madeAt = j.getLong("generatedAt"), temp = now.getDouble("temp"),
                measured = now.getString("kind") == "measured", readAt = now.getLong("at"),
                stationKm = now.obj("station")?.optInt("km"), condition = now.text("condition"),
                high = days.firstOrNull()?.high, low = days.firstOrNull()?.low, days = days,
                rain = j.obj("rain")?.takeIf { it.getBoolean("expected") }
                    ?.let { Rain(it.getBoolean("now"), if (it.isNull("startsAt")) null else it.getLong("startsAt"), it.double("endsAt")?.toLong()) },
                air = j.obj("air")?.let { a -> a.getJSONObject("india").let { 
                    val s = a.obj("station")
                    Air(a.double("pm25"), it.getInt("value"), it.getString("rating"), a.optLong("at"), s?.text("name"), s?.optInt("km") ?: 0)
                } },
                hours = (0 until hours.length()).map { hours.getJSONObject(it) }.map {
                    Hour(it.getLong("t"), it.getDouble("temp"), it.text("condition"), it.double("chance")?.toInt())
                },
                forecastAt = j.getJSONObject("forecast").getLong("fetchedAt"),
                credits = (0 until credits.length()).map { credits.getJSONObject(it).getString("name") },
            )
        }
    }
}
