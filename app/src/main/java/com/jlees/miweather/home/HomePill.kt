// The home page's main bar (the mi. standard): your places at the left edge, Settings at the right, and the Pill between
// them holding Radar, + (add a place) and ⋮. Swiping the Pill sideways pulls in the page at that side, and up the radar
// from the bottom; holding it widens it from its centre into the place search. ⋮ opens a panel growing from it.
package com.jlees.miweather.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jlees.miweather.Page
import com.jlees.miweather.Sheet
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.data.PanArea
import com.jlees.miweather.data.pans
import com.jlees.miweather.location.LocalLocationAsk
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.ui.settings.Item
import com.jlees.miweather.ui.settings.SectionHeader
import com.jlees.miweather.ui.settings.segment
import kotlin.math.abs

@Composable
fun BoxScope.HomePill(vm: WeatherViewModel, navDp: Float, imeDp: () -> Float, dragSheet: (Page?, Float) -> Unit, releaseSheet: (Boolean) -> Unit) {
    val ui = LocalUi.current
    val haptics = LocalHaptics.current
    val focus = LocalFocusManager.current
    val density = LocalDensity.current.density
    var focusOnOpen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var swipeTo by remember { mutableStateOf<Int?>(null) } // the side a swipe is pulling a page in from: -1 left, 1 right, 0 up
    var swipeOpen by remember { mutableFloatStateOf(0f) }
    var dotsX by remember { mutableFloatStateOf(0f) }
    val screenW = LocalConfiguration.current.screenWidthDp.toFloat()
    val searching = vm.searchOpenedOnHome
    @OptIn(ExperimentalLayoutApi::class) val keyboardUp = WindowInsets.isImeVisible
    LaunchedEffect(keyboardUp) { if (!keyboardUp && searching) focus.clearFocus() }
    // nothing matches the search: the field shakes its head
    val noMatch = vm.query.trim().length >= 2 && !vm.searching && vm.found.isEmpty() && vm.places.places.none { it.name.contains(vm.query.trim(), true) }
    val shake = shakeOffset(noMatch)
    fun progress(to: Int, x: Float, y: Float) = when (to) { -1 -> x / screenW; 1 -> -x / screenW; else -> -y / 220f }.coerceIn(0f, 1f)
    fun pageFor(to: Int): Page? = when (to) { -1 -> Page.Places; 1 -> null; else -> Page.Radar }

    fun search() { menu = false; focusOnOpen = true; vm.searchOpenedOnHome = true; vm.searchOpened = true }
    fun endSearch() { vm.search(""); vm.searchOpenedOnHome = false; focus.clearFocus() }
    BackHandler(enabled = searching) { endSearch() }
    BackHandler(enabled = menu) { menu = false }

    // ⋮'s panel: a tap outside closes it; it grows out of (and shrinks back into) the ⋮
    if (menu) Box(Modifier.fillMaxSize().blockTouches { menu = false })
    val panelW = minOf(screenW - 24f, COMFORTABLE_WIDTH.toFloat())
    val from = TransformOrigin(((dotsX - (screenW - panelW) / 2f) / panelW).coerceIn(0f, 1f), 1f)
    AnimatedVisibility(
        menu, Modifier.align(Alignment.BottomCenter),
        enter = fadeIn(tween(120)) + scaleIn(Motion.noBounce(), initialScale = 0.85f, transformOrigin = from),
        exit = fadeOut(Motion.exit(100)) + scaleOut(Motion.exit(120), targetScale = 0.9f, transformOrigin = from),
    ) {
        Column(
            Modifier.padding(start = 12.dp, end = 12.dp, bottom = (navDp + 88).dp).widthIn(max = COMFORTABLE_WIDTH.dp).fillMaxWidth()
                .shadow(10.dp, RoundedCornerShape(ui.radius.coerceAtMost(28).dp))
                .background(ui.cs.surfaceContainer, RoundedCornerShape(ui.radius.coerceAtMost(28).dp))
                .verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) { CompositionLocalProvider(LocalPan provides vm.settings.pans(PanArea.MENU)) { HomeMenu(vm) { menu = false } } }
    }

    // the bar: 16 in from the sides, 12 above the navigation bar (above the keyboard while searching)
    Box(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().paddingDp(bottom = { if (searching) maxOf(imeDp(), navDp) else navDp })
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp).widthIn(max = COMFORTABLE_WIDTH.dp),
        contentAlignment = Alignment.Center,
    ) {
        Slot(!searching, Modifier.align(Alignment.CenterStart), fadeIn() + scaleIn(), fadeOut() + scaleOut()) {
            EdgeButton("location_on", "Places") { menu = false; vm.open(Page.Places) }
        }
        // a Box rather than a Surface: its shape, shadow and colour sit outside the size animation, so the Pill stays
        // round at every width while it grows into the search field
        Box(
            Modifier.onGloballyPositioned { if (!searching) vm.barPill = it.boundsInWindow() }
                .pillLongPress(!searching && vm.settings.longPressSearch) { if (swipeTo == null && vm.sheet == Sheet.NONE) search() }
                // swipe sideways: the page at that side comes in with the finger (right: your places from the left;
                // left: Settings from the right), up: the radar from the bottom. The Pill itself stays put
                .panGesture(
                    enabled = !searching && !menu,
                    onStart = { swipeTo = null; swipeOpen = 0f },
                    onMove = { x, y ->
                        if (swipeTo == null) swipeTo = if (abs(y) > abs(x)) { if (y < 0) 0 else return@panGesture } else if (x > 0) -1 else 1
                        val p = progress(swipeTo!!, x, y)
                        if ((p >= OPEN_AT) != (swipeOpen >= OPEN_AT)) haptics?.tick()
                        swipeOpen = p
                        dragSheet(pageFor(swipeTo!!), p)
                    },
                    onRelease = { x, y, vx, vy ->
                        swipeTo?.let { to ->
                            // where the finger let go (not the last move seen); a flick toward the page opens it too
                            val p = progress(to, x, y)
                            val toward = when (to) { -1 -> vx; 1 -> -vx; else -> -vy } * density * 1000f
                            releaseSheet(p >= OPEN_AT || (toward > FLICK_PX_PER_S && p > 0.03f))
                        }
                        swipeTo = null
                    },
                    onTap = null,
                )
                .semantics { customActions = listOf(CustomAccessibilityAction("Search places") { search(); true }) } // the long press, for screen readers
                .shadow(6.dp, CircleShape).background(ui.cs.surfaceContainerHigh, CircleShape)
                // grows from its middle: both edges move out to the field's width (and back), the buttons staying put
                .animateContentSize(Motion.noBounce(), alignment = Alignment.Center)
                .then(if (searching) Modifier.fillMaxWidth() else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Slot(searching, enter = PILL_IN, exit = PILL_OUT) {
                // a field reports "not focused" once as it appears, before it takes focus: only a loss after having it counts
                var hadFocus by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 10.dp).graphicsLayer { translationX = shake.dp.toPx() }, contentAlignment = Alignment.Center) {
                    SheetSearchField(
                        vm.query, { vm.search(it) }, placeholder = "Search places", autoFocus = focusOnOpen,
                        onFocus = { if (it) hadFocus = true else if (hadFocus && vm.query.isBlank()) vm.searchOpenedOnHome = false },
                        trailing = { IconButton(onClick = ::endSearch) { Sym("close", 22f, ui.cs.onSurfaceVariant, label = "Close search") } },
                    )
                }
            }
            Slot(!searching, enter = PILL_IN, exit = PILL_OUT) {
                MainBarButtons(
                    onRadar = { menu = false; vm.open(Page.Radar, up = true) },
                    onAdd = { menu = false; vm.open(Page.AddPlace, up = true) },
                    onMenu = { menu = !menu },
                    menuOpen = menu,
                    menuModifier = Modifier.onGloballyPositioned { dotsX = it.boundsInWindow().center.x / density },
                )
            }
        }
        Slot(!searching, Modifier.align(Alignment.CenterEnd), fadeIn() + scaleIn(), fadeOut() + scaleOut()) {
            EdgeButton("settings", "Settings") { menu = false; vm.sheet = Sheet.SETTINGS }
        }
    }
}

/** How far a page has to be pulled in for letting go to open it. */
private const val OPEN_AT = 0.2f
/** A release at least this fast toward the page opens it, however far it was pulled. */
private const val FLICK_PX_PER_S = 700f

/** A button outside the Pill at a side of the screen: icon only, straight on the background. */
@Composable
fun EdgeButton(icon: String, label: String, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    IconButton(onClick = onClick, Modifier.size(52.dp).pressScale(press), interactionSource = press) { Sym(icon, 26f, LocalUi.current.cs.onSurface, label = label) }
}

/** The Pill's buttons: Radar, + (add a place) and ⋮. Shared with the sheets' morph and the walkthrough. */
@Composable
fun MainBarButtons(onRadar: () -> Unit, onAdd: () -> Unit, onMenu: () -> Unit, menuOpen: Boolean = false, menuModifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val pressRadar = remember { MutableInteractionSource() }
    val pressNew = remember { MutableInteractionSource() }
    val pressMenu = remember { MutableInteractionSource() }
    Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onRadar, Modifier.padding(horizontal = 4.dp).size(52.dp).pressScale(pressRadar), interactionSource = pressRadar) { Sym("radar", 24f, ui.cs.onSurface, label = "Radar") }
        FilledIconButton(
            onClick = onAdd, modifier = Modifier.size(56.dp).pressScale(pressNew), interactionSource = pressNew,
            // shaped by the Corners setting, as everything rounded is: a circle at Round, a rounded square at Soft
            shape = RoundedCornerShape(ui.radius.dp),
            // the main action in the accent itself (mainAction: the seed as picked), so it stands out in every theme
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = ui.mainAction, contentColor = ui.onMainAction),
        ) { Sym("add", 30f, ui.onMainAction, label = "Add place") }
        IconButton(onClick = onMenu, menuModifier.padding(horizontal = 4.dp).size(52.dp).pressScale(pressMenu), interactionSource = pressMenu) {
            Sym(if (menuOpen) "close" else "more_vert", 24f, ui.cs.onSurface, label = if (menuOpen) "Close menu" else "Menu")
        }
    }
}

/** ⋮'s panel, built as Settings is: rows with a tonal icon circle, in rounded blocks under headings. */
@Composable
private fun ColumnScope.HomeMenu(vm: WeatherViewModel, close: () -> Unit) {
    val p = vm.place
    val askLocation = LocalLocationAsk.current
    if (p != null) {
        SectionHeader(null, p.name)
        val rows = listOf<Triple<String, String, () -> Unit>>(
            Triple("refresh", "Refresh Now") { vm.pullRefresh() },
            Triple("schedule", "Hour by Hour") { vm.open(Page.Hourly(p.id)) },
            Triple("masks", "Air Quality & Pollen") { vm.open(Page.AirPage(p.id)) },
            Triple("history", "History & Records") { vm.open(Page.History(p.id)) },
        ) + (if (p.usAlerts) listOf(Triple<String, String, () -> Unit>("warning", "Alerts") { vm.open(Page.AlertsPage(p.id)) }) else emptyList())
        rows.forEachIndexed { i, (icon, label, go) -> Box(Modifier.segment(i, rows.size)) { Item(icon, label, null, onClick = { close(); go() }) } }
    }
    SectionHeader(null, "Places")
    val here = vm.places[com.jlees.miweather.location.Locate.ID]
    Box(Modifier.segment(0, 3)) { Item("location_on", "Your Places", null, onClick = { close(); vm.open(Page.Places) }) }
    Box(Modifier.segment(1, 3)) { Item("add_location_alt", "Add a Place", null, onClick = { close(); vm.open(Page.AddPlace, up = true) }) }
    Box(Modifier.segment(2, 3)) {
        Item("my_location", if (here == null) "Use My Location" else "Update My Location", null, onClick = { close(); askLocation() })
    }
}

/** A plain AnimatedVisibility, called from here (inside a Column, the Column-only overload would be picked). */
@Composable
private fun Slot(visible: Boolean, modifier: Modifier = Modifier, enter: EnterTransition, exit: ExitTransition, content: @Composable () -> Unit) =
    AnimatedVisibility(visible, modifier, enter = enter, exit = exit) { content() }

// the Pill's buttons and its search field, fading as the other takes over
private val PILL_IN = fadeIn(tween(200, delayMillis = 60))
private val PILL_OUT = fadeOut(tween(90))
