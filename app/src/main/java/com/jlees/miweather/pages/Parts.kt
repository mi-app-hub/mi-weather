// What the home page and the detail pages share: the loading skeleton, "Couldn't Reach Open-Meteo", headings, label/value
// rows, a day's temperature range bar, chips and mi.'s chart.
package com.jlees.miweather.pages

import com.jlees.miweather.R

import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jlees.miweather.ui.common.*

/** A pulsing placeholder while a forecast loads for the first time (mi.'s skeleton rows). */
@Composable
fun SkeletonRows(count: Int = 5) {
    val ui = LocalUi.current
    // ("Remove animations": no pulse, held still at its middle, mi-brand §4)
    val still = com.jlees.miweather.ui.common.animationsOff()
    val pulse = if (still) null else rememberInfiniteTransition(label = "skeleton").animateFloat(0.35f, 0.7f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = pulse?.value ?: 0.5f }) {
        repeat(count) {
            Row(Modifier.fillMaxWidth().listRow().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(ui.cs.surfaceContainerHighest))
                Column(Modifier.padding(start = 15.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.fillMaxWidth(0.55f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(ui.cs.surfaceContainerHighest))
                    Box(Modifier.fillMaxWidth(0.9f).height(11.dp).clip(RoundedCornerShape(6.dp)).background(ui.cs.surfaceContainerHighest))
                    Box(Modifier.fillMaxWidth(0.25f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(ui.cs.surfaceContainerHighest))
                }
            }
            Spacer(Modifier.height(listGap().dp))
        }
    }
}

/** Nothing fetched and nothing saved: says so plainly, with Try Again. */
@Composable
fun Unreachable(retry: () -> Unit) {
    val ui = LocalUi.current
    val source = str(R.string.open_meteo); val host = com.jlees.miweather.weather.OPEN_METEO_HOST
    // turned away for too many requests (Open-Meteo's free daily limit, counted per network): said, so it isn't taken
    // for no connection
    val limited = com.jlees.miweather.weather.Http.limited(host)
    Column(Modifier.fillMaxWidth().padding(top = 50.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Sym("public", 50f, ui.cs.onSurfaceVariant)
        Txt(if (limited) str(R.string.x_s_limit_reached, source) else str(R.string.couldn_t_reach_x, source), 16f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(top = 10.dp))
        if (limited) Txt(str(R.string.too_many_requests_from_this_network), 13f, ui.cs.onSurfaceVariant, ui.regular,
            Modifier.padding(top = 4.dp, start = 32.dp, end = 32.dp), lineHeight = 18f, align = androidx.compose.ui.text.style.TextAlign.Center)
        FilledTonalButton(onClick = retry, Modifier.padding(top = 16.dp).height(48.dp)) { Txt(str(R.string.try_again), 15f, ui.cs.onSecondaryContainer, ui.bold) }
    }
}

/** A heading inside a page: Settings' heading, kept off the screen's edges in a table. */
@Composable
fun Heading(title: String, icon: String? = null) = Box(Modifier.listInset()) { com.jlees.miweather.ui.settings.SectionHeader(icon, title) }

/** Whether the phone's clock is 24-hour (the pages' times). */
@Composable
internal fun h24() = android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)

/** A label and its value on one line ("Gusts · 32 mph"), with an optional note under the value. */
@Composable
fun InfoRow(label: String, value: String, note: String? = null) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(label, 14f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 2)
        Column(Modifier.padding(start = 12.dp).widthIn(max = 240.dp), horizontalAlignment = Alignment.End) {
            if (value.isNotEmpty()) Txt(value, 14f, ui.cs.onSurface, ui.bold, align = TextAlign.End, maxLines = 3)
            if (note != null) Txt(note, 12f, ui.cs.onSurfaceVariant, ui.regular, align = TextAlign.End, maxLines = 3)
        }
    }
}

/**
 * A number's page's top: the number large with a line under it, then its card's own graphic, large (each page its card's,
 * not a generic chart: the user's ask, 2026-12-05).
 */
@Composable
fun Hero(value: String, note: String, graphic: @Composable BoxScope.() -> Unit) {
    val ui = LocalUi.current
    Column(Modifier.fillMaxWidth().listInset().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
        Txt(value, 44f, ui.cs.onSurface, ui.extrabold, maxLines = 1, minSize = 28f)
        Txt(note, 15f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 4)
        UpdatedLine()
        Box(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), contentAlignment = Alignment.Center, content = graphic)
    }
}

/**
 * A label and its value with a bar under them, filled [step] of [steps] in [color]: how a level sits on its scale (each
 * pollutant, each pollen), as the Pollen card's bars.
 */
@Composable
fun BarRow(label: String, value: String, note: String?, step: Int, steps: Int, color: androidx.compose.ui.graphics.Color, progress: () -> Float) {
    val ui = LocalUi.current
    Column(Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 12.dp).semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(label, 14f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 2)
            Txt(value, 14f, ui.cs.onSurface, ui.bold, Modifier.padding(start = 12.dp), align = TextAlign.End, maxLines = 1)
        }
        com.jlees.miweather.home.LevelBar(step, steps, color, progress, Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp))
        if (note != null) Txt(note, 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 6.dp), lineHeight = 18f)
    }
}

/**
 * A page's top on a scale with coloured bands (air quality, UV): [value] and [note] in a panel washed in [band], the
 * band it's in, over its graphic; [graphic] gets the colour its markers cut out of (the panel over the page).
 */
@Composable
fun BandHero(value: String, note: String, band: androidx.compose.ui.graphics.Color, graphic: @Composable (hole: androidx.compose.ui.graphics.Color) -> Unit) {
    val ui = LocalUi.current
    val wash = band.copy(alpha = if (ui.isDark) 0.16f else 0.22f)
    Column(Modifier.fillMaxWidth().listInset().clip(androidx.compose.foundation.shape.RoundedCornerShape(ui.radius.coerceAtMost(28).dp)).background(wash).padding(20.dp)) {
        Txt(value, 44f, ui.cs.onSurface, ui.extrabold, maxLines = 1, minSize = 28f)
        Txt(note, 15f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 4)
        UpdatedLine()
        Box(Modifier.fillMaxWidth().padding(top = 20.dp), contentAlignment = Alignment.Center) { graphic(wash.compositeOver(ui.cs.surfaceContainerLow)) }
    }
}


/** When the forecast a page shows was fetched (ms), for the line under its top; null (Air Quality's own): none. */
val LocalUpdated = compositionLocalOf<Long?> { null }

/**
 * "Updated 5 min ago" under a page's top, in the error colour once it's too old to trust, as the home header has it
 * (a saved forecast read as current on the pages).
 */
@Composable
fun UpdatedLine(modifier: Modifier = Modifier, at: Long? = LocalUpdated.current) {
    at ?: return
    val ui = LocalUi.current
    val now = System.currentTimeMillis()
    Txt(com.jlees.miweather.weather.updatedAgo(at, now), 12f, if (now - at > com.jlees.miweather.weather.FORECAST_STALE_MS) ui.cs.error else ui.cs.onSurfaceVariant, ui.regular, modifier.padding(top = 2.dp), maxLines = 1)
}

/** A paragraph explaining what a number means: plain words, in the page's margin. */
@Composable
fun Explain(text: String) {
    val ui = LocalUi.current
    Txt(text, 14f, ui.cs.onSurfaceVariant, ui.regular, Modifier.listInset().padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp), lineHeight = 20f)
}


/**
 * A day's low-to-high as a bar on the scale of the whole forecast ([min]..[max]): the 16 days' bars line up, so a warm
 * day sits to the right. Its fill runs from the cool end of the accent to the warm. [now]: today's current temperature, a dot.
 */
@Composable
fun RangeBar(lo: Double, hi: Double, min: Double, max: Double, modifier: Modifier = Modifier, now: Double? = null) {
    val ui = LocalUi.current
    val track = ui.cs.surfaceContainerLow
    val cool = ui.cs.tertiary; val warm = ui.cs.primary
    val dot = ui.cs.onSurface
    Canvas(modifier.height(6.dp)) {
        val span = (max - min).coerceAtLeast(1.0)
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val x0 = ((lo - min) / span * size.width).toFloat(); val x1 = ((hi - min) / span * size.width).toFloat().coerceAtLeast(x0 + size.height)
        drawRoundRect(Brush.horizontalGradient(listOf(cool, warm), x0, x1), Offset(x0, 0f), Size(x1 - x0, size.height), r)
        if (now != null) drawCircle(dot, size.height * 0.9f, Offset(((now - min) / span * size.width).toFloat().coerceIn(0f, size.width), size.height / 2))
    }
}

@Composable
fun ChipButton(label: String, on: Boolean, onClick: () -> Unit) {
    val ui = LocalUi.current
    val bg by animateColorAsState(if (on) ui.cs.primaryContainer else ui.cs.surfaceContainerHigh, label = "chip")
    val press = remember { MutableInteractionSource() }
    Box(
        // (TalkBack: a tab, said as selected when it's the one showing)
        // (40 dp to see, 48 to touch)
        Modifier.minimumInteractiveComponentSize().pressScale(press).height(40.dp).clip(CircleShape).background(bg).touchable(source = press, onClick = onClick)
            .semantics { role = androidx.compose.ui.semantics.Role.Tab; selected = on }.padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Txt(label, 14f, if (on) ui.cs.onPrimaryContainer else ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1) }
}

/** A status badge (mi.'s: the colour at 16% behind a symbol and bold label in the full colour). */
@Composable
fun Badge(label: String, color: Color, icon: String? = null) {
    val ui = LocalUi.current
    Row(Modifier.clip(CircleShape).background(color.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Sym(icon, 16f, color, Modifier.padding(end = 6.dp))
        Txt(label, 13f, color, ui.bold, maxLines = 1)
    }
}

/** A point on a chart: when (unix seconds) and its value in the unit shown. */
data class Pt(val t: Long, val v: Double)

/**
 * mi.'s chart (drawn in a Canvas): a 2dp `primary` line with a fading fill under it, dashed grid lines for the value
 * labels at the left, the first and last times under the baseline, and the point nearest now ringed. [bars]: columns
 * instead of a line (rain amounts, chances). Touching it shows the value at the finger in a tooltip. [unit]: said after
 * each value to TalkBack ("12 mph"), where the labels leave it out to stay short. [valueColor]: the line (or each bar)
 * coloured by its value, as its page's graphic colours it (pressure low red to high blue, the air quality's bands);
 * [second]: another line under it (Feels Like's real temperature), the gap between them filled in those colours.
 * [onPick]: the time of the point under the finger as it's touched or dragged along, null when it's let go: the page's
 * graphic above follows it (the user's ask, 2026-12-06: panning along the graph changes the graphic); TalkBack steps
 * through the points for the same. [zone]: the place's, for a faint line and the day's name at each midnight.
 */
@Composable
fun Chart(
    points: List<Pt>, format: (Double) -> String, timeLabel: (Long) -> String, modifier: Modifier = Modifier,
    bars: Boolean = false, floor: Double? = null, ceiling: Double? = null, now: Long? = null, unit: String = "",
    valueColor: ((Double) -> Color)? = null, second: List<Pt>? = null, onPick: ((Long?) -> Unit)? = null, zone: java.time.ZoneId? = null,
) {
    if (points.size < 2) return
    // (TalkBack: the chart said in words, its low and high and when; it's the only forecast of its number on some pages)
    val lowPt = points.minBy { it.v }; val highPt = points.maxBy { it.v }
    // (the span from its own times: a day 10 days out, or pressure from 12 hours back, were read as "Next 24 hours")
    fun v(x: Double) = format(x) + if (unit.isEmpty()) "" else " $unit"
    val hours = ((points.last().t - points.first().t) / 3600 + 1).toInt()
    val said = plural(R.plurals.hours_from, hours, timeLabel(points.first().t), v(lowPt.v), timeLabel(lowPt.t), v(highPt.v), timeLabel(highPt.t))
    val ui = LocalUi.current
    val primary = ui.cs.primary
    val grid = ui.cs.outlineVariant
    val label = ui.cs.onSurfaceVariant
    val tipBg = ui.cs.inverseSurface; val tipFg = ui.cs.inverseOnSurface
    val measurer = rememberTextMeasurer()
    // (at the app's Font Size, as the rest of the page's words, with the labels' gutter as wide as they need: "1013"
    // ran into the plot at large text)
    val style = TextStyle(color = label, fontSize = (11 * ui.fontScale).sp, fontFamily = ui.font)
    val tipStyle = TextStyle(color = tipFg, fontSize = (12 * ui.fontScale).sp, fontFamily = ui.font, fontWeight = ui.bold)
    val gutter = spWidth(44)
    var touch by remember(points) { mutableStateOf<Float?>(null) }
    // the point TalkBack stepped to (it can't drag): marked as a touch is, the page's graphic following it the same
    var stepped by remember(points) { mutableStateOf<Int?>(null) }
    // (the point under [x] told to the page, as the drawing finds it below: the plot starts a gutter in, as wide as the labels' text)
    val latestPick = rememberUpdatedState(onPick)
    fun androidx.compose.ui.input.pointer.PointerInputScope.pick(x: Float?) {
        val report = latestPick.value ?: return
        if (x == null) return report(null)
        val left = gutter.toPx(); val t0 = points.first().t; val t1 = points.last().t
        val t = t0 + ((x - left) / (size.width - left).coerceAtLeast(1f)).coerceIn(0f, 1f) * (t1 - t0)
        report(points.minByOrNull { kotlin.math.abs(it.t - t) }?.t)
    }
    val all = if (second.isNullOrEmpty()) points else points + second
    val lo = floor ?: all.minOf { it.v }; val hiRaw = ceiling ?: all.maxOf { it.v }
    val hi = if (hiRaw - lo < 1e-6) lo + 1 else hiRaw
    Canvas(
        modifier.fillMaxWidth().height(170.dp).listInset().semantics {
            contentDescription = said
            if (onPick != null) {
                // (adjustable: swiped up or down, a point at a time, said as "3 PM · 12 mph")
                val nowAt = now?.let { n -> points.indices.minBy { kotlin.math.abs(points[it].t - n) } }
                val i = stepped ?: nowAt ?: 0
                progressBarRangeInfo = ProgressBarRangeInfo(i.toFloat(), 0f..points.lastIndex.toFloat(), steps = (points.size - 2).coerceAtLeast(0))
                stateDescription = "${timeLabel(points[i].t)} · ${v(points[i].v)}"
                // (stepped back onto now, the page's graphic is now again, as letting go of a drag)
                setProgress { target ->
                    val j = target.roundToInt().coerceIn(points.indices)
                    stepped = j.takeIf { it != nowAt }; latestPick.value?.invoke(stepped?.let { points[it].t }); true
                }
                if (stepped != null) customActions = listOf(androidx.compose.ui.semantics.CustomAccessibilityAction(str(R.string.back_to_x, str(R.string.now))) { stepped = null; latestPick.value?.invoke(null); true })
            }
        }
            .touchAlong(points) { x -> touch = x; stepped = null; pick(x) },
    ) {
        val left = gutter.toPx(); val top = 8.dp.toPx(); val bottom = size.height - 18.dp.toPx()
        val w = size.width - left; val h = bottom - top
        val t0 = points.first().t; val t1 = points.last().t
        fun x(t: Long) = left + w * (t - t0) / (t1 - t0).coerceAtLeast(1).toFloat()
        fun y(v: Double) = bottom - h * ((v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))
        listOf(lo, (lo + hi) / 2, hi).forEach { v ->
            drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx(), pathEffect = dash)
            val tl = measurer.measure(format(v), style)
            drawText(tl, topLeft = Offset(0f, y(v) - tl.size.height / 2))
        }
        // the unit under the top value ("mph"): the labels leave it out to stay short, and it was nowhere on the chart
        if (unit.isNotEmpty()) { val ul = measurer.measure(unit, style); drawText(ul, topLeft = Offset(0f, y(hi) + ul.size.height / 2f)) }
        drawLine(grid, Offset(left, bottom), Offset(size.width, bottom), 1.dp.toPx())
        // each midnight a faint line, the new day's short name at its top
        zone?.let { z ->
            var d = com.jlees.miweather.weather.dateAt(t0, z).plusDays(1)
            while (true) {
                val m = d.atStartOfDay(z).toEpochSecond()
                if (m >= t1) break
                val mx = x(m)
                drawLine(grid, Offset(mx, top), Offset(mx, bottom), 1.dp.toPx())
                val dl = measurer.measure(d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Words.locale), style)
                drawText(dl, topLeft = Offset((mx + 3.dp.toPx()).coerceAtMost(size.width - dl.size.width), top))
                d = d.plusDays(1)
            }
        }
        // the times under it: the first and last, then a quarter, half and three quarters of the way along where each
        // fits clear of those already there
        val taken = ArrayList<ClosedFloatingPointRange<Float>>()
        fun timeAt(t: Long, align: Float) {
            val tl = measurer.measure(timeLabel(t), style)
            val x0 = (x(t) - tl.size.width * align).coerceIn(0f, (size.width - tl.size.width).coerceAtLeast(0f))
            val room = (x0 - 8.dp.toPx())..(x0 + tl.size.width + 8.dp.toPx())
            if (taken.any { it.start < room.endInclusive && room.start < it.endInclusive }) return
            taken += room; drawText(tl, topLeft = Offset(x0, bottom + 3.dp.toPx()))
        }
        timeAt(t0, 0f); timeAt(t1, 1f)
        listOf(0.5, 0.25, 0.75).forEach { f -> timeAt(points.minBy { kotlin.math.abs(it.t - (t0 + (t1 - t0) * f)) }.t, 0.5f) }
        // (by value: each height its colour, top to bottom)
        val ink: Brush = valueColor?.let { vc -> Brush.verticalGradient(*(0..8).map { i -> i / 8f to vc(hi - (hi - lo) * i / 8) }.toTypedArray(), startY = top, endY = bottom) }
            ?: androidx.compose.ui.graphics.SolidColor(primary)
        fun dotColor(v: Double) = valueColor?.invoke(v) ?: primary
        if (bars) {
            val bw = (w / points.size * 0.6f).coerceAtLeast(1.5f)
            points.forEach { p -> if (p.v > lo) drawRoundRect((valueColor?.invoke(p.v) ?: primary).copy(alpha = 0.75f), Offset(x(p.t) - bw / 2, y(p.v)), Size(bw, bottom - y(p.v)), CornerRadius(bw / 3)) }
        } else {
            fun line(ps: List<Pt>) = Path().apply { moveTo(x(ps[0].t), y(ps[0].v)); ps.drop(1).forEach { lineTo(x(it.t), y(it.v)) } }
            val path = line(points)
            val under = second?.takeIf { it.size >= 2 }
            if (under != null) {
                // the gap between the two lines, filled in its colours; the other line thin and quiet
                val gap = Path().apply { addPath(path); under.asReversed().forEach { lineTo(x(it.t), y(it.v)) }; close() }
                drawPath(gap, ink, alpha = 0.5f)
                drawPath(line(under), label.copy(alpha = 0.7f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
            } else {
                val fill = Path().apply { addPath(path); lineTo(x(t1), bottom); lineTo(x(t0), bottom); close() }
                if (valueColor == null) drawPath(fill, Brush.verticalGradient(listOf(primary.copy(alpha = 0.25f), primary.copy(alpha = 0f)), top, bottom))
                else drawPath(fill, ink, alpha = 0.18f)
            }
            drawPath(path, ink, style = Stroke(if (valueColor != null) 3.dp.toPx() else 2.dp.toPx(), cap = StrokeCap.Round))
            val dotR = if (points.size > 60) 1.5.dp.toPx() else 3.dp.toPx()
            // (mi-brand: 3 dp dots, 1.5 dp past 60 points; past 60 there were none)
            points.forEach { drawCircle(dotColor(it.v), dotR / 2, Offset(x(it.t), y(it.v))) }
        }
        // the point nearest now ringed (bars too), when now is on the chart at all (not on a day still to come)
        now?.takeIf { it in t0 - 3600..t1 + 3600 }?.let { n -> points.minByOrNull { kotlin.math.abs(it.t - n) }?.let { p -> drawCircle(dotColor(p.v), 5.dp.toPx(), Offset(x(p.t), y(p.v)), style = Stroke(1.5.dp.toPx())) } }
        (touch ?: stepped?.let { x(points[it].t) })?.let { tx ->
            val p = points.minByOrNull { kotlin.math.abs(x(it.t) - tx) } ?: return@let
            val px = x(p.t); val py = y(p.v)
            drawLine(label.copy(alpha = 0.5f), Offset(px, top), Offset(px, bottom), 1.dp.toPx())
            drawCircle(primary, 5.dp.toPx(), Offset(px, py))
            val tl = measurer.measure("${timeLabel(p.t)} · ${v(p.v)}", tipStyle)
            val pad = 6.dp.toPx()
            val bw = tl.size.width + pad * 2; val bh = tl.size.height + pad * 2
            val bx = (px - bw / 2).coerceIn(0f, size.width - bw)
            val by = if (py - bh - 8.dp.toPx() >= 0) py - bh - 8.dp.toPx() else py + 8.dp.toPx()
            drawRoundRect(tipBg, Offset(bx, by), Size(bw, bh), CornerRadius(8.dp.toPx()))
            drawText(tl, topLeft = Offset(bx + pad, by + pad))
        }
    }
}
