package com.avrvstudios.sunstrip.sky

import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.moonPhase
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Hindu calendar for one day, worked out on the phone. Checked against Drik Panchang for
 * Bengaluru: all 25 Ekadashi dates of 2027, and lunar day times to within about 2 minutes.
 */
object Panchang {
    const val EKADASHI = 10
    const val PURNIMA = 14
    const val AMAVASYA = 29

    /** [lunarDay] is 0 to 29, the first 15 with a growing Moon. [special] is one of the three above, or null. */
    data class Day(val lunarDay: Int, val lunarDayEnds: Long, val special: Int?, val good: LongRange?, val bad: LongRange)

    private fun phase(t: Long) = moonPhase(Time.fromMillisecondsSince1970(t * 1000))
    fun lunarDay(t: Long) = (phase(t) / 12).toInt().coerceIn(0, 29)

    /** When the lunar day at [t] ends. One lasts 19 to 27 hours. */
    fun ends(t: Long): Long {
        val target = (lunarDay(t) + 1) * 12 % 360
        fun past(x: Long) = ((phase(x) - target + 540) % 360) - 180 >= 0
        var a = t
        var b = t + 28 * 3600
        while (b - a > 20) { val m = (a + b) / 2; if (past(m)) b = m else a = m }
        return b
    }

    fun of(t: Long, lat: Double, lon: Double, zone: ZoneId = ZoneId.systemDefault()): Day? {
        val date = Instant.ofEpochSecond(t).atZone(zone).toLocalDate()
        val (rise, set) = daylight(date, lat, lon, zone) ?: return null
        val part = (set - rise) / 8
        // Which eighth of daylight is Rahu Kalam, by weekday.
        val rahu = when (date.dayOfWeek) {
            DayOfWeek.MONDAY -> 2; DayOfWeek.SATURDAY -> 3; DayOfWeek.FRIDAY -> 4; DayOfWeek.WEDNESDAY -> 5
            DayOfWeek.THURSDAY -> 6; DayOfWeek.TUESDAY -> 7; DayOfWeek.SUNDAY -> 8
        }
        val muhurta = (set - rise) / 15.0
        val good = if (date.dayOfWeek == DayOfWeek.WEDNESDAY) null else (rise + muhurta * 7).toLong()..(rise + muhurta * 8).toLong()
        return Day(lunarDay(t), ends(t), special(date, lat, lon, zone), good, rise + part * (rahu - 1)..rise + part * rahu)
    }

    private fun daylight(date: LocalDate, lat: Double, lon: Double, zone: ZoneId) = Sky.riseAndSet(date.atTime(12, 15).atZone(zone).toEpochSecond(), lat, lon, false)

    fun special(date: LocalDate, lat: Double, lon: Double, zone: ZoneId): Int? {
        val (today, next, third) = (0L..2L).map { lunarDay((daylight(date.plusDays(it), lat, lon, zone) ?: return null).first) }
        for (n in listOf(EKADASHI, EKADASHI + 15, PURNIMA, AMAVASYA)) {
            val ekadashi = n % 15 == EKADASHI
            // The lunar day after Ekadashi has no sunrise of its own: Ekadashi then moves a day earlier.
            fun early(at: Int, after: Int) = ekadashi && at == n && after == n + 2
            val here = when {
                early(next, third) -> true
                today == n -> next != n && !early(today, next) // at two sunrises, the second counts
                else -> (today + 1) % 30 == n && (next + 29) % 30 == n // between two sunrises
            }
            if (here) return if (ekadashi) EKADASHI else n
        }
        return null
    }
}
