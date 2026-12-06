// Home Page › Next 24 Hours › Graph: the next 24 hours as one line that follows the temperature, each hour's sky above it
// and its time below, with the chance of rain as bars along the bottom when there is any. It scrolls sideways like the
// cards do, and a tap opens Hour by Hour.
package com.jlees.miweather.home

import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.*


@Composable
fun HourGraph(f: Forecast, hours: List<Hour>, u: Units, h24: Boolean, onClick: () -> Unit) {
    val ui = LocalUi.current
    if (hours.size < 2) return
    // (a column as wide as the text size makes it: "12 PM" was cut short at larger text)
    val COL = spWidth(56)
    val temps = hours.mapIndexed { i, h -> if (i == 0) f.current.temp else h.temp }
    val wet = hours.any { it.pop >= 10 }
    val text = rememberTextMeasurer()
    val label = TextStyle(fontSize = (13 * ui.fontScale).sp, color = ui.cs.onSurface, fontFamily = ui.font, fontWeight = ui.bold)
    val popStyle = TextStyle(fontSize = (11 * ui.fontScale).sp, color = ui.cs.tertiary, fontFamily = ui.font, fontWeight = ui.bold)
    val line = ui.cs.primary; val water = ui.cs.tertiary; val now = ui.cs.primaryContainer
    // (each label measured once, not at every draw: up to 50 a draw, more than the measurer keeps)
    val tempLabels = remember(temps, label, u) { temps.map { text.measure(u.t(it), label) } }
    val popLabels = remember(hours, popStyle) { hours.map { h -> if (h.pop >= 10) text.measure("${h.pop}%", popStyle) else null } }
    Box(
        Modifier.padding(horizontal = 20.dp).clip(RoundedCornerShape(ui.radius.coerceAtMost(20).dp))
            .horizontalScroll(rememberScrollState()).touchable(onClick = onClick)
            // (TalkBack: each hour's time, temperature, sky and rain chance in one line, not 25 sky names then 25 times)
            .clearAndSetSemantics {
                // (the first is "Now", as it's drawn)
                contentDescription = hours.zip(temps).withIndex().joinToString("; ") { (i, ht) -> val (h, t) = ht; "${if (i == 0) "Now" else hourLabel(h.time, f.zone, h24)}, ${u.t(t)}, ${condition(h.code).label}" + if (h.pop >= 10) ", ${h.pop}% rain" else "" }
                onClick { onClick(); true }
            },
    ) {
        Column(Modifier.width(COL * hours.size).padding(vertical = 10.dp)) {
            // each hour's sky
            Row { hours.forEach { h -> Box(Modifier.width(COL), contentAlignment = Alignment.Center) { Sym(condition(h.code).symbol(h.isDay), 24f, ui.cs.onSurface, label = condition(h.code).label) } } }
            // (the rain bars' band 60 dp: at 34 the tallest bar was 20 dp and most were stubs, the user's ask, 2026-12-06)
            Canvas(Modifier.fillMaxWidth().height(if (wet) 138.dp else 84.dp)) {
                val col = COL.toPx(); val top = 24.dp.toPx(); val bars = if (wet) 60.dp.toPx() else 0f
                val lineBottom = size.height - bars - 8.dp.toPx()
                val lo = temps.min(); val hi = temps.max(); val span = (hi - lo).coerceAtLeast(1.0)
                fun pt(i: Int) = Offset(col * i + col / 2, (lineBottom - (lineBottom - top) * ((temps[i] - lo) / span)).toFloat())
                // the now column, lightly marked
                drawRoundRect(now.copy(alpha = 0.5f), Offset(4.dp.toPx(), 0f), Size(col - 8.dp.toPx(), size.height), CornerRadius(12.dp.toPx()))
                // a smooth line through the hours, a soft fill under it
                val path = Path().apply {
                    moveTo(pt(0).x, pt(0).y)
                    for (i in 1 until temps.size) { val a = pt(i - 1); val b = pt(i); val mx = (a.x + b.x) / 2; cubicTo(mx, a.y, mx, b.y, b.x, b.y) }
                }
                val fill = Path().apply { addPath(path); lineTo(pt(temps.lastIndex).x, lineBottom); lineTo(pt(0).x, lineBottom); close() }
                drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.22f), line.copy(alpha = 0f)), startY = top, endY = lineBottom))
                drawPath(path, line, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                temps.indices.forEach { i ->
                    val p = pt(i)
                    drawCircle(line, 3.dp.toPx(), p)
                    val m = tempLabels[i]
                    drawText(m, topLeft = Offset(p.x - m.size.width / 2, p.y - m.size.height - 6.dp.toPx()))
                }
                // the chance of rain, as bars along the bottom with their percent
                val topPop = maxOf(hours.maxOf { it.pop }, 50).toFloat()
                if (wet) hours.forEachIndexed { i, h ->
                    if (h.pop < 10) return@forEachIndexed
                    // (from a fifth of the band, so 10% isn't a sliver)
                    // (against the likeliest hour, at least 50%, as the rain block's bars)
                    val w = col * 0.42f; val maxH = bars - 14.dp.toPx(); val bh = maxH * (0.2f + 0.8f * (h.pop / topPop).coerceAtMost(1f))
                    val x = col * i + (col - w) / 2
                    drawRoundRect(water.copy(alpha = 0.35f + 0.65f * (h.precip / 4).toFloat().coerceIn(0f, 1f)), Offset(x, size.height - bh), Size(w, bh), CornerRadius(3.dp.toPx()))
                    val m = popLabels[i] ?: return@forEachIndexed
                    drawText(m, topLeft = Offset(col * i + col / 2 - m.size.width / 2, size.height - bh - m.size.height - 1.dp.toPx()))
                }
            }
            Row { hours.forEachIndexed { i, h -> Box(Modifier.width(COL), contentAlignment = Alignment.Center) {
                Txt(if (i == 0) "Now" else hourLabel(h.time, f.zone, h24), 12f, if (i == 0) ui.cs.onSurface else ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
            } } }
        }
    }
}
