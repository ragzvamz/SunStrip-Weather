package com.avrvstudios.sunstrip.ui

import android.content.Context
import android.text.format.DateFormat
import com.avrvstudios.sunstrip.R
import com.avrvstudios.sunstrip.data.Outcome
import com.avrvstudios.sunstrip.data.Trigger
import com.avrvstudios.sunstrip.data.Weather
import com.avrvstudios.sunstrip.sky.Sky
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Turns values into the words that people see. */
object Words {
    private fun at(t: Long): ZonedDateTime = Instant.ofEpochSecond(t).atZone(ZoneId.systemDefault())
    private fun format(t: Long, pattern: String) = at(t).format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
    private fun small(s: String) = s.replace("AM", "am").replace("PM", "pm")

    fun time(c: Context, t: Long) = if (DateFormat.is24HourFormat(c)) format(t, "HH:mm") else small(format(t, "h:mm a"))
    fun hour(c: Context, t: Long) = if (DateFormat.is24HourFormat(c)) format(t, "HH:00") else small(format(t, "h a"))
    /** Always the date first, as DD-MMM-YY. */
    fun stamp(c: Context, t: Long) = "${format(t, "dd-MMM-yy")} ${time(c, t)}"

    /** "Fri" for a date such as 2026-12-25. */
    fun day(date: String): String = LocalDate.parse(date).format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH))

    fun degrees(v: Double) = "${v.roundToInt()}°"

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
        if (w.high == null || w.low == null) null else c.getString(R.string.high_low, degrees(w.high), degrees(w.low))

    /** The rain line, longest wording first. Empty if there is nothing to say. */
    fun rain(c: Context, w: Weather, now: Long): List<String> {
        val r = w.rainAt(now) ?: return emptyList()
        if (r.now) return listOf(c.getString(R.string.rain_now))
        val t = r.startsAt ?: return emptyList()
        return if (t <= now + 600) listOf(c.getString(R.string.rain_soon))
        else listOf(c.getString(R.string.rain_likely, hour(c, t)), c.getString(R.string.rain_likely_short, hour(c, t)))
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
            Trigger.BUTTON -> R.string.by_button; Trigger.SETUP -> R.string.by_setup
        },
    )

    fun outcome(c: Context, o: Outcome) = c.getString(
        when (o) {
            Outcome.OK -> R.string.ok; Outcome.OFFLINE -> R.string.fail_offline
            Outcome.SERVER -> R.string.fail_server; Outcome.REGION -> R.string.fail_region
        },
    )
}
