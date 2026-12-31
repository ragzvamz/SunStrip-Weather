package com.avrvstudios.sunstrip.widget

import kotlin.math.ceil

/**
 * Decides what fits, so that nothing is ever cut. Temperature, sky strip, date and time always
 * show. The rest is added in order of importance while there is room. Air quality and the Hindu
 * calendar come before the hours and days, and share a row on wide widgets, so that neither
 * pushes the other out.
 */
data class Plan(
    val wide: Boolean, val pad: Int, val temp: Int, val strip: Int,
    val second: Boolean, val condition: Boolean, val place: Boolean,
    val air: Boolean,
    /** Lines of the Hindu calendar, and whether they stand beside the air quality. */
    val calendar: Int, val shared: Boolean,
    /** One more line, with the lunar day. */
    val lunar: Boolean, val hours: Int, val days: Int,
    /** Rise and set times below the sky. */
    val times: Boolean = false,
) {
    /** What there is to show, and how tall the script of the language is. */
    data class Wish(val rain: Boolean, val air: Boolean, val hours: Boolean, val days: Boolean = hours, val calendar: Boolean = false, val leading: Float = LATIN)

    companion object {
        const val SMALL = 12
        const val TINY = 11
        const val TEXT = 14
        const val SYMBOL = 22
        /** A colour scale, and the space around it. */
        const val BAR = 9
        const val GAP = 4
        /** Height of a line for each unit of text size. Indian scripts reach further up and down. */
        const val LATIN = 1.36f
        const val INDIC = 1.75f

        /** A taller sky uses up part of the room that nothing else needs. */
        private fun grow(left: Int) = if (left <= 12) maxOf(left, 0) else (left / 2).coerceIn(12, 24)

        /** Height of a line of text in dp. */
        fun line(sp: Int, scale: Float, leading: Float = LATIN) = ceil(sp * leading * scale).toInt()

        fun of(w: Int, h: Int, scale: Float, wish: Wish): Plan {
            val wide = w >= 230 * scale.coerceAtMost(1.25f)
            val pad = if (h < 170) 10 else 14
            val text = line(TEXT, scale, wish.leading)
            val small = line(SMALL, scale, wish.leading)
            val strip = if (h / scale < 90) 18 else if (h / scale < 140) 22 else if (h / scale < 170) 30 else 40
            var left = h - 2 * pad - strip - 4 - small
            val row = 2 * small + SYMBOL + 6 // a row of hours or days
            val gauge = small + BAR + GAP
            fun take(height: Int): Boolean = (left >= height).also { if (it) left -= height }
            fun rows(has: Boolean, width: Int, most: Int) = if (has && take(row)) ((w - 2 * pad) / (width * scale)).toInt().coerceIn(2, most) else 0

            if (wide) {
                val shared = wish.air && wish.calendar && w - 2 * pad >= 270 // with a large text size, the words shrink to fit
                val pair = 2 * small + 2
                val both = if (shared) maxOf(pair, gauge) else (if (wish.air) gauge else 0) + (if (wish.calendar) pair else 0)
                // The temperature gives way first. It is only digits, so it never needs the taller lines.
                val sizes = listOf(46, 38, 32, 26).filter { it <= if (h in 200..260) 38 else 46 }
                fun fits(it: Int, more: Int) = maxOf(line(it, scale), text) + more <= left
                val temp = listOf(both, if (wish.air && wish.calendar) gauge + small else 0, if (wish.air) gauge else small, 0).firstNotNullOfOrNull { more -> sizes.firstOrNull { fits(it, more) } } ?: 20
                // Two lines may stand beside the temperature.
                val spare = listOf(both, gauge + small, gauge, 0).firstOrNull { fits(temp, it) } ?: 0
                val beside = if (2 * text <= maxOf(line(temp, scale), minOf(left - spare, line(temp, scale) + 8))) 2 else 1
                left -= maxOf(line(temp, scale), beside * text)
                val together = shared && take(both)
                val air = together || wish.air && take(gauge)
                val calendar = if (together) 2 else if (!wish.calendar) 0 else if (take(pair)) 2 else if (take(small)) 1 else 0
                val lunar = calendar == 2 && take(small)
                val hours = rows(wish.hours, 46, 7)
                val days = rows(wish.days && hours > 0, 46, 7)
                val times = take(line(TINY, scale) + 6)
                return Plan(true, pad, temp, strip + grow(left), beside == 2 || wish.rain, beside == 2 || !wish.rain, true, air, calendar, together, lunar, hours, days, times)
            }
            // Rain, air quality and one calendar line come before a large temperature.
            val rains = if (wish.rain) text else 0
            val airy = rains + if (wish.air) gauge else 0
            fun fits(it: Int, more: Int) = line(it, scale) <= left * (if (h < 200) 0.55f else 0.36f) && line(it, scale) + more <= left
            val temp = listOf(airy + if (wish.calendar) small + 1 else 0, airy, rains).firstNotNullOfOrNull { more -> listOf(46, 38, 32, 26).firstOrNull { fits(it, more) } } ?: 20
            left -= line(temp, scale)
            val rain = wish.rain && take(text)
            val air = wish.air && take(gauge)
            var calendar = 0
            while (wish.calendar && calendar < 2 && take(small + 1)) calendar++
            val second = rain || !wish.rain && take(text) // rain, or else high and low
            val condition = take(text)
            val place = take(small)
            val lunar = calendar == 2 && take(small)
            val hours = rows(wish.hours, 42, 5)
            val days = rows(wish.days && hours > 0, 42, 5)
            return Plan(false, pad, temp, strip + grow(left), second, condition, place, air, calendar, false, lunar, hours, days)
        }
    }
}
