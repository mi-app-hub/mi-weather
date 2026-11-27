// The home page: today's weather where you are, and every detail of it. One page per saved place; swipe the forecast
// sideways to step through them (dots under the header say where you are). Each page: the place, how fresh it is and
// any alert; the temperature large with what it feels like, the day's range and a line about what's coming; the next
// 24 hours; 16 days; then a tile for every number (wind, humidity, UV, rain, pressure, visibility, sun, moon, air,
// history), each opening a page that explains it. The sky's colour washes in softly behind the top. The Pill at the
// bottom opens your places, the radar, adding a place, and Settings.
package com.jlees.miweather.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jlees.miweather.Metric
import com.jlees.miweather.Page
import com.jlees.miweather.Sheet
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.location.LocalLocationAsk
import com.jlees.miweather.pages.*
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.ui.homeBackground
import com.jlees.miweather.weather.*
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The sky's colour at the top of the home page (what the status bar sits on), or the page's own colour with no forecast. */
@Composable
fun homeTopColor(vm: WeatherViewModel): Color {
    val bg = homeBackground()
    val c = vm.place?.let { vm.store.forecasts[it.id] }?.current ?: return bg
    val ui = LocalUi.current
    return if (ui.pureBlack) bg else lerp(bg, Color(skyColor(c.code, c.isDay)), skyTop(ui.isDark))
}

/**
 * How strongly the sky shows at the very top; it fades to nothing over [SKY_HEIGHT]. Lighter in Light theme, where a dark
 * night sky behind the header would leave its grey text under 4.5:1 contrast.
 */
private fun skyTop(dark: Boolean) = if (dark) 0.55f else 0.3f
private val SKY_HEIGHT = 300.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(vm: WeatherViewModel, statusDp: Float, navDp: Float, imeDp: () -> Float, dragSheet: (Page?, Float) -> Unit, releaseSheet: (Boolean) -> Unit) {
    val ui = LocalUi.current
    val places = vm.places.places
    val bg = homeBackground()
    val pager = rememberPagerState(initialPage = places.indexOfFirst { it.id == vm.place?.id }.coerceAtLeast(0)) { places.size }
    // swiped to another place: it's the one showing (and fetched). Only a swipe: a change to the list (a place added or
    // removed) is followed by placeJumps below, and reacting to it here would put the old page's place back
    LaunchedEffect(pager.settledPage) { places.getOrNull(pager.settledPage)?.let { vm.show(it.id) } }
    // a place opened from the list or search, added, or removed: the pager goes to the place showing
    LaunchedEffect(vm.placeJumps, places.size) {
        val i = places.indexOfFirst { it.id == vm.placeId }
        if (i >= 0 && i != pager.currentPage) pager.scrollToPage(i)
    }
    // the sky behind the top, crossfading between places as the pager moves
    val showing = places.getOrNull(pager.currentPage)?.let { vm.store.forecasts[it.id] }?.current
    val sky by androidx.compose.animation.animateColorAsState(
        if (showing == null || ui.pureBlack) bg else Color(skyColor(showing.code, showing.isDay)), Motion.enter(400), label = "sky",
    )

    Box(Modifier.fillMaxSize().background(bg)) {
        Box(Modifier.fillMaxWidth().height(SKY_HEIGHT + statusDp.dp).background(Brush.verticalGradient(listOf(lerp(bg, sky, skyTop(ui.isDark)), lerp(bg, sky, skyTop(ui.isDark) / 3), bg))))
        // on tablets, foldables and sideways, the page keeps a comfortable width, centred (the sky still spans the screen)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { Box(Modifier.widthIn(max = COMFORTABLE_WIDTH.dp).fillMaxSize()) { when {
            vm.searchOpenedOnHome -> SearchResults(vm, statusDp, navDp)
            places.isEmpty() -> Welcome(vm, statusDp)
            // the pages start below the status bar, so scrolled content never runs under the clock
            else -> HorizontalPager(pager, Modifier.fillMaxSize().padding(top = statusDp.dp), key = { places.getOrNull(it)?.id ?: it }, beyondViewportPageCount = 1) { i ->
                places.getOrNull(i)?.let { PlacePage(vm, it, statusDp, navDp, pager.currentPage, places.size) }
            }
        } } }
        HomePill(vm, navDp, imeDp, dragSheet, releaseSheet)
    }
}

/** No places yet: where you are, or search for one. */
@Composable
private fun Welcome(vm: WeatherViewModel, statusDp: Float) {
    val ui = LocalUi.current
    val askLocation = LocalLocationAsk.current
    Column(Modifier.fillMaxSize().padding(top = statusDp.dp + 60.dp, start = 32.dp, end = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Sym("partly_cloudy_day", 96f, ui.cs.onSurface.copy(alpha = 0.9f))
        Txt("No Places Yet", 22f, ui.cs.onSurface, ui.extrabold, Modifier.padding(top = 16.dp))
        androidx.compose.material3.Button(onClick = askLocation, Modifier.padding(top = 24.dp).height(52.dp).fillMaxWidth().widthIn(max = 360.dp)) {
            if (vm.locating) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), color = ui.cs.onPrimary, strokeWidth = 2.dp)
            else Sym("my_location", 20f, ui.cs.onPrimary)
            Txt("Use My Location", 16f, ui.cs.onPrimary, ui.bold, Modifier.padding(start = 8.dp))
        }
        FilledTonalButton(onClick = { vm.open(Page.AddPlace, up = true) }, Modifier.padding(top = 12.dp).height(48.dp).fillMaxWidth().widthIn(max = 360.dp)) {
            Sym("search", 20f, ui.cs.onSecondaryContainer)
            Txt("Search for a Place", 15f, ui.cs.onSecondaryContainer, ui.bold, Modifier.padding(start = 8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlacePage(vm: WeatherViewModel, p: Place, statusDp: Float, navDp: Float, current: Int, count: Int) {
    val ui = LocalUi.current
    val f = vm.store.forecasts[p.id]
    val u = vm.units
    val h24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    // "Updated 5 min ago" and the hours move on by themselves while the app is in front; ticking here redraws only this page
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val visible = onScreen()
    LaunchedEffect(visible) { now = System.currentTimeMillis(); while (visible) { delay(30_000); now = System.currentTimeMillis() } }
    val content: @Composable () -> Unit = {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = (navDp + 120).dp)) {
            item(key = "header") { Header(vm, p, f, now, current, count) }
            when {
                f == null && vm.offline(p) -> item(key = "offline") { Unreachable { vm.pullRefresh() } }
                f == null -> item(key = "loading") { Box(Modifier.padding(horizontal = listSides())) { SkeletonRows(5) } }
                else -> forecast(vm, p, f, u, now / 1000, h24)
            }
        }
    }
    if (vm.settings.pullToRefresh) PullToRefreshBox(vm.refreshing && vm.place?.id == p.id, onRefresh = { vm.pullRefresh() }, Modifier.fillMaxSize()) { content() }
    else Box(Modifier.fillMaxSize()) { content() }
}

@Composable
private fun Header(vm: WeatherViewModel, p: Place, f: Forecast?, now: Long, current: Int, count: Int) {
    val ui = LocalUi.current
    val stale = f != null && now - f.fetchedAt > FORECAST_STALE_MS
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (p.here) Sym("near_me", 20f, ui.cs.onSurface, Modifier.padding(end = 6.dp), label = "My Location")
            Txt(p.name, 30f, ui.cs.onSurface, ui.extrabold, Modifier.weight(1f, fill = false), maxLines = 1)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val line = listOfNotNull(p.detail.takeIf { it.isNotBlank() }, f?.let { updatedAgo(it.fetchedAt, now) }).joinToString(" · ")
            Txt(line, 13f, if (stale) ui.cs.error else ui.cs.onSurfaceVariant, ui.regular, Modifier.weight(1f), lineHeight = 18f, maxLines = 1)
        }
        // where you are among your places
        if (count > 1) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(count) { i -> Box(Modifier.size(6.dp).clip(CircleShape).background(ui.cs.onSurface.copy(alpha = if (i == current) 0.8f else 0.25f))) }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.forecast(vm: WeatherViewModel, p: Place, f: Forecast, u: Units, now: Long, h24: Boolean) {
    val c = f.current
    val ti = todayIndex(f, now)
    val today = f.days[ti]
    val todayDate = java.time.LocalDate.parse(today.date)
    val climate = vm.store.climate[p.id]?.get(md(todayDate))
    val alerts = active(vm.store.alerts[p.id]?.list.orEmpty(), now)
    val air = vm.store.air[p.id]

    if (alerts.isNotEmpty()) item(key = "alerts") { AlertBanner(alerts) { vm.open(if (alerts.size == 1) Page.AlertPage(p.id, alerts[0].id) else Page.AlertsPage(p.id)) } }
    item(key = "hero") { Hero(f, today, u, now, h24, climate) }
    item(key = "hours") { Hours(vm, p, f, u, now, h24) }
    item(key = "days") { Days(vm, p, f, u, ti, now) }
    item(key = "tiles") { Tiles(vm, p, f, u, now, h24, climate, air) }
    item(key = "credit") {
        val ui = LocalUi.current
        Txt(
            "Weather data by Open-Meteo.com" + (if (p.usAlerts) " · Alerts from the National Weather Service" else ""),
            12f, ui.cs.onSurfaceVariant.copy(alpha = 0.7f), ui.regular, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            align = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** Alerts in force: the worst one named, in the error colours, tapping through to read them in full. */
@Composable
private fun AlertBanner(alerts: List<WeatherAlert>, onClick: () -> Unit) {
    val ui = LocalUi.current
    Row(
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(ui.radius.coerceAtMost(28).coerceAtLeast(12).dp))
            .background(ui.cs.errorContainer).touchable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sym("warning", 22f, ui.cs.onErrorContainer, Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Txt(alerts[0].event, 15f, ui.cs.onErrorContainer, ui.bold, maxLines = 1)
            Txt(if (alerts.size > 1) "and ${alerts.size - 1} more · Tap to read" else "Tap to read", 13f, ui.cs.onErrorContainer, ui.regular, maxLines = 1)
        }
        Sym("chevron_right", 22f, ui.cs.onErrorContainer)
    }
}

@Composable
private fun Hero(f: Forecast, today: Day, u: Units, now: Long, h24: Boolean, climate: ClimateDay?) {
    val ui = LocalUi.current
    val c = f.current
    val cond = condition(c.code)
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(u.t(c.temp), 96f, ui.cs.onSurface, ui.extrabold, Modifier.weight(1f, fill = false), maxLines = 1)
            Sym(cond.symbol(c.isDay), 64f, ui.cs.onSurface, Modifier.padding(start = 16.dp))
        }
        Txt(cond.label, 22f, ui.cs.onSurface, ui.bold, maxLines = 1)
        Txt("Feels like ${u.t(c.feels)} · H ${u.t(today.hi)} L ${u.t(today.lo)}", 15f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(top = 2.dp), maxLines = 1)
        Txt(outlook(f, now, u) { clock(it, f.zone, h24) }, 15f, ui.cs.primary, ui.bold, Modifier.padding(top = 10.dp), maxLines = 2)
        val vs = listOfNotNull(vsYesterday(f, now, u)?.replaceFirstChar { it.uppercase() }, vsNormal(today.hi, climate, u)?.let { "High $it" }).joinToString(" · ")
        if (vs.isNotEmpty()) Txt(vs, 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 2.dp), maxLines = 2)
    }
}

/** The next 24 hours across: time, sky, temperature, and the chance of rain when there is one. */
@Composable
private fun Hours(vm: WeatherViewModel, p: Place, f: Forecast, u: Units, now: Long, h24: Boolean) {
    val ui = LocalUi.current
    val hours = upcoming(f, now).take(25)
    Column(Modifier.padding(top = 12.dp)) {
        SectionTitle("Next 24 Hours", "Hour by Hour") { vm.open(Page.Hourly(p.id)) }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(hours, key = { it.time }) { h ->
                val first = h === hours.first()
                Column(
                    Modifier.clip(RoundedCornerShape(ui.radius.coerceAtMost(20).dp)).background(if (first) ui.cs.primaryContainer else ui.cs.surfaceContainerHighest)
                        .touchable { vm.open(Page.Hourly(p.id)) }.width(64.dp).padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val fg = if (first) ui.cs.onPrimaryContainer else ui.cs.onSurface
                    Txt(if (first) "Now" else hourLabel(h.time, f.zone, h24), 12f, if (first) fg else ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
                    Sym(condition(h.code).symbol(h.isDay), 26f, fg, Modifier.padding(vertical = 8.dp), label = condition(h.code).label)
                    Txt(u.t(if (first) f.current.temp else h.temp), 16f, fg, ui.bold, maxLines = 1)
                    Txt(if (h.pop >= 10) "${h.pop}%" else " ", 11f, ui.cs.tertiary.takeIf { !first } ?: fg, ui.bold, Modifier.padding(top = 2.dp), maxLines = 1)
                }
            }
        }
        // sunrise or sunset in the next 24 hours, said under the strip
        val events = f.days.flatMap { listOf("Sunrise" to it.sunrise, "Sunset" to it.sunset) }.filter { it.second in now..(now + 86_400) }.sortedBy { it.second }.take(2)
        if (events.isNotEmpty()) Txt(events.joinToString(" · ") { "${it.first} ${clock(it.second, f.zone, h24)}" }, 12f, ui.cs.onSurfaceVariant, ui.semibold,
            Modifier.padding(start = 24.dp, top = 8.dp))
    }
}

/** 16 days, each a row: the day, its sky, the chance of rain, and its low-to-high on the forecast's own scale. */
@Composable
private fun Days(vm: WeatherViewModel, p: Place, f: Forecast, u: Units, ti: Int, now: Long) {
    val ui = LocalUi.current
    val days = f.days.drop(ti)
    val min = days.minOf { it.lo }; val max = days.maxOf { it.hi }
    val today = java.time.LocalDate.parse(f.days[ti].date)
    Column(Modifier.padding(top = 16.dp)) {
        SectionTitle("${days.size}-Day Forecast", null) {}
        Column(Modifier.padding(horizontal = listSides()), verticalArrangement = Arrangement.spacedBy(listGap().dp)) {
            days.forEach { d ->
                val date = java.time.LocalDate.parse(d.date)
                Row(
                    Modifier.fillMaxWidth().listRow().touchable { vm.open(Page.DayPage(p.id, d.date)) }.heightIn(min = rowHeight(ui.padding, ui.fontScale).dp).padding(horizontal = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(dayLabel(date, today), 15f, ui.cs.onSurface, ui.bold, Modifier.width(92.dp), maxLines = 1)
                    Sym(condition(d.code).day, 24f, ui.cs.onSurface, label = condition(d.code).label)
                    Txt(if (d.pop >= 10) "${d.pop}%" else "", 12f, ui.cs.tertiary, ui.bold, Modifier.width(44.dp).padding(start = 6.dp), maxLines = 1)
                    Txt(u.t(d.lo), 15f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.width(40.dp), align = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1)
                    RangeBar(d.lo, d.hi, min, max, Modifier.weight(1f).padding(horizontal = 10.dp), now = if (date == today) f.current.temp else null)
                    Txt(u.t(d.hi), 15f, ui.cs.onSurface, ui.bold, Modifier.width(40.dp), maxLines = 1)
                }
            }
        }
    }
}

/** A tile for every number, two across; each opens the page that explains it. */
@Composable
private fun Tiles(vm: WeatherViewModel, p: Place, f: Forecast, u: Units, now: Long, h24: Boolean, climate: ClimateDay?, air: Air?) {
    val c = f.current
    val ti = todayIndex(f, now)
    val today = f.days[ti]
    val moon = moon(now)
    val trend = pressureTrend(f.hours, now)
    val us = usesUsAqi(p.countryCode)
    val aqi = if (us) air?.usAqi else air?.euAqi
    val pollenTop = air?.pollen?.maxByOrNull { pollenLevel(it.key, it.value).step }
    val next = f.days.getOrNull(ti + 1)
    val sunNext = listOfNotNull(today.sunrise.takeIf { it > now }?.let { "Sunrise" to it }, today.sunset.takeIf { it > now }?.let { "Sunset" to it },
        next?.sunrise?.let { "Sunrise" to it }).firstOrNull { it.second > 0 }
    val tiles = listOfNotNull<@Composable (Modifier) -> Unit>(
        { m -> Tile("thermostat", "Feels Like", u.t(c.feels), feelsNote(c, u), m) { vm.open(Page.Detail(p.id, Metric.FEELS)) } },
        { m -> Tile("air", "Wind", u.windSpeed(c.wind), "From the ${compass(c.windDir)} · gusts ${u.windSpeed(c.gusts)}", m, extra = { WindArrow(c.windDir) }) { vm.open(Page.Detail(p.id, Metric.WIND)) } },
        { m -> Tile("humidity_percentage", "Humidity", "${c.humidity}%", "Dew point ${u.t(c.dew)} · ${dewComfort(c.dew)}", m) { vm.open(Page.Detail(p.id, Metric.HUMIDITY)) } },
        { m -> val uv = c.uv ?: 0.0; Tile("clear_day", "UV Index", "${uv.roundToInt()} ${uvLevel(uv).label}", "Today's peak ${today.uvMax.roundToInt()} · ${uvLevel(today.uvMax).label}", m) { vm.open(Page.Detail(p.id, Metric.UV)) } },
        { m -> Tile("water_drop", "Precipitation", u.rainAmount(today.precip), "Today · ${today.pop}% chance" + (if (today.snow > 0) " · ${u.snowAmount(today.snow)} snow" else ""), m) { vm.open(Page.Detail(p.id, Metric.PRECIP)) } },
        { m -> Tile(trend.symbol, "Pressure", u.press(c.pressure), trend.label, m) { vm.open(Page.Detail(p.id, Metric.PRESSURE)) } },
        c.visibility?.let { v -> { m -> Tile("visibility", "Visibility", u.dist(v), visibilityWord(v), m) { vm.open(Page.Detail(p.id, Metric.VISIBILITY)) } } },
        { m -> Tile("wb_twilight", sunNext?.first ?: "Daylight", sunNext?.let { clock(it.second, f.zone, h24) } ?: duration(today.daylight), "Daylight ${duration(today.daylight)}", m) { vm.open(Page.Detail(p.id, Metric.SUN)) } },
        { m -> Tile("dark_mode", "Moon", moon.name, "${moon.illumination}% lit", m) { vm.open(Page.Detail(p.id, Metric.MOON)) } },
        aqi?.let { a -> { m -> val lv = if (us) usAqiLevel(a) else euAqiLevel(a); Tile("masks", "Air Quality", "$a", lv.label, m) { vm.open(Page.AirPage(p.id)) } } },
        pollenTop?.let { (type, g) -> { m -> Tile("local_florist", "Pollen", pollenLevel(type, g).label, "Highest: ${type.lowercase()}", m) { vm.open(Page.AirPage(p.id)) } } },
        climate?.let { cl -> { m -> Tile("history", "Normal High", u.t(cl.normHi), "Record ${u.t(cl.recHi)} in ${cl.recHiYear}", m) { vm.open(Page.History(p.id)) } } },
    )
    Column(Modifier.padding(top = 20.dp, start = 20.dp, end = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Max)) {
                row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun feelsNote(c: Current, u: Units): String {
    val d = c.feels - c.temp
    return when {
        kotlin.math.abs(d) < 1.5 -> "Similar to the actual temperature"
        d < 0 -> if (c.wind > 15) "Wind makes it feel colder" else "Feels colder than it is"
        else -> if (c.humidity > 60) "Humidity makes it feel warmer" else "Sun makes it feel warmer"
    }
}

/** The wind's direction as an arrow pointing where it blows to. */
@Composable
fun WindArrow(fromDeg: Int) {
    val ui = LocalUi.current
    Box(Modifier.padding(top = 4.dp).graphicsLayer { rotationZ = fromDeg + 180f }) { Sym("navigation", 20f, ui.cs.primary) }
}

/** A heading over a part of the page, with an optional link at its end ("Hour by Hour ›"). */
@Composable
private fun SectionTitle(title: String, link: String?, onLink: () -> Unit) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(title, 15f, ui.cs.primary, ui.bold, Modifier.weight(1f), maxLines = 1)
        if (link != null) Row(Modifier.heightIn(min = 48.dp).clip(CircleShape).touchable(onClick = onLink).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(link, 13f, ui.cs.onSurfaceVariant, ui.semibold)
            Sym("chevron_right", 18f, ui.cs.onSurfaceVariant)
        }
    }
}

/** Holding the Pill: your places that match, then places found by name, each opening (or adding) it. */
@Composable
private fun SearchResults(vm: WeatherViewModel, statusDp: Float, navDp: Float) {
    val ui = LocalUi.current
    val q = vm.query.trim()
    val mine = vm.places.places.filter { q.isNotEmpty() && (it.name.contains(q, true) || it.detail.contains(q, true)) }
    val found = vm.found.filter { f -> mine.none { it.id == f.id } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = statusDp.dp + 16.dp, bottom = (navDp + 120).dp, start = listSides(), end = listSides()),
        verticalArrangement = Arrangement.spacedBy(listGap().dp)) {
        item(key = "title") { Txt("Search Places", 30f, ui.cs.onSurface, ui.extrabold, Modifier.listInset().padding(start = 4.dp, bottom = 8.dp)) }
        if (mine.isNotEmpty()) item(key = "mine-h") { Heading("Your Places") }
        items(mine, key = { "m:${it.id}" }) { p -> PlaceRow(vm, p) { vm.searchOpenedOnHome = false; vm.search(""); vm.open(p.id) } }
        if (found.isNotEmpty()) item(key = "found-h") { Heading("Add a Place") }
        items(found, key = { "f:${it.id}" }) { p -> PlaceRow(vm, p, adding = true) { vm.searchOpenedOnHome = false; vm.add(p) } }
        if (q.length >= 2 && !vm.searching && mine.isEmpty() && found.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
        if (q.length < 2) item(key = "hint") { EmptyState("search", "Type a City or Town") }
    }
}

/** A place as a list row: its sky now as the leading tile (or a pin when adding), its name over its region, its temperature. */
@Composable
fun PlaceRow(vm: WeatherViewModel, p: Place, adding: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ui = LocalUi.current
    val f = if (adding) null else vm.store.forecasts[p.id]
    val u = vm.units
    Row(
        modifier.fillMaxWidth().listRow().touchable(onClick = onClick).heightIn(min = rowHeight(ui.padding, ui.fontScale).dp).padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIconTile { Sym(f?.current?.let { condition(it.code).symbol(it.isDay) } ?: if (adding) "add_location_alt" else if (p.here) "near_me" else "location_on", 24f, ui.cs.onSurface) }
        Column(Modifier.weight(1f)) {
            ListRowPan {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (p.here && !adding) Sym("near_me", 14f, ui.cs.primary, Modifier.padding(end = 4.dp))
                    Txt(p.name, 16f, ui.cs.onSurface, ui.bold, maxLines = 1)
                }
                val details = f?.let { listOf(condition(it.current.code).label, f.days.getOrNull(todayIndex(it, System.currentTimeMillis() / 1000))?.let { d -> "H ${u.t(d.hi)} L ${u.t(d.lo)}" }) }.orEmpty().filterNotNull()
                Txt((details + p.detail).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { if (p.here) "My Location" else "" }, 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
            }
        }
        if (f != null) Txt(u.t(f.current.temp), 16f, ui.cs.onSurface, ui.extrabold, Modifier.padding(start = 8.dp))
    }
}
