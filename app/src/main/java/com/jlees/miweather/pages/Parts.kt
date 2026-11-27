// What the home page and the detail pages share: the loading skeleton, "Couldn't Reach Open-Meteo", headings, label/value
// rows, the detail tiles, a day's temperature range bar, chips, and mi.'s chart.
package com.jlees.miweather.pages

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.input.pointer.pointerInput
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
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(0.35f, 0.7f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = pulse }) {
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
fun Unreachable(source: String = "Open-Meteo", retry: () -> Unit) {
    val ui = LocalUi.current
    Column(Modifier.fillMaxWidth().padding(top = 50.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Sym("public", 50f, ui.cs.onSurfaceVariant)
        Txt("Couldn't Reach $source", 16f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(top = 10.dp))
        FilledTonalButton(onClick = retry, Modifier.padding(top = 16.dp).height(48.dp)) { Txt("Try Again", 15f, ui.cs.onSecondaryContainer, ui.bold) }
    }
}

/** A heading inside a page: Settings' heading, kept off the screen's edges in a table. */
@Composable
fun Heading(title: String, icon: String? = null) = Box(Modifier.listInset()) { com.jlees.miweather.ui.settings.SectionHeader(icon, title) }

/** A label and its value on one line ("Gusts · 32 mph"), with an optional note under the value. */
@Composable
fun InfoRow(label: String, value: String, note: String? = null, icon: String? = null) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Sym(icon, 20f, ui.cs.onSurfaceVariant, Modifier.padding(end = 12.dp))
        Txt(label, 14f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 2)
        Column(Modifier.padding(start = 12.dp).widthIn(max = 240.dp), horizontalAlignment = Alignment.End) {
            Txt(value, 14f, ui.cs.onSurface, ui.bold, align = TextAlign.End, maxLines = 3)
            if (note != null) Txt(note, 12f, ui.cs.onSurfaceVariant, ui.regular, align = TextAlign.End, maxLines = 3)
        }
    }
}

/** The page's main number large, with a line under it. */
@Composable
fun Big(value: String, note: String, extra: (@Composable () -> Unit)? = null) {
    val ui = LocalUi.current
    Column(Modifier.fillMaxWidth().listInset().padding(start = 4.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(value, 44f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
            if (extra != null) Box(Modifier.padding(start = 12.dp)) { extra() }
        }
        Txt(note, 15f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 2)
    }
}

/** A paragraph explaining what a number means: plain words, in the page's margin. */
@Composable
fun Explain(text: String) {
    val ui = LocalUi.current
    Txt(text, 14f, ui.cs.onSurfaceVariant, ui.regular, Modifier.listInset().padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp), lineHeight = 20f)
}

/**
 * One of the home page's detail tiles: a symbol and its name, the value large, and a line of what it means. Tapping it
 * opens its page. [extra] draws something under the value (a compass, a bar).
 */
@Composable
fun Tile(icon: String, title: String, value: String, note: String?, modifier: Modifier = Modifier, extra: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val ui = LocalUi.current
    val press = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(ui.radius.coerceAtMost(20).dp)
    Column(
        modifier.pressScale(press).clip(shape).background(ui.cs.surfaceContainerHighest).touchable(source = press, onClick = onClick)
            .heightIn(min = 132.dp).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Sym(icon, 18f, ui.cs.primary, Modifier.padding(end = 8.dp))
            Txt(title, 13f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
        }
        Txt(value, 26f, ui.cs.onSurface, ui.extrabold, Modifier.padding(top = 8.dp), maxLines = 1)
        extra?.invoke()
        if (note != null) Txt(note, 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 4.dp), maxLines = 3, lineHeight = 18f)
    }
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
        Modifier.pressScale(press).height(40.dp).clip(CircleShape).background(bg).touchable(source = press, onClick = onClick).padding(horizontal = 16.dp),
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
 * instead of a line (rain amounts, chances). Touching it shows the value at the finger in a tooltip.
 */
@Composable
fun Chart(
    points: List<Pt>, format: (Double) -> String, timeLabel: (Long) -> String, modifier: Modifier = Modifier,
    bars: Boolean = false, floor: Double? = null, ceiling: Double? = null, now: Long? = null,
) {
    if (points.size < 2) return
    val ui = LocalUi.current
    val primary = ui.cs.primary
    val grid = ui.cs.outlineVariant
    val label = ui.cs.onSurfaceVariant
    val tipBg = ui.cs.inverseSurface; val tipFg = ui.cs.inverseOnSurface
    val measurer = rememberTextMeasurer()
    val style = TextStyle(color = label, fontSize = 11.sp, fontFamily = ui.font)
    val tipStyle = TextStyle(color = tipFg, fontSize = 12.sp, fontFamily = ui.font, fontWeight = ui.bold)
    var touch by remember(points) { mutableStateOf<Float?>(null) }
    val lo = floor ?: points.minOf { it.v }; val hiRaw = ceiling ?: points.maxOf { it.v }
    val hi = if (hiRaw - lo < 1e-6) lo + 1 else hiRaw
    Canvas(
        modifier.fillMaxWidth().height(170.dp).listInset()
            .pointerInput(points) {
                // sideways only: a vertical drag that starts on the chart still scrolls the page
                detectHorizontalDragGestures(onDragStart = { touch = it.x }, onDragEnd = { touch = null }, onDragCancel = { touch = null }) { c, _ -> touch = c.position.x }
            }
            .pointerInput(points) { detectTapGestures(onPress = { touch = it.x; tryAwaitRelease(); touch = null }) },
    ) {
        val left = 44.dp.toPx(); val top = 8.dp.toPx(); val bottom = size.height - 18.dp.toPx()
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
        drawLine(grid, Offset(left, bottom), Offset(size.width, bottom), 1.dp.toPx())
        val first = measurer.measure(timeLabel(t0), style); val last = measurer.measure(timeLabel(t1), style)
        drawText(first, topLeft = Offset(left, bottom + 3.dp.toPx()))
        drawText(last, topLeft = Offset(size.width - last.size.width, bottom + 3.dp.toPx()))
        if (bars) {
            val bw = (w / points.size * 0.6f).coerceAtLeast(1.5f)
            points.forEach { p -> if (p.v > lo) drawRoundRect(primary.copy(alpha = 0.75f), Offset(x(p.t) - bw / 2, y(p.v)), Size(bw, bottom - y(p.v)), CornerRadius(bw / 3)) }
        } else {
            val path = Path().apply { moveTo(x(points[0].t), y(points[0].v)); points.drop(1).forEach { lineTo(x(it.t), y(it.v)) } }
            val fill = Path().apply { addPath(path); lineTo(x(t1), bottom); lineTo(x(t0), bottom); close() }
            drawPath(fill, Brush.verticalGradient(listOf(primary.copy(alpha = 0.25f), primary.copy(alpha = 0f)), top, bottom))
            drawPath(path, primary, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            val dotR = if (points.size > 60) 1.5.dp.toPx() else 3.dp.toPx()
            if (points.size <= 60) points.forEach { drawCircle(primary, dotR / 2, Offset(x(it.t), y(it.v))) }
            now?.let { n -> points.minByOrNull { kotlin.math.abs(it.t - n) }?.let { p -> drawCircle(primary, 5.dp.toPx(), Offset(x(p.t), y(p.v)), style = Stroke(1.5.dp.toPx())) } }
        }
        touch?.let { tx ->
            val p = points.minByOrNull { kotlin.math.abs(x(it.t) - tx) } ?: return@let
            val px = x(p.t); val py = y(p.v)
            drawLine(label.copy(alpha = 0.5f), Offset(px, top), Offset(px, bottom), 1.dp.toPx())
            drawCircle(primary, 5.dp.toPx(), Offset(px, py))
            val tl = measurer.measure("${timeLabel(p.t)} · ${format(p.v)}", tipStyle)
            val pad = 6.dp.toPx()
            val bw = tl.size.width + pad * 2; val bh = tl.size.height + pad * 2
            val bx = (px - bw / 2).coerceIn(0f, size.width - bw)
            val by = if (py - bh - 8.dp.toPx() >= 0) py - bh - 8.dp.toPx() else py + 8.dp.toPx()
            drawRoundRect(tipBg, Offset(bx, by), Size(bw, bh), CornerRadius(8.dp.toPx()))
            drawText(tl, topLeft = Offset(bx + pad, by + pad))
        }
    }
}
