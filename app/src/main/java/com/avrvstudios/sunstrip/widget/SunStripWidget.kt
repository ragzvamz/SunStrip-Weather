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
    val air = w.air?.takeIf { store.showPm || store.showAqi }
    val plan = Plan.of(width, height, context.resources.configuration.fontScale, Plan.Wish(w.rainAt(now) != null, air != null, coming.isNotEmpty(), w.days.size > 1, if (panchang != null) 2 else 0, if (indic) Plan.INDIC else Plan.LATIN))
    val full = (width - 2 * plan.pad).toFloat()
    val degrees = Words.degrees(context, w.temp, plan.wide)
    val kind = context.getString(if (w.measured) R.string.measured else R.string.estimate)
    // Room to the right of the temperature on wide widgets.
    val side = if (plan.wide) full - fit.width(degrees, plan.temp.toFloat(), true) - fit.width(kind, Plan.SMALL.toFloat(), false) - 16 else full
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
        Column(GlanceModifier.fillMaxWidth()) { if (plan.wide) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(degrees, style = TextStyle(pen.ink, plan.temp.sp, FontWeight.Bold), maxLines = 1)
                Spacer(GlanceModifier.width(6.dp))
                Text(kind, style = TextStyle(pen.soft, Plan.SMALL.sp), maxLines = 1)
                Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.End) { condition(); change() }
            }
            Calendar(pen, panchang, plan.calendar, full, true)
            if (plan.air && air != null) pen.Line(fit.wording(Words.air(context, air, store.showPm, store.showAqi), full, false), full, Plan.TEXT, pen.soft)
        } else {
            if (plan.place) pen.Line(name, full, Plan.SMALL, pen.soft)
            Row(verticalAlignment = Alignment.CenterVertically) {
                pen.Line(degrees, full, plan.temp, pen.ink, FontWeight.Bold)
                if (plan.kind && plan.kindBeside) {
                    Spacer(GlanceModifier.width(6.dp))
                    pen.Line(kind, full - fit.width(degrees, plan.temp.toFloat(), true) - 6, Plan.SMALL, pen.soft)
                }
            }
            Column {
                if (plan.kind && !plan.kindBeside) pen.Line(kind, full, Plan.SMALL, pen.soft)
                condition()
                change()
                if (plan.air && air != null) {
                    // Both numbers share the first line, and the word for them has the second.
                    val first = listOfNotNull("PM2.5 ${air.pm25.roundToInt()}".takeIf { store.showPm }, "AQI ${air.aqi}".takeIf { store.showAqi }).joinToString(" · ")
                    pen.Line(if (store.showAqi) first else "$first µg/m³", full, Plan.SMALL, pen.soft)
                    pen.Line(Words.rating(context, air.rating), full, Plan.SMALL, pen.ink, FontWeight.Medium)
                }
            }
            Calendar(pen, panchang, plan.calendar, full, false)
        } }
        Spacer(GlanceModifier.defaultWeight())
        if (plan.hours > 0) {
            Strip(pen, coming.take(plan.hours).map { Cell(Words.hour(context, it.t), it.condition, Sky.isDay(it.t, place.lat, place.lon), Words.degrees(context, it.temp)) }, full / plan.hours - 2)
            Spacer(GlanceModifier.defaultWeight())
        }
        if (plan.days > 0) {
            Strip(pen, w.days.drop(1).take(plan.days).map { Cell(Words.day(context, it.date), it.condition, true, Words.degrees(context, it.high) + " " + Words.degrees(context, it.low)) }, full / plan.days - 2)
            Spacer(GlanceModifier.defaultWeight())
        }
        val scene = Sky.scene(now, place.lat, place.lon)
        val bands = if (panchang != null && scene.body == Sky.Body.SUN) bands(panchang, now, place) else emptyList()
        Column(GlanceModifier.fillMaxWidth()) {
        val whole = GlanceModifier.fillMaxWidth().height(plan.strip.dp)
        Box(whole) {
            Image(ImageProvider(SkyPainter.path(full, plan.strip.toFloat(), pen.density, scene)), null, whole, ContentScale.FillBounds, ColorFilter.tint(pen.soft))
            Image(
                ImageProvider(SkyPainter.body(full, plan.strip.toFloat(), pen.density, scene, w.condition, pen.plain, bands)),
                Words.sky(context, scene) + ", " + Words.condition(context, w.condition), whole, ContentScale.FillBounds,
            )
        }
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

/** The good and bad times as parts of the Sun's path. */
internal fun bands(p: Panchang.Day, now: Long, place: Place): List<SkyPainter.Band> {
    val (rise, set) = Sky.riseAndSet(now, place.lat, place.lon, false) ?: return emptyList()
    fun at(t: Long) = ((t - rise).toFloat() / (set - rise)).coerceIn(0f, 1f)
    return listOfNotNull(p.good?.let { SkyPainter.Band(at(it.first), at(it.last), true) }, SkyPainter.Band(at(p.bad.first), at(p.bad.last), false))
}

@Composable
private fun Calendar(pen: Pen, p: Panchang.Day?, lines: Int, room: Float, wide: Boolean) {
    if (p == null || lines == 0) return
    val c = pen.context
    val bad = c.getString(R.string.rahu, Words.span(c, p.bad))
    val brief = c.getString(R.string.rahu_short, Words.span(c, p.bad))
    val good = p.good?.let { c.getString(R.string.abhijit, Words.span(c, it)) }
    val day = c.getString(R.string.until, Words.lunarDay(c, p.lunarDay), Words.time(c, p.lunarDayEnds))
    val special = p.special?.let { Words.special(c, it) }
    if (lines == 1) {
        // One line: a special day if there is one, always with Rahu Kalam.
        val options = if (special != null) listOf("$special · $bad", "$special · $brief", special) else listOf("$day · $bad", bad, brief)
        pen.Line(pen.fit.wording(options, room, special != null), room, Plan.SMALL, pen.ink, if (special != null) FontWeight.Medium else FontWeight.Normal)
        return
    }
    pen.Line(special ?: day, room, if (special != null) Plan.TEXT - 1 else Plan.SMALL, pen.ink, if (special != null) FontWeight.Bold else FontWeight.Normal)
    pen.Line(pen.fit.wording(listOfNotNull(if (wide && good != null) "$good · $bad" else null, if (wide && good != null) "$good · $brief" else null, bad, brief), room, false), room, Plan.SMALL, pen.soft)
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
