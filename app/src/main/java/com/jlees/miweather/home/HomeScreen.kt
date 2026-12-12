// The home page: today's weather where you are, and every detail of it. One page per saved place; swipe the forecast
// sideways to step through them (dots under the header say where you are). Each page: the place, how fresh it is and
// any alert; the temperature large with what it feels like, the day's range and a line about what's coming; the next
// 24 hours; 16 days; then a tile for every number (the radar, wind, humidity, UV, rain, pressure, visibility, sun, moon,
// air, pollen), each a quick-glance graphic (Cards.kt) opening a page that explains it. With Color Style › Weather the sky's
// colour runs down the page behind it and tints its cards; with mi. it's the family's plain page. The Pill at the bottom
// (always mi.'s) opens your places, the radar, adding a place, and Settings.
package com.jlees.miweather.home

import com.jlees.miweather.R

import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.animateContentSize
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jlees.miweather.Page
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.location.LocalLocationAsk
import com.jlees.miweather.pages.*
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.ui.homeBackground
import com.jlees.miweather.data.ColorStyle
import com.jlees.miweather.data.HourStyle
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import kotlin.math.floor
import com.jlees.miweather.weather.*
import kotlinx.coroutines.delay

/** The sky's colour at the top of the home page (what the status bar sits on), or the page's own colour with no forecast or mi.'s colours. */
@Composable
fun homeTopColor(vm: WeatherViewModel): Color {
    val bg = homeBackground()
    if (vm.settings.colorStyle != ColorStyle.WEATHER) return bg
    val c = vm.place?.let { vm.homeForecast(it.id) }?.current ?: return bg
    return lerp(bg, Color(skyColor(c.code, c.isDay)), skyTop(LocalUi.current.isDark))
}

/**
 * [id]'s forecast as the home page shows it: the store's, or in a debug install with Settings › Developer › Preview
 * Weather, that with its weather now dressed as the preview (remembered: the same forecast until either changes).
 */
@Composable
private fun WeatherViewModel.homeForecast(id: String): Forecast? {
    val f = store.forecasts[id]
    val preview = settings.previewWeather
    if (!com.jlees.miweather.BuildConfig.DEBUG || preview.isEmpty()) return f
    return remember(f, preview) { f?.previewed(preview) }
}

/**
 * How strongly the sky shows at the very top; it fades down the page to a third of that. Lighter in Light theme, where a
 * dark night sky behind the header would leave its grey text under 4.5:1 contrast.
 */
private fun skyTop(dark: Boolean) = if (dark) 0.55f else 0.3f

/**
 * The page's colours under [sky]: its cards and tiles take a little of it, so they belong to the sky behind them rather
 * than sitting on it as grey boxes. Text colours stay the theme's (their contrast is the theme's).
 */
private fun skyScheme(cs: androidx.compose.material3.ColorScheme, sky: Color, dark: Boolean) = cs.copy(
    surfaceContainerHighest = lerp(cs.surfaceContainerHighest, sky, if (dark) 0.18f else 0.14f),
    surfaceContainerHigh = lerp(cs.surfaceContainerHigh, sky, if (dark) 0.16f else 0.12f),
    surfaceContainerLow = lerp(cs.surfaceContainerLow, sky, if (dark) 0.12f else 0.1f),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(vm: WeatherViewModel, statusDp: Float, navDp: Float, imeDp: () -> Float, dragSheet: (Page?, Float) -> Unit, releaseSheet: (Boolean, Float) -> Unit) {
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
    // Color Style › Weather: the sky down the page, crossfading between places as the pager moves (none with mi.'s colours)
    val weather = vm.settings.colorStyle == ColorStyle.WEATHER
    val showing = places.getOrNull(pager.currentPage)?.let { vm.homeForecast(it.id) }?.current
    val sky by androidx.compose.animation.animateColorAsState(
        if (showing == null || !weather) bg else Color(skyColor(showing.code, showing.isDay)), Motion.enter(400), label = "sky",
    )
    val top = skyTop(ui.isDark)
    // the page's cards take the sky too: the page recomposes through the 400ms crossfade between places (rare and short), not otherwise
    val pageUi = remember(ui, sky, weather) { if (weather) ui.copy(cs = skyScheme(ui.cs, sky, ui.isDark)) else ui }

    Box(Modifier.fillMaxSize().background(bg)) {
        if (weather) HomeSky(vm, places.getOrNull(pager.currentPage)?.let { vm.homeForecast(it.id) }, sky, bg, top)
        // on tablets, foldables and sideways, the page keeps a comfortable width, centred (the sky still spans the screen)
        // (under the ⋮ panel, hidden from TalkBack: its swipes walked into the page behind)
        CompositionLocalProvider(LocalUi provides pageUi) { Box(Modifier.fillMaxSize().then(if (vm.homeMenu) Modifier.clearAndSetSemantics {} else Modifier), contentAlignment = Alignment.TopCenter) { Box(Modifier.widthIn(max = COMFORTABLE_WIDTH.dp).fillMaxSize()) { when {
            vm.searchOpenedOnHome -> SearchResults(vm, statusDp, navDp)
            places.isEmpty() -> Welcome(vm, statusDp)
            // the pages start below the status bar, so scrolled content never runs under the clock
            else -> Box(Modifier.fillMaxSize()) {
                // where each page's dots go (its header's place on screen, as it scrolls), for the one set drawn over them
                val dotsAt = remember { androidx.compose.runtime.mutableStateMapOf<Int, Float>() }
                HorizontalPager(pager, Modifier.fillMaxSize().padding(top = statusDp.dp), key = { places.getOrNull(it)?.id ?: it }, beyondViewportPageCount = 1) { i ->
                    places.getOrNull(i)?.let { PlacePage(vm, it, statusDp, navDp, places.size) { y -> dotsAt[i] = y } }
                }
                if (places.size > 1) PageDots(pager, places.size, dotsAt)
            }
        } } } }
        // the page fading out under the main bar, so the hours and the cards don't run behind the edge buttons (the colour
        // at the page's foot: the sky's, with Color Style › Weather, else the page's own)
        val foot = lerp(bg, sky, if (weather) top / 3 else 0f)
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height((navDp + 112).dp)
            .background(Brush.verticalGradient(0f to foot.copy(alpha = 0f), 0.5f to foot.copy(alpha = 0.85f), 1f to foot)))
        HomePill(vm, navDp, imeDp, dragSheet, releaseSheet)
    }
}

/**
 * The sky behind the page (Color Style › Weather): its colour down the page, and the weather drawn alive over it
 * (Look & Feel › Living Sky), for [f], the place showing's.
 */
@Composable
private fun HomeSky(vm: WeatherViewModel, f: Forecast?, sky: Color, bg: Color, top: Float) {
    Box(Modifier.fillMaxSize().drawBehind {
        drawRect(Brush.verticalGradient(0f to lerp(bg, sky, top), 0.45f to lerp(bg, sky, top * 0.55f), 1f to lerp(bg, sky, top / 3)))
    })
    val cur = f?.current
    if (vm.settings.livingSky && !vm.searchOpenedOnHome && f != null && cur != null) {
        // (where the sun is through its day, for the sky to put it: null at night)
        val sun = f.days.getOrNull(todayIndex(f, cur.time))?.let { day -> sunProgress(cur.time, day.sunrise, day.sunset) }
        LivingSky(cur, { vm.headerShown }, Modifier.fillMaxSize(), sun = sun)
    }
}

/**
 * Where you are among your places: a dot each, under the header of the page showing (following it as it scrolls), that
 * stay put as the pages slide; the one for the page showing moves along with the finger, stretching a little between
 * dots, and settles on the page it lands on. [dotsAt]: each page's place for them, on screen.
 */
@Composable
private fun PageDots(pager: androidx.compose.foundation.pager.PagerState, count: Int, dotsAt: Map<Int, Float>) {
    val ui = LocalUi.current
    var top by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { top = it.positionInRoot().y }
        .drawBehind {
            val at = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, count - 1f)
            val a = floor(at).toInt(); val t = at - a
            // the header's place, between the two pages' as they slide (their pages may be scrolled differently)
            val ya = dotsAt[a] ?: dotsAt[a + 1] ?: return@drawBehind
            val yb = dotsAt[a + 1] ?: ya
            val r = 3.dp.toPx(); val gap = 12.dp.toPx(); val x0 = 24.dp.toPx() + r
            val y = ya + (yb - ya) * t - top + r
            for (i in 0 until count) drawCircle(ui.cs.onSurface.copy(alpha = 0.45f), r, Offset(x0 + i * gap, y)) // (0.25 was too faint to see on the sky)
            // the page showing's dot: along with the finger, a little longer mid-way
            val stretch = gap * 0.5f * kotlin.math.sin(Math.PI * t).toFloat()
            val cx = x0 + at * gap
            drawRoundRect(ui.cs.onSurface.copy(alpha = 0.8f), Offset(cx - r - stretch / 2, y - r), Size(2 * r + stretch, 2 * r), CornerRadius(r))
        })
}

/** No places yet: where you are, or search for one. */
@Composable
private fun Welcome(vm: WeatherViewModel, statusDp: Float) {
    val ui = LocalUi.current
    val askLocation = LocalLocationAsk.current
    // (scrolls, clear of the Pill at the bottom: in landscape its buttons sat under it)
    Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(top = statusDp.dp + 16.dp, start = 32.dp, end = 32.dp, bottom = 140.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // the app's own mark (its launcher glyph) in the text colour, as mi.'s in-app logo always is; the drawable's
        // adaptive-icon margin is part of its 200dp, so the cloud is about 80dp wide
        androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(com.jlees.miweather.R.drawable.ic_launcher_monochrome), null,
            Modifier.size(200.dp), tint = ui.cs.onSurface.copy(alpha = 0.9f))
        Txt(str(R.string.no_places_yet), 22f, ui.cs.onSurface, ui.extrabold)
        androidx.compose.material3.Button(onClick = askLocation, Modifier.padding(top = 24.dp).height(52.dp).fillMaxWidth().widthIn(max = 360.dp)) {
            if (vm.locating) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), color = ui.cs.onPrimary, strokeWidth = 2.dp)
            else Sym("my_location", 20f, ui.cs.onPrimary)
            Txt(str(R.string.use_my_location), 16f, ui.cs.onPrimary, ui.bold, Modifier.padding(start = 8.dp))
        }
        FilledTonalButton(onClick = { vm.open(Page.AddPlace, up = true) }, Modifier.padding(top = 12.dp).height(48.dp).fillMaxWidth().widthIn(max = 360.dp)) {
            Sym("search", 20f, ui.cs.onSecondaryContainer)
            Txt(str(R.string.search_for_a_place), 15f, ui.cs.onSecondaryContainer, ui.bold, Modifier.padding(start = 8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlacePage(vm: WeatherViewModel, p: Place, statusDp: Float, navDp: Float, count: Int, dotsAt: (Float) -> Unit) {
    val f = vm.homeForecast(p.id)
    val u = vm.units
    val h24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    // "Updated 5 min ago" and the hours move on by themselves while the app is in front; ticking here redraws only this page
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // (only while the home page is what's seen: under the radar or Settings, ticking rebuilt pages nobody could see)
    // (and only the page showing: the pager keeps the pages either side composed, and they redid it all unseen)
    val visible = onScreen() && vm.sheet == com.jlees.miweather.Sheet.NONE && vm.place?.id == p.id
    LaunchedEffect(visible) { now = System.currentTimeMillis(); while (visible) { delay(30_000); now = System.currentTimeMillis() } }
    // (the pages either side: brought up to now once as the app comes up, so a swipe doesn't show hours ago's hours)
    val up = onScreen()
    LaunchedEffect(up) { if (up) now = System.currentTimeMillis() }
    // the header folds into a slim bar as the page scrolls (HeroHeader.kt), kept as it was left when swiped back to
    val collapse = androidx.compose.runtime.saveable.rememberSaveable(saver = Collapse.Saver) { Collapse() }
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize().nestedScroll(remember(collapse) { collapse.connection() })) {
        // (the parts just below the screen made ahead, while nothing's moving: the 16 days and the cards are an item each,
        // the cards a heavy one, and the fold above resizes the list rather than scrolling it, so without this they were
        // only begun on the first scroll after the fold, making it stutter: the user's report, 2026-12-05)
        @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
        val listState = androidx.compose.foundation.lazy.rememberLazyListState(
            cacheWindow = androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow(ahead = 1200.dp, behind = 300.dp),
        )
        // the play area (plans/fidget-home.md): the header grows so the Next 24 Hours end just above the Pill on the first
        // screen. What's under it to keep there: the list down to the hours' end, as it's laid out at its top (kept while
        // it's scrolled), and the Pill's room; nothing to keep when the hours aren't on the first screen anyway (0)
        val hoursEnd = remember { mutableIntStateOf(0) }
        LaunchedEffect(listState) {
            snapshotFlow {
                if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) -1
                else listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "hours" }?.let { it.offset + it.size } ?: 0
            }.collect { if (it >= 0) hoursEnd.intValue = it }
        }
        val pill = with(androidx.compose.ui.platform.LocalDensity.current) { (SheetPillSpace + navDp.dp).roundToPx() }
        HeroHeader(vm, p, f, now, count, collapse, below = { hoursEnd.intValue.let { if (it > 0) it + pill else 0 } }, dotsAt = dotsAt)
        // at the top when new data comes (an alert, the rain, the summary: items above the rest), still at the top, so they
        // show: the list kept its first item in place, and an alert banner arriving above it stayed out of sight until
        // the app was opened again (found 2026-12-06)
        // (what's at the head of the list, not when things were fetched: a rain block that came only because time passed,
        // or the summary once written, were kept out of sight too; found 2026-12-06)
        val head = f?.let { headOf(vm, p, it, now / 1000, h24) }
        val seen = remember { arrayOf(head) }
        if (head != seen[0] && listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) listState.requestScrollToItem(0)
        SideEffect { seen[0] = head }
        // Settings › Forecast › Summary: written here (its item only shows once there's text: an empty one, 0 px tall, made
        // the list count itself scrolled past the top)
        if (vm.settings.weatherSummary && f != null) {
            LaunchedEffect(Unit) { if (vm.nanoStatus == null) vm.checkNano() }
            LaunchedEffect(p.id, f.fetchedAt, vm.nanoStatus) { vm.summarize(p, f, h24) }
        }
        CompositionLocalProvider(LocalCardsList provides listState) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = (navDp + 120).dp)) {
            when {
                f == null && vm.offline(p) -> item(key = "offline") { Unreachable { vm.pullRefresh() } }
                f == null -> item(key = "loading") { Box(Modifier.padding(horizontal = listSides())) { SkeletonRows(5) } }
                else -> forecast(vm, p, f, u, now / 1000, h24)
            }
        }
        }
        }
    }
    if (vm.settings.pullToRefresh) PullToRefreshBox(vm.refreshing && vm.place?.id == p.id, onRefresh = { vm.pullRefresh() }, Modifier.fillMaxSize()) { content() }
    else Box(Modifier.fillMaxSize()) { content() }
}

/** What's at the head of [p]'s list at [now]: its alerts, the summary's text, the rain block (one rule for the list and its stay-at-top check). */
private data class Head(val alerts: List<WeatherAlert>, val summary: String?, val rain: Boolean)

private fun headOf(vm: WeatherViewModel, p: Place, f: Forecast, now: Long, h24: Boolean): Head {
    val arrival = if (vm.settings.rainArrival) vm.arrivals[p.id] else null
    return Head(
        active(vm.store.alerts[p.id]?.list.orEmpty(), now),
        if (vm.settings.weatherSummary) vm.summaries["${p.id}@${f.fetchedAt}"] else null,
        // (only when the block has something to say: a radar reading gone stale says nothing, and an empty block at the
        // top made the list count itself scrolled past it, as an empty summary did)
        rainSpell(f, now) != null || arrival?.let { com.jlees.miweather.radar.arrivalWords(it, now, f.zone, h24) } != null,
    )
}

private fun androidx.compose.foundation.lazy.LazyListScope.forecast(vm: WeatherViewModel, p: Place, f: Forecast, u: Units, now: Long, h24: Boolean) {
    val ti = todayIndex(f, now)
    val air = vm.store.air[p.id]
    val head = headOf(vm, p, f, now, h24)
    val alerts = head.alerts

    if (alerts.isNotEmpty()) item(key = "alerts") { AlertBanner(alerts) { vm.open(if (alerts.size == 1) Page.AlertPage(p.id, alerts[0].id) else Page.AlertsPage(p.id)) } }
    head.summary?.let { text -> item(key = "summary") { Summary(text, Modifier.animateItem()) } }
    // raining or snowing, or due within twelve hours: its own block, first (the user's ask, 2026-12-06)
    if (head.rain) {
        val arrival = if (vm.settings.rainArrival) vm.arrivals[p.id] else null
        item(key = "rain") { RainBlock(f, rainSpell(f, now), arrival, u, now, h24) { vm.open(Page.Detail(p.id, com.jlees.miweather.Metric.PRECIP)) } }
    }
    item(key = "hours") { Hours(vm, p, f, u, now, h24) }
    item(key = "days") { Days(vm, p, f, u, ti, now) }
    item(key = "cards") { Cards(vm, p, f, u, now, h24, air) }
    item(key = "credit") {
        val ui = LocalUi.current
        Txt(
            forecastCredit(f) + (if (p.usAlerts) str(R.string.alerts_from_the_national_weather_service) else ""),
            12f, ui.cs.onSurfaceVariant, ui.regular, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), // (full strength: at 70% it fell under 4.5:1)
            align = androidx.compose.ui.text.style.TextAlign.Center,
        )
        // how much of each of the forecast's services' limits is in use (Settings › Usage), tapped: what it is
        if (vm.settings.usageRings) Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
            com.jlees.miweather.ui.UsageRing(vm, { ApiUses.openMeteo() }, ring = 32.dp, text = 9f)
            if (vm.settings.forecastModel == com.jlees.miweather.data.ForecastModel.BLEND) com.jlees.miweather.ui.UsageRing(vm, { ApiUses.metNorway() }, ring = 32.dp, text = 9f)
            if (p.usAlerts) com.jlees.miweather.ui.UsageRing(vm, { ApiUses.nws() }, ring = 32.dp, text = 9f)
        }
    }
}

/** Alerts in force: the worst one named, in the error colours, tapping through to read them in full. */
@Composable
private fun AlertBanner(alerts: List<WeatherAlert>, onClick: () -> Unit) {
    val ui = LocalUi.current
    Row(
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(ui.radius.coerceAtMost(28).dp))
            .background(ui.cs.errorContainer).touchable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sym("warning", 22f, ui.cs.onErrorContainer, Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Txt(alerts[0].event, 15f, ui.cs.onErrorContainer, ui.bold, maxLines = 1)
            if (alerts.size > 1) Txt(plural(R.plurals.and_more, alerts.size - 1), 13f, ui.cs.onErrorContainer, ui.regular, maxLines = 1)
        }
        Sym("chevron_right", 22f, ui.cs.onErrorContainer)
    }
}

/**
 * Settings › Forecast › Summary: the day in two sentences, written on the phone by Gemini Nano from this forecast (a new
 * forecast, a new summary), fading in as the list makes room ([modifier]: the item's animation). Its item is only in the
 * list once it's written (none on a phone without Gemini Nano).
 */
@Composable
private fun Summary(text: String, modifier: Modifier) {
    val ui = LocalUi.current
    // (read as one, the symbol saying where it was written: nothing is sent for it)
    Row(modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp).semantics(mergeDescendants = true) {}) {
        Sym("auto_awesome", 16f, ui.cs.primary, Modifier.padding(top = 2.dp, end = 8.dp), label = str(R.string.summary_written_on_your_phone))
        Txt(text, 15f, ui.cs.onSurface, ui.regular, lineHeight = 22f)
    }
}

/** The next 24 hours across: time, sky, temperature, and the chance of rain when there is one. */
@Composable
private fun Hours(vm: WeatherViewModel, p: Place, f: Forecast, u: Units, now: Long, h24: Boolean) {
    val ui = LocalUi.current
    val hours = upcoming(f, now).take(25)
    Column(Modifier.padding(top = 12.dp)) {
        SectionTitle(str(R.string.next_24_hours), str(R.string.hour_by_hour)) { vm.open(Page.Hourly(p.id)) }
        // (a tap opens Hour by Hour at the hour tapped)
        if (vm.settings.hourStyle == HourStyle.GRAPH) HourGraph(f, hours, u, h24) { at -> vm.open(Page.Hourly(p.id, at = at)) }
        else {
            val times = hours.mapIndexed { i, h -> if (i == 0) str(R.string.now) else hourLabel(h.time, f.zone, h24) }
            // (every tile as wide as the widest time or temperature, at least 64 dp: a fixed width cut "12 PM" short at large text)
            val tileW = maxOf(textWidth(times, 12f, ui.semibold), textWidth(hours.map { u.t(it.temp) } + u.t(f.current.temp), 16f, ui.bold)) + 16.dp
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(hours, key = { it.time }) { h ->
                    val first = h === hours.first()
                    val on = first
                    val time = if (first) str(R.string.now) else hourLabel(h.time, f.zone, h24)
                    val temp = u.t(if (first) f.current.temp else h.temp)
                    Column(
                        Modifier.clip(RoundedCornerShape(ui.radius.coerceAtMost(20).dp)).background(if (on) ui.cs.primaryContainer else ui.cs.surfaceContainerHighest)
                            .touchable { vm.open(Page.Hourly(p.id, at = h.time)) }
                            // (TalkBack: one line an hour, as the graph says it, not bare numbers)
                            .clearAndSetSemantics {
                                contentDescription = hourSaid(time, temp, condition(h.code).label, h.pop)
                                onClick { vm.open(Page.Hourly(p.id, at = h.time)); true }
                            }
                            .widthIn(min = maxOf(64.dp, tileW)).padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val fg = if (on) ui.cs.onPrimaryContainer else ui.cs.onSurface
                        Txt(time, 12f, if (on) fg else ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
                        Sym(condition(h.code).symbol(h.isDay), 26f, fg, Modifier.padding(vertical = 8.dp), label = condition(h.code).label)
                        Txt(temp, 16f, fg, ui.bold, maxLines = 1)
                        Txt(if (h.pop >= 10) "${h.pop}%" else " ", 11f, ui.cs.tertiary.takeIf { !on } ?: fg, ui.bold, Modifier.padding(top = 2.dp), maxLines = 1)
                    }
                }
            }
        }
        // sunrise or sunset in the next 24 hours, said under the strip
        val events = f.days.flatMap { listOf(R.string.sunrise_at_x to it.sunrise, R.string.sunset_at_x to it.sunset) }.filter { it.second in now..(now + 86_400) }.sortedBy { it.second }.take(2)
        if (events.isNotEmpty()) Txt(events.joinToString(" · ") { str(it.first, clock(it.second, f.zone, h24)) }, 12f, ui.cs.onSurfaceVariant, ui.semibold,
            Modifier.padding(start = 24.dp, top = 8.dp))
    }
}

/**
 * The days ahead, each a row: the day, its sky, the chance of rain, and its low-to-high on the shown days' own scale. A
 * week at first (all 16 is a lot to scroll past), the rest opened under it; open until closed or the app is left.
 */
@Composable
private fun Days(vm: WeatherViewModel, p: Place, f: Forecast, u: Units, ti: Int, now: Long) {
    val ui = LocalUi.current
    val all = f.days.drop(ti)
    var open by rememberSaveable { mutableStateOf(false) }
    val days = if (open) all else all.take(WEEK)
    val min = days.minOf { it.lo }; val max = days.maxOf { it.hi }
    val today = java.time.LocalDate.parse(f.days[ti].date)
    // (each column as wide as the widest it holds, of all the days, so opening the rest moves nothing: widths guessed
    // from the text size fell behind it, "Tomorr…" at 130% on Android 8)
    val dayW = textWidth(all.map { dayLabel(java.time.LocalDate.parse(it.date), today) }, 15f, ui.bold, atLeast = spWidth(92) - 8.dp) + 8.dp
    val popW = textWidth(all.filter { it.pop >= 10 }.map { "${it.pop}%" }, 12f, ui.bold, atLeast = spWidth(44) - 6.dp) + 6.dp
    val tempW = textWidth(all.flatMap { listOf(u.t(it.lo), u.t(it.hi)) }, 15f, ui.bold, atLeast = spWidth(40))
    Column(Modifier.padding(top = 16.dp)) {
        SectionTitle(str(R.string.x_day_forecast, days.size), null) {}
        Column(Modifier.padding(horizontal = listSides()).animateContentSize(Motion.spatial()), verticalArrangement = Arrangement.spacedBy(listGap().dp)) {
            days.forEach { d ->
                val date = java.time.LocalDate.parse(d.date)
                val openDay = { vm.open(Page.DayPage(p.id, d.date)) }
                Row(
                    Modifier.fillMaxWidth().listRow().touchable(onClick = openDay)
                        // (TalkBack: the day in one sentence, not its numbers bare)
                        .clearAndSetSemantics {
                            // (a whole sentence each way, with the rain or without: never pieced together)
                            contentDescription = if (d.pop >= 10) str(R.string.day_x_x_low_x_high_x_rain_x, dayLabel(date, today), condition(d.code).label, u.t(d.lo), u.t(d.hi), d.pop)
                                else str(R.string.day_x_x_low_x_high_x, dayLabel(date, today), condition(d.code).label, u.t(d.lo), u.t(d.hi))
                            onClick { openDay(); true }
                        }
                        .heightIn(min = rowHeight(ui.padding, ui.fontScale).dp).padding(horizontal = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(dayLabel(date, today), 15f, ui.cs.onSurface, ui.bold, Modifier.width(dayW), maxLines = 1)
                    Sym(condition(d.code).day, 24f, ui.cs.onSurface, label = condition(d.code).label)
                    Txt(if (d.pop >= 10) "${d.pop}%" else "", 12f, ui.cs.tertiary, ui.bold, Modifier.width(popW).padding(start = 6.dp), maxLines = 1)
                    Txt(u.t(d.lo), 15f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.width(tempW), align = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1)
                    RangeBar(d.lo, d.hi, min, max, Modifier.weight(1f).padding(horizontal = 10.dp), now = if (date == today) f.current.temp else null)
                    Txt(u.t(d.hi), 15f, ui.cs.onSurface, ui.bold, Modifier.width(tempW), maxLines = 1)
                }
            }
            // the rest of the days, opened under the week (and closed again)
            if (all.size > WEEK) {
                Row(
                    Modifier.fillMaxWidth().clip(CircleShape).touchable { open = !open }.heightIn(min = 48.dp).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(if (open) str(R.string.show_fewer) else str(R.string.show_all_x_days, all.size), 14f, ui.cs.primary, ui.semibold, maxLines = 1)
                    Box(Modifier.padding(start = 4.dp)) { Chevron(open, 20f, ui.cs.primary) } // (the kit's: mi-brand's 200 ms turn)
                }
            }
        }
    }
}

/** How many days the home page shows before the rest are opened. */
private const val WEEK = 7

/** A heading over a part of the page (TalkBack's headings too), with an optional link at its end ("Hour by Hour ›"). */
@Composable
internal fun SectionTitle(title: String, link: String?, onLink: () -> Unit) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(title, 15f, ui.cs.primary, ui.bold, Modifier.weight(1f).semantics { heading() }, maxLines = 1)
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
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = statusDp.dp + 16.dp, bottom = (navDp + 120).dp, start = listSides(), end = listSides()),
        verticalArrangement = Arrangement.spacedBy(listGap().dp)) {
        item(key = "title") { Txt(str(R.string.search_places_2), 30f, ui.cs.onSurface, ui.extrabold, Modifier.listInset().padding(start = 4.dp, bottom = 8.dp)) }
        // (the same list as the pages' search, pages/PagesView.kt)
        searchResults(vm, onOpen = { p -> vm.searchOpenedOnHome = false; vm.search(""); vm.open(p.id) }, onAdd = { p -> vm.searchOpenedOnHome = false; vm.add(p) })
    }
}

/** A place as a list row: its sky now as the leading tile (or a pin when adding), its name over its region, its temperature. */
@Composable
fun PlaceRow(vm: WeatherViewModel, p: Place, adding: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ui = LocalUi.current
    val f = if (adding) null else vm.store.forecasts[p.id]
    val u = vm.units
    Row(
        modifier.fillMaxWidth().listRow().touchable(onClick = onClick).swipeActions().heightIn(min = rowHeight(ui.padding, ui.fontScale).dp).padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIconTile { Sym(f?.current?.let { condition(it.code).symbol(it.isDay) } ?: if (adding) "add_location_alt" else if (p.here) "near_me" else "location_on", 24f, ui.cs.onSurface) }
        Column(Modifier.weight(1f)) {
            ListRowPan {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (p.here && !adding) Sym("near_me", 14f, ui.cs.primary, Modifier.padding(end = 4.dp))
                    Txt(p.name, 16f, ui.cs.onSurface, ui.bold, maxLines = 1)
                }
                val details = f?.let { listOf(condition(it.current.code).label, f.days.getOrNull(todayIndex(it, System.currentTimeMillis() / 1000))?.let { d -> str(R.string.h_x_l_x, u.t(d.hi), u.t(d.lo)) }) }.orEmpty().filterNotNull()
                Txt((details + p.detail).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { if (p.here) str(R.string.my_location) else "" }, 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
            }
        }
        if (f != null) Txt(u.t(f.current.temp), 16f, ui.cs.onSurface, ui.extrabold, Modifier.padding(start = 8.dp))
    }
}
