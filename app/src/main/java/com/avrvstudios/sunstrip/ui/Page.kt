package com.avrvstudios.sunstrip.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.key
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
import com.avrvstudios.sunstrip.BuildConfig
import com.avrvstudios.sunstrip.MainActivity
import com.avrvstudios.sunstrip.R
import com.avrvstudios.sunstrip.data.Attempt
import com.avrvstudios.sunstrip.data.Freshness
import com.avrvstudios.sunstrip.data.Outcome
import com.avrvstudios.sunstrip.data.Place
import com.avrvstudios.sunstrip.data.Places
import com.avrvstudios.sunstrip.data.Store
import com.avrvstudios.sunstrip.data.Trigger
import com.avrvstudios.sunstrip.data.Weather
import com.avrvstudios.sunstrip.refresh.Refresher
import com.avrvstudios.sunstrip.refresh.Schedule
import com.avrvstudios.sunstrip.sky.Sky
import com.avrvstudios.sunstrip.widget.SkyPainter
import com.avrvstudios.sunstrip.widget.WidgetReceiver
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.compose
import com.avrvstudios.sunstrip.sky.Panchang
import com.avrvstudios.sunstrip.widget.Appearance
import com.avrvstudios.sunstrip.widget.Style
import com.avrvstudios.sunstrip.widget.SunStripWidget
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.ContentScale
import kotlin.math.roundToInt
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
    MaterialTheme(colorScheme = if (dark()) Night else Day) {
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
    return PaddingValues(safe.calculateStartPadding(way) + 20.dp, 20.dp, safe.calculateEndPadding(way) + 20.dp, safe.calculateBottomPadding() + 24.dp)
}

/** Follows the Appearance setting, and changes as soon as it does. */
@Composable
private fun dark(): Boolean {
    val version by Refresher.redraws.collectAsState()
    val look = Store(LocalContext.current).let { remember(version) { it.appearance } }
    return when (look) { Appearance.SYSTEM -> isSystemInDarkTheme(); Appearance.LIGHT -> false; Appearance.DARK -> true }
}

@Composable
private fun Setup(onCancel: (() -> Unit)?, onChosen: (Place) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var finding by remember { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<Int?>(null) }
    var typed by rememberSaveable { mutableStateOf("") }
    val towns by produceState(emptyList<Places.Town>(), typed) { value = Places.search(context, typed) }
    fun find() {
        finding = true; problem = null
        scope.launch {
            val found = Locate.once(context)
            finding = false
            when {
                found == null -> problem = if (Locate.isOn(context)) R.string.no_location else R.string.location_off
                !Places.covered(found.lat, found.lon) -> problem = R.string.outside_india
                else -> onChosen(found)
            }
        }
    }
    val switch = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { if (Locate.isOn(context)) find() else problem = R.string.location_off }
    // Location may be off: Android then asks once to turn it on, and the search goes on by itself.
    fun start() {
        if (Locate.isOn(context)) { find(); return }
        finding = true; problem = null
        scope.launch {
            val box = Locate.switchOn(context)
            finding = false
            if (box == null || runCatching { switch.launch(IntentSenderRequest.Builder(box).build()) }.isFailure) problem = R.string.location_off
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) start() else problem = R.string.location_denied }
    // A city with known areas asks one more question: which part?
    var city by remember { mutableStateOf<Places.Town?>(null) }
    var areas by remember { mutableStateOf(emptyList<Places.Town>()) }
    fun choose(town: Places.Town) {
        scope.launch { val inside = Places.areasOf(context, town); if (inside.isEmpty()) onChosen(town.place) else { areas = inside; city = town } }
    }
    city?.let { AreaList(it, areas, { city = null }, onChosen); return }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = edges()) {
        item(key = "top") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Heading(stringResource(R.string.setup_title))
                Text(stringResource(R.string.setup_why), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ ask.launch(Locate.PERMISSION) }, Modifier.fillMaxWidth(), enabled = !finding) { Text(stringResource(if (finding) R.string.finding else R.string.use_location)) }
                if (onCancel != null) OutlinedButton(onCancel, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel)) }
                problem?.let {
                    Text(stringResource(it), fontWeight = FontWeight.Medium)
                    val fix = when (it) {
                        R.string.location_off -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                        R.string.location_denied -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        else -> null
                    }
                    if (fix != null) OutlinedButton({ runCatching { context.startActivity(fix) } }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_settings)) }
                }
                OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), label = { Text(stringResource(R.string.search_place)) }, singleLine = true)
                if (typed.isNotBlank() && towns.isEmpty()) Text(stringResource(R.string.nothing_found))
            }
        }
        items(towns) { TownRow(it, true) { choose(it) } }
    }
}

@Composable
private fun AreaList(city: Places.Town, areas: List<Places.Town>, onBack: () -> Unit, onChosen: (Place) -> Unit) {
    val context = LocalContext.current
    var typed by rememberSaveable { mutableStateOf("") }
    val shown = remember(typed, areas) { Places.key(typed).let { k -> if (k.isEmpty()) areas else areas.filter { t -> t.keys.any { it.startsWith(k) } } + areas.filter { t -> t.keys.none { it.startsWith(k) } && t.keys.any { k in it } } } }
    BackHandler(onBack = onBack)
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = edges()) {
        item(key = "top") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Heading(stringResource(R.string.which_part, Words.place(context, city.place)))
                Button({ onChosen(city.place) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.whole_city)) }
                OutlinedButton(onBack, Modifier.fillMaxWidth()) { Text(stringResource(R.string.back)) }
                OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), label = { Text(stringResource(R.string.search_area)) }, singleLine = true)
                if (shown.isEmpty()) Text(stringResource(R.string.nothing_found))
            }
        }
        items(shown) { TownRow(it, false) { onChosen(it.place) } }
    }
}

@Composable
private fun TownRow(town: Places.Town, where: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val name = Words.place(context, town.place)
    val note = listOfNotNull(town.place.name.takeIf { it != name }, Words.city(context, town.place).takeIf { where }, town.state.takeIf { where && town.place.city == null }).joinToString(", ")
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Text(name, fontSize = 17.sp)
        if (note.isNotEmpty()) Text(note, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })

@Composable
private fun Title(text: Int) = Text(stringResource(text), Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

@Composable
private fun Note(text: String) = Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Panel(content: @Composable () -> Unit) = Card(
    Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (dark()) Color(0xFF1E2344) else Color.White),
) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(title: Int, options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) {
    Text(stringResource(title), Modifier.padding(top = 4.dp), fontWeight = FontWeight.Medium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) -> FilterChip(value == chosen, { if (value != chosen) onChoose(value) }, { Text(label) }) }
    }
}

@Composable
private fun Toggle(title: String, on: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp))
        Switch(on, null)
    }

@Composable
private fun Main(store: Store, place: Place, version: Int, onChange: () -> Unit) {
    val context = LocalContext.current
    val busy by Refresher.busy.collectAsState()
    var now by remember { mutableStateOf(Refresher.now()) }
    // A tap on the widget always lands on the weather, wherever the page was left.
    val list = rememberLazyListState()
    val taps by MainActivity.taps.collectAsState()
    LaunchedEffect(taps) { if (taps > 0) list.scrollToItem(0) }
    LaunchedEffect(version) { while (true) { now = Refresher.now(); delay(30_000) } }
    val weather = remember(version, place) { store.weather }
    val history = remember(version, place) { store.history }
    // Goes up with each changed setting. The store is the only copy of the settings.
    var changes by remember { mutableIntStateOf(0) }
    fun set(change: Store.() -> Unit) { store.change(); changes++; MainActivity.redraw(context) } // not the page's own scope, which ends when the language changes
    val score = remember(history, changes) { Freshness.onTime(history.take(49), store.everyMinutes) }
    val panchang = remember(changes, place, now) { if (store.calendar) Panchang.of(now, place.lat, place.lon) else null }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), list, contentPadding = edges(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { key(changes) { Panel { Now(store, place, weather, now, busy) } } }
        if (panchang != null) item { Panel { Today(panchang) } }
        if (weather != null) {
            item { Title(R.string.next_hours) }
            item { key(changes) { Panel { Hours(weather, place, now) } } }
            item { Title(R.string.next_days) }
            item { key(changes) { Panel { weather.days.take(7).forEachIndexed { i, d -> DayRow(d, i == 0) } } } }
        }
        if (score.second >= 6 && score.first < score.second * 0.9) item {
            Panel {
                Text(stringResource(R.string.battery_title), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.battery_text))
                Button({ context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }) { Text(stringResource(R.string.battery_button)) }
            }
        }
        item { Title(R.string.settings) }
        item { Panel { key(changes) { Options(store, place, onChange, ::set) } } }
        item { Title(R.string.pm_scale) }
        item { Panel { Scale() } }
        item { Title(R.string.history) }
        item {
            Panel {
                if (history.isEmpty()) Text(stringResource(R.string.history_empty))
                if (score.second >= 3) Text(stringResource(R.string.history_score, score.first, score.second), fontWeight = FontWeight.Medium)
                history.take(48).forEach { Entry(it) }
            }
        }
        item { Note(stringResource(R.string.credits) + ": " + ((weather?.credits ?: emptyList()) + listOf("GeoNames (CC BY 4.0)", "Wikidata", "© OpenStreetMap contributors (ODbL)")).joinToString(", ")) }
        item { TextButton({ runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.SERVER + "/privacy"))) } }) { Text(stringResource(R.string.privacy_policy)) } } // nothing happens on a phone without a browser
    }
}

@Composable
private fun Options(store: Store, place: Place, onPlace: () -> Unit, set: (Store.() -> Unit) -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    Text(stringResource(R.string.preview), fontWeight = FontWeight.Medium)
    Preview()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.place) + ": " + Words.full(context, place), Modifier.weight(1f))
        TextButton(onPlace) { Text(stringResource(R.string.change)) }
    }
    Choice(R.string.refresh_every, listOf(30 to R.string.minutes_30, 60 to R.string.hours_1, 120 to R.string.hours_2, 360 to R.string.hours_6).map { it.first to stringResource(it.second) }, store.everyMinutes) {
        set { everyMinutes = it }; Schedule.start(context, replace = true)
    }
    Choice(R.string.style, listOf(Style.GLASS to R.string.s_glass, Style.MATERIAL to R.string.s_material, Style.SOFT to R.string.s_soft, Style.MINIMAL to R.string.s_minimal, Style.FLAT to R.string.s_flat).map { it.first to stringResource(it.second) }, store.style) { set { style = it } }
    Choice(R.string.appearance, listOf(Appearance.SYSTEM to R.string.system, Appearance.LIGHT to R.string.light, Appearance.DARK to R.string.dark).map { it.first to stringResource(it.second) }, store.appearance) { set { appearance = it } }
    Choice(R.string.unit, listOf(false to "°C", true to "°F"), store.fahrenheit) { set { fahrenheit = it } }
    Toggle(stringResource(R.string.show_pm), store.showPm) { set { showPm = it } }
    Toggle(stringResource(R.string.show_aqi), store.showAqi) { set { showAqi = it } }
    Toggle(stringResource(R.string.calendar), store.calendar) { set { calendar = it } }
    // Each language in its own script, so that it can always be found.
    Choice(R.string.language, listOf("en" to "English", "hi" to "हिन्दी", "te" to "తెలుగు", "kn" to "ಕನ್ನಡ", "ta" to "தமிழ்", "ml" to "മലയാളം"), Words.language(context)) { set { language = it }; activity?.recreate() }
    OutlinedButton({ scope.launch { GlanceAppWidgetManager(context).requestPinGlanceAppWidget(WidgetReceiver::class.java) } }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_widget)) }
}

/** The widget itself, drawn by the same code as on the Home screen. */
@OptIn(ExperimentalGlanceApi::class)
@Composable
private fun Preview() {
    val context = LocalContext.current
    val version by Refresher.redraws.collectAsState()
    val views by produceState<RemoteViews?>(null, version) { value = runCatching { SunStripWidget().compose(context.applicationContext, size = DpSize(300.dp, 190.dp)) }.getOrNull() }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AndroidView({ FrameLayout(it) }, Modifier.size(300.dp, 190.dp)) { frame ->
            views?.let { v -> frame.removeAllViews(); frame.addView(v.apply(context.applicationContext, frame)) }
        }
        Box(Modifier.size(300.dp, 190.dp).clickable(enabled = true, onClickLabel = null) {}) // a picture, not a button
    }
}

@Composable
private fun Scale() {
    val context = LocalContext.current
    Row {
        Text("AQI", Modifier.padding(start = 24.dp).width(76.dp), fontWeight = FontWeight.Medium)
        Text("PM2.5 (µg/m³)", fontWeight = FontWeight.Medium)
    }
    listOf("0–50" to "0–30", "51–100" to "31–60", "101–200" to "61–90", "201–300" to "91–120", "301–400" to "121–250", "401+" to "250+")
        .zip(listOf("good", "satisfactory", "moderate", "poor", "very_poor", "severe"))
        .zip(listOf(0xFF2E9E5B, 0xFF8CBF3F, 0xFFE8B730, 0xFFEB8A2F, 0xFFD9443A, 0xFF8B1E3F)).forEach { (row, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(Color(color)))
                Text(row.first.first, Modifier.padding(start = 10.dp).width(76.dp))
                Text(row.first.second, Modifier.width(76.dp))
                Text(Words.rating(context, row.second))
            }
        }
    Note(stringResource(R.string.air_note))
}

@Composable
private fun Today(p: Panchang.Day) {
    val c = LocalContext.current
    p.special?.let { Text(Words.special(c, it), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
    Text(stringResource(R.string.until, Words.lunarDay(c, p.lunarDay), Words.time(c, p.lunarDayEnds)))
    p.good?.let { Text(stringResource(R.string.abhijit, Words.span(c, it))) }
    Text(stringResource(R.string.rahu, Words.span(c, p.bad)))
    Note(stringResource(R.string.calendar_note))
}

@Composable
private fun Now(store: Store, place: Place, weather: Weather?, now: Long, busy: Boolean) {
    val context = LocalContext.current
    Text(Words.full(context, place), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (weather == null) {
        val last = store.history.firstOrNull()?.outcome
        if (!busy && last != null && last != Outcome.OK) Text(Words.outcome(context, last))
    }
    else {
        Text(Words.degrees(context, weather.temp, true), fontSize = 52.sp, fontWeight = FontWeight.Bold)
        Text(listOfNotNull(Words.condition(context, weather.condition).ifEmpty { null }, Words.highLow(context, weather)).joinToString("  ·  "))
        Words.rain(context, weather, now).firstOrNull()?.let { Text(it, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
        weather.air?.takeIf { store.showPm || store.showAqi }?.let { air ->
            if (store.showAqi) Gauge("AQI ${if (air.station == null) "~" else ""}${air.aqi} · ${Words.rating(context, air.rating)}", air.aqi.toDouble(), false)
            if (store.showPm && air.pm25 != null) Gauge("PM2.5 ${air.pm25.roundToInt()} µg/m³", air.pm25, true)
            Note(if (air.station != null) stringResource(R.string.naqi_note, air.station, air.km, Words.time(context, air.at)) else stringResource(R.string.naqi_estimate))
        }
        Note(
            if (weather.measured && weather.stationKm != null) stringResource(R.string.station_note, weather.stationKm, Words.time(context, weather.readAt)) else stringResource(R.string.estimate_note),
        )
        val old = Freshness.isOld(store.updatedAt, store.everyMinutes, now)
        Text((if (old) stringResource(R.string.old) + " · " else "") + stringResource(R.string.updated, Words.stamp(context, store.updatedAt)), fontWeight = if (old) FontWeight.Bold else FontWeight.Normal)
    }
    Button({ MainActivity.refresh(context, Trigger.BUTTON) }, Modifier.fillMaxWidth(), enabled = !busy) { Text(stringResource(if (busy) R.string.refreshing else R.string.refresh_now)) }
}

/** A reading over its colour scale, as on the widget. */
@Composable
private fun Gauge(label: String, value: Double, dust: Boolean) {
    val density = LocalDensity.current.density
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontWeight = FontWeight.Medium)
        Image(remember(value, density) { SkyPainter.gauge(300f, 12f, density, SkyPainter.along(value, dust)) }.asImageBitmap(), null, Modifier.fillMaxWidth().height(12.dp), contentScale = ContentScale.FillBounds)
    }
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
                Text(Words.degrees(context, h.temp), fontWeight = FontWeight.Bold)
                Text(h.chance?.let { "$it%" } ?: "", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun DayRow(d: Weather.Day, first: Boolean) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (first) stringResource(R.string.today) else Words.day(context, d.date), Modifier.width(76.dp), maxLines = 1)
        Image(remember(d, density) { SkyPainter.symbol(26f, density, d.condition, true).asImageBitmap() }, null, Modifier.size(26.dp))
        Text(Words.condition(context, d.condition), Modifier.weight(1f).padding(horizontal = 8.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(d.chance?.let { "$it%" } ?: "", Modifier.padding(end = 10.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        Text(Words.degrees(context, d.high) + "  " + Words.degrees(context, d.low), fontWeight = FontWeight.Medium)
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
