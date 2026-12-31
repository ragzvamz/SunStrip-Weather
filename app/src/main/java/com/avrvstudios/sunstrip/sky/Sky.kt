package com.avrvstudios.sunstrip.sky

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Where the Sun and Moon are, worked out on the phone. Short formulas from the
 * Astronomical Almanac. Checked against Astronomy Engine for four Indian cities over two
 * years: the Sun is right to a few seconds, the Moon to 2 minutes.
 */
object Sky {
    enum class Body { SUN, MOON, STARS }

    /**
     * [x] is how much of the time from [rise] to [set] has passed, 0 to 1. [phase] is 0 new, 90 first
     * quarter, 180 full. With neither up, [body] is STARS and [next] is the one that rises first.
     */
    data class Scene(val body: Body, val x: Double, val phase: Double, val rise: Long? = null, val set: Long? = null, val next: Body? = null)

    private const val RAD = Math.PI / 180
    private fun s(d: Double) = sin(d * RAD)
    private fun c(d: Double) = cos(d * RAD)
    private fun days(t: Double) = t / 86400 + 2440587.5 - 2451545.0

    private fun sunLongitude(d: Double): Double {
        val g = 357.529 + 0.98560028 * d
        return 280.459 + 0.98564736 * d + 1.915 * s(g) + 0.020 * s(2 * g)
    }

    private fun moonLongitude(d: Double): Double {
        val t = d / 36525
        return 218.32 + 481267.881 * t + 6.29 * s(135.0 + 477198.87 * t) - 1.27 * s(259.3 - 413335.36 * t) +
            0.66 * s(235.7 + 890534.22 * t) + 0.21 * s(269.9 + 954397.74 * t) -
            0.19 * s(357.5 + 35999.05 * t) - 0.11 * s(186.5 + 966404.03 * t)
    }

    /** Height above the visible horizon in degrees, allowing for the bending of light. */
    fun height(t: Double, lat: Double, lon: Double, moon: Boolean): Double {
        val d = days(t)
        val l: Double
        var b = 0.0
        var parallax = 0.0
        if (moon) {
            val k = d / 36525
            l = moonLongitude(d)
            b = 5.13 * s(93.3 + 483202.02 * k) + 0.28 * s(228.2 + 960400.89 * k) -
                0.28 * s(318.3 + 6003.15 * k) - 0.17 * s(217.6 - 407332.21 * k)
            parallax = 0.9508 + 0.0518 * c(135.0 + 477198.87 * k) + 0.0095 * c(259.3 - 413335.36 * k) +
                0.0078 * c(235.7 + 890534.22 * k) + 0.0028 * c(269.9 + 954397.74 * k)
        } else l = sunLongitude(d)
        val e = 23.439 - 3.6e-7 * d
        val ra = atan2(s(l) * c(e) - tan(b * RAD) * s(e), c(l)) / RAD
        val dec = asin(s(b) * c(e) + c(b) * s(e) * s(l)) / RAD
        val hour = 280.46061837 + 360.98564736629 * d + lon - ra
        val a = asin(s(lat) * s(dec) + c(lat) * c(dec) * c(hour)) / RAD
        return a - parallax * c(a) + 0.833
    }

    /** The nearest crossing of the horizon before (-1) or after (+1) [t], or null if none within 25 hours. */
    private fun edge(t: Double, way: Int, lat: Double, lon: Double, moon: Boolean): Double? {
        var a = t
        repeat(300) {
            val b = a + way * 300
            if (height(b, lat, lon, moon) <= 0) {
                var up = a
                var down = b
                repeat(10) { val m = (up + down) / 2; if (height(m, lat, lon, moon) > 0) up = m else down = m }
                return (up + down) / 2
            }
            a = b
        }
        return null
    }

    /** The next rise after [t], for a body that is down. */
    fun rises(t: Long, lat: Double, lon: Double, moon: Boolean): Long? {
        var a = t.toDouble()
        repeat(300) {
            val b = a + 300
            if (height(b, lat, lon, moon) > 0) {
                var down = a
                var up = b
                repeat(10) { val m = (up + down) / 2; if (height(m, lat, lon, moon) > 0) up = m else down = m }
                return ((up + down) / 2).toLong()
            }
            a = b
        }
        return null
    }

    fun riseAndSet(t: Long, lat: Double, lon: Double, moon: Boolean): Pair<Long, Long>? {
        val now = t.toDouble()
        if (height(now, lat, lon, moon) <= 0) return null
        val rise = edge(now, -1, lat, lon, moon) ?: return null
        val set = edge(now, 1, lat, lon, moon) ?: return null
        return rise.toLong() to set.toLong()
    }

    fun isDay(t: Long, lat: Double, lon: Double) = height(t.toDouble(), lat, lon, false) > 0

    fun phase(t: Long): Double {
        val d = days(t.toDouble())
        return ((moonLongitude(d) - sunLongitude(d)) % 360 + 360) % 360
    }

    fun scene(t: Long, lat: Double, lon: Double): Scene {
        for (moon in listOf(false, true)) {
            if (height(t.toDouble(), lat, lon, moon) <= 0) continue
            val path = riseAndSet(t, lat, lon, moon)
            // Up all day, near the poles: follow the local clock from midnight to midnight.
            val x = if (path != null) (t - path.first).toDouble() / (path.second - path.first)
            else (((t + lon * 240) % 86400 + 86400) % 86400) / 86400
            return Scene(if (moon) Body.MOON else Body.SUN, x.coerceIn(0.0, 1.0), phase(t), path?.first, path?.second)
        }
        val (body, rise) = listOf(Body.MOON to rises(t, lat, lon, true), Body.SUN to rises(t, lat, lon, false))
            .filter { it.second != null }.minByOrNull { it.second!! } ?: return Scene(Body.STARS, 0.0, phase(t))
        return Scene(Body.STARS, 0.0, phase(t), rise, edge(rise!! + 120.0, 1, lat, lon, body == Body.MOON)?.toLong(), body)
    }
}
