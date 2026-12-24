package com.avrvstudios.sunstrip.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.glance.color.ColorProvider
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
import com.avrvstudios.sunstrip.MainActivity
import com.avrvstudios.sunstrip.R
import com.avrvstudios.sunstrip.data.Freshness
import com.avrvstudios.sunstrip.data.Place
import com.avrvstudios.sunstrip.data.Store
import com.avrvstudios.sunstrip.data.Weather
import com.avrvstudios.sunstrip.refresh.Refresher
import com.avrvstudios.sunstrip.refresh.Schedule
import com.avrvstudios.sunstrip.sky.Sky
import com.avrvstudios.sunstrip.ui.Words
import kotlin.math.roundToInt

private val INK = ColorProvider(day = Color(0xFF14183A), night = Color(0xFFF4F5FF))
private val SOFT = ColorProvider(day = Color(0xFF343A66), night = Color(0xFFCFD3F5))
private val RAIN = ColorProvider(day = Color(0xFF0B3F9E), night = Color(0xFFA9CBFF))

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

@Composable
private fun Content() {
    val context = LocalContext.current
    val store = Store(context)
    val place = store.place
    val weather = store.weather
    val now = Refresher.now()
    // A tap anywhere opens the page, which starts the refresh.
    val open = actionStartActivity(Intent(context, MainActivity::class.java).setAction(MainActivity.TAP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    Box(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.glass), ContentScale.FillBounds).clickable(open),
        contentAlignment = Alignment.Center,
    ) {
        if (place == null || weather == null) {
            Text(context.getString(if (place == null) R.string.set_place else R.string.no_data), style = TextStyle(INK, 15.sp, FontWeight.Medium, textAlign = TextAlign.Center))
        } else Weather(context, weather, place, now, store)
    }
}

@Composable
private fun Weather(context: Context, w: Weather, place: Place, now: Long, store: Store) {
    val size = LocalSize.current
    val width = size.width.value.roundToInt()
    val height = size.height.value.roundToInt()
    val scale = context.resources.configuration.fontScale
    val density = context.resources.displayMetrics.density
    val fit = Fit(context)
    val coming = w.hours.filter { it.t > now }
    val plan = Plan.of(width, height, scale, w.rainAt(now) != null, w.air != null, coming.isNotEmpty(), w.days.size > 1)
    val inner = width - 2 * plan.pad
    val full = inner.toFloat()
    val degrees = Words.degrees(w.temp) + if (plan.wide) "C" else ""

    val kind = context.getString(if (w.measured) R.string.measured else R.string.estimate)
    // Room to the right of the temperature on wide widgets.
    val side = if (plan.wide) full - fit.width(degrees, plan.temp.toFloat(), true) - fit.width(kind, Plan.SMALL.toFloat(), false) - 16 else full
    val rain = Words.rain(context, w, now).takeIf { it.isNotEmpty() }?.let { fit.wording(it, side, true) }
    val second = rain ?: Words.highLow(context, w)
    val old = Freshness.isOld(store.updatedAt, store.everyMinutes, now)
    val stamp = (if (old) context.getString(R.string.old) + " · " else "") + Words.stamp(context, store.updatedAt)
    val name = place.name ?: context.getString(R.string.my_area)

    Column(GlanceModifier.fillMaxSize().padding(plan.pad.dp)) {
        if (plan.wide) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(degrees, style = TextStyle(INK, plan.temp.sp, FontWeight.Bold), maxLines = 1)
                Spacer(GlanceModifier.width(6.dp))
                Text(kind, style = TextStyle(SOFT, Plan.SMALL.sp), maxLines = 1)
                Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.End) {
                    if (plan.condition) Line(Words.condition(context, w.condition), side, fit, Plan.TEXT, INK, FontWeight.Medium)
                    if (plan.second && second != null) Line(second, side, fit, Plan.TEXT, if (rain != null) RAIN else SOFT, if (rain != null) FontWeight.Bold else FontWeight.Normal)
                }
            }
            if (plan.air) w.air?.let { Line(context.getString(R.string.pm25, "${it.pm25.roundToInt()} µg/m³", Words.rating(context, it.rating)), full, fit, Plan.TEXT, SOFT) }
        } else {
            if (plan.place) Line(name, full, fit, Plan.SMALL, SOFT)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Line(degrees, full, fit, plan.temp, INK, FontWeight.Bold)
                if (plan.kind && plan.kindBeside) { Spacer(GlanceModifier.width(6.dp)); Line(kind, full, fit, Plan.SMALL, SOFT) }
            }
            Column {
                if (plan.kind && !plan.kindBeside) Line(kind, full, fit, Plan.SMALL, SOFT)
                if (plan.condition) Line(Words.condition(context, w.condition), side, fit, Plan.TEXT, INK, FontWeight.Medium)
                if (plan.second && second != null) Line(second, side, fit, Plan.TEXT, if (rain != null) RAIN else SOFT, if (rain != null) FontWeight.Bold else FontWeight.Normal)
                if (plan.air) w.air?.let {
                    Line("PM2.5 ${it.pm25.roundToInt()} µg/m³", full, fit, Plan.SMALL, SOFT)
                    Line(Words.rating(context, it.rating), full, fit, Plan.SMALL, INK, FontWeight.Medium)
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        if (plan.hours > 0) {
            Hours(context, coming, plan.hours, place, density, fit, full / plan.hours - 2)
            Spacer(GlanceModifier.defaultWeight())
        }
        if (plan.days > 0) {
            Days(context, w.days.drop(1), plan.days, density, fit, full / plan.days - 2)
            Spacer(GlanceModifier.defaultWeight())
        }
        val scene = Sky.scene(now, place.lat, place.lon)
        Image(
            ImageProvider(SkyPainter.strip(inner.toFloat(), plan.strip.toFloat(), density, scene, w.condition)),
            Words.sky(context, scene) + ", " + Words.condition(context, w.condition),
            GlanceModifier.fillMaxWidth().height(plan.strip.dp), ContentScale.FillBounds,
        )
        Spacer(GlanceModifier.height(4.dp))
        Row(GlanceModifier.fillMaxWidth()) {
            val stampSize = fit.size(stamp, if (plan.wide) full * 0.7f else full, Plan.SMALL, old)
            if (plan.wide) Text(name, GlanceModifier.defaultWeight(), TextStyle(SOFT, fit.size(name, full - fit.width(stamp, stampSize, old) - 6, Plan.SMALL).sp), maxLines = 1)
            Text(stamp, style = TextStyle(if (old) INK else SOFT, stampSize.sp, if (old) FontWeight.Bold else FontWeight.Normal), maxLines = 1)
        }
    }
}

@Composable
private fun Line(text: String, room: Float, fit: Fit, sp: Int, color: androidx.glance.unit.ColorProvider, weight: FontWeight = FontWeight.Normal) =
    Text(text, style = TextStyle(color, fit.size(text, room, sp, weight != FontWeight.Normal).sp, weight), maxLines = 1)

@Composable
private fun Hours(context: Context, coming: List<Weather.Hour>, count: Int, place: Place, density: Float, fit: Fit, room: Float) {
    Row(GlanceModifier.fillMaxWidth()) {
        coming.take(count).forEach { h ->
            Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Line(Words.hour(context, h.t), room, fit, Plan.SMALL, SOFT)
                Image(
                    ImageProvider(SkyPainter.symbol(Plan.SYMBOL.toFloat(), density, h.condition, Sky.isDay(h.t, place.lat, place.lon))),
                    Words.condition(context, h.condition), GlanceModifier.size(Plan.SYMBOL.dp),
                )
                Line(Words.degrees(h.temp), room, fit, Plan.SMALL, INK, FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun Days(context: Context, days: List<Weather.Day>, count: Int, density: Float, fit: Fit, room: Float) {
    Row(GlanceModifier.fillMaxWidth()) {
        days.take(count).forEach { d ->
            Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Line(Words.day(d.date), room, fit, Plan.SMALL, SOFT)
                Image(ImageProvider(SkyPainter.symbol(Plan.SYMBOL.toFloat(), density, d.condition, true)), Words.condition(context, d.condition), GlanceModifier.size(Plan.SYMBOL.dp))
                Line(Words.degrees(d.high) + " " + Words.degrees(d.low), room, fit, Plan.SMALL, INK, FontWeight.Medium)
            }
        }
    }
}
