package com.skycast.weather

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import kotlin.math.*

private fun deg(c: Double, f: Boolean) = "${(if (f) c * 9 / 5 + 32 else c).roundToInt()}°"

@Composable
fun App(vm: Model, askLocation: () -> Unit) {
    val dark = when (vm.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    var menu by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val locateMe = { if (hasLocation(context)) vm.useGps() else askLocation() }
    MaterialTheme(if (dark) darkColorScheme() else lightColorScheme()) {
        Box(Modifier.fillMaxSize()) {
            Sky(vm.weather, dark)
            Column(Modifier.statusBarsPadding()) {
                Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(vm.place?.name ?: "Skycast", Modifier.weight(1f), Color.White, 22.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1)
                    IconButton({ vm.load() }) { Icon(Icons.Default.Refresh, "Refresh", tint = Color.White) }
                    IconButton({ menu = true }) { Icon(Icons.Default.Menu, "Places and settings", tint = Color.White) }
                }
                if (vm.places.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(vm.places) { p ->
                        FilterChip(p.key == vm.place?.key, { vm.select(p) },
                            { Text(p.name.substringBefore(",")) },
                            colors = FilterChipDefaults.filterChipColors(labelColor = Color.White))
                    }
                }
                if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp))
                vm.error?.let { Text(it, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), Color.White) }
                AnimatedContent(vm.place?.key, label = "place",
                    transitionSpec = { fadeIn(tween(500)) togetherWith fadeOut(tween(300)) }) { key ->
                    val w = vm.weather
                    if (key != null && w != null) Forecast(w, vm.fahrenheit)
                    else Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                        WxIcon(2, true, 180.dp)
                        Text("Choose a place to see its forecast", color = Color.White, fontSize = 20.sp)
                        Spacer(Modifier.height(16.dp))
                        Button(locateMe) { Text("Use my location") }
                        Button({ menu = true }) { Text("Search for a place") }
                    }
                }
            }
        }
        if (menu) Places(vm, locateMe) { menu = false }
    }
}

@Composable
private fun Panel(title: String, modifier: Modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                  color: Color = MaterialTheme.colorScheme.surface.copy(.86f),
                  content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, RoundedCornerShape(28.dp), color, MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.padding(18.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 10.dp))
            content()
        }
    }
}

@Composable
private fun Forecast(w: Weather, f: Boolean) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                WxIcon(w.code, w.isDay, 140.dp)
                Text(deg(w.temp, f), color = Color.White, fontSize = 104.sp, fontWeight = FontWeight.Thin)
                Text(describe(w.code), color = Color.White, fontSize = 24.sp)
                Text("Feels like ${deg(w.feels, f)}   High ${deg(w.days[0].hi, f)}   Low ${deg(w.days[0].lo, f)}", color = Color.White)
                Text("Updated " + SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(w.fetched)),
                    color = Color.White.copy(.75f), fontSize = 12.sp)
            }
        }
        item {
            val list = alerts(w)
            Panel(if (list.isEmpty()) "No severe weather expected" else "Severe weather alerts",
                color = if (list.isEmpty()) MaterialTheme.colorScheme.surface.copy(.86f)
                else MaterialTheme.colorScheme.errorContainer) {
                list.forEach { Text("⚠ ${it.text}", fontSize = 17.sp) }
                Text("Estimated from the forecast for today and tomorrow. These are not official warnings, " +
                    "so check the Met Office or your national weather service.", fontSize = 12.sp)
            }
        }
        item { Panel("Next 48 hours") { Graph(w.hours, f) } }
        item {
            val tiles = listOf(
                Triple("Feels like", deg(w.feels, f), "Actual ${deg(w.temp, f)}"),
                Triple("Humidity", "${w.humidity}%", "Relative"),
                Triple("Wind", "${w.wind.roundToInt()} mph",
                    "From ${listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[((w.dir + 22) % 360) / 45]}, gusts ${w.gust.roundToInt()}"),
                Triple("UV index", "${w.uv.roundToInt()}",
                    when { w.uv < 3 -> "Low"; w.uv < 6 -> "Moderate"; w.uv < 8 -> "High"; else -> "Very high" }),
                Triple("Pressure", "${w.pressure.roundToInt()}", "hPa at sea level"),
                Triple("Visibility", "%.1f mi".format(w.visibility / 1609.34), if (w.visibility >= 10000) "Good" else "Reduced"))
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                tiles.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { (a, b, c) ->
                            Panel(a, Modifier.weight(1f)) { Text(b, fontSize = 32.sp); Text(c, fontSize = 13.sp) }
                        }
                    }
                }
            }
        }
        item { SunCard(w) }
        item {
            Panel("${w.days.size}-day forecast") {
                val min = w.days.minOf { it.lo }
                val span = max(1.0, w.days.maxOf { it.hi } - min)
                w.days.forEachIndexed { i, d ->
                    var open by remember(d.date) { mutableStateOf(false) }
                    Column(Modifier.clickable { open = !open }.animateContentSize().padding(vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (i == 0) "Today" else LocalDate.parse(d.date).dayOfWeek
                                .getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()), Modifier.width(52.dp))
                            WxIcon(d.code, true, 32.dp)
                            Text("${d.rain}%", Modifier.width(46.dp).padding(start = 4.dp), Color(0xFF3B8EEA), 12.sp)
                            Text(deg(d.lo, f), Modifier.width(38.dp))
                            Canvas(Modifier.weight(1f).height(6.dp)) {
                                val y = size.height / 2
                                drawLine(Color.Gray.copy(.3f), Offset(0f, y), Offset(size.width, y), size.height, StrokeCap.Round)
                                drawLine(Brush.horizontalGradient(listOf(Color(0xFF42A5F5), Color(0xFFFFA726))),
                                    Offset(((d.lo - min) / span).toFloat() * size.width, y),
                                    Offset(((d.hi - min) / span).toFloat() * size.width, y), size.height, StrokeCap.Round)
                            }
                            Text(deg(d.hi, f), Modifier.padding(start = 10.dp).width(36.dp))
                        }
                        if (open) Text("${describe(d.code)}. Sunrise ${d.rise.takeLast(5)}, sunset ${d.set.takeLast(5)}. " +
                            "Rain ${d.mm} mm, UV ${d.uv.roundToInt()}, gusts ${d.gust.roundToInt()} mph.", fontSize = 13.sp)
                    }
                }
            }
        }
        item {
            Text("Weather data by Open-Meteo.com", Modifier.fillMaxWidth().padding(16.dp), Color.White,
                12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun Graph(hours: List<Hour>, f: Boolean) {
    var selected by remember { mutableIntStateOf(0) }
    val i = selected.coerceIn(0, hours.lastIndex)
    val h = hours[i]
    Row(verticalAlignment = Alignment.CenterVertically) {
        WxIcon(h.code, h.day, 48.dp)
        Column(Modifier.padding(start = 10.dp)) {
            Text("${h.time.takeLast(5)}  ${deg(h.temp, f)}", fontSize = 22.sp)
            Text("${describe(h.code)}, ${h.rain}% chance of precipitation", fontSize = 13.sp)
        }
    }
    val measure = rememberTextMeasurer()
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.horizontalScroll(rememberScrollState())) {
        Canvas(Modifier.width(52.dp * hours.size).height(180.dp).pointerInput(hours) {
            detectTapGestures { selected = (it.x / 52.dp.toPx()).toInt() }
        }) {
            val step = 52.dp.toPx()
            val lo = hours.minOf { it.temp }
            val span = max(1.0, hours.maxOf { it.temp } - lo)
            val base = size.height - 24.dp.toPx()
            fun pt(k: Int) = Offset(step * k + step / 2,
                32.dp.toPx() + (1 - (hours[k].temp - lo) / span).toFloat() * 80.dp.toPx())
            val line = Path().apply {
                moveTo(pt(0).x, pt(0).y)
                for (k in 1..hours.lastIndex) {
                    val a = pt(k - 1); val b = pt(k)
                    cubicTo((a.x + b.x) / 2, a.y, (a.x + b.x) / 2, b.y, b.x, b.y)
                }
            }
            val area = Path().apply { addPath(line); lineTo(pt(hours.lastIndex).x, base); lineTo(pt(0).x, base); close() }
            drawPath(area, Brush.verticalGradient(listOf(accent.copy(.4f), Color.Transparent)))
            drawPath(line, accent, style = Stroke(3.dp.toPx()))
            hours.forEachIndexed { k, x ->
                val height = x.rain / 100f * 36.dp.toPx()
                drawRect(Color(0x7742A5F5), Offset(step * k + step * .3f, base - height), Size(step * .4f, height))
                if (k % 3 == 0) {
                    val style = TextStyle(ink, 12.sp)
                    drawText(measure, deg(x.temp, f), Offset(pt(k).x - 10.dp.toPx(), pt(k).y - 24.dp.toPx()), style)
                    drawText(measure, x.time.takeLast(5), Offset(pt(k).x - 16.dp.toPx(), base + 6.dp.toPx()), style)
                }
            }
            drawLine(ink.copy(.3f), Offset(pt(i).x, 0f), Offset(pt(i).x, base), 2f)
            drawCircle(accent, 7.dp.toPx(), pt(i))
        }
    }
}

@Composable
private fun SunCard(w: Weather) {
    val d = w.days[0]
    val done = ((minutes(w.local) - minutes(d.rise)).toFloat() / max(1, minutes(d.set) - minutes(d.rise))).coerceIn(0f, 1f)
    Panel("Sunrise and sunset") {
        Canvas(Modifier.fillMaxWidth().height(100.dp)) {
            val r = min(size.width / 2, size.height) - 12.dp.toPx()
            val c = Offset(size.width / 2, size.height - 4.dp.toPx())
            val box = Offset(c.x - r, c.y - r)
            val arc = Size(r * 2, r * 2)
            drawArc(Color.Gray.copy(.4f), 180f, 180f, false, box, arc, style = Stroke(4.dp.toPx()))
            drawArc(Color(0xFFFFB300), 180f, 180f * done, false, box, arc, style = Stroke(4.dp.toPx()))
            val angle = PI * (1 + done)
            drawCircle(Color(0xFFFFB300), 9.dp.toPx(), c + Offset((r * cos(angle)).toFloat(), (r * sin(angle)).toFloat()))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text("Sunrise ${d.rise.takeLast(5)}")
            Text("Sunset ${d.set.takeLast(5)}")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Places(vm: Model, locateMe: () -> Unit, close: () -> Unit) {
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.search("") }
    ModalBottomSheet(close) {
        LazyColumn(Modifier.fillMaxHeight(.9f), contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                OutlinedTextField(q, { q = it; vm.search(it) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Search city or town") }, leadingIcon = { Icon(Icons.Default.Search, null) })
                if (vm.searchNote.isNotEmpty()) Text(vm.searchNote)
            }
            items(vm.results) { p ->
                ListItem({ Text(p.name) }, Modifier.clickable { vm.add(p); close() },
                    trailingContent = { Icon(Icons.Default.Add, "Save") })
            }
            item {
                Button({ locateMe(); close() }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.LocationOn, null); Text("Use my location")
                }
            }
            items(vm.places) { p ->
                ListItem({ Text(p.name) }, Modifier.clickable { vm.select(p); close() },
                    supportingContent = { if (p.gps) Text("Current location") },
                    trailingContent = {
                        if (!p.gps) IconButton({ vm.remove(p) }) { Icon(Icons.Default.Delete, "Remove") }
                    })
            }
            item {
                Text("Temperature")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!vm.fahrenheit, { vm.unit(false) }, { Text("Celsius") })
                    FilterChip(vm.fahrenheit, { vm.unit(true) }, { Text("Fahrenheit") })
                }
                Text("Appearance")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("System", "Light", "Dark").forEachIndexed { i, name ->
                        FilterChip(vm.theme == i, { vm.mode(i) }, { Text(name) })
                    }
                }
            }
        }
    }
}
