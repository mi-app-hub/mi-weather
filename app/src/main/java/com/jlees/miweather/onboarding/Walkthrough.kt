// The gesture walkthrough: a hands-on tour over a light copy of mi. Weather itself, everything where it really is (as
// mi. Sports', mi. Notes' and mi. Browser's): the forecast with the main bar at the bottom; your places, the radar and
// Settings coming in from their sides with their Pills; the Pill turning into search; swiping to your next place;
// pulling down to refresh; holding a card to move it. It teaches only the gestures: the buttons explain themselves. Each
// step asks for the real gesture and the copy responds as the app does; a caption card says what to try and ticks it off
// as you do, the part to try lit up and a fingertip acting it out. Nothing real is touched: no place is removed, no card
// moved, no setting changed but the flag that it was seen. Shows once to everyone (Settings.walkthroughSeen), and again
// from Settings › About › Gesture Walkthrough. The copy's parts are in GuideParts.kt.
package com.jlees.miweather.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.home.EdgeButton
import com.jlees.miweather.home.MainBarButtons
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.ui.homeBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** One thing a step asks you to try: a line in the caption's checklist. [leaves]: going back out of the step's sheet. */
private enum class Task(val label: String, val leaves: Boolean = false) {
    REMOVE("Swipe a place left to remove it"),
    LEAVE_PLACES("Swipe the search Pill left to go back", leaves = true),
    LEAVE_RADAR("Swipe the radar's Pill down to go back", leaves = true),
    LEAVE_SETTINGS("Swipe the search Pill right to go back", leaves = true),
}

/** The tour. [inside]: the caption once the step's sheet is open. [chips]: what the step needs, ticked off as it's done. */
private enum class Step(val title: String, val text: String, val inside: String = "", val chips: List<Task> = emptyList(), val sheet: GuideSheet? = null) {
    PLACES("Your Places", "Swipe the Pill right for your places.",
        "My Location stays at the top and follows you. Swipe a place left to remove it.", listOf(Task.REMOVE, Task.LEAVE_PLACES), GuideSheet.PLACES),
    RADAR("Radar", "Swipe the Pill up for the radar.", "Precipitation, wind, temperature and pressure are just above its Pill.", listOf(Task.LEAVE_RADAR), GuideSheet.RADAR),
    SETTINGS("Settings", "Swipe the Pill left for Settings.", "Every setting is here. Inside a section, swipe its Pill right to go up a level.",
        listOf(Task.LEAVE_SETTINGS), GuideSheet.SETTINGS),
    SEARCH("Search", "Hold the Pill to search for a place."),
    NEXT("Your Next Place", "Swipe the forecast sideways to move between your places."),
    REFRESH("Refresh", "Pull down at the top of the forecast to update it."),
    CARDS("Move the Cards", "Hold a card, then drag it onto the other to swap them."),
    DONE("You're All Set", "That's every gesture. Enjoy mi. Weather."),
}

@Composable
fun Walkthrough(vm: WeatherViewModel) {
    if (vm.settings.walkthroughSeen) return
    val ui = LocalUi.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val px = LocalDensity.current.density
    val screenW = LocalConfiguration.current.screenWidthDp.toFloat()
    val screenH = LocalConfiguration.current.screenHeightDp.toFloat()

    // holding the Pill to search, and pulling the forecast down, are only taught while they're on (Settings › Gestures)
    val steps = remember(vm.settings.longPressSearch, vm.settings.pullToRefresh) {
        Step.entries.filter { (it != Step.SEARCH || vm.settings.longPressSearch) && (it != Step.REFRESH || vm.settings.pullToRefresh) }
    }
    // the step kept across a rotation (as a place in the list: steps are an enum, saved by their place)
    var at by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    // read live (a delegate), so code that runs later (a timer, a gesture) sees the step as it is then
    val step by remember(steps) { derivedStateOf { steps[at.coerceIn(0, steps.lastIndex)] } }
    var stepDone by remember { mutableStateOf(false) }
    val lit = remember { mutableStateListOf<Task>() }
    fun finish() = vm.updateSettings { copy(walkthroughSeen = true) }
    fun advance() { if (at < steps.lastIndex) { at++; stepDone = false; lit.clear() } }
    // ([forAt]: the step it was begun on; done late, after Next moved on, it would have finished the next step untried)
    fun complete(forAt: Int = at) {
        if (stepDone || forAt != at) return
        stepDone = true; haptics?.tick()
        // on to the next step after a moment, unless Next has moved on meanwhile (by its place: live state)
        val done = at
        scope.launch { delay(900); if (at == done) advance() }
    }
    // (a tick as a swipe crosses the point it opens or closes at, both ways, as the app's own swipes give)
    val swiped = remember { floatArrayOf(0f) }
    // ([at]: where letting go acts, the sheets' SWIPE_OPEN_AT, the radar's close its own; each swipe starts from 0, onStart)
    fun tickAt(p: Float, at: Float = SWIPE_OPEN_AT) { if ((p >= at) != (swiped[0] >= at)) haptics?.tick(); swiped[0] = p }
    fun rowsDone() = step.chips.filterNot { it.leaves }.all { it in lit }
    fun light(t: Task) {
        if (t !in step.chips || t in lit) return
        lit += t; haptics?.tick()
        if (step.chips.all { it in lit }) complete()
    }
    BackHandler { finish() }

    // ---- the copy's state
    var placeAt by remember { mutableIntStateOf(0) }
    val shift = remember { Animatable(0f) }    // the forecast following a sideways swipe (px)
    val sheetP = remember { Animatable(0f) }   // the step's sheet: 0 away … 1 in place
    val search = remember { Animatable(0f) }   // the Pill turning into the search field
    var pull by remember { mutableFloatStateOf(0f) } // how far the forecast's been pulled down (dp)
    var refreshing by remember { mutableStateOf(false) }
    var sheetOpened by remember { mutableStateOf(false) }
    var cards by remember { mutableStateOf(listOf("air" to "Wind", "humidity_percentage" to "Humidity")) }
    var lifted by remember { mutableStateOf<String?>(null) }
    var lift by remember { mutableStateOf(Offset.Zero) }
    var barRect by remember { mutableStateOf<Rect?>(null) }
    var sheetPillRect by remember { mutableStateOf<Rect?>(null) }
    var rowRect by remember { mutableStateOf<Rect?>(null) }
    var topRect by remember { mutableStateOf<Rect?>(null) }
    val cardRects = remember { mutableStateMapOf<String, Rect>() }
    LaunchedEffect(step) { sheetP.snapTo(0f); sheetOpened = false }

    /** How far a swipe on the main bar's Pill pulls [s] in (0..1), 1:1 with the finger: right for the left one, left for the right, up for the bottom. */
    fun pullIn(s: GuideSheet, x: Float, y: Float) = s.side.dx * x / screenW + s.side.dy * y / screenH
    fun towardIn(s: GuideSheet, vx: Float, vy: Float) = (s.side.dx * vx + s.side.dy * vy) * px * 1000f // px/s

    Box(Modifier.fillMaxSize().zIndex(1000f).background(homeBackground()).blockTouches()) {
        // ---- the forecast, as the app lays it out: swiped sideways it moves to the next place, pulled down it refreshes,
        // and its cards can be held and swapped
        GuideHome(
            GUIDE_PLACES[placeAt], shift.value, pull, refreshing, cards, lifted, lift,
            onTop = { topRect = Rect(it.left, it.top, it.right, it.top + 220 * px) }, onCard = { k, r -> cardRects[k] = r },
            swipe = Modifier.panGesture(
                enabled = (step == Step.NEXT || step == Step.REFRESH) && !refreshing && lifted == null,
                onMove = { x, y ->
                    if (step == Step.NEXT && abs(x) > abs(y)) scope.launch { shift.snapTo(x * px) }
                    if (step == Step.REFRESH && y > 0 && y > abs(x)) pull = y * 0.6f
                },
                onRelease = { x, _, vx, _ ->
                    if (step == Step.NEXT) scope.launch {
                        // (a flick back keeps the place, however far it had gone)
                        val go = swipeFinishes(abs(x) / screenW, 0.25f, (if (x < 0) -vx else vx) * px * 1000f, SWIPE_FLICK_PX_PER_S)
                        if (go) {
                            val dir = if (x < 0) 1 else -1
                            shift.animateTo(-dir * screenW * px, Motion.exit(160))
                            placeAt = (placeAt + dir).mod(GUIDE_PLACES.size); shift.snapTo(dir * screenW * px)
                            shift.animateTo(0f, Motion.spatial()); complete()
                        } else shift.animateTo(0f, Motion.spatial())
                    }
                    if (step == Step.REFRESH) { if (pull >= 80f) { val was = at; scope.launch { refreshing = true; pull = 0f; delay(900); refreshing = false; complete(was) } } else pull = 0f }
                },
            ),
            cardDrag = { k ->
                if (step != Step.CARDS || stepDone) Modifier else Modifier.pointerInput(k) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { lifted = k; lift = Offset.Zero; haptics?.longPress() },
                        onDrag = { ch, d -> ch.consume(); lift += d },
                        onDragEnd = {
                            val from = cardRects[k]; val other = cards.first { it.second != k }.second; val to = cardRects[other]
                            val center = from?.center?.plus(lift)
                            if (center != null && to != null && to.contains(center)) { cards = cards.reversed(); complete() }
                            lifted = null; lift = Offset.Zero
                        },
                        onDragCancel = { lifted = null; lift = Offset.Zero },
                    )
                }
            },
        )

        // ---- the main bar, where it always is: Places · ( Radar  +  ⋮ ) · Settings
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp).widthIn(max = COMFORTABLE_WIDTH.dp),
            contentAlignment = Alignment.Center,
        ) {
            val s = search.value
            Box(Modifier.align(Alignment.CenterStart).graphicsLayer { alpha = 1f - s }) { EdgeButton("location_on", "Places") {} }
            Box(
                Modifier.onGloballyPositioned { barRect = it.boundsInRoot() }
                    .pillLongPress(step == Step.SEARCH) {
                        val was = at
                        scope.launch { search.animateTo(1f, Motion.noBounce()); complete(was); delay(800); search.animateTo(0f, Motion.exit(200)) }
                    }
                    .panGesture(
                        enabled = step.sheet != null,
                        onStart = { swiped[0] = 0f },
                        onMove = { x, y -> step.sheet?.let { sh -> val p = pullIn(sh, x, y).coerceIn(0f, 1f); tickAt(p); scope.launch { sheetP.snapTo(p) } } },
                        onRelease = { x, y, vx, vy ->
                            val sh = step.sheet ?: return@panGesture
                            val p = pullIn(sh, x, y)
                            val go = swipeFinishes(p, SWIPE_OPEN_AT, towardIn(sh, vx, vy), SWIPE_FLICK_PX_PER_S, 0.03f) // (the app's rule)
                            if (go) sheetOpened = true
                            scope.launch { sheetP.animateTo(if (go) 1f else 0f, Motion.switcher) }
                        },
                    )
                    .shadow(6.dp, CircleShape).background(ui.cs.surfaceContainerHigh, CircleShape)
                    .then(if (s > 0f) Modifier.fillMaxWidth(lerp(0.6f, 1f, s)) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                // its buttons explain themselves: the tour is for gestures
                if (s < 0.5f) Box(Modifier.graphicsLayer { alpha = 1f - s * 2f }) { MainBarButtons(onRadar = {}, onAdd = {}, onMenu = {}) }
                else Box(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 10.dp).graphicsLayer { alpha = (s - 0.5f) * 2f }, contentAlignment = Alignment.Center) {
                    GuideField("Search for a place")
                }
            }
            Box(Modifier.align(Alignment.CenterEnd).graphicsLayer { alpha = 1f - s }) { EdgeButton("settings", "Settings") {} }
        }

        // ---- the step's sheet, coming in from its side with the finger
        val sheet = step.sheet
        if (sheet != null && sheetP.value > 0f) GuideSheetView(
            sheet, sheetP.value, onPill = { sheetPillRect = it }, onRow = { rowRect = it }, onRemove = { light(Task.REMOVE) },
            pillSwipe = Modifier.panGesture(
                enabled = true,
                onStart = { swiped[0] = 0f },
                onMove = { x, y -> if (rowsDone()) { tickAt(pullIn(sheet, -x, -y).coerceIn(0f, 1f), if (sheet == GuideSheet.RADAR) com.jlees.miweather.radar.RADAR_CLOSE_DP / screenH else SWIPE_OPEN_AT); scope.launch { sheetP.snapTo((1f - pullIn(sheet, -x, -y)).coerceIn(0f, 1f)) } } },
                onRelease = { x, y, vx, vy ->
                    if (!rowsDone()) return@panGesture
                    // (as the app closes each: the radar on its own short pull, the others as every sheet's Pill)
                    val back = if (sheet == GuideSheet.RADAR) swipeFinishes(pullIn(sheet, -x, -y), com.jlees.miweather.radar.RADAR_CLOSE_DP / screenH, towardIn(sheet, -vx, -vy), com.jlees.miweather.radar.RADAR_FLICK_DP_PER_S * px, com.jlees.miweather.radar.RADAR_CLOSE_MIN_DP / screenH)
                        else swipeFinishes(pullIn(sheet, -x, -y), SWIPE_OPEN_AT, towardIn(sheet, -vx, -vy), SWIPE_FLICK_PX_PER_S)
                    scope.launch { sheetP.animateTo(if (back) 0f else 1f, Motion.switcher) }
                    if (back) step.chips.firstOrNull { it.leaves }?.let(::light)
                },
            ),
        )

        // ---- dim everything but what to try
        val sheetOpen = sheet != null && sheetP.value > 0f
        val spot = when {
            stepDone || step == Step.DONE -> null
            step == Step.CARDS -> cardRects[cards.first().second]?.let { a -> cardRects[cards.last().second]?.let { b -> Rect(a.left, minOf(a.top, b.top), b.right, maxOf(a.bottom, b.bottom)) } }
            step == Step.NEXT || step == Step.REFRESH -> null
            sheetOpen -> null
            else -> barRect
        }
        val dim by animateFloatAsState(if (spot == null) 0f else 0.5f, label = "dim")
        Canvas(Modifier.fillMaxSize().zIndex(8f).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Color.Black.copy(alpha = dim))
            spot?.let { r ->
                val pad = 8.dp.toPx()
                drawRoundRect(Color.Transparent, Offset(r.left - pad, r.top - pad), Size(r.width + pad * 2, r.height + pad * 2), CornerRadius(minOf(r.height / 2 + pad, 28.dp.toPx())), blendMode = BlendMode.Clear)
            }
        }

        // ---- the fingertip, acting out what to do next
        if (!stepDone && step != Step.DONE && !refreshing && lifted == null) {
            val hint: Pair<Rect?, Move> = when (step) {
                Step.SEARCH -> barRect to Move.HOLD
                Step.NEXT -> topRect to Move.LEFT
                Step.REFRESH -> topRect to Move.DOWN
                Step.CARDS -> cardRects[cards.first().second] to Move.HOLD
                else -> when {
                    sheet == null -> null to Move.HOLD
                    !sheetOpen -> barRect to sheet.side.open
                    !rowsDone() -> rowRect to Move.LEFT
                    else -> sheetPillRect to sheet.side.back
                }
            }
            hint.first?.let { FingerHint(hint.second, it) }
        }

        // ---- the caption: low, above the Pill, while the forecast's top is what to try (and a sheet is open, so its
        // header stays in view); at the top otherwise, out of the Pill's way
        val low = (sheetOpen && sheetP.value > 0.5f) || step == Step.NEXT || step == Step.REFRESH || step == Step.DONE
        val bias by animateFloatAsState(if (low) 1f else -1f, Motion.spatial(), label = "caption")
        Box(Modifier.fillMaxSize().zIndex(9f).windowInsetsPadding(WindowInsets.systemBars).padding(top = 8.dp, bottom = 96.dp)) {
            Column(
                Modifier.align(BiasAlignment(0f, bias)).padding(horizontal = 16.dp).widthIn(max = COMFORTABLE_WIDTH.dp).fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(ui.cs.surfaceContainerHigh).padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        steps.forEach { s -> Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (steps.indexOf(s) <= steps.indexOf(step)) ui.cs.primary else ui.cs.outlineVariant)) }
                    }
                    if (step != Step.DONE) TextButton(onClick = ::finish, Modifier.padding(start = 8.dp)) { Txt("Skip", 15f, ui.cs.primary, ui.semibold) }
                }
                Txt(step.title, 22f, ui.cs.onSurface, ui.extrabold, Modifier.padding(top = 8.dp))
                Txt(if (sheetP.value >= 1f && step.inside.isNotEmpty()) step.inside else step.text, 15f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 4.dp), lineHeight = 22f)
                // a sheet's checklist shows once it's open; going back joins it once its row task is done
                val shown = when {
                    sheet == null -> step.chips
                    !sheetOpened -> emptyList()
                    else -> step.chips.filter { rowsDone() || !it.leaves }
                }
                if (shown.isNotEmpty()) Column(Modifier.padding(top = 12.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) { shown.forEach { Check(it.label, it in lit) } }
                if (step == Step.DONE) Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                    Button(onClick = ::finish) { Txt("Show the Weather", 15f, ui.cs.onPrimary, ui.semibold) }
                } else Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.animation.AnimatedVisibility(
                        stepDone,
                        enter = androidx.compose.animation.scaleIn(spring(0.5f, 500f), initialScale = 0.5f) + androidx.compose.animation.fadeIn(Motion.enter(150)),
                        exit = androidx.compose.animation.fadeOut(Motion.exit(100)),
                    ) { Row(verticalAlignment = Alignment.CenterVertically) { Sym("check", 20f, ui.cs.primary, Modifier.padding(end = 6.dp)); Txt("Nice!", 15f, ui.cs.primary, ui.semibold) } }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        // skipping a step leaves the copy where that step would have
                        scope.launch {
                            when (step) {
                                Step.REFRESH -> { pull = 0f; refreshing = false }
                                Step.NEXT -> shift.snapTo(0f)
                                else -> sheetP.snapTo(0f)
                            }
                            advance()
                        }
                    }) { Txt("Next", 15f, ui.cs.onSurfaceVariant, ui.semibold) }
                }
            }
        }
    }
}
