// Settings: a main page (the sections, under headings) where the search Pill covers every setting, and one page per
// section (back arrow, no search). Each section is built in its own file (LookAndFeelSettings.kt, WeatherSettings.kt…);
// this file is the screen: the list, the headings over it, search and paging.
package com.jlees.miweather.ui.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.jlees.miweather.BuildConfig
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.common.*
import kotlinx.coroutines.launch

@Composable
fun SettingsView(vm: WeatherViewModel) {
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val search = vm.settingsSearch
    val list = rememberLazyListState()
    LaunchedEffect(search) { list.scrollToItem(0) }

    val groups = listOf(unitsSection(vm), forecastSection(vm), alertsSection(vm), lookAndFeelSection(vm), homeSection(vm), radarSection(vm), gesturesSection(vm), backupSection(vm), usageSection(vm), aboutSection(vm)) + if (BuildConfig.DEBUG) listOf(developerSection(vm)) else emptyList()
    // the main page's headings, each over its own block of sections (by id): a new section is added to one here. The
    // family's order (mi-brand §4a): the app's own heading first, then Appearance, Navigation, Saved, General
    val headings = listOf(
        "Weather" to listOf("units", "forecast", "alerts"),
        "Appearance" to listOf("look", "home", "radar"),
        "Navigation" to listOf("gestures"),
        "General" to listOf("data", "usage", "about") + if (BuildConfig.DEBUG) listOf("developer") else emptyList(),
    ).map { (title, ids) -> title to ids.mapNotNull { id -> groups.firstOrNull { it.id == id } } }.filter { it.second.isNotEmpty() }

    val q = search.trim().lowercase()
    val visible = if (q.isEmpty()) emptyList() else groups.mapNotNull { g ->
        val placed = placeRows(g.rows).filter { !it.row.header }
        // (every word, in any order, across the section's title, the row's label and keywords and its heading: "daily
        // time" and "radar colors" found nothing when the whole phrase had to appear in one of them)
        val hits = placed.filter { searchMatches(q, "${g.title} ${it.row.label} ${it.row.keywords} ${it.heading.orEmpty()}") }
        hits.takeIf { it.isNotEmpty() }?.let { g to it }
    }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<Pair<String?, String>?>(null) } // a search result opened: (heading, label)
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    BackHandler(enabled = openId != null) { openId = null }
    val sheetBg = ui.cs.surfaceContainerLow

    @Composable
    fun Page(pageId: String?) {
        val page = groups.firstOrNull { it.id == pageId }
        if (page == null) TopBarOver(sheetBg, bar = {}) { top ->
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top, bottom = sheetPillSpace())) {
                if (q.isEmpty()) {
                    headings.forEach { (title, sections) ->
                        item(key = "g:$title") { SectionHeader(null, title) }
                        itemsIndexed(sections, key = { _, g -> "s:${g.id}" }) { i, g ->
                            Box(Modifier.segment(i, sections.size)) { Item(g.icon, g.title, g.summary, onClick = { openId = g.id }, trailing = { Sym("chevron_right", 22f, ui.cs.onSurfaceVariant) }) }
                        }
                    }
                } else {
                    if (visible.isEmpty()) item(key = "empty") { EmptyState("search", "No settings match \"$search\"", top = 60.dp) }
                    visible.forEach { (g, hits) ->
                        item(key = "h:${g.id}") { SectionHeader(g.icon, g.title) }
                        itemsIndexed(hits, key = { _, p -> "${g.id}:${p.heading}:${if (p.row.header) "#" else ""}${p.row.label}" }) { i, p ->
                            Box(Modifier.animateItem().segment(i, hits.size)) {
                                Item(g.icon, p.row.label, p.heading, onClick = { focusManager.clearFocus(); found = p.heading to p.row.label; openId = g.id }, trailing = { Sym("chevron_right", 22f, ui.cs.onSurfaceVariant) })
                            }
                        }
                    }
                }
                item(key = "footer") {
                    Box(Modifier.fillMaxWidth().padding(top = 32.dp), contentAlignment = Alignment.Center) {
                        Txt("mi. Weather v${BuildConfig.VERSION_NAME}", 12f, ui.cs.onSurfaceVariant, ui.regular, Modifier.graphicsLayer { alpha = 0.5f })
                    }
                }
            }
        } else TopBarOver(sheetBg, bar = {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { openId = null }) { Sym("arrow_back", 24f, ui.cs.onSurface, label = "Back") }
                Sym(page.icon, 22f, ui.cs.primary, Modifier.padding(start = 4.dp, end = 10.dp))
                Txt(page.title, 22f, ui.cs.onSurface, ui.bold, maxLines = 1)
            }
        }) { top ->
            val pageList = rememberLazyListState()
            // opened from a search result: scroll to the setting and light it up for a moment
            val flash = remember { androidx.compose.animation.core.Animatable(0f) }
            val placed = placeRows(page.rows)
            val target = found?.let { (heading, label) -> placed.indexOfFirst { !it.row.header && it.heading == heading && it.row.label == label } }?.takeIf { it >= 0 }
            LaunchedEffect(page.id, target) {
                if (target == null) return@LaunchedEffect
                pageList.animateScrollToItem(target)
                flash.animateTo(1f, tween(250)); flash.animateTo(0f, tween(900, delayMillis = 400))
                found = null
            }
            LazyColumn(Modifier.fillMaxSize(), state = pageList, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top, bottom = sheetPillSpace())) {
                // (a heading marked apart from its rows: one named as a row under it, "Source" over Source, made the same key and crashed)
                itemsIndexed(placed, key = { _, p -> "${page.id}:${p.heading}:${if (p.row.header) "#" else ""}${p.row.label}" }) { i, p ->
                    if (p.row.header) SectionHeader(null, p.row.label)
                    else Box(Modifier.segment(p.index, p.count).then(
                        if (i == target) Modifier.drawWithContent { drawContent(); drawRect(ui.cs.primary.copy(alpha = 0.18f * flash.value)) } else Modifier,
                    )) { p.row.content() }
                }
            }
        }
    }

    // swiping the search Pill right inside a section goes up a level, following the finger
    val back = remember { androidx.compose.animation.core.Animatable(0f) }
    var backing by remember { mutableStateOf(false) }
    // the section just swiped away: the list takes over with no animation and it's hidden as it goes (AnimatedContent asks
    // for its transition more than once: a one-time flag gave the later asks the slide); cleared once the change settles
    var swipedAway by remember { mutableStateOf<String?>(null) }
    val sheetBack = LocalSheetBack.current
    DisposableEffect(openId) {
        sheetBack?.inner = if (openId == null) null else BackSwipe(
            drag = { p -> backing = true; scope.launch { back.snapTo(p) } },
            release = { up, speed ->
                scope.launch {
                    if (up) { back.animateTo(1f, Motion.switcher, initialVelocity = speed); swipedAway = openId; openId = null; backing = false }
                    else back.animateTo(0f, tween(200))
                    backing = false; back.snapTo(0f)
                }
            },
        )
        onDispose { sheetBack?.inner = null }
    }

    Box(Modifier.fillMaxSize()) {
        // (the section always composed in the one place below, the swipe back only sliding it: swapped into another layout
        // as the swipe began, it was built again, its scroll lost)
        if (backing) Box(Modifier.fillMaxSize().graphicsLayer { translationX = -size.width * 0.25f * (1f - back.value) }) { Page(null) }
        val pageTransition = androidx.compose.animation.core.updateTransition(openId, label = "settings page")
        val settled = pageTransition.currentState == pageTransition.targetState
        LaunchedEffect(settled) { if (settled) swipedAway = null }
        pageTransition.AnimatedContent(
            Modifier.fillMaxSize()
                .graphicsLayer { if (backing) { translationX = size.width * back.value; shadowElevation = 8.dp.toPx() } }
                .then(if (backing) Modifier.background(sheetBg) else Modifier),
            transitionSpec = {
                if (swipedAway != null && initialState == swipedAway) return@AnimatedContent EnterTransition.None togetherWith ExitTransition.None
                val forward = targetState != null
                (slideInHorizontally(tween(220)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(160))) togetherWith
                    (slideOutHorizontally(tween(220)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(120)))
            },
        ) { id -> Box(Modifier.fillMaxSize().graphicsLayer { if (id != null && id == swipedAway) alpha = 0f }) { Page(id) } }
        SheetSearchPill(search, { vm.settingsSearch = it; if (it.isNotEmpty()) openId = null })
    }
}
