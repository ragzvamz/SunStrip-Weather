package com.avrvstudios.sunstrip.widget

import kotlin.math.ceil

/**
 * Decides what fits, so that nothing is ever cut. Temperature, sky strip, date and time always
 * show. The rest is added in order of importance while there is room.
 */
data class Plan(
    val wide: Boolean, val pad: Int, val temp: Int, val strip: Int,
    val second: Boolean, val condition: Boolean, val kind: Boolean, val kindBeside: Boolean, val place: Boolean, val air: Boolean, val hours: Int, val days: Int,
) {
    companion object {
        const val SMALL = 12
        const val TEXT = 14
        const val SYMBOL = 22

        /** A taller sky uses up part of the room that nothing else needs. */
        private fun grow(left: Int) = (left / 2).coerceIn(0, 24)

        /** Height of a line of text in dp. */
        fun line(sp: Int, scale: Float) = ceil(sp * 1.36f * scale).toInt()

        fun of(w: Int, h: Int, scale: Float, rain: Boolean, hasAir: Boolean, hasHours: Boolean, hasDays: Boolean = hasHours): Plan {
            val wide = w >= 230 * scale.coerceAtMost(1.25f)
            val pad = if (h < 140) 10 else 14
            val strip = if (h / scale < 120) 20 else if (h < 150) 28 else 40
            var left = h - 2 * pad - strip - 4 - line(SMALL, scale)
            // The temperature is the largest item, and gives way first when the text size is large.
            val row = 2 * line(SMALL, scale) + SYMBOL + 6 // a row of hours or days
            val largest = if (wide && h in 200..260) 38 else 46 // leaves room for the hours
            val temp = listOf(46, 38, 32, 26, 20).filter { it <= largest }.first { it == 20 || line(it, scale) <= left * (if (h < 200) 0.62f else 0.40f) || (wide && line(it, scale) <= left) }
            left -= line(temp, scale)

            fun take(height: Int): Boolean = (left >= height).also { if (it) left -= height }
            fun rows(has: Boolean, width: Int, most: Int) = if (has && take(row)) ((w - 2 * pad) / (width * scale)).toInt().coerceIn(2, most) else 0
            if (wide) {
                // Two lines stand beside the temperature, so they cost no height of their own.
                val beside = line(temp, scale) / line(TEXT, scale)
                val air = hasAir && take(line(TEXT, scale) + 2)
                val hours = rows(hasHours, 46, 7)
                val days = rows(hasDays && hours > 0, 46, 7)
                return Plan(true, pad, temp, strip + grow(left), beside >= 2 || rain, beside >= 2 || !rain, true, true, true, air, hours, days)
            }
            val second = take(line(TEXT, scale)) // rain, or else high and low
            val condition = take(line(TEXT, scale))
            // "Measured" or "Estimate" stands beside the temperature where the width allows.
            val besideFits = (temp * 1.55f + 62) * scale <= w - 2 * pad
            val kind = besideFits || take(line(SMALL, scale))
            val place = take(line(SMALL, scale))
            val air = hasAir && take(2 * line(SMALL, scale) + 2)
            val hours = rows(hasHours, 42, 5)
            val days = rows(hasDays && hours > 0, 42, 5)
            return Plan(false, pad, temp, strip + grow(left), second, condition, kind, besideFits, place, air, hours, days)
        }
    }
}
