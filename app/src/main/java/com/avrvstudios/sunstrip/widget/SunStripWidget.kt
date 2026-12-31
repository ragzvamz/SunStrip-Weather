package com.avrvstudios.sunstrip.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.avrvstudios.sunstrip.MainActivity
import com.avrvstudios.sunstrip.R
import com.avrvstudios.sunstrip.data.Freshness
import com.avrvstudios.sunstrip.data.Place
import com.avrvstudios.sunstrip.data.Store
import com.avrvstudios.sunstrip.data.Weather
import com.avrvstudios.sunstrip.refresh.Refresher
import com.avrvstudios.sunstrip.refresh.Schedule
import com.avrvstudios.sunstrip.sky.Panchang
import com.avrvstudios.sunstrip.sky.Sky
import com.avrvstudios.sunstrip.ui.Words
import kotlin.math.roundToInt

class SunStripWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent {
        // Read again each time a redraw is asked for, even while this widget is still in memory.
        val version by Refresher.redraws.collectAsState()
        // key() throws the old drawing away. Passing the number on is not enough: Compose skips
        // a function whose only changed input is one that it never reads.
        key(version) { Content() }
    }
}

class WidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = SunStripWidget()
    override fun onEnabled(context: Context) { super.onEnabled(context); Schedule.start(context) }
}

/** Writes lines in the chosen style, each made small enough to show whole. */
private class Pen(val context: Context, val store: Store, val fit: Fit) {
    private val style = store.style
    private val look = store.appearance
    val ink = style.ink(look)
    val soft = style.soft(look)
    val rain = style.rain(look)
    val background = style.background(look)
    val plain = style.plain
    val density = context.resources.displayMetrics.density

    @Composable
    fun Line(text: String, room: Float, sp: Int, color: ColorProvider, weight: FontWeight = FontWeight.Normal) =
        Text(text, style = TextStyle(color, fit.size(text, room, sp, weight != FontWeight.Normal).sp, weight), maxLines = 1)
}

@Composable
private fun Content() {
    val outer = LocalContext.current
    val context = Words.local(outer)
    val store = Store(context)
    val pen = Pen(context, store, Fit(context))
    val place = store.place
    val weather = store.weather
    // A tap anywhere opens the page, which starts the refresh.
    val open = actionStartActivity(Intent(outer, MainActivity::class.java).setAction(MainActivity.TAP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    Box(
        GlanceModifier.fillMaxSize().background(ImageProvider(pen.background), ContentScale.FillBounds).clickable(open),
        contentAlignment = Alignment.Center,
    ) {
        if (place == null || weather == null) {
            Text(context.getString(if (place == null) R.string.set_place else R.string.no_data), style = TextStyle(pen.ink, 15.sp, FontWeight.Medium, textAlign = TextAlign.Center))
        } else Face(context, pen, weather, place, Refresher.now())
    }
}

@Composable
private fun Face(context: Context, pen: Pen, w: Weather, place: Place, now: Long) {
    val store = pen.store
    val fit = pen.fit
    val size = LocalSize.current
    val width = size.width.value.roundToInt()
    val height = size.height.value.roundToInt()
    val indic = Words.language(context) != "en"
    val panchang = if (store.calendar) Panchang.of(now, place.lat, place.lon) else null
    val coming = w.hours.filter { it.t > now }
    val air = w.air?.takeIf { store.showPm && it.pm25 != null || store.showAqi }
    val plan = Plan.of(width, height, context.resources.configuration.fontScale, Plan.Wish(w.rainAt(now) != null, air != null, coming.isNotEmpty(), w.days.size > 1, panchang != null, if (indic) Plan.INDIC else Plan.LATIN))
    val full = (width - 2 * plan.pad).toFloat()
    val degrees = Words.degrees(context, w.temp, plan.wide)
    // Room to the right of the temperature on wide widgets.
    val side = if (plan.wide) full - fit.width(degrees, plan.temp.toFloat(), true) - 10 else full
    val rain = Words.rain(context, w, now).takeIf { it.isNotEmpty() }?.let { fit.wording(it, side, true) }
    val second = rain ?: Words.highLow(context, w)
    val old = Freshness.isOld(store.updatedAt, store.everyMinutes, now)
    val stamp = (if (old) context.getString(R.string.old) + " · " else "") + Words.stamp(context, store.updatedAt)
    val name = Words.place(context, place)
    val both = listOfNotNull(Words.city(context, place)?.let { "$name, $it" }, name)

    val condition: @Composable () -> Unit = { if (plan.condition) pen.Line(Words.condition(context, w.condition), side, Plan.TEXT, pen.ink, FontWeight.Medium) }
    val change: @Composable () -> Unit = { if (plan.second && second != null) pen.Line(second, side, Plan.TEXT, if (rain != null) pen.rain else pen.soft, if (rain != null) FontWeight.Bold else FontWeight.Normal) }

    // Glance quietly drops whatever comes after the tenth item of a column, so this one has three parts.
    Column(GlanceModifier.fillMaxSize().padding(plan.pad.dp)) {
        Column(GlanceModifier.fillMaxWidth()) {
            if (plan.wide) Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(degrees, style = TextStyle(pen.ink, plan.temp.sp, FontWeight.Bold), maxLines = 1)
                Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.End) { condition(); change() }
            } else {
                if (plan.place) pen.Line(name, full, Plan.SMALL, pen.soft)
                pen.Line(degrees, full, plan.temp, pen.ink, FontWeight.Bold)
                condition()
                change()
            }
            if (plan.lunar && panchang != null) pen.Line(lunar(context, panchang), full, Plan.SMALL, pen.ink, if (panchang.special != null) FontWeight.Medium else FontWeight.Normal)
            if (plan.shared && air != null && panchang != null) Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val half = full * 0.46f
                Air(pen, air, half)
                Spacer(GlanceModifier.width((full * 0.04f).dp))
                Times(pen, panchang, 2, full * 0.5f - 1, plan.lunar)
            } else {
                if (plan.air && air != null) { Air(pen, air, full); Spacer(GlanceModifier.height(3.dp)) }
                if (plan.calendar > 0 && panchang != null) Times(pen, panchang, plan.calendar, full, plan.lunar)
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        if (plan.hours > 0) {
            Strip(pen, coming.take(plan.hours).map { Cell(Words.hour(context, it.t), it.condition, Sky.isDay(it.t, place.lat, place.lon), Words.degrees(context, it.temp)) }, full / plan.hours - 2)
            Spacer(GlanceModifier.defaultWeight())
        }
        if (plan.days > 0) {
            Strip(pen, w.days.drop(1).take(plan.days).map { Cell(Words.day(context, it.date), it.condition, true, Words.degrees(context, it.high) + " " + Words.degrees(context, it.low)) }, full / plan.days - 2)
            Spacer(GlanceModifier.defaultWeight())
        }
        Column(GlanceModifier.fillMaxWidth()) {
            val scene = Sky.scene(now, place.lat, place.lon)
            Heavens(pen, plan, full, scene, w.condition, bands(panchang, scene))
            Spacer(GlanceModifier.height(4.dp))
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val stampSize = fit.size(stamp, if (plan.wide) full * 0.7f else full, Plan.SMALL, old)
                if (plan.wide) {
                    // "Area, City" where both fit, or else the area alone.
                    val room = full - fit.width(stamp, stampSize, old) - 6
                    val shown = fit.wording(both, room, false)
                    Text(shown, GlanceModifier.defaultWeight(), TextStyle(pen.soft, fit.size(shown, room, Plan.SMALL).sp), maxLines = 1)
                }
                Text(stamp, style = TextStyle(if (old) pen.ink else pen.soft, stampSize.sp, if (old) FontWeight.Bold else FontWeight.Normal), maxLines = 1)
            }
        }
    }
}

/** The path of the Sun or Moon across the whole widget. Its rise and set times stand below where there is room. */
@Composable
private fun Heavens(pen: Pen, plan: Plan, full: Float, scene: Sky.Scene, condition: String?, bands: List<SkyPainter.Band>) {
    val c = pen.context
    val whole = GlanceModifier.fillMaxWidth().height(plan.strip.dp)
    Box(whole) {
        Image(ImageProvider(SkyPainter.path(full, plan.strip.toFloat(), pen.density, scene)), null, whole, ContentScale.FillBounds, ColorFilter.tint(pen.soft))
        Image(ImageProvider(SkyPainter.body(full, plan.strip.toFloat(), pen.density, scene, condition, pen.plain, bands)), Words.sky(c, scene) + ", " + Words.condition(c, condition), whole, ContentScale.FillBounds)
    }
    if (plan.times && scene.rise != null && scene.set != null) Row(GlanceModifier.fillMaxWidth()) {
        Text("↑ " + Words.time(c, scene.rise), GlanceModifier.defaultWeight(), TextStyle(pen.soft, Plan.TINY.sp), maxLines = 1)
        Text(Words.time(c, scene.set) + " ↓", style = TextStyle(pen.soft, Plan.TINY.sp), maxLines = 1)
    }
}

/** The good and bad times as parts of the Sun's path. At night the path is the Moon's, so there are none. */
internal fun bands(p: Panchang.Day?, scene: Sky.Scene): List<SkyPainter.Band> {
    if (p == null || scene.body != Sky.Body.SUN || scene.rise == null || scene.set == null) return emptyList()
    fun at(t: Long) = ((t - scene.rise).toFloat() / (scene.set - scene.rise)).coerceIn(0f, 1f)
    return listOfNotNull(p.good?.let { SkyPainter.Band(at(it.first), at(it.last), true) }, SkyPainter.Band(at(p.bad.first), at(p.bad.last), false))
}

/** AQI and PM2.5, each a number over its own colour scale. */
@Composable
private fun Air(pen: Pen, air: Weather.Air, room: Float) {
    val store = pen.store
    val word = Words.rating(pen.context, air.rating)
    val list = listOfNotNull(
        // The sign ~ marks an estimate, for places with no official monitor nearby.
        if (store.showAqi) (if (air.station == null) "AQI ~${air.aqi}" else "AQI ${air.aqi}").let { listOf("$it · $word", it) } to SkyPainter.along(air.aqi.toDouble(), false) else null,
        if (store.showPm && air.pm25 != null) "PM2.5 ${air.pm25.roundToInt()}".let { listOf("$it µg/m³", it) } to SkyPainter.along(air.pm25, true) else null,
    )
    val width = (room - 10 * (list.size - 1)) / list.size
    val shown = list.map { (words, at) -> (words.firstOrNull { pen.fit.width(it, 12f, true) <= width } ?: words.last()) to at }
    val size = shown.minOf { pen.fit.size(it.first, width, Plan.SMALL, true) }
    Row {
        shown.forEachIndexed { i, (label, at) ->
            if (i > 0) Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.width(width.dp)) {
                Text(label, style = TextStyle(pen.ink, size.sp, FontWeight.Medium), maxLines = 1)
                Image(ImageProvider(SkyPainter.gauge(width, Plan.BAR.toFloat(), pen.density, at)), null, GlanceModifier.width(width.dp).height(Plan.BAR.dp), ContentScale.FillBounds)
            }
        }
    }
}

private fun lunar(c: Context, p: Panchang.Day) =
    p.special?.let { Words.special(c, it) } ?: c.getString(R.string.until, Words.lunarDay(c, p.lunarDay), Words.time(c, p.lunarDayEnds))

/** The good and bad times of the day. The bad one always shows. */
@Composable
private fun Times(pen: Pen, p: Panchang.Day, lines: Int, room: Float, named: Boolean) {
    val c = pen.context
    val bad = listOf(c.getString(R.string.rahu, Words.span(c, p.bad)), c.getString(R.string.rahu_short, Words.span(c, p.bad)), c.getString(R.string.rahu_short, Words.brief(c, p.bad)))
    val good = p.good?.let { listOf(c.getString(R.string.abhijit, Words.span(c, it)), c.getString(R.string.abhijit, Words.brief(c, it))) }
    Column {
        // The first of two lines is a special day that has no line of its own, or else the good time.
        if (lines == 2) {
            if (p.special != null && !named) pen.Line(Words.special(c, p.special), room, Plan.SMALL, pen.ink, FontWeight.Bold)
            else if (good != null) Time(pen, good, true, room)
            else if (!named) pen.Line(pen.fit.wording(listOf(lunar(c, p), Words.lunarDay(c, p.lunarDay)), room, false), room, Plan.SMALL, pen.ink)
        }
        Time(pen, bad, false, room)
    }
}

@Composable
private fun Time(pen: Pen, words: List<String>, good: Boolean, room: Float) {
    val left = room - Plan.SMALL - 5
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(SkyPainter.mark(Plan.SMALL.toFloat(), pen.density, good)), null, GlanceModifier.size(Plan.SMALL.dp))
        Spacer(GlanceModifier.width(4.dp))
        pen.Line(words.firstOrNull { pen.fit.width(it, 12f, false) <= left } ?: words.last(), left, Plan.SMALL, pen.ink)
    }
}

private class Cell(val head: String, val condition: String?, val day: Boolean, val foot: String)

/** A row of hours or days. */
@Composable
private fun Strip(pen: Pen, cells: List<Cell>, room: Float) {
    Row(GlanceModifier.fillMaxWidth()) {
        cells.forEach {
            Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                pen.Line(it.head, room, Plan.SMALL, pen.soft)
                Image(ImageProvider(SkyPainter.symbol(Plan.SYMBOL.toFloat(), pen.density, it.condition, it.day)), Words.condition(pen.context, it.condition), GlanceModifier.size(Plan.SYMBOL.dp))
                pen.Line(it.foot, room, Plan.SMALL, pen.ink, FontWeight.Medium)
            }
        }
    }
}
