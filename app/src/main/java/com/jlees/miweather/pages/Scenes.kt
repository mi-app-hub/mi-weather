// The panel pages dressed as their cards' graphics (the user's ask, 2026-12-05: each page should feel like its graphic,
// not the graphic made big over a generic page): Humidity's top filling with water, Pressure's
// barometer, Visibility's terrain going into the fog, and the hours drawn as the cards draw them (Humidity's
// drops, the week's rain bars). Anything that moves moves only on screen, with animations on, and
// redraws without recomposing.
package com.jlees.miweather.pages

import com.jlees.miweather.R

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jlees.miweather.radar.PRESSURE_RAMP
import com.jlees.miweather.radar.pressureOnRamp
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.*
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A scene's panel: rounded by the Corners setting, a step off the page. */
@Composable
private fun Modifier.scenePanel(): Modifier {
    val ui = LocalUi.current
    return listInset().clip(RoundedCornerShape(ui.radius.coerceAtMost(28).dp)).background(ui.cs.surfaceContainer)
}

/**
 * Dragging along (or touching) a row of the hours at [times], side by side across its width: the hour under the finger
 * told to [pick], null when it's let go (Precipitation's bars, which are its graph).
 */
fun Modifier.pickAlong(times: List<Long>, pick: (Long?) -> Unit): Modifier =
    touchAlong(times) { x -> pick(x?.let { times.getOrNull((it / size.width * times.size).toInt().coerceIn(0, times.size - 1)) }) }

/**
 * Touched, or dragged sideways along (a vertical drag still scrolls the page): [at] the finger's x as it moves, null when
 * it's let go. One rule for the charts and the bars: the press let go once a drag took over cleared what the drag had
 * just picked, so the graphic jumped back to now as every drag began.
 */
fun Modifier.touchAlong(key: Any?, at: androidx.compose.ui.input.pointer.PointerInputScope.(Float?) -> Unit): Modifier {
    var dragging = false // (shared by the two detectors below, restarted together)
    return this
        .pointerInput(key) {
            detectHorizontalDragGestures(onDragStart = { dragging = true; at(it.x) }, onDragEnd = { dragging = false; at(null) }, onDragCancel = { dragging = false; at(null) }) { c, _ -> at(c.position.x) }
        }
        .pointerInput(key) {
            // (a press cut short by the drag leaves it be; one cut short by the page scrolling lets go)
            // (only once it's held a moment: a scroll that started on the chart picked an hour, and the graphic swung there
            // and back; a press let go or taken by the page within it picks nothing)
            detectTapGestures(onPress = { o ->
                if (kotlinx.coroutines.withTimeoutOrNull(100) { tryAwaitRelease() } != null) return@detectTapGestures
                at(o.x); val up = tryAwaitRelease(); if (up || !dragging) at(null)
            })
        }
}

/** [v] easing to each new value (a graph's hour picked: the graphic glides there rather than jumping). */
@Composable
fun glided(v: Double): Double = androidx.compose.animation.core.animateFloatAsState(v.toFloat(), Motion.fastSpatial(), label = "glide").value.toDouble()

/**
 * A slow loop 0 … 1 every [periodS] seconds while it's on screen with animations on (Humidity's wave); still at 0
 * otherwise. 30 times a second, as everything that only drifts (it ran at the screen's own rate, up to 120).
 */
@Composable
private fun rememberLoop(periodS: Float): () -> Float {
    val t = com.jlees.miweather.home.rememberSeconds(onScreen() && !animationsOff() && !LocalPagesCovered.current, 30)
    return { (t() / periodS) % 1f }
}

/**
 * Humidity's top: its panel filled with water up to [humidity] (%), a slow wave along the top, [content] (the number,
 * the dew point) over it.
 */
@Composable
fun WaterHeader(humidity: Double, progress: () -> Float, content: @Composable ColumnScope.() -> Unit) {
    val water = LocalUi.current.cs.tertiary
    // (gliding to a picked hour, read only while drawing: a drag along the chart redraws the water, recomposing nothing)
    val glide = androidx.compose.animation.core.animateFloatAsState(humidity.toFloat(), Motion.fastSpatial(), label = "water")
    val wave = rememberLoop(7f)
    Box(
        Modifier.fillMaxWidth().scenePanel().heightIn(min = 220.dp).drawWithCache {
            // (its two paths made once and redrawn each frame of the wave, not made anew every frame)
            val back = Path(); val front = Path()
            val amp = 5.dp.toPx(); val length = size.width / 1.3f
            onDrawBehind {
                val level = size.height * (1f - glide.value / 100 * progress())
                fun Path.surface(shift: Float) = apply {
                    reset(); moveTo(0f, size.height)
                    var x = 0f
                    while (x <= size.width + 6f) { lineTo(x, level + amp * sin(((x / length) + shift) * 2 * PI).toFloat()); x += 6f }
                    lineTo(size.width, size.height); close()
                }
                // two waves a little apart, the back one paler; the water deepening toward the bottom
                drawPath(back.surface(wave() + 0.35f), water.copy(alpha = 0.22f))
                drawPath(front.surface(wave()), Brush.verticalGradient(0f to water.copy(alpha = 0.55f), 1f to water.copy(alpha = 0.3f), startY = level - amp, endY = size.height))
            }
        },
        contentAlignment = Alignment.BottomStart,
    ) { Column(Modifier.padding(20.dp), content = content) }
}

/** The week's rain as the card's bars, a day a column: how likely (pale) and how much (full), the day and amount under. */
@Composable
fun WeekRainBars(days: List<Day>, today: LocalDate, u: Units, progress: () -> Float) {
    val ui = LocalUi.current
    val water = ui.cs.tertiary
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0] // (the day names follow a language change)
    // (full height at 10 mm, or the week's wettest day if more)
    val top = maxOf(10.0, days.maxOfOrNull { it.precip } ?: 0.0)
    val said = days.joinToString("; ") { d -> str(R.string.x_x_x_chance, dayLabel(LocalDate.parse(d.date), today), u.rainAmount(d.precip), d.pop) }
    Row(Modifier.fillMaxWidth().listInset().padding(vertical = 8.dp).clearAndSetSemantics { contentDescription = said }) {
        days.forEach { d ->
            val date = LocalDate.parse(d.date)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(Modifier.fillMaxWidth().height(96.dp)) {
                    val w = minOf(size.width * 0.5f, 18.dp.toPx()); val x = (size.width - w) / 2; val r = CornerRadius(w / 2)
                    val chance = (d.pop / 100f).coerceAtLeast(0.03f) * size.height * progress()
                    drawRoundRect(water.copy(alpha = 0.3f), Offset(x, size.height - chance), Size(w, chance), r)
                    val amount = (d.precip / top).toFloat().coerceIn(0f, 1f) * size.height * progress()
                    if (amount > 0.5f) drawRoundRect(water, Offset(x, size.height - amount), Size(w, amount), r)
                }
                Txt(if (date == today) str(R.string.today) else date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, locale), 12f, if (date == today) ui.cs.onSurface else ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
                // (not cut: "0.25 in" lost its unit; the unit goes under the number where it doesn't fit beside it, and only
                // then is it made smaller, never under 9 sp)
                Txt(u.rainAmount(d.precip), 11f, ui.cs.onSurface, ui.semibold, maxLines = 2, align = androidx.compose.ui.text.style.TextAlign.Center, minSize = 9f)
                Txt("${d.pop}%", 11f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
            }
        }
    }
}

/** The barometer's words at their pressures (hPa), as an old aneroid barometer has them. */
// (string ids, looked up as the dial's drawn: in the app's language then)
private val BAROMETER_WORDS = listOf(R.string.stormy to 965.0, R.string.baro_rain to 982.0, R.string.change to 999.0, R.string.baro_fair to 1016.0, R.string.very_dry to 1033.0)
private const val BARO_LOW = 950.0
private const val BARO_HIGH = 1050.0

/**
 * An old barometer [diameter] across: its arc from a deep low to a strong high in the radar's pressure colours (low red,
 * high blue), its words round it, a needle at [hpa] and a faint one where it was three hours ago ([before]), so which
 * way it's going shows.
 */
@Composable
fun Barometer(hpa: Double, before: Double?, progress: () -> Float, diameter: Dp) {
    val ui = LocalUi.current
    val text = rememberTextMeasurer()
    val needle = ui.cs.onSurface; val faint = ui.cs.onSurfaceVariant.copy(alpha = 0.45f); val word = ui.cs.onSurfaceVariant
    // (TalkBack: the word the needle's nearest, as you'd read the dial; the number is said above it)
    val nearest = str(BAROMETER_WORDS.minBy { kotlin.math.abs(it.second - hpa) }.first)
    // (the words at the app's Font Size, kept to what fits inside the arc)
    val scale = ui.fontScale.coerceAtMost(1.4f)
    Canvas(Modifier.size(diameter).clearAndSetSemantics { contentDescription = nearest }) {
        val start = 150f; val sweep = 240f
        fun angle(p: Double) = start + sweep * ((p - BARO_LOW) / (BARO_HIGH - BARO_LOW)).toFloat().coerceIn(0f, 1f)
        val stroke = size.minDimension * 0.05f; val r = size.minDimension / 2 - stroke
        // the arc in its colours, a few degrees a piece
        val steps = 48
        for (i in 0 until steps) {
            val p = BARO_LOW + (BARO_HIGH - BARO_LOW) * (i + 0.5) / steps
            drawArc(Color(PRESSURE_RAMP.at(pressureOnRamp(p))), start + sweep * i / steps, sweep / steps + 0.6f, false,
                Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(stroke))
        }
        // ticks every 10 hPa, inside the arc
        for (p in 950..1050 step 10) {
            val a = Math.toRadians(angle(p.toDouble()).toDouble()); val r0 = r - stroke * 0.9f; val r1 = r - stroke * (if (p % 50 == 0) 2f else 1.5f)
            drawLine(word.copy(alpha = 0.6f), Offset(center.x + r0 * cos(a).toFloat(), center.y + r0 * sin(a).toFloat()), Offset(center.x + r1 * cos(a).toFloat(), center.y + r1 * sin(a).toFloat()), 1.5.dp.toPx())
        }
        val style = TextStyle(fontSize = (size.minDimension / 24f * scale).toSp(), color = word, fontFamily = ui.font, fontWeight = ui.semibold)
        for ((w, p) in BAROMETER_WORDS) {
            val a = Math.toRadians(angle(p).toDouble()); val rr = r - stroke * 3.4f
            val m = text.measure(str(w), style)
            drawText(m, topLeft = Offset(center.x + rr * cos(a).toFloat() - m.size.width / 2, center.y + rr * sin(a).toFloat() - m.size.height / 2))
        }
        fun drawNeedle(p: Double, color: Color, width: Float, at: Float = 1f) {
            val a = Math.toRadians((start + (angle(p) - start) * at).toDouble()); val len = r - stroke * 1.6f
            drawLine(color, Offset(center.x - len * 0.18f * cos(a).toFloat(), center.y - len * 0.18f * sin(a).toFloat()), Offset(center.x + len * cos(a).toFloat(), center.y + len * sin(a).toFloat()), width, StrokeCap.Round)
        }
        before?.let { drawNeedle(it, faint, 2.dp.toPx()) }
        drawNeedle(hpa, needle, 3.5.dp.toPx(), progress())
        drawCircle(needle, 6.dp.toPx(), center); drawCircle(ui.cs.surfaceContainerLow, 2.5.dp.toPx(), center)
    }
}

/**
 * Visibility's top (the user's ask, 2026-12-05): a terrain in the theme's colours, near hills to far mountains (half a
 * kilometre to 40 km), each ridge further into the fog the farther it is against how far you can see ([meters]): clear
 * to the far mountains on a clear day; in fog, only the nearest hill, the rest gone into white. [content] (the number and
 * its word) under it, in the same panel.
 */
@Composable
fun FogTerrain(meters: Double, progress: () -> Float, content: @Composable ColumnScope.() -> Unit) {
    val ui = LocalUi.current
    val cs = ui.cs
    val fog = if (ui.isDark) androidx.compose.ui.graphics.lerp(cs.onSurfaceVariant, cs.surfaceContainer, 0.35f) else androidx.compose.ui.graphics.lerp(cs.surface, Color.White, 0.6f)
    // near ridges deep in the theme's colour, far ones paler (as distance pales hills even on a clear day)
    val near = if (ui.isDark) androidx.compose.ui.graphics.lerp(cs.primaryContainer, cs.surfaceContainerLowest, 0.25f) else androidx.compose.ui.graphics.lerp(cs.primary, cs.primaryContainer, 0.35f)
    val sky = if (ui.isDark) cs.surfaceContainerHigh else androidx.compose.ui.graphics.lerp(cs.primaryContainer, cs.surfaceContainerLowest, 0.3f)
    // (the farthest ridge paled toward the sky, never all the way: on a clear day it still stands out from the fog)
    val far = androidx.compose.ui.graphics.lerp(near, sky, 0.6f)
    // (gliding to a picked hour, read only while drawing: a drag along the chart redraws the terrain, recomposing nothing)
    val glide = androidx.compose.animation.core.animateFloatAsState(meters.toFloat(), Motion.fastSpatial(), label = "fog")
    Column(Modifier.fillMaxWidth().scenePanel()) {
        Canvas(Modifier.fillMaxWidth().height(170.dp).clearAndSetSemantics { }) {
            val km = (glide.value / 1000.0).coerceAtLeast(0.05)
            val w = size.width; val h = size.height
            // how far into the fog a ridge [d] km away is: none close in, all of it past how far you can see
            // (a ridge right at that distance is still faintly there: it's gone a little beyond)
            fun fogged(d: Double) = (d / (km * 1.4)).toFloat().coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
            drawRect(Brush.verticalGradient(0f to sky, 1f to androidx.compose.ui.graphics.lerp(sky, fog, 0.5f + 0.5f * fogged(40.0))))
            // far to near: mountains with peaks in the distance, rolling hills close in
            val ridges = listOf(
                RidgeSpec(40.0, 0.47f, 0.36f, 1.7f, 0.9f, sharp = 1f), RidgeSpec(15.0, 0.57f, 0.27f, 2.2f, 2.6f, sharp = 1f),
                RidgeSpec(6.0, 0.67f, 0.17f, 2.0f, 4.4f, sharp = 0.7f), RidgeSpec(2.0, 0.78f, 0.11f, 1.5f, 1.3f, sharp = 0.3f), RidgeSpec(0.5, 0.9f, 0.08f, 1.1f, 5.6f, sharp = 0f),
            )
            ridges.forEachIndexed { i, r ->
                // each rises into place as it sweeps in, far ones first
                val shown = ((progress() * ridges.size) - i).coerceIn(0f, 1f)
                val lift = (1 - shown) * 18.dp.toPx()
                val depth = i / (ridges.size - 1f) // 0 far … 1 near
                val color = androidx.compose.ui.graphics.lerp(androidx.compose.ui.graphics.lerp(far, near, depth), fog, fogged(r.km))
                val base = h * r.base + lift; val tall = h * r.tall
                val path = Path().apply {
                    moveTo(0f, h)
                    var x = 0f
                    while (x <= w + 8f) {
                        val t = x / w * r.waves * 2 * PI + r.phase
                        // rolling hills (two waves together), or peaks (folded waves: pointed tops, rounded valleys)
                        val rolling = (0.6f * sin(t).toFloat() + 0.4f * sin(t * 2.3 + r.phase).toFloat() + 1f) / 2f
                        val peaks = 0.65f * (1 - kotlin.math.abs(sin(t / 2).toFloat())) + 0.35f * (1 - kotlin.math.abs(sin(t * 1.15 + r.phase).toFloat()))
                        val y = base - tall * (rolling + (peaks - rolling) * r.sharp)
                        lineTo(x, y); x += 8f
                    }
                    lineTo(w, h); close()
                }
                drawPath(path, color, alpha = shown)
                // fog lying in front of it, thicker the more of the distance is hidden
                val veil = fogged(r.km) * 0.5f
                if (veil > 0.01f) drawRect(Brush.verticalGradient(0f to fog.copy(alpha = 0f), 1f to fog.copy(alpha = veil), startY = base - tall, endY = base + h * 0.12f), Offset(0f, base - tall), Size(w, h * 0.12f + tall))
            }
            // in fog, a veil over all of it, near the ground most
            val thick = (1 - kotlin.math.log10(km / 0.3) / kotlin.math.log10(10.0)).toFloat().coerceIn(0f, 0.7f)
            if (thick > 0f) drawRect(Brush.verticalGradient(0f to fog.copy(alpha = thick * 0.6f), 1f to fog.copy(alpha = thick)))
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp, top = 16.dp), content = content)
    }
}

/**
 * One ridge of [FogTerrain]: how far away, where its foot is (of the height), how tall, how many hills across, its own
 * shape, and how [sharp] (0 rolling hills … 1 mountain peaks).
 */
private class RidgeSpec(val km: Double, val base: Float, val tall: Float, val waves: Float, val phase: Float, val sharp: Float)
