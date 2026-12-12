// The cards under the 16 days: every number with a graphic to read it at a glance, each opening the page that explains
// it. They share one calm surface (sky-tinted with Color Style › Weather); the colour is in the graphics: the real
// scales where a number has one (UV, air quality, pollen, temperature), and different theme colours for the rest, so no
// two neighbours look alike. Sun and Precipitation need width and run full across; the rest sit two across, in the order
// you hold and drag them into. Radar, the rain around the place now, runs full across too, first unless moved. Each card's drawing is in CardGraphics.kt; this file lays them out, moves them, and gives
// them their shared card.
// Movement, kept small: each graphic sweeps to its value the first time its card comes into view, the wind arrow sways
// with the gusts while it's on screen, and the sun and moon are where they are now. With Android's "Remove animations"
// on, everything is drawn still at its value.
package com.jlees.miweather.home

import com.jlees.miweather.R

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jlees.miweather.Metric
import com.jlees.miweather.Page
import com.jlees.miweather.Sheet
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.*
import java.time.LocalDate
import kotlinx.coroutines.launch

/** What a card's graphic knows: how far it has swept in (read only while drawing), and whether it's on screen now. */
internal class Glance(val progress: () -> Float, val inView: Boolean)

/** The home page's list, so a card dragged to its top or bottom edge scrolls it (HomeScreen provides it). */
internal val LocalCardsList = compositionLocalOf<androidx.compose.foundation.lazy.LazyListState?> { null }

/**
 * Every card, in rows (halves two across, Sun and Precipitation full width), in the order you've put them. Hold a card to
 * lift it, drag it over another to take that card's place (the others slide along), and let go to keep the order; TalkBack
 * has "Move earlier" and "Move later" on each card for the same.
 */
@Composable
fun Cards(vm: WeatherViewModel, p: Place, f: Forecast, u: Units, now: Long, h24: Boolean, air: Air?) {
    val c = f.current
    val ti = todayIndex(f, now)
    val today = f.days[ti]
    val us = usesUsAqi(p.countryCode)
    val aqi = if (us) air?.usAqi else air?.euAqi
    fun open(page: Page) = { vm.open(page) }
    // each card this place has data for, by key
    val cards = buildMap<String, @Composable (Modifier) -> Unit> {
        put("radar") { m -> RadarCard(vm, p, m) }
        put("best") { m -> BestTimeCard(f, now, h24, m, open(Page.Detail(p.id, Metric.BEST))) }
        put("feels") { m -> FeelsCard(c, u, m, open(Page.Detail(p.id, Metric.FEELS))) }
        put("wind") { m -> WindCard(c, u, m, open(Page.Detail(p.id, Metric.WIND))) }
        put("precip") { m -> PrecipCard(f, today, u, now, h24, m, open(Page.Detail(p.id, Metric.PRECIP))) }
        put("humidity") { m -> HumidityCard(c, u, m, open(Page.Detail(p.id, Metric.HUMIDITY))) }
        c.uv?.let { uv -> put("uv") { m -> UvCard(uv, today.uvMax, m, open(Page.Detail(p.id, Metric.UV))) } }
        put("sun") { m -> SunCard(f, ti, now, h24, m, open(Page.Detail(p.id, Metric.SUN))) }
        // (none when no source gave a pressure: the stand-in forecast from the NWS alone, Current.pressure 0)
        if (c.pressure > 0) put("pressure") { m -> PressureCard(c, u, pressureTrend(f.hours, now), m, open(Page.Detail(p.id, Metric.PRESSURE))) }
        put("moon") { m -> MoonCard(now, LocalDate.parse(today.date), m, open(Page.Detail(p.id, Metric.MOON))) }
        c.visibility?.let { v -> put("visibility") { m -> VisibilityCard(v, u, m, open(Page.Detail(p.id, Metric.VISIBILITY))) } }
        aqi?.let { a -> put("air") { m -> AirCard(a, us, m, open(Page.AirPage(p.id))) } }
        air?.pollen?.takeIf { it.isNotEmpty() }?.let { pollen -> put("pollen") { m -> PollenCard(pollen, m, open(Page.AirPage(p.id, pollen = true))) } }
    }
    // the order while a card is being dragged; kept in Settings when it's let go
    val saved = vm.settings.cardOrder
    var order by remember(saved) { mutableStateOf(orderCards(saved)) }
    // (those switched off in Settings › Home Page › Panels left out; the order keeps their places for when they're back)
    val shown = shownCards(order, cards.keys, vm.settings.hiddenCards)
    val drag = remember { CardDrag() }
    val slides = remember { Slides() }
    // (with Android's "Remove animations" on, a card jumps to its new slot: the slides run their own clock, which the setting doesn't reach)
    slides.still = animationsOff()
    fun keep() { if (order != orderCards(saved)) vm.updateSettings { copy(cardOrder = order) } }
    fun step(k: String, by: Int) { shown.getOrNull(shown.indexOf(k) + by)?.let { order = moveCard(order, k, it); keep() } }
    // the slides' clock: ticks only while a card is sliding (the grid places each one from it, every frame)
    LaunchedEffect(slides.running) { while (slides.running) { withFrameNanos { slides.clock = it }; if (slides.map.isEmpty()) slides.running = false } }
    if (shown.isEmpty()) return
    // (a heading over them, so TalkBack's headings reach the cards as they reach the hours and the days)
    Column(Modifier.padding(top = 16.dp)) {
        SectionTitle(str(R.string.details_heading), null) {}
        CardGrid(shown, shown.map { it in FULL_CARDS }, drag, slides, Modifier.padding(start = 20.dp, end = 20.dp)) {
            shown.forEach { k -> key(k) {
                cards.getValue(k)(Modifier.reorderable(k, drag, slides, onMove = { to -> order = moveCard(order, k, to) }, onDrop = ::keep, onStep = { step(k, it) }))
            } }
        }
    }
}

/**
 * The card being dragged and where the finger is, in the grid's own space (so scrolling the page changes nothing), and
 * every card's slot as the grid last laid them out.
 */
private class CardDrag {
    var key by mutableStateOf<String?>(null)
    var finger by mutableStateOf(Offset.Zero)
    /** Where in the card the finger took hold. */
    var grab = Offset.Zero
    /** The slot it last moved to: moving again needs another to be nearer, so two cards never trade back and forth. */
    var last: String? = null
    val rects = HashMap<String, Rect>()
    /** How far the card held is lifted (0 … 1): it grows into the lift and settles back, on fastSpatial (it snapped). */
    val lifted = Animatable(0f)
    /** The card let go, settling back down while [lifted] falls. */
    var dropped by mutableStateOf<String?>(null)
}

/**
 * The cards sliding to new slots: for each, where it slid from (relative to its new slot) and when, worked out as the grid
 * places it on each frame (Motion.spatial), so a card is never drawn a frame in the wrong place.
 */
private class Slides {
    class Slide(val from: Offset, val start: Long)
    val map = HashMap<String, Slide>()
    val slot = HashMap<String, IntOffset>()
    var clock by mutableLongStateOf(0L)
    var running by mutableStateOf(false)
    /** Remove animations is on: nothing slides. */
    var still = false
    private val curve = TargetBasedAnimation(Motion.spatial<Float>(), Float.VectorConverter, 1f, 0f)
    /** How far [k] still is from its slot at frame time [now]. */
    fun offset(k: String, now: Long): Offset {
        val s = map[k] ?: return Offset.Zero
        val t = (now - s.start).coerceAtLeast(0L)
        if (curve.isFinishedFromNanos(t)) { map.remove(k); return Offset.Zero }
        return s.from * curve.getValueFromNanos(t)
    }
    fun start(k: String, from: Offset) { if (still) return; map[k] = Slide(from, System.nanoTime()); running = true }
}

/**
 * Holding a card lifts it (a haptic) and it follows the finger; the others slide aside to make room wherever it would
 * drop (the slot nearest its middle); let go, it settles into its slot. The finger is read in screen coordinates: the card moves under it, so its own coordinates
 * would cancel the drag out. TalkBack has "Move earlier" and "Move later" for the same.
 */
@Composable
private fun Modifier.reorderable(k: String, d: CardDrag, slides: Slides, onMove: (String) -> Unit, onDrop: () -> Unit, onStep: (Int) -> Unit): Modifier {
    val haptics = LocalHaptics.current
    // the newest callbacks on every drag: the gesture outlives recompositions, and the first touch's closures kept the
    // order from before the first drop, so later drags moved nothing on screen and could put back an old order (2026-12-05)
    val move by rememberUpdatedState(onMove); val drop by rememberUpdatedState(onDrop)
    val scope = rememberCoroutineScope()
    val list = LocalCardsList.current
    val view = androidx.compose.ui.platform.LocalView.current
    return this
        .pointerInput(k) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // the finger's place on the screen, from the touch itself: once the hold has timed out there's no event to read it from
                val origin = currentEvent.motionEvent?.let { Offset(it.rawX, it.rawY) } ?: return@awaitEachGesture
                // a hold first (a tap still opens the card, a quick swipe still scrolls the page)
                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                val start = (d.rects[k]?.topLeft ?: Offset.Zero) + down.position
                d.grab = down.position; d.finger = start; d.last = null; d.key = k; d.dropped = null; haptics?.longPress()
                scope.launch { d.lifted.animateTo(1f, Motion.fastSpatial()) }
                // (near the screen's top or bottom the page scrolls, the card staying under the finger: moving one to the
                // far end took several drags with scrolling between; found 2026-12-06)
                // (the window's top on the screen: in split screen or a window, the finger's screen height isn't the window's)
                val edge = 72.dp.toPx(); var raw = origin; var scrolled = 0f
                val top = IntArray(2).also { view.getLocationOnScreen(it) }[1]
                try {
                    while (true) {
                        val e = withTimeoutOrNull(16) { awaitPointerEvent() }
                        if (e != null) {
                            val c = e.changes.firstOrNull { it.id == down.id } ?: break
                            c.consume() // a held card isn't also tapped open when it's let go
                            if (!c.pressed) break
                            e.motionEvent?.let { raw = Offset(it.rawX, it.rawY) }
                        }
                        val y = raw.y - top
                        val by = when { list == null -> 0f; y < edge -> -12f; y > view.height - edge -> 12f; else -> 0f }
                        // (scrolled now, in this pass: launched, the card trailed the finger by a step and jittered)
                        if (by != 0f) scrolled += list!!.dispatchRawDelta(by)
                        else if (e == null) continue
                        d.finger = start + (raw - origin) + Offset(0f, scrolled)
                        // where it would drop: the slot nearest the dragged card's middle (its own included), so the others
                        // make room as soon as it's closer to a new place than to its own, wherever the finger holds it
                        val own = d.rects[k] ?: continue
                        val middle = d.finger - d.grab + Offset(own.width / 2, own.height / 2)
                        val nearest = d.rects.minByOrNull { (_, r) -> (r.center - middle).getDistanceSquared() }?.key
                        if (nearest != null && nearest != k && nearest != d.last) { move(nearest); haptics?.tick() }
                        d.last = nearest
                    }
                } finally {
                    // let go: it settles from under the finger into its slot, coming down as it goes
                    d.rects[k]?.let { r -> slides.start(k, d.finger - d.grab - r.topLeft) }
                    d.key = null; d.dropped = k; drop()
                    scope.launch { d.lifted.animateTo(0f, Motion.fastSpatial()); if (d.key == null) d.dropped = null }
                }
            }
        }
        .semantics {
            customActions = listOf(CustomAccessibilityAction(str(R.string.move_earlier)) { onStep(-1); true }, CustomAccessibilityAction(str(R.string.move_later)) { onStep(1); true })
        }
}

/**
 * The cards laid out in rows by [cardRows]: a full-width card alone, halves two across, each row as tall as its tallest
 * card. One layout for them all (not a Row per row), so a card keeps itself, and its gesture, as it moves between rows.
 * It also places the lifted card under the finger and each sliding card along its slide, in the same pass that works out
 * the slots, so nothing is ever drawn a frame behind.
 */
@Composable
private fun CardGrid(keys: List<String>, full: List<Boolean>, d: CardDrag, slides: Slides, modifier: Modifier, content: @Composable () -> Unit) {
    val radius = LocalUi.current.radius.coerceAtMost(20)
    Layout(content, modifier) { ms, c ->
        val gap = 12.dp.roundToPx(); val w = c.maxWidth; val half = (w - gap) / 2
        val placed = arrayOfNulls<Placeable>(ms.size); val xs = IntArray(ms.size); val ys = IntArray(ms.size)
        var y = 0
        cardRows(full.take(ms.size)).forEach { row ->
            val widths = row.map { if (full[it]) w else half }
            val h = row.indices.maxOf { j -> ms[row[j]].maxIntrinsicHeight(widths[j]) }
            row.forEachIndexed { j, i -> placed[i] = ms[i].measure(Constraints.fixed(widths[j], h)); xs[i] = if (j == 0) 0 else half + gap; ys[i] = y }
            y += h + gap
        }
        val lift = 8.dp.toPx(); val shape = RoundedCornerShape(radius.dp)
        layout(w, (y - gap).coerceAtLeast(0)) {
            // (only the cards shown now: one switched off, or without its data any more, kept its old place, and a drag
            // could aim at it, ticking with nothing moving)
            d.rects.keys.retainAll(keys.take(placed.size).toSet())
            val now = slides.clock
            placed.forEachIndexed { i, pl ->
                pl ?: return@forEachIndexed
                val k = keys.getOrNull(i) ?: return@forEachIndexed
                // its slot, as the screen sees it (the right column mirrored in a right-to-left language)
                val slot = IntOffset(if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) w - xs[i] - pl.width else xs[i], ys[i])
                d.rects[k] = Rect(Offset(slot.x.toFloat(), slot.y.toFloat()), Size(pl.width.toFloat(), pl.height.toFloat()))
                if (k == d.key) {
                    slides.slot[k] = slot
                    slides.map.remove(k)
                    val at = d.finger - d.grab
                    val up = d.lifted.value
                    pl.placeWithLayer(IntOffset(at.x.roundToInt(), at.y.roundToInt()), zIndex = 1f) { scaleX = 1f + 0.02f * up; scaleY = 1f + 0.02f * up; shadowElevation = lift * up; this.shape = shape }
                    return@forEachIndexed
                }
                // moved to a new slot: it slides there from wherever it was drawn
                val prev = slides.slot[k]
                if (prev != null && prev != slot) {
                    val drawn = Offset(prev.x.toFloat(), prev.y.toFloat()) + slides.offset(k, now)
                    slides.start(k, drawn - Offset(slot.x.toFloat(), slot.y.toFloat()))
                }
                slides.slot[k] = slot
                val o = slides.offset(k, now)
                val up = if (k == d.dropped) d.lifted.value else 0f
                if (up > 0f) pl.placeWithLayer(slot.x + o.x.roundToInt(), slot.y + o.y.roundToInt(), zIndex = 1f) { scaleX = 1f + 0.02f * up; scaleY = 1f + 0.02f * up; shadowElevation = lift * up; this.shape = shape }
                else pl.place(slot.x + o.x.roundToInt(), slot.y + o.y.roundToInt())
            }
        }
    }
}

/**
 * A card: its symbol and name, then its own content. It sinks when pressed, reads as one thing to TalkBack (its name,
 * number and line; the drawing is silent), and tells its content how far to sweep and whether it's on screen.
 */
@Composable
internal fun GlanceCard(icon: String, title: String, modifier: Modifier, onClick: () -> Unit, minHeight: androidx.compose.ui.unit.Dp = 132.dp, content: @Composable ColumnScope.(Glance) -> Unit) {
    val ui = LocalUi.current
    val press = remember { MutableInteractionSource() }
    val still = animationsOff()
    // swept once: kept while the page is scrolled away and back (a lazy list keeps saveable state)
    var seen by rememberSaveable { mutableStateOf(still) }
    var inView by remember { mutableStateOf(false) }
    val sweep = remember { Animatable(if (seen) 1f else 0f) }
    LaunchedEffect(seen) { if (seen && sweep.value < 1f) sweep.animateTo(1f, Motion.enter(700)) }
    val windowH = LocalWindowInfo.current.containerSize.height
    Column(
        modifier.pressScale(press).clip(RoundedCornerShape(ui.radius.coerceAtMost(20).dp)).background(ui.cs.surfaceContainerHighest)
            .touchable(source = press, onClick = onClick).semantics(mergeDescendants = true) {}
            .onGloballyPositioned { // in view: at least a sliver above the bottom edge and below the top
                val b = it.boundsInWindow()
                val v = b.height > 0 && b.top < windowH - 48 && b.bottom > 48
                if (v != inView) inView = v
                if (v && !seen) seen = true
            }
            .heightIn(min = minHeight).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Sym(icon, 18f, ui.cs.primary, Modifier.padding(end = 8.dp))
            Txt(title, 13f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
        }
        content(Glance({ sweep.value }, inView && !LocalHomeCovered.current))
    }
}

// (shrinking to fit before it ends in "…": "8 Very Hi…" and "29.92 in…" on half-width cards at large text)
@Composable internal fun Value(text: String, modifier: Modifier = Modifier) = Txt(text, 26f, LocalUi.current.cs.onSurface, LocalUi.current.extrabold, modifier.padding(top = 6.dp), maxLines = 1, minSize = VALUE_MIN)
/** The smallest a card's number shrinks to. */
internal const val VALUE_MIN = 18f
@Composable internal fun Note(text: String, modifier: Modifier = Modifier) = Txt(text, 13f, LocalUi.current.cs.onSurfaceVariant, LocalUi.current.regular, modifier.padding(top = 4.dp), maxLines = 3, lineHeight = 18f)
