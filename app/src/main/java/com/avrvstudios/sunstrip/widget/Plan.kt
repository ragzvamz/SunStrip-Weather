package com.avrvstudios.sunstrip.widget

import kotlin.math.ceil

/**
 * Decides what fits, so that nothing is ever cut. Temperature, sky strip, date and time always
 * show. The rest is added in order of importance while there is room.
 */
data class Plan(
    val wide: Boolean, val pad: Int, val temp: Int, val strip: Int,
    val second: Boolean, val condition: Boolean, val kind: Boolean, val kindBeside: Boolean, val place: Boolean,
    /** Lines of the Hindu calendar. */
    val calendar: Int, val air: Boolean, val hours: Int, val days: Int,
) {
    /** What there is to show, and how tall the script of the language is. */
    data class Wish(val rain: Boolean, val air: Boolean, val hours: Boolean, val days: Boolean = hours, val calendar: Int = 0, val leading: Float = LATIN)

    companion object {
        const val SMALL = 12
        const val TEXT = 14
        const val SYMBOL = 22
        /** Height of a line for each unit of text size. Indian scripts reach further up and down. */
        const val LATIN = 1.36f
        const val INDIC = 1.75f

        /** A taller sky uses up part of the room that nothing else needs. */
        private fun grow(left: Int) = (left / 2).coerceIn(0, 24)

        /** Height of a line of text in dp. */
        fun line(sp: Int, scale: Float, leading: Float = LATIN) = ceil(sp * leading * scale).toInt()

        fun of(w: Int, h: Int, scale: Float, wish: Wish): Plan {
            val wide = w >= 230 * scale.coerceAtMost(1.25f)
            val pad = if (h < 140) 10 else 14
            val text = line(TEXT, scale, wish.leading)
            val small = line(SMALL, scale, wish.leading)
            val strip = if (h / scale < 120) 20 else if (h < 150) 28 else 40
            var left = h - 2 * pad - strip - 4 - small
            val row = 2 * small + SYMBOL + 6 // a row of hours or days
            val largest = if (wide && h in 200..260) 38 else 46 // leaves room for the hours
            // The temperature is the largest item, and gives way first when the text size is large.
            // It is only digits, so it never needs the taller lines.
            val temp = listOf(46, 38, 32, 26, 20).filter { it <= largest }.first { it == 20 || (line(it, scale) <= left * (if (h < 200) 0.62f else 0.40f) && (!wish.rain || line(it, scale) + text <= left)) || (wide && line(it, scale) <= left) }
            // Two lines may stand beside the temperature on wide widgets.
            val beside = if (!wide) 0 else if (2 * text <= maxOf(line(temp, scale), minOf(left, line(temp, scale) + 8))) 2 else 1
            left -= if (wide) maxOf(line(temp, scale), beside * text) else line(temp, scale)

            fun take(height: Int): Boolean = (left >= height).also { if (it) left -= height }
            fun rows(has: Boolean, width: Int, most: Int) = if (has && take(row)) ((w - 2 * pad) / (width * scale)).toInt().coerceIn(2, most) else 0
            fun calendar(): Int { var n = 0; while (n < wish.calendar && take(small)) n++; return n }
            if (wide) {
                val calendar = calendar()
                val air = wish.air && take(text + 2)
                val hours = rows(wish.hours, 46, 7)
                val days = rows(wish.days && hours > 0, 46, 7)
                return Plan(true, pad, temp, strip + grow(left), beside == 2 || wish.rain, beside == 2 || !wish.rain, true, true, true, calendar, air, hours, days)
            }
            val second = take(text) // rain, or else high and low
            val calendar = calendar()
            val condition = take(text)
            // "Measured" or "Estimate" stands beside the temperature where the width allows.
            val besideFits = (temp * 1.55f + 62) * scale <= w - 2 * pad && line(temp, scale) >= small
            val kind = besideFits || take(small)
            val place = take(small)
            val air = wish.air && take(2 * small + 2)
            val hours = rows(wish.hours, 42, 5)
            val days = rows(wish.days && hours > 0, 42, 5)
            return Plan(false, pad, temp, strip + grow(left), second, condition, kind, besideFits, place, calendar, air, hours, days)
        }
    }
}
