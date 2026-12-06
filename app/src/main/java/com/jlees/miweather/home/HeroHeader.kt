// A place's page header: its name, how fresh it is, the page dots, and the weather now (the temperature large, its sky,
// what it's like), folding into a slim bar as the page scrolls (as mi. Sports' scores do): the fold follows the finger
// (Collapse), and every piece travels in a straight line to its place in the bar, placed and scaled in layout, so a
// frame of the fold is a layout pass, never a recomposition. The name shrinks to the bar's left with the dots under it,
// the temperature and its symbol shrink to its right (the symbol staying on the right), the condition with the day's high and low fades in under the
// name, and what the bar has no room for (the details line, feels like, what's coming) fades out.
package com.jlees.miweather.home

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.data.HeroLayout
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.*

/**
 * How far the header has folded: [offset] px of the [range] between its open height and the bar's (measured by the
 * header). Read only in layout and drawing, so following the finger never recomposes. (mi. Sports' Collapse.)
 */
class Collapse {
    companion object {
        /** Kept with its page, so swiping back to a place finds its header as it was left. */
        val Saver = androidx.compose.runtime.saveable.Saver<Collapse, Float>(save = { it.offset }, restore = { Collapse().apply { offset = it } })
    }
    var offset by mutableFloatStateOf(0f)
    // (state: the fold's TalkBack check reads it, and a header restored folded, its range not measured yet, read open)
    var range by mutableFloatStateOf(0f)
    /** 0 open … 1 folded. */
    val progress get() = if (range <= 0f) 0f else (offset / range).coerceIn(0f, 1f)

    /** Settles at [target] (open 0, folded [range]) on a firm spring, from wherever it is, carrying on at [velocity] (px/s, the fold's own way). */
    suspend fun settle(target: Float, velocity: Float = 0f) = androidx.compose.animation.core.animate(offset, target, velocity, Motion.noBounce()) { v, _ -> offset = v }

    /**
     * The fold follows the page's scrolling: scrolling up folds it first (1:1 with the finger), then the page scrolls;
     * scrolling down past the page's top opens it again. Let go partway, it settles the way the finger was going (or to
     * the nearer end).
     */
    fun connection() = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
            val dy = available.y
            if (dy >= 0f || range == 0f) return Offset.Zero
            val before = offset
            offset = (before - dy).coerceAtMost(range)
            return Offset(0f, before - offset)
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
            val dy = available.y
            if (dy <= 0f) return Offset.Zero
            val before = offset
            offset = (before - dy).coerceAtLeast(0f)
            return Offset(0f, before - offset)
        }
        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            if (offset > 0f && offset < range) {
                val v = consumed.y + available.y
                // (the fling's speed carried on: the page moving up folds it, so its speed is the fold's, turned round)
                settle(when { v < -300f -> range; v > 300f -> 0f; offset > range / 2 -> range; else -> 0f }, -v)
            }
            return Velocity.Zero
        }
    }
}

/**
 * [p]'s header over its page ([state]: how far it's folded), with the weather now from [f] when there is one; [count]
 * places (the dots, when more than one; [dotsAt]: where they go on screen, for the one set drawn over the pages).
 */
@Composable
fun HeroHeader(vm: WeatherViewModel, p: Place, f: Forecast?, now: Long, count: Int, state: Collapse, dotsAt: (Float) -> Unit) {
    val ui = LocalUi.current
    val u = vm.units
    val h24 = android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)
    val large = vm.settings.heroLayout == HeroLayout.LARGE
    val stale = f != null && now - f.fetchedAt > FORECAST_STALE_MS
    val c = f?.current
    val today = f?.let { it.days[todayIndex(it, now / 1000)] }
    val cond = c?.let { condition(it.code) }
    val center = if (large) TextAlign.Center else TextAlign.Start
    // (TalkBack reads only what shows: folded, the open header's lines are hidden; open, the bar's line, which repeats
    // them. Changes only as it crosses halfway, so scrolling doesn't rebuild the header every frame)
    val folded by remember { derivedStateOf { state.progress > 0.5f } }
    val hidden = Modifier.clearAndSetSemantics {}
    Layout(
        content = {
            // 0: the name (My Location's arrow before it)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p.here) Sym("near_me", 20f, ui.cs.onSurface, Modifier.padding(end = 6.dp), label = "My Location")
                Txt(p.name, 30f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
            }
            // 1: where it is, how fresh, whose (made without Open-Meteo, standing in while it can't be had: said)
            val from = f?.sources?.takeIf { it.isNotEmpty() && OPEN_METEO !in it }?.let { "From ${it.joinToString(" and ")}" }
            Txt(listOfNotNull(p.detail.takeIf { it.isNotBlank() }, f?.let { updatedAgo(it.fetchedAt, now) }, from).joinToString(" · "),
                13f, if (stale) ui.cs.error else ui.cs.onSurfaceVariant, ui.regular, if (folded) hidden else Modifier, lineHeight = 18f, maxLines = 1)
            // 2: room for the dots (drawn over the pages, PageDots, staying put as they slide)
            // (TalkBack: which place this is, on the dots' own slot; on an overlay over the whole page, every touch read it)
            val index = vm.places.places.indexOfFirst { it.id == p.id }
            Box(Modifier.height(6.dp).width((count * 12).dp).onGloballyPositioned { if (count > 1) dotsAt(it.positionInRoot().y) }
                .then(if (count > 1) Modifier.semantics { contentDescription = "Place ${index + 1} of $count" } else Modifier))
            // 3: the temperature, dressed for the weather (Look & Feel › Temperature Effects), moving while the header's open
            // and on screen, until it's all but folded (folded, they fade and stop); the living sky goes by the same (headerOpen); 4: its sky
            // (moving on while it fades as the page scrolls, still only once folded away: the user's ask, 2026-12-06)
            val open by remember { derivedStateOf { state.progress < 0.98f } }
            if (vm.place?.id == p.id) LaunchedEffect(state) { snapshotFlow { 1f - state.progress }.collect { vm.headerShown = it } }
            // (and only on the page showing, not behind a sheet: the pages either side are kept ready, and theirs ran too)
            val moving = open && onScreen() && !animationsOff() && vm.place?.id == p.id && !LocalHomeCovered.current
            val look = if (vm.settings.temperatureEffects && c != null) tempLook(c.code, c.feels, c.isDay, c.visibility) else null
            HeroTemperature(c?.let { u.t(it.temp) } ?: "", if (large) 144f else 96f, look, moving, shown = { 1f - state.progress })
            if (cond != null) Sym(cond.symbol(c.isDay), if (large) 44f else 64f, ui.cs.onSurface) else Box(Modifier)
            // 5: what only the open header has: the sky in words, feels like, what's coming, against yesterday
            Column(if (folded) hidden else Modifier, horizontalAlignment = if (large) Alignment.CenterHorizontally else Alignment.Start) {
                if (f != null && c != null && cond != null && today != null) {
                    Txt(cond.label, if (large) 24f else 22f, ui.cs.onSurface, ui.bold, maxLines = 1, align = center)
                    Txt("Feels like ${u.t(c.feels)} · H ${u.t(today.hi)} L ${u.t(today.lo)}", 15f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(top = 2.dp), maxLines = 1, align = center)
                    // (the radar's arrival, when it sees rain coming or going, says it sooner and closer than the forecast's hour)
                    val arrival = if (vm.settings.rainArrival) vm.arrivals[p.id]?.let { com.jlees.miweather.radar.arrivalWords(it, now / 1000, f.zone, h24) } else null
                    Txt(arrival ?: outlook(f, now / 1000, u) { clock(it, f.zone, h24) }, 15f, ui.cs.primary, ui.bold, Modifier.padding(top = 10.dp), maxLines = 2, align = center)
                    vsYesterday(f, now / 1000, u)?.replaceFirstChar { it.uppercase() }?.let {
                        Txt(it, 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 2.dp), maxLines = 2, align = center)
                    }
                }
            }
            // 6: the bar's own line under the name: the sky and the day's high and low
            Txt(if (cond != null && today != null) "${cond.label} · H ${u.t(today.hi)} L ${u.t(today.lo)}" else "", 13f, ui.cs.onSurfaceVariant, ui.semibold, if (folded) Modifier else hidden, maxLines = 1)
        },
        modifier = Modifier.fillMaxWidth().clipToBounds(),
    ) { m, cs ->
        val w = cs.maxWidth
        val pad = 24.dp.roundToPx(); val bar = 64.dp.roundToPx()
        val inner = (w - 2 * pad).coerceAtLeast(1)
        val free = Constraints(maxWidth = inner)
        val sym = m[4].measure(Constraints())
        // (large, the sky's symbol sits at the right of the name's line: the name keeps clear of it)
        val name = m[0].measure(if (large) Constraints(maxWidth = (inner - sym.width - 12.dp.roundToPx()).coerceAtLeast(1)) else free)
        val detail = m[1].measure(free); val dots = m[2].measure(Constraints())
        val temp = m[3].measure(Constraints(maxWidth = (inner - if (large) 0 else sym.width + 16.dp.roundToPx()).coerceAtLeast(1)))
        val rest = m[5].measure(free)
        val line = m[6].measure(Constraints(maxWidth = (inner * 0.6f).toInt()))

        // open: the name and its line, the dots, then the weather now (small: the temperature with its sky beside it;
        // large: the sky over the temperature, centred), what it's like under it
        val nameY = 16.dp.roundToPx()
        val detailY = nameY + name.height
        val dotsY = detailY + detail.height + 8.dp.roundToPx()
        val heroY = dotsY + dots.height + (if (large) 20 else 12).dp.roundToPx()
        val symY0: Int; val tempY0: Int; val restY: Int
        val tempX0: Int; val symX0: Int
        if (large) {
            // the temperature large and centred, its sky small at the right of the name's line, near where the bar keeps
            // it (it was big and above the temperature, then beside it: the user's asks, 2026-12-06)
            tempY0 = heroY; tempX0 = (w - temp.width) / 2
            symX0 = w - pad - sym.width; symY0 = nameY + (name.height - sym.height) / 2
            restY = tempY0 + temp.height
        } else {
            val rowH = maxOf(temp.height, sym.height)
            tempX0 = pad; tempY0 = heroY + (rowH - temp.height) / 2
            symX0 = pad + temp.width + 16.dp.roundToPx(); symY0 = heroY + (rowH - sym.height) / 2
            restY = heroY + rowH
        }
        val openH = restY + rest.height + 8.dp.roundToPx()
        // (its height changed, the outlook a line shorter, say: folded, it stays folded; open part way, never past the new range)
        (openH - bar).coerceAtLeast(0).toFloat().let { r ->
            if (state.range != r) {
                val folded = state.range > 0f && state.offset >= state.range
                state.range = r
                if (folded || state.offset > r) state.offset = r
            }
        }
        val p = state.progress
        val h = (openH - state.offset.coerceIn(0f, state.range)).toInt()
        fun mix(a: Float, b: Float) = a + (b - a) * p
        fun fade(from: Float, to: Float) = ((p - from) / (to - from)).coerceIn(0f, 1f)

        // the bar: the name at the left, its line under it and the dots under that; the temperature, then its sky, at the right
        val nameK = 18f / 30f
        val tempK = 36.dp.toPx() / temp.height.coerceAtLeast(1)
        val symK = 26.dp.toPx() / sym.height.coerceAtLeast(1)
        val nameY1 = 8.dp.toPx()
        val lineY1 = nameY1 + name.height * nameK
        val dotsY1 = bar - 10.dp.toPx()
        // (the sky to the temperature's right, as it is open, so the two never cross on the way)
        val tempW1 = temp.width * tempK
        val symX1 = w - pad - sym.width * symK; val symY1 = (bar - sym.height * symK) / 2f
        val tempX1 = symX1 - 6.dp.toPx() - tempW1; val tempY1 = (bar - temp.height * tempK) / 2f
        val hasLine = line.width > 0

        layout(w, h) {
            fun Placeable.at(x0: Float, y0: Float, x1: Float, y1: Float, k: Float = 1f, alpha: Float = 1f) =
                placeWithLayer(mix(x0, x1).toInt(), mix(y0, y1).toInt()) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = mix(1f, k); scaleY = scaleX
                    this.alpha = alpha
                }
            name.at(pad.toFloat(), nameY.toFloat(), pad.toFloat(), nameY1, nameK)
            detail.at(pad.toFloat(), detailY.toFloat(), pad.toFloat(), lineY1, alpha = 1f - fade(0f, 0.4f))
            line.at(pad.toFloat(), detailY.toFloat(), pad.toFloat(), lineY1, alpha = if (hasLine) fade(0.4f, 0.85f) else 0f)
            // (the dots in the bar too, under its line: or under the name, with no line)
            dots.place(pad, mix(dotsY.toFloat(), if (hasLine) dotsY1 else lineY1 + 4.dp.toPx()).toInt())
            temp.at(tempX0.toFloat(), tempY0.toFloat(), tempX1, tempY1, tempK)
            sym.at(symX0.toFloat(), symY0.toFloat(), symX1, symY1, symK)
            rest.placeWithLayer(if (large) (w - rest.width) / 2 else pad, restY) { alpha = 1f - fade(0f, 0.35f) }
        }
    }
}
