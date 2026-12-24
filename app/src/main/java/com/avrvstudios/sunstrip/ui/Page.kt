package com.avrvstudios.sunstrip.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.GlanceAppWidgetManager
import com.avrvstudios.sunstrip.MainActivity
import com.avrvstudios.sunstrip.R
import com.avrvstudios.sunstrip.data.Attempt
import com.avrvstudios.sunstrip.data.Cities
import com.avrvstudios.sunstrip.data.Freshness
import com.avrvstudios.sunstrip.data.Outcome
import com.avrvstudios.sunstrip.data.Place
import com.avrvstudios.sunstrip.data.Store
import com.avrvstudios.sunstrip.data.Trigger
import com.avrvstudios.sunstrip.data.Weather
import com.avrvstudios.sunstrip.refresh.Refresher
import com.avrvstudios.sunstrip.refresh.Schedule
import com.avrvstudios.sunstrip.sky.Sky
import com.avrvstudios.sunstrip.widget.SkyPainter
import com.avrvstudios.sunstrip.widget.WidgetReceiver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Day = lightColorScheme(primary = Color(0xFF3249C9), background = Color(0xFFF3F4FC), surface = Color(0xFFF3F4FC), onSurface = Color(0xFF14183A), onBackground = Color(0xFF14183A), onSurfaceVariant = Color(0xFF454B70))
private val Night = darkColorScheme(primary = Color(0xFFB4C1FF), background = Color(0xFF12152B), surface = Color(0xFF12152B), onSurface = Color(0xFFF0F1FF), onBackground = Color(0xFFF0F1FF), onSurfaceVariant = Color(0xFFBDC2E4))

@Composable
fun Page() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val version by Refresher.changes.collectAsState()
    var place by remember { mutableStateOf(store.place) }
    var changing by rememberSaveable { mutableStateOf(false) }
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Night else Day) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val saved = place
            if (saved == null || changing) Setup(
                onCancel = if (saved != null) ({ changing = false }) else null,
                onChosen = {
                    if (it != saved) { store.clearWeather(); store.place = it }
                    place = it; changing = false
                    Schedule.start(context, replace = true)
                    MainActivity.refresh(context, Trigger.SETUP)
                },
            ) else Main(store, saved, version) { changing = true }
        }
    }
}

/** Screen edges plus the page's own margin. */
@Composable
private fun edges(): PaddingValues {
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val way = LocalLayoutDirection.current
    return PaddingValues(safe.calculateStartPadding(way) + 20.dp, safe.calculateTopPadding() + 20.dp, safe.calculateEndPadding(way) + 20.dp, safe.calculateBottomPadding() + 24.dp)
}

@Composable
private fun Setup(onCancel: (() -> Unit)?, onChosen: (Place) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var finding by remember { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<Int?>(null) }
    fun find() {
        finding = true; problem = null
        scope.launch {
            val found = Locate.once(context)
            finding = false
            when {
                found == null -> problem = R.string.no_location
                !Cities.covered(found.lat, found.lon) -> problem = R.string.outside_india
                else -> onChosen(found)
            }
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) find() else problem = R.string.no_location }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = edges()) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.setup_why), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ ask.launch(Locate.PERMISSION) }, Modifier.fillMaxWidth(), enabled = !finding) { Text(stringResource(if (finding) R.string.finding else R.string.use_location)) }
                if (onCancel != null) OutlinedButton(onCancel, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel)) }
                problem?.let { Text(stringResource(it), fontWeight = FontWeight.Medium) }
                Title(R.string.or_choose)
            }
        }
        items(Cities.all, key = { it.name!! }) { city ->
            Text(city.name!!, Modifier.fillMaxWidth().clickable { onChosen(city) }.padding(vertical = 14.dp), fontSize = 17.sp)
            HorizontalDivider()
        }
    }
}

@Composable
private fun Title(text: Int) = Text(stringResource(text), Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

@Composable
private fun Panel(content: @Composable () -> Unit) = Card(
    Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (isSystemInDarkTheme()) Color(0xFF1E2344) else Color.White),
) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Main(store: Store, place: Place, version: Int, onChange: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy by Refresher.busy.collectAsState()
    var every by remember { mutableStateOf(store.everyMinutes) }
    var now by remember { mutableStateOf(Refresher.now()) }
    LaunchedEffect(version) { while (true) { now = Refresher.now(); delay(30_000) } }
    val weather = remember(version, place) { store.weather }
    val history = remember(version, place) { store.history }
    val score = Freshness.onTime(history.take(49), every)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = edges(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Panel { Now(store, place, weather, now, busy) } }
        if (weather != null) {
            item { Title(R.string.next_hours) }
            item { Panel { Hours(weather, place, now) } }
        }
        if (score.second >= 6 && score.first < score.second * 0.9) item {
            Panel {
                Text(stringResource(R.string.battery_title), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.battery_text))
                Button({ context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }) { Text(stringResource(R.string.battery_button)) }
            }
        }
        item { Title(R.string.settings) }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.place) + ": " + (place.name ?: stringResource(R.string.my_area)), Modifier.weight(1f))
                    TextButton(onChange) { Text(stringResource(R.string.change)) }
                }
                Text(stringResource(R.string.refresh_every))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30 to "30 min", 60 to "1 hour", 120 to "2 hours", 360 to "6 hours").forEach { (minutes, label) ->
                        FilterChip(every == minutes, {
                            if (every != minutes) { every = minutes; store.everyMinutes = minutes; Schedule.start(context, replace = true); scope.launch { Refresher.redraw(context) } }
                        }, { Text(label) })
                    }
                }
                OutlinedButton({ scope.launch { GlanceAppWidgetManager(context).requestPinGlanceAppWidget(WidgetReceiver::class.java) } }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_widget)) }
            }
        }
        item { Title(R.string.history) }
        item {
            Panel {
                if (history.isEmpty()) Text(stringResource(R.string.history_empty))
                if (score.second >= 3) Text(stringResource(R.string.history_score, score.first, score.second), fontWeight = FontWeight.Medium)
                history.take(48).forEach { Entry(it) }
            }
        }
        if (weather != null) item {
            Text(stringResource(R.string.credits) + ": " + weather.credits.joinToString(", "), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Now(store: Store, place: Place, weather: Weather?, now: Long, busy: Boolean) {
    val context = LocalContext.current
    Text(place.name ?: stringResource(R.string.my_area), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (weather == null) {
        val last = store.history.firstOrNull()?.outcome
        if (!busy && last != null && last != Outcome.OK) Text(Words.outcome(context, last))
    }
    else {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(Words.degrees(weather.temp) + "C", fontSize = 52.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(if (weather.measured) R.string.measured else R.string.estimate), Modifier.padding(bottom = 10.dp))
        }
        Text(listOfNotNull(Words.condition(context, weather.condition).ifEmpty { null }, Words.highLow(context, weather)).joinToString("  ·  "))
        Words.rain(context, weather, now).firstOrNull()?.let { Text(it, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
        weather.air?.let {
            Text(stringResource(R.string.air_line, String.format(java.util.Locale.ENGLISH, "%.0f", it.pm25), it.aqi, Words.rating(context, it.rating)))
            Text(stringResource(R.string.air_note), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            if (weather.measured && weather.stationKm != null) stringResource(R.string.station_note, weather.stationKm, Words.time(context, weather.readAt)) else stringResource(R.string.estimate_note),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val old = Freshness.isOld(store.updatedAt, store.everyMinutes, now)
        Text((if (old) stringResource(R.string.old_data) + " · " else "") + stringResource(R.string.updated, Words.stamp(context, store.updatedAt)), fontWeight = if (old) FontWeight.Bold else FontWeight.Normal)
    }
    Button({ MainActivity.refresh(context, Trigger.BUTTON) }, Modifier.fillMaxWidth(), enabled = !busy) { Text(stringResource(if (busy) R.string.refreshing else R.string.refresh_now)) }
}

@Composable
private fun Hours(weather: Weather, place: Place, now: Long) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(weather.hours.filter { it.t + 3600 > now }, key = { it.t }) { h ->
            Column(Modifier.widthIn(min = 44.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(Words.hour(context, h.t), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val symbol = remember(h, density) { SkyPainter.symbol(32f, density, h.condition, Sky.isDay(h.t, place.lat, place.lon)).asImageBitmap() }
                Image(symbol, Words.condition(context, h.condition), Modifier.size(32.dp))
                Text(Words.degrees(h.temp), fontWeight = FontWeight.Bold)
                Text(h.chance?.let { "$it%" } ?: "", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun Entry(a: Attempt) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(Words.stamp(context, a.at), Modifier.weight(1.1f), fontSize = 14.sp)
        Text(Words.trigger(context, a.trigger) + " · " + Words.outcome(context, a.outcome), Modifier.weight(1f), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
