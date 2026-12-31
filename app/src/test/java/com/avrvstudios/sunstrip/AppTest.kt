package com.avrvstudios.sunstrip

import android.app.AlarmManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import com.avrvstudios.sunstrip.data.*
import com.avrvstudios.sunstrip.refresh.Refresher
import com.avrvstudios.sunstrip.refresh.Schedule
import com.avrvstudios.sunstrip.sky.Sky
import com.avrvstudios.sunstrip.widget.Appearance
import com.avrvstudios.sunstrip.widget.SkyPainter
import com.avrvstudios.sunstrip.widget.Style
import com.avrvstudios.sunstrip.widget.SunStripWidget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class AppTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = Store(context)
    private val now get() = Refresher.now()
    private val out = File("build/shots").apply { mkdirs() }

    @Before fun ready() {
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
        if (!androidx.work.WorkManager.isInitialized()) androidx.work.WorkManager.initialize(context, androidx.work.Configuration.Builder().build())
        store.place = Place("Bengaluru", 12.97, 77.59)
    }

    private fun save(name: String, b: Bitmap) = File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun texts(v: View): List<TextView> = when (v) { is TextView -> if (v.visibility == View.VISIBLE) listOf(v) else emptyList(); is ViewGroup -> if (v.visibility != View.VISIBLE) emptyList() else (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }; else -> emptyList() }

    @OptIn(ExperimentalGlanceApi::class)
    private fun draw(name: String, w: Int, h: Int): List<TextView> {
        val views = runBlocking { SunStripWidget().compose(context, size = DpSize(w.dp, h.dp)) }
        val d = context.resources.displayMetrics.density
        val frame = FrameLayout(context)
        frame.addView(views.apply(context, frame))
        frame.measure(View.MeasureSpec.makeMeasureSpec((w * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((h * d).toInt(), View.MeasureSpec.EXACTLY))
        frame.layout(0, 0, frame.measuredWidth, frame.measuredHeight)
        val b = Bitmap.createBitmap(frame.measuredWidth, frame.measuredHeight, Bitmap.Config.ARGB_8888)
        frame.draw(Canvas(b)); save(name, b)
        val shown = texts(frame).filter { it.text.isNotEmpty() }
        for (t in shown) {
            val at = IntArray(2).also { var v: View = t; while (v !== frame) { it[0] += v.left; it[1] += v.top; v = v.parent as View
                assertTrue("$name: '${t.text}' is cut by the box around it", it[1] >= 0 && it[1] + t.height <= v.height + 1 && it[0] + t.width <= v.width + 1) } }
            val l = t.layout ?: throw AssertionError("$name: '${t.text}' was not laid out")
            assertTrue("$name: '${t.text}' is cut at the bottom", at[1] + t.height <= frame.height && l.height <= t.height + 1)
            assertTrue("$name: '${t.text}' is too wide (${l.getLineWidth(0)} in ${t.width})", l.getLineWidth(0) <= t.width + 1 && l.getLineEnd(0) >= t.text.length && l.getEllipsisCount(0) == 0)
        }
        return shown
    }

    private val sizes = listOf(140 to 150, 165 to 190, 165 to 300, 300 to 110, 340 to 160, 340 to 230, 340 to 400)
    private fun all(tag: String) = sizes.forEach { (w, h) ->
        val t = draw("$tag-${w}x$h", w, h).map { it.text.toString() }
        assertTrue("date missing at $w x $h: $t", t.any { Regex("\\d{2}-[A-Z][a-z]{2}-\\d{2} ").containsMatchIn(it) })
    }

    @Test fun widgetByDay() { store.saveWeather(sample(now), now); all("day") }

    @Test @Config(qualifiers = "w411dp-h891dp-night-xhdpi") fun widgetByNight() { store.saveWeather(sample(now, 18.0, "estimate", "clear"), now); all("night") }

    @Test fun widgetWithEstimatedAir() {
        store.saveWeather(sample(now).replace(Regex("\"station\":\\{\"name\"[^}]*\\}"), "\"station\":null"), now)
        assertTrue(draw("estimate-340x230", 340, 230).any { it.text.startsWith("AQI ~84") })
    }

    @Test fun widgetWithRain() {
        store.saveWeather(sample(now, condition = "cloudy", rain = """{"expected":true,"now":false,"startsAt":${now + 4 * 3600},"chance":80}"""), now)
        sizes.forEach { (w, h) -> assertTrue("no rain line at $w x $h", draw("rain-${w}x$h", w, h).any { it.text.startsWith("Rain likely") }) }
    }

    @Test fun rainNamesAPartOfTheDay() {
        val day = java.time.LocalDate.of(2026, 7, 6).atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond()
        fun line(seen: Int, starts: Int) = Weather.parse(sample(day + seen * 3600, rain = """{"expected":true,"now":false,"startsAt":${day + starts * 3600L},"chance":null}""")).let { com.avrvstudios.sunstrip.ui.Words.rain(context, it, day + seen * 3600).first() }
        assertEquals(listOf("Rain likely soon", "Rain likely in the afternoon", "Rain likely in the evening", "Rain likely tonight", "Rain likely in the morning"),
            listOf(line(9, 10), line(9, 14), line(9, 18), line(16, 26), line(20, 31)))
    }

    @Test fun widgetWithLargeText() { RuntimeEnvironment.setFontScale(1.3f); store.saveWeather(sample(now, condition = "thunder"), now); all("large") }

    @Test fun widgetStyles() {
        store.saveWeather(sample(now), now); store.calendar = true
        for (s in Style.entries) for (a in listOf(Appearance.LIGHT, Appearance.DARK)) { store.style = s; store.appearance = a; draw("style-$s-$a-340x230", 340, 230); draw("style-$s-$a-165x300", 165, 300) }
    }

    /** Sharp pictures for the store listing. */
    @Test @Config(qualifiers = "w411dp-h891dp-xxxhdpi") fun storePictures() {
        val calm = """{"pm25":21.4,"at":$now,"estimated":false,"main":"PM2.5","station":{"name":"BTM Layout, Bengaluru","km":6},"india":{"value":46,"rating":"good"}}"""
        store.saveWeather(sample(now, 26.0, air = calm), now); draw("store-day", 340, 230); draw("store-big", 340, 400)
        for (s in Style.entries) { store.style = s; draw("store-$s", 340, 160) }
        store.style = Style.GLASS; store.appearance = Appearance.DARK; draw("store-dark", 340, 230)
        store.appearance = Appearance.LIGHT; store.calendar = true; draw("store-calendar", 340, 230); store.calendar = false
        store.saveWeather(sample(now, 24.0, condition = "cloudy", rain = """{"expected":true,"now":false,"startsAt":${now + 4 * 3600},"chance":null}""", air = calm), now); draw("store-rain", 340, 230)
        for (l in listOf("hi", "te", "kn", "ta", "ml")) { store.language = l; draw("store-$l", 340, 160) }
    }

    @Test fun widgetWithCalendar() { store.saveWeather(sample(now), now); store.calendar = true; all("calendar")
        for ((w, h) in sizes) if (h >= 160) {
            val t = draw("both-${w}x$h", w, h).map { it.text.toString() }
            assertTrue("air quality is missing at $w x $h: $t", t.any { it.startsWith("AQI 84") } && t.any { it.startsWith("PM2.5 32") })
            assertTrue("the calendar is missing at $w x $h: $t", t.any { it.startsWith("Rahu") })
        }
    }

    @Test fun airQualityCanBeHidden() {
        store.saveWeather(sample(now), now); store.showPm = false
        assertTrue(draw("aqi-340x230", 340, 230).any { it.text.contains("AQI 84 · Satisfactory") }); store.showAqi = false
        assertTrue(draw("noair-340x230", 340, 230).none { it.text.contains("AQI") || it.text.contains("PM2.5") })
        store.fahrenheit = true; assertTrue(draw("f-340x230", 340, 230).any { it.text.toString() == "73°F" })
    }

    @Test fun widgetWithOldData() { store.saveWeather(sample(now - 5 * 3600), now - 5 * 3600); assertTrue(draw("old-340x160", 340, 160).any { it.text.startsWith("Old · ") }) }

    @Test fun widgetBeforeSetup() { store.place = null; assertEquals("Tap to choose a place", draw("empty-165x190", 165, 190).single().text.toString()) }

    @Test fun skies() {
        val b = Bitmap.createBitmap(1400, 640, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val list = listOf(0.0, 0.1, 0.5, 0.85, 1.0).map { Sky.Scene(Sky.Body.SUN, it, 0.0) to "clear" } +
            listOf("partly_cloudy", "cloudy", "heavy_rain", "thunder", "fog").map { Sky.Scene(Sky.Body.SUN, 0.4, 0.0) to it } +
            listOf(40.0, 90.0, 135.0, 180.0, 225.0, 270.0, 320.0).map { Sky.Scene(Sky.Body.MOON, it / 360, it) to "clear" } + listOf(Sky.Scene(Sky.Body.STARS, 0.0, 250.0, 0, 9, Sky.Body.MOON) to "light_rain")
        // The strip has no background, so every body must show on white and on black.
        for ((side, colors) in listOf(0xFFFFFFFF.toInt() to 0xFF565B66.toInt(), 0xFF0E1014.toInt() to 0xFFA9AFBA.toInt()).withIndex()) {
            c.drawRect(side * 700f, 0f, side * 700f + 700, 640f, android.graphics.Paint().apply { color = colors.first })
            val tint = android.graphics.Paint().apply { colorFilter = android.graphics.PorterDuffColorFilter(colors.second, android.graphics.PorterDuff.Mode.SRC_IN) }
            list.forEachIndexed { i, (s, w) -> val x = side * 700 + 20f + (i % 2) * 345; val y = 12f + (i / 2) * 50; c.drawBitmap(SkyPainter.path(312f, 40f, 1f, s), x, y, tint); c.drawBitmap(SkyPainter.body(312f, 40f, 1f, s, w), x, y, null) }
            listOf("clear", "partly_cloudy", "cloudy", "fog", "light_rain", "rain", "heavy_rain", "thunder", "snow").forEachIndexed { i, w -> c.drawBitmap(SkyPainter.symbol(26f, 2.6f, w, true), side * 700 + 12f + i * 74, 480f, null); c.drawBitmap(SkyPainter.symbol(26f, 2.6f, w, false), side * 700 + 12f + i * 74, 560f, null) }
        }
        save("skies", b)
    }

    @Test fun pages() {
        fun shot(name: String) {
            val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
            val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); save(name, b); a.finish()
        }
        store.saveWeather(sample(now), now); repeat(8) { store.log(Attempt(now - (8 - it) * 3600, if (it == 3) Trigger.BACKUP else Trigger.AUTO, if (it == 5) Outcome.OFFLINE else Outcome.OK)) }
        shot("page-main"); store.place = null; shot("page-setup")
    }

    @Test fun `a failed refresh keeps the last weather and is logged`() = runBlocking {
        store.saveWeather(sample(now, 21.0), now - 100)
        assertEquals(Outcome.SERVER, Refresher.refresh(context, Trigger.AUTO) { throw Api.Failure(Outcome.SERVER) })
        assertEquals(Outcome.SERVER, Refresher.refresh(context, Trigger.AUTO) { "not weather" })
        assertEquals(21.0, store.weather!!.temp, 0.0); assertEquals(listOf(Outcome.SERVER, Outcome.SERVER), store.history.map { it.outcome })
        val alarm = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.single()
        assertTrue(alarm.triggerAtMs / 1000 - now in 17 * 60..18 * 60) // 30 minutes at the very latest
    }

    @Test fun `a good refresh saves the weather and sets the backup alarm`() = runBlocking {
        assertTrue(Schedule.due(context))
        assertEquals(Outcome.OK, Refresher.refresh(context, Trigger.TAP) { sample(now, 25.0) })
        assertEquals(25.0, store.weather!!.temp, 0.0); assertFalse(Schedule.due(context))
        val alarm = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.single()
        assertTrue(alarm.triggerAtMs / 1000 - now in 39 * 60..40 * 60) // 70 minutes at the very latest
    }

    @Test fun `weather for a place that was just changed is thrown away`() = runBlocking {
        Refresher.refresh(context, Trigger.TAP) { store.place = Place("Delhi", 28.61, 77.21); sample(now) }
        assertNull(store.weather)
    }
}
