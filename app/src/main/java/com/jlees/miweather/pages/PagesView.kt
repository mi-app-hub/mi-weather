// The pages sheet: your places, adding one, the radar, and every detail of a forecast (hour by hour, a day, each
// number, air quality, alerts, history), stacked as you open them (Back, the back arrow or a swipe right on the Pill
// goes down a level). Its Pill searches places to open or add.
package com.jlees.miweather.pages

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.jlees.miweather.Page
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.home.PlaceRow
import com.jlees.miweather.location.Locate
import com.jlees.miweather.location.LocalLocationAsk
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.ui.settings.Item
import com.jlees.miweather.ui.settings.segment
import com.jlees.miweather.weather.longDay
import kotlinx.coroutines.launch

/** A page's title in the sheet's header. */
fun pageTitle(vm: WeatherViewModel, p: Page): String = when (p) {
    Page.Places -> "Places"
    Page.AddPlace -> "Add a Place"
    Page.Radar -> "Radar"
    is Page.Hourly -> "Hour by Hour"
    is Page.DayPage -> runCatching { longDay(java.time.LocalDate.parse(p.date)) }.getOrDefault(p.date)
    is Page.Detail -> p.metric.title
    is Page.AirPage -> "Air Quality"
    is Page.AlertsPage -> "Alerts"
    is Page.AlertPage -> vm.store.alerts[p.place]?.list?.firstOrNull { it.id == p.id }?.event ?: "Alert"
    is Page.History -> "History & Records"
}

@Composable
fun PagesView(vm: WeatherViewModel) {
    val page = vm.pages.lastOrNull() ?: return
    val depth = vm.pages.size
    val scope = rememberCoroutineScope()
    val sheetBg = LocalUi.current.cs.surfaceContainerLow
    // a swipe right on the Pill goes down a level, the page sliding away under the finger to show the one before
    // (from the first page, it closes the sheet as usual)
    val back = LocalSheetBack.current
    val slide = remember { androidx.compose.animation.core.Animatable(0f) }
    var backing by remember { mutableStateOf(false) }
    var instant by remember { mutableStateOf(false) }
    DisposableEffect(depth) {
        back?.inner = if (depth < 2) null else BackSwipe(
            drag = { p -> backing = true; scope.launch { slide.snapTo(p) } },
            release = { up, speed ->
                scope.launch {
                    if (up) { slide.animateTo(1f, Motion.switcher, initialVelocity = speed); instant = true; vm.back() }
                    else slide.animateTo(0f, tween(200))
                    backing = false; slide.snapTo(0f)
                }
            },
        )
        onDispose { back?.inner = null }
    }
    var lastDepth by remember { mutableIntStateOf(depth) }
    // the Add a Place page searches in its own list; elsewhere a search covers the page with its results
    val searchOver = vm.query.isNotBlank() && page != Page.AddPlace
    Box(Modifier.fillMaxSize()) {
        if (searchOver) PageList { searchResults(vm) }
        else if (backing && depth > 1) Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationX = -size.width * 0.25f * (1f - slide.value) }) { PageContent(vm, vm.pages[depth - 2]) }
            Box(Modifier.fillMaxSize().graphicsLayer { translationX = size.width * slide.value; shadowElevation = 8.dp.toPx() }.background(sheetBg)) { PageContent(vm, page) }
        } else AnimatedContent(
            page to depth, Modifier.fillMaxSize(), label = "page",
            transitionSpec = {
                val forward = targetState.second >= lastDepth
                lastDepth = targetState.second
                if (instant) { instant = false; return@AnimatedContent EnterTransition.None togetherWith ExitTransition.None }
                (slideInHorizontally(tween(220)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(160))) togetherWith
                    (slideOutHorizontally(tween(220)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(120)))
            },
        ) { (p, _) -> PageContent(vm, p) }
        // the radar keeps the whole screen for its map; its own controls sit above where the Pill would be
        if (page != Page.Radar || searchOver) SheetSearchPill(vm.query, { vm.search(it) }, placeholder = if (page == Page.Places) "Search places" else "Find a place to add")
    }
}

@Composable
private fun PageContent(vm: WeatherViewModel, p: Page) = when (p) {
    Page.Places -> Places(vm)
    Page.AddPlace -> AddPlace(vm)
    Page.Radar -> com.jlees.miweather.radar.RadarPage(vm)
    is Page.Hourly -> HourlyPage(vm, p.place)
    is Page.DayPage -> DayPage(vm, p.place, p.date)
    is Page.Detail -> DetailPage(vm, p.place, p.metric)
    is Page.AirPage -> AirPage(vm, p.place)
    is Page.AlertsPage -> AlertsPage(vm, p.place)
    is Page.AlertPage -> AlertPage(vm, p.place, p.id)
    is Page.History -> HistoryPage(vm, p.place)
}

/**
 * A page's list: its rows 20 in from the sides (cards) or edge to edge (table), clear of the Pill at the end. Until
 * it's touched it stays at its top, so parts arriving late (air quality after the forecast) don't open it partway down.
 */
@Composable
fun PageList(content: LazyListScope.() -> Unit) {
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(state) { state.interactionSource.interactions.collect { if (it is androidx.compose.foundation.interaction.DragInteraction.Start) touched = true } }
    LaunchedEffect(state.layoutInfo.totalItemsCount) { if (!touched) state.scrollToItem(0) }
    LazyColumn(
        Modifier.fillMaxSize(), state,
        contentPadding = PaddingValues(start = listSides(), end = listSides(), top = 4.dp, bottom = sheetPillSpace()),
        verticalArrangement = Arrangement.spacedBy(listGap().dp),
        content = content,
    )
}

/** Your places that match the search, then places found by name: tap one of yours to open it, a found one to add it. */
private fun LazyListScope.searchResults(vm: WeatherViewModel) {
    val q = vm.query.trim()
    val mine = vm.places.places.filter { it.name.contains(q, true) || it.detail.contains(q, true) }
    val found = vm.found.filter { f -> mine.none { it.id == f.id } }
    if (mine.isNotEmpty()) item(key = "mine-h") { Heading("Your Places") }
    items(mine, key = { "m:${it.id}" }) { p -> PlaceRow(vm, p) { vm.open(p.id) } }
    if (found.isNotEmpty()) item(key = "found-h") { Heading("Add a Place") }
    items(found, key = { "f:${it.id}" }) { p -> PlaceRow(vm, p, adding = true) { vm.add(p) } }
    if (q.length >= 2 && vm.searching && found.isEmpty()) item(key = "wait") { SkeletonRows(3) }
    if (q.length >= 2 && !vm.searching && mine.isEmpty() && found.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
    if (q.length < 2 && mine.isEmpty()) item(key = "more") { EmptyState("search", "Keep Typing") }
}

/** Your places: tap to see one, swipe one away to remove it (with Undo), or add another. */
@Composable
private fun Places(vm: WeatherViewModel) {
    val ui = LocalUi.current
    val ps = vm.places.places
    val askLocation = LocalLocationAsk.current
    PageList {
        if (ps.isEmpty()) item(key = "empty") { EmptyState("location_on", "No Places Yet") }
        itemsIndexed(ps, key = { _, p -> p.id }) { i, p ->
            // left removes it (with Undo); right moves it to the top, where the widget and the Daily Forecast look
            SwipeActionRow(null, onDelete = { vm.remove(p) }, modifier = Modifier.animateItem(), onEdit = if (i > 0) ({ vm.moveToTop(p) }) else null,
                editIcon = "vertical_align_top", editLabel = "Move to Top") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlaceRow(vm, p, modifier = Modifier.weight(1f)) { vm.open(p.id) }
                }
            }
        }
        item(key = "add") {
            Column(Modifier.listInset().padding(top = 12.dp)) {
                val here = vm.places[Locate.ID]
                Box(Modifier.segment(0, 2)) { Item("add_location_alt", "Add a Place", null, onClick = { vm.open(Page.AddPlace) }) }
                Box(Modifier.segment(1, 2)) {
                    Item("my_location", if (here == null) "Use My Location" else "Update My Location", here?.name, onClick = askLocation,
                        trailing = { if (vm.locating) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) })
                }
                if (ps.size > 1) Txt("Swipe a place left to remove it, or right to move it to the top: the widget and the Daily Forecast show your top place. On the home page, swipe the forecast sideways to move between places.",
                    13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(start = 8.dp, top = 12.dp, end = 8.dp), lineHeight = 18f)
            }
        }
    }
}

/** Adding a place: My Location, then whatever the search finds as you type. */
@Composable
private fun AddPlace(vm: WeatherViewModel) {
    val ui = LocalUi.current
    val askLocation = LocalLocationAsk.current
    PageList {
        item(key = "here") {
            Box(Modifier.listInset().padding(top = 4.dp, bottom = 8.dp)) {
                Box(Modifier.segment(0, 1)) {
                    Item("my_location", "Use My Location", "The weather where you are, wherever you go", onClick = askLocation,
                        trailing = { if (vm.locating) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) })
                }
            }
        }
        if (vm.query.isBlank()) item(key = "hint") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState("search", "Search for a City or Town", top = 30.dp)
                Txt("Type its name in the Pill below.", 14f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 4.dp))
            }
        } else searchResults(vm)
    }
}

/** A forecast page with no forecast yet (it's being fetched): the skeleton, or Try Again. */
@Composable
fun NoForecast(vm: WeatherViewModel, id: String) = PageList {
    val p = vm.places[id]
    if (p != null && vm.offline(p)) item(key = "off") { Unreachable { vm.pullRefresh() } } else item(key = "sk") { SkeletonRows(4) }
}
