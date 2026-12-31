package com.avrvstudios.sunstrip

import com.avrvstudios.sunstrip.data.*
import com.avrvstudios.sunstrip.sky.Panchang
import com.avrvstudios.sunstrip.sky.Sky
import com.avrvstudios.sunstrip.widget.Plan
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class LogicTest {
    @Test fun `sunrise and sunset match Astronomy Engine for Bengaluru`() {
        val (rise, set) = Sky.riseAndSet(1798092000, 12.97, 77.59, false)!!
        assertTrue(abs(rise - 1798074487) < 60); assertTrue(abs(set - 1798115403) < 60)
        val noon = Sky.scene((rise + set) / 2, 12.97, 77.59)
        assertEquals(Sky.Body.SUN, noon.body); assertEquals(0.5, noon.x, 0.01)
        assertEquals(0.0, Sky.scene(rise + 60, 12.97, 77.59).x, 0.01); assertEquals(1.0, Sky.scene(set - 60, 12.97, 77.59).x, 0.01)
        assertNotEquals(Sky.Body.SUN, Sky.scene(set + 600, 12.97, 77.59).body)
    }

    @Test fun `with neither up, the next to rise waits with its times`() {
        // 31 December 2026, 9 pm in Bengaluru: the waning Moon rises after midnight.
        val t = 1798731000L; val s = Sky.scene(t, 12.97, 77.59)
        assertEquals(Sky.Body.STARS, s.body); assertEquals(Sky.Body.MOON, s.next); assertTrue(s.rise!! > t && s.set!! > s.rise!!)
        assertEquals(Sky.Body.MOON, Sky.scene(s.rise!! + 300, 12.97, 77.59).body)
        val noon = Sky.scene(1798092000, 12.97, 77.59); assertEquals((1798092000.0 - noon.rise!!) / (noon.set!! - noon.rise!!), noon.x, 0.001)
    }

    @Test fun `colour scales place each step in its own sixth`() {
        for ((v, at) in listOf(0.0 to 0f, 50.0 to 1 / 6f, 84.0 to 1.68f / 6, 200.0 to 0.5f, 500.0 to 1f, 900.0 to 1f)) assertEquals(at, com.avrvstudios.sunstrip.widget.SkyPainter.along(v, false), 0.01f)
        assertEquals(0.5f, com.avrvstudios.sunstrip.widget.SkyPainter.along(90.0, true), 0.01f)
    }

    @Test fun `good and bad times sit on the path by the clock`() {
        val noon = java.time.LocalDate.of(2026, 12, 31).atTime(11, 0).atZone(india).toEpochSecond() // a Thursday: Rahu Kalam is the sixth eighth of daylight
        val (good, bad) = com.avrvstudios.sunstrip.widget.bands(Panchang.of(noon, 12.97, 77.59, india), Sky.scene(noon, 12.97, 77.59))
        assertTrue(good.good); assertEquals(7 / 15f, good.from, 0.01f); assertEquals(8 / 15f, good.to, 0.01f)
        assertFalse(bad.good); assertEquals(5 / 8f, bad.from, 0.01f); assertEquals(6 / 8f, bad.to, 0.01f)
        val night = noon + 10 * 3600; assertTrue(com.avrvstudios.sunstrip.widget.bands(Panchang.of(night, 12.97, 77.59, india), Sky.scene(night, 12.97, 77.59)).isEmpty())
    }

    @Test fun `every moment of a month gives a position inside the strip`() {
        for (i in 0 until 30 * 48) { val s = Sky.scene(1798092000L + i * 1800, 28.6, 77.2); assertTrue(s.x in 0.0..1.0); assertTrue(s.phase in 0.0..360.0) }
        assertEquals(Sky.Body.SUN, Sky.scene(1782000000, 78.2, 15.6).body) // midnight sun
    }

    @Test fun `only the area is sent`() {
        val a = Api.address(Place("x", 12.9716, 77.5946), "https://s", 1798092000)
        assertTrue(a, a.startsWith("https://s/v1/weather?lat=13.0&lon=77.6&offset="))
    }

    @Test fun `late gaps and old data`() {
        fun ok(min: Int) = Attempt(min * 60L, Trigger.AUTO, Outcome.OK)
        assertEquals(2 to 3, Freshness.onTime(listOf(ok(300), ok(225), ok(150), ok(0)), 60))
        assertFalse(Freshness.isOld(0, 60, 3 * 3600)); assertTrue(Freshness.isOld(0, 60, 3 * 3600 + 1)); assertFalse(Freshness.isOld(0, 360, 11 * 3600))
    }

    private val towns = java.io.File("src/main/assets/places.tsv").readLines().map(Places::parse)

    @Test fun `the place list is complete and searchable`() {
        assertTrue(towns.size > 7000); assertTrue(towns.all { Places.covered(it.place.lat, it.place.lon) })
        fun first(typed: String) = Places.key(typed).let { k -> towns.first { t -> t.keys.any { it.startsWith(k) } }.place.name }
        for (typed in listOf("bangalore", "Bengal", "बेंगलुरु", "బెంగళూరు", "ಬೆಂಗಳೂರು", "பெங்களூர்", "ബെംഗളൂരു")) assertEquals(typed, "Bengaluru", first(typed))
        assertEquals("Mumbai", first("Bombay")); assertEquals("ಬೆಂಗಳೂರು", towns.first { it.place.name == "Bengaluru" }.place.label("kn")); assertEquals("Bengaluru", towns.first { it.place.name == "Bengaluru" }.place.label("en"))
    }

    @Test fun `every area belongs to a listed city, and is found by name`() {
        val cities = towns.filter { it.people >= 100_000 }.associateBy { it.place.name + "|" + it.state }
        val areas = java.io.File("src/main/assets/areas.tsv").readLines().map { Places.area(it, cities) }
        assertTrue("${areas.size}", areas.size > 5000); assertTrue(areas.all { (it.place.city + "|" + it.state) in cities })
        for ((area, city) in listOf("Indiranagar" to "Bengaluru", "Whitefield" to "Bengaluru", "Koramangala" to "Bengaluru", "Bandra" to "Mumbai", "Banjara Hills" to "Hyderabad"))
            assertTrue(area, areas.any { it.place.name!!.startsWith(area) && it.place.city == city })
        assertEquals("ಬೆಂಗಳೂರು", areas.first { it.place.city == "Bengaluru" }.place.cityLabel("kn"))
    }

    private val india = java.time.ZoneId.of("Asia/Kolkata")
    private fun day(m: Int, d: Int, y: Int = 2027) = java.time.LocalDate.of(y, m, d)

    @Test fun `all 25 Ekadashi dates of 2027 match Drik Panchang for Bengaluru`() {
        val drik = listOf(1 to 3, 1 to 18, 2 to 2, 2 to 17, 3 to 4, 3 to 18, 4 to 2, 4 to 17, 5 to 2, 5 to 16, 6 to 1, 6 to 14, 6 to 30, 7 to 14, 7 to 29, 8 to 12, 8 to 28, 9 to 11, 9 to 26, 10 to 11, 10 to 25, 11 to 10, 11 to 24, 12 to 9, 12 to 23)
        val year = (0L until 365).map { day(1, 1).plusDays(it) }.associateWith { Panchang.special(it, 12.97, 77.59, india) }
        assertEquals(drik.map { day(it.first, it.second) }, year.filterValues { it == Panchang.EKADASHI }.keys.toList())
        assertEquals(12, year.values.count { it == Panchang.PURNIMA }); assertEquals(13, year.values.count { it == Panchang.AMAVASYA })
        assertEquals(Panchang.AMAVASYA, year[day(1, 7)]); assertEquals(Panchang.PURNIMA, year[day(1, 22)])
    }

    @Test fun `times of day match the published calendar for 23 December 2026`() {
        fun at(h: Int, m: Int) = day(12, 23, 2026).atTime(h, m).atZone(india).toEpochSecond()
        val p = Panchang.of(at(9, 0), 12.97, 77.59, india)!!
        assertTrue(abs(p.bad.first - at(12, 19)) <= 120); assertTrue(abs(p.bad.last - at(13, 44)) <= 120); assertNull(p.good) // a Wednesday
        assertEquals(13, p.lunarDay); assertTrue(abs(p.lunarDayEnds - at(10, 47)) <= 150)
        assertNotNull(Panchang.of(at(9, 0) + 86400, 12.97, 77.59, india)!!.good)
    }

    @Test fun `the plan never needs more height than there is, at any size`() {
        for (w in 110..420 step 10) for (h in 110..460 step 10) for (s in listOf(1f, 1.15f, 1.3f, 1.5f)) for (rain in listOf(true, false)) for (lead in listOf(Plan.LATIN, Plan.INDIC)) for (cal in listOf(false, true)) {
            val p = Plan.of(w, h, s, Plan.Wish(rain, true, true, true, cal, lead))
            val text = Plan.line(Plan.TEXT, s, lead); val small = Plan.line(Plan.SMALL, s, lead); val gauge = small + Plan.BAR
            val beside = listOf(p.second, p.condition).count { it } * text
            var need = 2 * p.pad + p.strip + 4 + small + (if (p.wide) maxOf(Plan.line(p.temp, s), beside) else Plan.line(p.temp, s) + beside + if (p.place) small else 0)
            need += if (p.shared) maxOf(gauge, 2 * small) else (if (p.air) gauge else 0) + p.calendar * small
            if (p.lunar) need += small
            if (p.times) need += Plan.line(Plan.TINY, s)
            // The calendar must never push out the air quality.
            if (cal && lead == Plan.LATIN && s <= 1.15f && h >= 160 && (w >= 300 || h >= 190)) assertTrue("$w x $h at $s: $p", p.air && (p.calendar > 0 || rain && !p.wide))
            listOf(p.hours, p.days).forEach { if (it > 0) need += 2 * small + Plan.SYMBOL }
            if (lead == Plan.LATIN || h >= 130 || s <= 1.15f) assertTrue("$w x $h at $s ($lead) needs $need: $p", need <= h)
            if (rain && s <= 1.15f && h >= 140) assertTrue("no rain line at $w x $h at $s: $p", p.second)
        }
    }
}
