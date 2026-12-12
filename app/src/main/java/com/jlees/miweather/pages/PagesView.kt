// The pages sheet: your places, adding one, the radar, and every detail of a forecast (hour by hour, a day, each
// number, air quality, alerts), stacked as you open them (Back, the back arrow or a swipe right on the Pill
// goes down a level). Its Pill searches places to open or add.
package com.jlees.miweather.pages

import com.jlees.miweather.R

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
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.animation.core.VisibilityThreshold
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
    Page.Places -> str(R.string.places)
    Page.AddPlace -> str(R.string.add_a_place)
    Page.Radar -> str(R.string.radar)
    is Page.Hourly -> str(R.string.hour_by_hour)
    is Page.DayPage -> runCatching { longDay(java.time.LocalDate.parse(p.date)) }.getOrDefault(p.date)
    is Page.Detail -> p.metric.title
    is Page.AirPage -> str(R.string.air_quality)
    is Page.AlertsPage -> str(R.string.alerts)
    is Page.AlertPage -> vm.store.alerts[p.place]?.list?.firstOrNull { it.id == p.id }?.event ?: str(R.string.alert)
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
                // (a pure choice, asked more than once a change: deeper is forward; a day stepped to, a later day is)
                val from = initialState.first; val to = targetState.first
                val forward = if (from is Page.DayPage && to is Page.DayPage && targetState.second == initialState.second) to.date >= from.date
                    else targetState.second >= initialState.second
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
        if (page != Page.Radar || searchOver) SheetSearchPill(vm.query, { vm.search(it) }, placeholder = if (page == Page.Places) str(R.string.search_places) else str(R.string.find_a_place_to_add))
    }
}

@Composable
private fun PageContent(vm: WeatherViewModel, p: Page) = when (p) {
    Page.Places -> Places(vm)
    Page.AddPlace -> AddPlace(vm)
    Page.Radar -> com.jlees.miweather.radar.RadarPage(vm)
    is Page.Hourly -> HourlyPage(vm, p.place, p.at)
    is Page.DayPage -> DayPage(vm, p.place, p.date)
    is Page.Detail -> DetailPage(vm, p.place, p.metric)
    is Page.AirPage -> AirPage(vm, p.place, p.pollen)
    is Page.AlertsPage -> AlertsPage(vm, p.place)
    is Page.AlertPage -> AlertPage(vm, p.place, p.id)
}

/**
 * A page's list: its rows 20 in from the sides (cards) or edge to edge (table), clear of the Pill at the end. Until
 * it's touched it stays at its top, so parts arriving late (air quality after the forecast) don't open it partway down.
 * [startAt]: the item it opens at instead, [startBack] above it (room for the heading over it).
 */
@Composable
fun PageList(startAt: Int = 0, startBack: androidx.compose.ui.unit.Dp = 0.dp, state: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(), content: LazyListScope.() -> Unit) {
    var touched by remember { mutableStateOf(false) }
    val back = with(androidx.compose.ui.platform.LocalDensity.current) { startBack.toPx() }
    LaunchedEffect(state) { state.interactionSource.interactions.collect { if (it is androidx.compose.foundation.interaction.DragInteraction.Start) touched = true } }
    // read through a flow, not in composition: layoutInfo changes on every scroll frame, which would redraw the page with it
    LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow { state.layoutInfo.totalItemsCount }.collect { n ->
            if (touched) return@collect
            state.scrollToItem(startAt.coerceAtMost((n - 1).coerceAtLeast(0)))
            if (startAt > 0 && back > 0f) state.scrollBy(-back)
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(), state,
        contentPadding = PaddingValues(start = listSides(), end = listSides(), top = 4.dp, bottom = sheetPillSpace()),
        verticalArrangement = Arrangement.spacedBy(listGap().dp),
        content = content,
    )
}

/** Your places a search for [q] finds (by name or region): the list and the home field's "no match" both go by it. */
fun WeatherViewModel.placesMatching(q: String) = places.places.filter { matchesSearch(q, it.name, it.detail) }

/** Whether [q] is in any of [fields], case and accents aside ("zurich" finds Zürich, "Sao Paulo" São Paulo). */
fun matchesSearch(q: String, vararg fields: String): Boolean = q.isNotEmpty() && folded(q).let { f -> fields.any { folded(it).contains(f, true) } }

/** [s] with its accents taken off (each letter split from its marks, the marks dropped). */
fun folded(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(MARKS, "")
private val MARKS = Regex("\\p{M}+")

/**
 * Your places that match the search, then places found by name: one of yours [onOpen]ed, a found one [onAdd]ed. The one
 * list for the pages' search and the home Pill's (written twice, they'd drifted apart).
 */
fun LazyListScope.searchResults(vm: WeatherViewModel, onOpen: (com.jlees.miweather.weather.Place) -> Unit = { vm.open(it.id) }, onAdd: (com.jlees.miweather.weather.Place) -> Unit = { vm.add(it) }) {
    val q = vm.query.trim()
    val mine = vm.placesMatching(q)
    val found = vm.found.filter { f -> mine.none { it.id == f.id } }
    if (mine.isNotEmpty()) item(key = "mine-h") { Heading(str(R.string.your_places)) }
    items(mine, key = { "m:${it.id}" }) { p -> PlaceRow(vm, p) { onOpen(p) } }
    // (Open-Meteo out of reach: said, so the map's few cities, or none, aren't taken for all there is)
    if (q.length >= 2 && !vm.searching && vm.searchFailed) item(key = "offline") { SearchOffline { vm.searchAgain() } }
    if (found.isNotEmpty()) item(key = "found-h") { Heading(str(R.string.add_a_place)) }
    items(found, key = { "f:${it.id}" }) { p -> PlaceRow(vm, p, adding = true) { onAdd(p) } }
    if (q.length >= 2 && vm.searching && found.isEmpty()) item(key = "wait") { SkeletonRows(3) }
    if (q.length >= 2 && !vm.searching && !vm.searchFailed && mine.isEmpty() && found.isEmpty()) item(key = "none") { EmptyState("search", str(R.string.no_matches)) }
    if (q.length < 2 && mine.isEmpty()) item(key = "more") { EmptyState("search", str(R.string.type_a_city_or_town)) }
}

/** The place search couldn't reach Open-Meteo: said, with Try Again (the map's own cities are found meanwhile). */
@Composable
private fun SearchOffline(retry: () -> Unit) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().listInset().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Sym("public", 20f, ui.cs.onSurfaceVariant, Modifier.padding(end = 10.dp))
        Txt(str(R.string.couldn_t_search_online), 13f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), lineHeight = 18f)
        androidx.compose.material3.TextButton(onClick = retry) { Txt(str(R.string.try_again), 14f, ui.cs.primary, ui.bold) }
    }
}

/**
 * A row held at [at] and dragged [by] px from its own slot, among rows [sizes] tall (each with the gap under it; null,
 * one never laid out: as tall as the tallest known, else [fallback]): the row it belongs at now (past the middle of the
 * next one over, it takes that one's place) and how far it still is from that slot.
 */
fun reorderStep(at: Int, by: Float, sizes: List<Float?>, fallback: Float): Pair<Int, Float> {
    // (an unknown row counted as 0 tall was passed at once, and a place held in a long list leapt to its end)
    val known = sizes.filterNotNull().maxOrNull() ?: fallback
    @Suppress("NAME_SHADOWING") val sizes = sizes.map { it ?: known }
    var i = at; var left = by
    // (one way only: [sizes] are in the order before the move, so once past a row, the one beside it isn't sizes[i - 1])
    if (by > 0) while (i + 1 < sizes.size && left > sizes[i + 1] / 2) { left -= sizes[i + 1]; i++ }
    else while (i > 0 && left < -sizes[i - 1] / 2) { left += sizes[i - 1]; i-- }
    return i to left
}

/**
 * Held, then dragged up or down: [start], [drag] each move and each frame between (px, read on the screen: the row moves
 * under the finger, so its own coordinates would cancel the drag out), [end] as it's let go. Read before the row and the list see it, so a
 * held row isn't also tapped open, swiped or scrolled.
 */
private fun Modifier.holdToDrag(key: Any, start: () -> Unit, drag: (Float) -> Unit, end: () -> Unit) = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var y = currentEvent.motionEvent?.rawY ?: return@awaitEachGesture
        awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
        start()
        try {
            while (true) {
                // (each frame even with the finger still: held at the list's edge, it goes on scrolling)
                val e = withTimeoutOrNull(16) { awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial) }
                if (e == null) { drag(0f); continue }
                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                c.consume()
                if (!c.pressed) break
                e.motionEvent?.rawY?.let { drag(it - y); y = it }
            }
        } finally { end() }
    }
}

/**
 * Your places: My Location in a section of its own, pinned at the top (it follows you), then the places you saved. Tap
 * one to see it, swipe one away to remove it (with Undo), or right to move it up to the top of your places; hold one
 * and drag it to any row (the user's ask, 2026-12-09; TalkBack has Move up and Move down).
 */
@Composable
private fun Places(vm: WeatherViewModel) {
    val here = vm.places[Locate.ID]
    val saved = vm.places.places.filter { !it.here }
    val askLocation = LocalLocationAsk.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    // the place held, how far it is from its own slot (px), and the order as it was taken hold of
    var held by remember { mutableStateOf<String?>(null) }
    var heldBy by remember { mutableFloatStateOf(0f) }
    val heldFrom = remember { arrayOfNulls<List<String>>(1) }
    // each row's height with the gap under it, as last laid out (px)
    val sizes = remember { HashMap<String, Float>() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val gap = with(density) { listGap().dp.toPx() }
    // (a row never laid out: about a place row's height)
    val rowGuess = with(density) { rowHeight(LocalUi.current.padding, LocalUi.current.fontScale).dp.toPx() } + gap
    val edge = with(density) { 48.dp.toPx() }
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    val corner = LocalUi.current.radius.dp
    fun savedNow() = vm.places.places.filter { !it.here }
    fun step(p: com.jlees.miweather.weather.Place, by: Int) {
        val i = savedNow().indexOfFirst { it.id == p.id }
        if (i >= 0 && i + by in savedNow().indices) { vm.moveSaved(i, i + by); vm.placesMoved() }
    }
    PageList(state = state) {
        item(key = "here-h") { Heading(str(R.string.my_location)) }
        if (here != null) item(key = here.id) {
            SwipeActionRow(null, onDelete = { vm.remove(here) }, modifier = Modifier.animateItem(), deleteLabel = str(R.string.remove)) {
                PlaceRow(vm, here) { vm.open(here.id) }
            }
        }
        item(key = "here-update") {
            Box(Modifier.listInset().padding(top = if (here != null) 8.dp else 0.dp)) {
                Box(Modifier.segment(0, 1)) {
                    Item("my_location", if (here == null) str(R.string.use_my_location) else str(R.string.update_now),
                        if (here == null) str(R.string.the_weather_where_you_are_wherever) else vm.hereUpdated(),
                        onClick = askLocation, trailing = { if (vm.locating) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) })
                }
            }
        }
        item(key = "saved-h") { Heading(str(R.string.your_places)) }
        if (saved.isEmpty()) item(key = "empty") { EmptyState("location_on", str(R.string.no_places_yet), top = 20.dp) }
        itemsIndexed(saved, key = { _, p -> p.id }) { i, p ->
            val lifted = held == p.id
            // left removes it (with Undo); right moves it to the top of your places, under My Location; held, it's dragged
            // (the others slide to make room; the one held follows the finger, not a slide)
            val row = Modifier
                .animateItem(placementSpec = if (lifted) null else androidx.compose.animation.core.spring(stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow, visibilityThreshold = androidx.compose.ui.unit.IntOffset.VisibilityThreshold))
                .zIndex(if (lifted) 1f else 0f)
                .graphicsLayer { if (lifted) { translationY = heldBy; shadowElevation = 8.dp.toPx(); shape = androidx.compose.foundation.shape.RoundedCornerShape(corner) } }
                .onSizeChanged { sizes[p.id] = it.height + gap }
                .holdToDrag(p.id,
                    start = { held = p.id; heldBy = 0f; heldFrom[0] = savedNow().map { it.id }; haptics?.longPress() },
                    drag = { dy ->
                        var by = heldBy + dy
                        // near the list's top or bottom (the Pill's room left out) it scrolls, the row kept under the finger
                        val info = state.layoutInfo
                        info.visibleItemsInfo.firstOrNull { it.key == p.id }?.let { r ->
                            val top = r.offset + by
                            val step = when { top < info.viewportStartOffset + edge -> -12f; top + r.size > info.viewportEndOffset - info.afterContentPadding - edge -> 12f; else -> 0f }
                            if (step != 0f) by += state.dispatchRawDelta(step)
                        }
                        val list = savedNow()
                        val at = list.indexOfFirst { it.id == p.id }
                        if (at >= 0) {
                            val (to, left) = reorderStep(at, by, list.map { sizes[it.id] }, rowGuess)
                            if (to != at) {
                                // (the list held where it is by place, not by its first row: that row moving took the list with it)
                                val first = state.firstVisibleItemIndex; val off = state.firstVisibleItemScrollOffset
                                vm.moveSaved(at, to); state.requestScrollToItem(first, off); haptics?.tick()
                            }
                            heldBy = left
                        } else heldBy = by
                    },
                    end = {
                        if (heldFrom[0] != savedNow().map { it.id }) vm.placesMoved()
                        // (settling into its slot from under the finger)
                        scope.launch { androidx.compose.animation.core.animate(heldBy, 0f, animationSpec = Motion.fastSpatial()) { v, _ -> heldBy = v }; if (held == p.id) held = null }
                    })
            SwipeActionRow(null, onDelete = { vm.remove(p) }, modifier = row, deleteLabel = str(R.string.remove), onEdit = if (i > 0) ({ vm.moveToTop(p) }) else null,
                editIcon = "vertical_align_top", editLabel = str(R.string.move_to_top),
                moreActions = listOfNotNull(
                    if (i > 0) androidx.compose.ui.semantics.CustomAccessibilityAction(str(R.string.move_up)) { step(p, -1); true } else null,
                    if (i < saved.lastIndex) androidx.compose.ui.semantics.CustomAccessibilityAction(str(R.string.move_down)) { step(p, 1); true } else null,
                )) {
                PlaceRow(vm, p) { vm.open(p.id) }
            }
        }
        item(key = "add") {
            Column(Modifier.listInset().padding(top = 12.dp)) {
                Box(Modifier.segment(0, 1)) { Item("add_location_alt", str(R.string.add_a_place), null, onClick = { vm.open(Page.AddPlace) }) }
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
                    Item("my_location", str(R.string.use_my_location), str(R.string.the_weather_where_you_are_wherever), onClick = askLocation,
                        trailing = { if (vm.locating) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) })
                }
            }
        }
        if (vm.query.isBlank()) item(key = "hint") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState("search", str(R.string.search_for_a_city_or_town), top = 30.dp)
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
