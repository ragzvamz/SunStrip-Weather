package com.avrvstudios.sunstrip.ui

import android.content.Context
import android.content.res.Configuration
import android.text.format.DateFormat
import com.avrvstudios.sunstrip.R
import com.avrvstudios.sunstrip.data.Outcome
import com.avrvstudios.sunstrip.data.Place
import com.avrvstudios.sunstrip.data.Store
import com.avrvstudios.sunstrip.data.Trigger
import com.avrvstudios.sunstrip.data.Weather
import com.avrvstudios.sunstrip.sky.Panchang
import com.avrvstudios.sunstrip.sky.Sky
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Turns values into the words that people see. Each function takes a context in the right language. */
object Words {
    /** The same context in the language chosen in the settings. */
    fun local(c: Context): Context {
        val language = Store(c).language
        if (language.isEmpty() || c.resources.configuration.locales[0].language == language) return c
        return c.createConfigurationContext(Configuration(c.resources.configuration).apply { setLocale(Locale.forLanguageTag("$language-IN")) })
    }

    /** The language of the words that are actually shown. */
    fun language(c: Context) = c.getString(R.string.code)

    private fun format(t: Long, pattern: String) = Instant.ofEpochSecond(t).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
    private fun small(s: String) = s.replace("AM", "am").replace("PM", "pm")

    fun time(c: Context, t: Long) = if (DateFormat.is24HourFormat(c)) format(t, "HH:mm") else small(format(t, "h:mm a"))
    fun hour(c: Context, t: Long) = if (DateFormat.is24HourFormat(c)) format(t, "HH:00") else small(format(t, "h a"))
    /** Always the date first, as DD-MMM-YY, with English months in every language. */
    fun stamp(c: Context, t: Long) = "${format(t, "dd-MMM-yy")} ${time(c, t)}"
    fun span(c: Context, r: LongRange) = "${time(c, r.first)}–${time(c, r.last)}".let { if (it.count { x -> x == 'm' } == 2 && it.takeLast(2) == it.substringBefore('–').takeLast(2)) it.replaceFirst(Regex(" [ap]m"), "") else it }
    /** "Fri" for a date such as 2026-12-25. */
    fun day(c: Context, date: String): String = c.resources.getStringArray(R.array.days)[LocalDate.parse(date).dayOfWeek.value - 1]

    fun degrees(c: Context, v: Double, unit: Boolean = false): String {
        val f = Store(c).fahrenheit
        return "${(if (f) v * 1.8 + 32 else v).roundToInt()}°" + if (!unit) "" else if (f) "F" else "C"
    }

    fun place(c: Context, p: Place) = p.label(language(c)) ?: c.getString(R.string.my_area)

    fun city(c: Context, p: Place) = p.cityLabel(language(c))
    /** "Area, City", or just the town. */
    fun full(c: Context, p: Place) = listOfNotNull(place(c, p), city(c, p)).joinToString(", ")

    fun condition(c: Context, k: String?): String = when (k) {
        "clear" -> R.string.c_clear; "partly_cloudy" -> R.string.c_partly_cloudy; "cloudy" -> R.string.c_cloudy
        "fog" -> R.string.c_fog; "light_rain" -> R.string.c_light_rain; "rain" -> R.string.c_rain
        "heavy_rain" -> R.string.c_heavy_rain; "thunder" -> R.string.c_thunder; "snow" -> R.string.c_snow
        else -> null
    }?.let(c::getString) ?: ""

    fun rating(c: Context, k: String): String = when (k) {
        "good" -> R.string.a_good; "satisfactory" -> R.string.a_satisfactory; "moderate" -> R.string.a_moderate
        "poor" -> R.string.a_poor; "very_poor" -> R.string.a_very_poor; else -> R.string.a_severe
    }.let(c::getString)

    fun highLow(c: Context, w: Weather): String? =
        if (w.high == null || w.low == null) null else c.getString(R.string.high_low, degrees(c, w.high), degrees(c, w.low))

    /** The rain line, longest wording first. Empty if there is nothing to say. */
    fun rain(c: Context, w: Weather, now: Long): List<String> {
        val r = w.rainAt(now) ?: return emptyList()
        if (r.now) return listOfNotNull(r.endsAt?.takeIf { it > now }?.let { c.getString(R.string.rain_until, hour(c, it)) }, c.getString(R.string.rain_now))
        val t = r.startsAt ?: return emptyList()
        return if (t <= now + 600) listOf(c.getString(R.string.rain_soon))
        else listOf(c.getString(R.string.rain_likely, hour(c, t)), c.getString(R.string.rain_likely_short, hour(c, t)))
    }

    /** Air quality as one line, longest wording first. */
    fun air(c: Context, a: Weather.Air, pm: Boolean, aqi: Boolean): List<String> {
        val dust = "PM2.5 ${a.pm25.roundToInt()}"
        val index = c.getString(R.string.aqi_india, a.aqi)
        val word = rating(c, a.rating)
        return when {
            pm && aqi -> listOf("$dust µg/m³ · $index · $word", "$dust · $index · $word", "$dust · AQI ${a.aqi} · $word")
            pm -> listOf("$dust µg/m³ · $word", "$dust · $word")
            else -> listOf("$index · $word")
        }
    }

    fun special(c: Context, n: Int) = c.getString(when (n) { Panchang.EKADASHI -> R.string.ekadashi; Panchang.PURNIMA -> R.string.purnima; else -> R.string.amavasya })
    fun lunarDay(c: Context, n: Int): String = when (n) {
        Panchang.PURNIMA -> c.getString(R.string.purnima)
        Panchang.AMAVASYA -> c.getString(R.string.amavasya)
        else -> c.getString(if (n < 15) R.string.shukla else R.string.krishna) + " " + c.resources.getStringArray(R.array.tithis)[n % 15]
    }

    fun sky(c: Context, s: Sky.Scene): String = c.getString(
        when (s.body) {
            Sky.Body.SUN -> if (s.x < 0.33) R.string.sky_sun_early else if (s.x < 0.67) R.string.sky_sun_mid else R.string.sky_sun_late
            Sky.Body.MOON -> R.string.sky_moon
            Sky.Body.STARS -> R.string.sky_stars
        },
    )

    fun trigger(c: Context, t: Trigger) = c.getString(
        when (t) {
            Trigger.AUTO -> R.string.by_auto; Trigger.BACKUP -> R.string.by_backup; Trigger.TAP -> R.string.by_tap
            Trigger.BUTTON -> R.string.refresh_now; Trigger.SETUP -> R.string.by_setup
        },
    )

    fun outcome(c: Context, o: Outcome) = c.getString(
        when (o) {
            Outcome.OK -> R.string.ok; Outcome.OFFLINE -> R.string.fail_offline
            Outcome.SERVER -> R.string.fail_server; Outcome.REGION -> R.string.outside_india
        },
    )
}
