// The pages sheet: your places, adding one, the radar, and every detail of a forecast (hour by hour, a day, each
// number, air quality, alerts), stacked as you open them (Back, the back arrow or a swipe right on the Pill
// goes down a level). Its Pill searches places to open or add.
package com.jlees.miweather.pages

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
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
import androidx.compose.ui.semantics.clearAndSetSemantics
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
    // the page just swiped away: the page under takes over with no animation, and it's hidden as it goes (AnimatedContent
    // asks for its transition more than once, so a one-time flag gave the later asks the slide, and the page swiped away
    // came back and slid out again); cleared once the change has settled
    var swipedAway by remember { mutableStateOf<Pair<Page, Int>?>(null) }
    // search results covering the page: Back (and the Pill's swipe back) clears the search first, never a page under it
    val searchOver = vm.query.isNotBlank() && page != Page.AddPlace
    androidx.activity.compose.BackHandler(searchOver) { vm.search("") }
    DisposableEffect(depth, searchOver) {
        back?.inner = if (searchOver) BackSwipe(drag = {}, release = { up, _ -> if (up) vm.search("") })
        else if (depth < 2) null else BackSwipe(
            drag = { p -> backing = true; scope.launch { slide.snapTo(p) } },
            release = { up, speed ->
                scope.launch {
                    // (gone back: the page under takes over in the same frame the slide ends, never the one under that)
                    if (up) { slide.animateTo(1f, Motion.switcher, initialVelocity = speed); swipedAway = vm.pages.last() to vm.pages.size; vm.back(); backing = false }
                    else slide.animateTo(0f, tween(200))
                    backing = false; slide.snapTo(0f)
                }
            },
        )
        onDispose { back?.inner = null }
    }
    val pageTransition = androidx.compose.animation.core.updateTransition(page to depth, label = "page")
    val settled = pageTransition.currentState == pageTransition.targetState
    LaunchedEffect(settled) { if (settled) swipedAway = null }
    // (the Add a Place page searches in its own list; elsewhere a search covers the page with its results: searchOver)
    Box(Modifier.fillMaxSize()) {
        // the page is always composed in the one place below, the swipe back only sliding it: swapped into another
        // layout as the swipe began, it was built again, its scroll lost and its graphics sweeping in again; covered by
        // a search, kept underneath the results
        if (backing && depth > 1 && !searchOver) Box(Modifier.fillMaxSize().graphicsLayer { translationX = -size.width * 0.25f * (1f - slide.value) }) { PageContent(vm, vm.pages[depth - 2]) }
        pageTransition.AnimatedContent(
            Modifier.fillMaxSize()
                .graphicsLayer { if (backing) { translationX = size.width * slide.value; shadowElevation = 8.dp.toPx() } }
                .then(if (backing) Modifier.background(sheetBg) else Modifier)
                .then(if (searchOver) Modifier.clearAndSetSemantics { } else Modifier),
            transitionSpec = {
                // (a pure choice, asked more than once a change: deeper is forward)
                val forward = targetState.second >= initialState.second
                // unclipped (SizeTransform clip off): the radar's Pill holds at the screen's bottom while the sheet rises,
                // above the page's own top, and must still show there
                if (initialState == swipedAway) return@AnimatedContent (EnterTransition.None togetherWith ExitTransition.None).using(SizeTransform(clip = false))
                ((slideInHorizontally(tween(220)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(160))) togetherWith
                    (slideOutHorizontally(tween(220)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(120)))).using(SizeTransform(clip = false))
            },
        ) { (p, d) -> Box(Modifier.fillMaxSize().graphicsLayer { if (swipedAway == (p to d)) alpha = 0f }) {
            // (covered whole by the search's results: what moves on its own, an alert's scene, holds still)
            androidx.compose.runtime.CompositionLocalProvider(LocalPagesCovered provides searchOver) { PageContent(vm, p) }
        } }
        if (searchOver) Box(Modifier.fillMaxSize().background(sheetBg).blockTouches()) { PageList { searchResults(vm) } }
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
    is Page.AirPage -> AirPage(vm, p.place, p.pollen)
    is Page.AlertsPage -> AlertsPage(vm, p.place)
    is Page.AlertPage -> AlertPage(vm, p.place, p.id)
}

/**
 * A page's list: its rows 20 in from the sides (cards) or edge to edge (table), clear of the Pill at the end. Until
 * it's touched it stays at its top, so parts arriving late (air quality after the forecast) don't open it partway down.
 */
@Composable
fun PageList(startAt: Int = 0, content: LazyListScope.() -> Unit) {
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(state) { state.interactionSource.interactions.collect { if (it is androidx.compose.foundation.interaction.DragInteraction.Start) touched = true } }
    // read through a flow, not in composition: layoutInfo changes on every scroll frame, which would redraw the page with it
    LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow { state.layoutInfo.totalItemsCount }.collect { n -> if (!touched) state.scrollToItem(startAt.coerceAtMost((n - 1).coerceAtLeast(0))) }
    }
    LazyColumn(
        Modifier.fillMaxSize(), state,
        contentPadding = PaddingValues(start = listSides(), end = listSides(), top = 4.dp, bottom = sheetPillSpace()),
        verticalArrangement = Arrangement.spacedBy(listGap().dp),
        content = content,
    )
}

/** Your places a search for [q] finds (by name or region): the list and the home field's "no match" both go by it. */
fun WeatherViewModel.placesMatching(q: String) = places.places.filter { q.isNotEmpty() && (it.name.contains(q, true) || it.detail.contains(q, true)) }

/**
 * Your places that match the search, then places found by name: one of yours [onOpen]ed, a found one [onAdd]ed. The one
 * list for the pages' search and the home Pill's (written twice, they'd drifted apart).
 */
fun LazyListScope.searchResults(vm: WeatherViewModel, onOpen: (com.jlees.miweather.weather.Place) -> Unit = { vm.open(it.id) }, onAdd: (com.jlees.miweather.weather.Place) -> Unit = { vm.add(it) }) {
    val q = vm.query.trim()
    val mine = vm.placesMatching(q)
    val found = vm.found.filter { f -> mine.none { it.id == f.id } }
    if (mine.isNotEmpty()) item(key = "mine-h") { Heading("Your Places") }
    items(mine, key = { "m:${it.id}" }) { p -> PlaceRow(vm, p) { onOpen(p) } }
    if (found.isNotEmpty()) item(key = "found-h") { Heading("Add a Place") }
    items(found, key = { "f:${it.id}" }) { p -> PlaceRow(vm, p, adding = true) { onAdd(p) } }
    if (q.length >= 2 && vm.searching && found.isEmpty()) item(key = "wait") { SkeletonRows(3) }
    if (q.length >= 2 && !vm.searching && mine.isEmpty() && found.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
    if (q.length < 2 && mine.isEmpty()) item(key = "more") { EmptyState("search", "Type a City or Town") }
}

/**
 * Your places: My Location in a section of its own, pinned at the top (it follows you), then the places you saved. Tap
 * one to see it, swipe one away to remove it (with Undo), or right to move it up to the top of your places.
 */
@Composable
private fun Places(vm: WeatherViewModel) {
    val here = vm.places[Locate.ID]
    val saved = vm.places.places.filter { !it.here }
    val askLocation = LocalLocationAsk.current
    PageList {
        item(key = "here-h") { Heading("My Location") }
        if (here != null) item(key = here.id) {
            SwipeActionRow(null, onDelete = { vm.remove(here) }, modifier = Modifier.animateItem(), deleteLabel = "Remove") {
                PlaceRow(vm, here) { vm.open(here.id) }
            }
        }
        item(key = "here-update") {
            Box(Modifier.listInset().padding(top = if (here != null) 8.dp else 0.dp)) {
                Box(Modifier.segment(0, 1)) {
                    Item("my_location", if (here == null) "Use My Location" else "Update Now",
                        if (here == null) "The weather where you are, wherever you go" else vm.hereUpdated(),
                        onClick = askLocation, trailing = { if (vm.locating) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) })
                }
            }
        }
        item(key = "saved-h") { Heading("Your Places") }
        if (saved.isEmpty()) item(key = "empty") { EmptyState("location_on", "No Places Yet", top = 20.dp) }
        itemsIndexed(saved, key = { _, p -> p.id }) { i, p ->
            // left removes it (with Undo); right moves it to the top of your places, under My Location
            SwipeActionRow(null, onDelete = { vm.remove(p) }, modifier = Modifier.animateItem(), deleteLabel = "Remove", onEdit = if (i > 0) ({ vm.moveToTop(p) }) else null,
                editIcon = "vertical_align_top", editLabel = "Move to Top") {
                PlaceRow(vm, p) { vm.open(p.id) }
            }
        }
        item(key = "add") {
            Column(Modifier.listInset().padding(top = 12.dp)) {
                Box(Modifier.segment(0, 1)) { Item("add_location_alt", "Add a Place", null, onClick = { vm.open(Page.AddPlace) }) }
            }
        }
    }
}

/** Adding a place: My Location, then whatever the search finds as you type. */
@Composable
private fun AddPlace(vm: WeatherViewModel) {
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

/** The page showing is covered whole (the place search's results over it): anything moving on its own holds still. */
val LocalPagesCovered = androidx.compose.runtime.compositionLocalOf { false }
