package com.avrvstudios.sunstrip

import com.avrvstudios.sunstrip.data.*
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

    @Test fun `cities are covered and named`() {
        assertTrue(Cities.all.all { Cities.covered(it.lat, it.lon) }); assertEquals("Bengaluru", Cities.nameNear(12.90, 77.70)); assertNull(Cities.nameNear(20.0, 70.0))
        assertEquals(Cities.all.map { it.name }.sortedBy { it }, Cities.all.map { it.name })
    }

    @Test fun `the plan never needs more height than there is, at any size`() {
        for (w in 110..420 step 10) for (h in 110..460 step 10) for (s in listOf(1f, 1.15f, 1.3f, 1.5f)) for (rain in listOf(true, false)) {
            val p = Plan.of(w, h, s, rain, true, true)
            var need = 2 * p.pad + p.strip + 4 + Plan.line(Plan.SMALL, s) + maxOf(Plan.line(p.temp, s), if (p.wide) listOf(p.second, p.condition).count { it } * Plan.line(Plan.TEXT, s) else 0)
            if (!p.wide) { listOf(p.second, p.condition).forEach { if (it) need += Plan.line(Plan.TEXT, s) }; listOf(p.kind && !p.kindBeside, p.place).forEach { if (it) need += Plan.line(Plan.SMALL, s) }; if (p.air) need += 2 * Plan.line(Plan.SMALL, s) }
            else if (p.air) need += Plan.line(Plan.TEXT, s)
            listOf(p.hours, p.days).forEach { if (it > 0) need += 2 * Plan.line(Plan.SMALL, s) + Plan.SYMBOL }
            assertTrue("$w x $h at $s needs $need: $p", need <= h)
            if (rain && s <= 1.15f && h >= 130) assertTrue("no rain line at $w x $h at $s: $p", p.second)
        }
    }
}
