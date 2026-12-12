// Each card under the 16 days and its drawing (laid out by Cards.kt, inside its GlanceCard). Each drawing is a graphic of
// its own (FeelsBar, Weathervane, RainBars, HumidityDrop, UvArc, SunArc, PressureDial, VisibilityLines, AqiBar), and
// the number's own page dressed the same way (pages/Details.kt, pages/Scenes.kt: Humidity's top filled with water, the
// barometer, the terrain in its fog, the hours drawn as the card draws them), so the page is that card's, not a generic
// chart (the user's asks, 2026-12-05). Drawn in Canvas, reading how far it has swept ([progress]) only while drawing, so
// a sweep or the wind's sway redraws without recomposing.
package com.jlees.miweather.home

import com.jlees.miweather.R

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jlees.miweather.Page
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.pages.MoonDisc
import com.jlees.miweather.pages.drawMoon
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.*
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// The real scales, as their agencies colour them (softened a touch so they sit with the theme)
private val UV_COLORS = listOf(0xFF4CAF50, 0xFFFFD54F, 0xFFFF9800, 0xFFF44336, 0xFF9C27B0).map { Color(it) }
internal val AQI_COLORS = listOf(0xFF4CAF50, 0xFFFFD54F, 0xFFFF9800, 0xFFF44336, 0xFF9C27B0, 0xFF880E4F).map { Color(it) }
internal val POLLEN_COLORS = listOf(0xFF9E9E9E, 0xFF4CAF50, 0xFFFFD54F, 0xFFFF9800, 0xFFF44336).map { Color(it) }

/** A UV index's band colour (WHO's). */
internal fun uvColor(uv: Double) = UV_COLORS[uvLevel(uv).step.coerceIn(0, 4)]

/** An air quality index's band colour (the US's or Europe's index, by [us]). */
internal fun aqiColor(aqi: Int, us: Boolean) = AQI_COLORS[(if (us) usAqiLevel(aqi) else euAqiLevel(aqi)).step.coerceIn(0, 5)]

/** A level ([step] of [steps]) as a bar filled that far in its colour: the Pollen card's bars, and the Air page's. */
@Composable
fun LevelBar(step: Int, steps: Int, color: Color, progress: () -> Float, modifier: Modifier) {
    val track = LocalUi.current.cs.surfaceContainerLow
    Canvas(modifier) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val w = size.width * (step.coerceAtLeast(0) / steps.toFloat()).coerceIn(0.06f, 1f) * progress()
        drawRoundRect(color, size = Size(w, size.height), cornerRadius = r)
    }
}
private val SUN = Color(0xFFFFB300)

/** A temperature (°C) on the usual cold-to-hot colours (shared with the radar's temperature map: [tempArgb]). */
private fun tempColor(c: Double) = Color(tempArgb(c))

/** A graphic's sweep for a page: in once as it first shows (or at once, with animations off), as the cards do. */
@Composable
fun rememberSweep(): () -> Float {
    val still = animationsOff()
    val sweep = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { if (sweep.value < 1f) sweep.animateTo(1f, Motion.enter(700)) }
    return { sweep.value }
}

/** What it feels like, on a bar from the real temperature (a ring) to the felt one (a dot), in temperature colours. */
@Composable
internal fun FeelsCard(c: Current, u: Units, modifier: Modifier, onClick: () -> Unit) = GlanceCard("thermostat", str(R.string.feels_like), modifier, onClick) { g ->
    Value(u.t(c.feels))
    FeelsBar(c.temp, c.feels, g.progress, Modifier.fillMaxWidth().padding(top = 10.dp).height(14.dp))
    Note(str(R.string.actual_x_x, u.t(c.temp), feelsNote(c.temp, c.feels, c.wind, c.humidity, c.isDay)))
}

/** The real temperature (a ring) to the felt one (a dot), on a bar in temperature colours; its height sets its scale. */
@Composable
fun FeelsBar(temp: Double, feels: Double, progress: () -> Float, modifier: Modifier) {
    val ui = LocalUi.current
    val track = ui.cs.surfaceContainerLow; val ring = ui.cs.onSurfaceVariant
    Canvas(modifier) {
        val k = size.height / 14.dp.toPx()
        val lo = minOf(temp, feels) - 6; val hi = maxOf(temp, feels) + 6
        val pad = 7.dp.toPx() * k
        fun x(t: Double) = pad + (size.width - 2 * pad) * ((t - lo) / (hi - lo)).toFloat()
        val y = size.height / 2; val h = 6.dp.toPx() * k
        drawRoundRect(track, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
        val a = x(temp); val b = a + (x(feels) - a) * progress()
        if (kotlin.math.abs(b - a) > 1f) drawRoundRect(
            Brush.horizontalGradient(listOf(tempColor(temp), tempColor(feels)), minOf(a, b), maxOf(a, b)),
            Offset(minOf(a, b), y - h / 2), Size(kotlin.math.abs(b - a), h), CornerRadius(h / 2),
        )
        drawCircle(ring, 5.dp.toPx() * k, Offset(a, y), style = Stroke(2.dp.toPx() * k))
        drawCircle(tempColor(feels), 6.dp.toPx() * k, Offset(b, y))
    }
}

/** The wind's speed, and a weathervane: a compass with an arrow pointing where the wind blows, swaying with the gusts. */
@Composable
internal fun WindCard(c: Current, u: Units, modifier: Modifier, onClick: () -> Unit) = GlanceCard("air", str(R.string.wind), modifier, onClick) { g ->
    Value(u.windSpeed(c.wind))
    Weathervane(c.windDir, c.wind, c.gusts, g.inView, g.progress, Modifier.padding(top = 8.dp).size(96.dp).align(Alignment.CenterHorizontally))
    Note(str(R.string.from_the_x_gusts_x, compass(c.windDir), u.windSpeed(c.gusts)))
}

/**
 * A weathervane: a compass with an arrow pointing where the wind blows ([fromDeg]: where it comes from), swaying with
 * the gusts while [inView] and on screen (more, the more the gusts run above the [wind]); its size sets its scale.
 */
@Composable
fun Weathervane(fromDeg: Int, wind: Double, gusts: Double, inView: Boolean, progress: () -> Float, modifier: Modifier) {
    val ui = LocalUi.current
    val sway = remember { Animatable(0f) }
    // a new direction (an hour picked on the Wind page's graph): turned to the short way round, not snapped
    val dir = remember { Animatable(fromDeg.toFloat()) }
    LaunchedEffect(fromDeg) { val d = ((fromDeg - dir.value) % 360 + 540) % 360 - 180; dir.animateTo(dir.value + d, Motion.fastSpatial()) }
    val active = inView && onScreen() && !animationsOff() && wind >= 1
    // gustier wind, a livelier vane: 3° in a steady breeze, up to 12° when gusts run well above it
    val amp = 3f + ((gusts - wind).coerceAtLeast(0.0) * 0.4).toFloat().coerceAtMost(9f)
    LaunchedEffect(active, amp) {
        if (!active) { sway.animateTo(0f, Motion.exit(300)); return@LaunchedEffect }
        while (true) {
            sway.animateTo(amp, tween(1300, easing = FastOutSlowInEasing))
            sway.animateTo(-amp * 0.6f, tween(1700, easing = FastOutSlowInEasing))
        }
    }
    val text = rememberTextMeasurer()
    val ring = ui.cs.outline.copy(alpha = 0.7f); val label = ui.cs.onSurfaceVariant; val arrow = ui.cs.secondary
    Canvas(modifier) {
        val k = size.minDimension / 96.dp.toPx()
        val labelStyle = TextStyle(fontSize = (10 * k).sp, color = label, fontFamily = ui.font)
        val r = size.minDimension / 2 - 2.dp.toPx() * k; val o = center
        drawCircle(ring, r, o, style = Stroke(1.5.dp.toPx() * k))
        for (i in 0 until 16) { // ticks: long at the four points
            val a = Math.toRadians(i * 22.5 - 90); val l = (if (i % 4 == 0) 6.dp.toPx() else 3.dp.toPx()) * k
            drawLine(ring, Offset(o.x + (r - l) * cos(a).toFloat(), o.y + (r - l) * sin(a).toFloat()), Offset(o.x + r * cos(a).toFloat(), o.y + r * sin(a).toFloat()), 1.5.dp.toPx() * k)
        }
        // (the four points in the compass's own words, as the wind's direction is said)
        listOf(0, 90, 180, 270).forEach { d ->
            val m = text.measure(compass(d), labelStyle); val a = Math.toRadians(d - 90.0); val rr = r - 14.dp.toPx() * k
            drawText(m, topLeft = Offset(o.x + rr * cos(a).toFloat() - m.size.width / 2, o.y + rr * sin(a).toFloat() - m.size.height / 2))
        }
        // it sweeps round from north to where the wind blows (opposite where it comes from), then sways
        rotate((dir.value + 180f) * progress() + sway.value, o) {
            val len = r - 24.dp.toPx() * k; val head = 9.dp.toPx() * k
            drawLine(arrow, Offset(o.x, o.y + len), Offset(o.x, o.y - len + head / 2), 3.dp.toPx() * k, StrokeCap.Round)
            drawPath(Path().apply { moveTo(o.x, o.y - len - head / 2); lineTo(o.x - head * 0.7f, o.y - len + head); lineTo(o.x + head * 0.7f, o.y - len + head); close() }, arrow)
        }
        drawCircle(arrow, 3.dp.toPx() * k, o)
    }
}

/** Today's rain, and the next 12 hours as bars: how likely (pale) and how much (full). */
@Composable
internal fun PrecipCard(f: Forecast, today: Day, u: Units, now: Long, h24: Boolean, modifier: Modifier, onClick: () -> Unit) = GlanceCard("water_drop", str(R.string.precipitation), modifier, onClick) { g ->
    val ui = LocalUi.current
    val hours = upcoming(f, now).take(12)
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(0.42f)) {
            Value(u.rainAmount(today.precip))
            Note(str(R.string.today_x_chance, today.pop) + (if (today.snow > 0) str(R.string.x_snow, u.snowAmount(today.snow)) else ""))
        }
        Column(Modifier.weight(0.58f).padding(start = 12.dp)) {
            RainBars(hours, g.progress, Modifier.fillMaxWidth().height(56.dp))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                hours.firstOrNull()?.let { Txt(str(R.string.now), 11f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 1) }
                hours.lastOrNull()?.let { Txt(hourLabel(it.time, f.zone, h24), 11f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1) }
            }
        }
    }
    rainNote(hours) { clock(it, f.zone, h24) }?.let { Note(it) }
}

/** The coming [hours] as bars: how likely rain is (pale) and how much (full, 4 mm an hour the top); [lit]: one picked, the rest dimmed. */
@Composable
fun RainBars(hours: List<Hour>, progress: () -> Float, modifier: Modifier, lit: Int? = null) {
    val water = LocalUi.current.cs.tertiary
    Canvas(modifier) {
        if (hours.isEmpty()) return@Canvas
        val slot = size.width / hours.size; val w = slot * 0.6f; val r = CornerRadius(w / 2)
        // (the chances against the likeliest hour shown, at least 50%: against 100%, a day of 20–30% drew stubs)
        val top = maxOf(hours.maxOf { it.pop }, 50) / 100f
        hours.forEachIndexed { i, h ->
            val x = i * slot + (slot - w) / 2
            val dim = if (lit != null && lit != i) 0.4f else 1f
            // (a chance that's there at all reads as more than a stub: at least a tenth of the height)
            val chance = (h.pop / 100f / top).coerceIn(0.1f, 1f) * size.height * progress()
            drawRoundRect(water.copy(alpha = 0.3f * dim), Offset(x, size.height - chance), Size(w, chance), r)
            // the amount on a scale where 4 mm in an hour is heavy rain, eased (a square root) so light rain shows: a straight
            // scale drew a millimetre a quarter high and a trace not at all (the user's ask, 2026-12-06)
            val amount = kotlin.math.sqrt((h.precip / 4).coerceIn(0.0, 1.0)).toFloat() * size.height * progress()
            if (amount > 0.5f) drawRoundRect(water.copy(alpha = dim), Offset(x, size.height - amount), Size(w, amount), r)
        }
    }
}

/** Humidity as a drop filled to it, with the dew point and how the air feels. */
@Composable
internal fun HumidityCard(c: Current, u: Units, modifier: Modifier, onClick: () -> Unit) = GlanceCard("humidity_percentage", str(R.string.humidity), modifier, onClick) { g ->
    Row(verticalAlignment = Alignment.CenterVertically) {
        Value("${c.humidity}%", Modifier.weight(1f))
        HumidityDrop(c.humidity, g.progress, Modifier.padding(top = 6.dp).size(40.dp, 52.dp))
    }
    Note(str(R.string.dew_point_x_x, u.t(c.dew), dewComfort(c.dew)))
}

/** A drop filled to [humidity] (%): a point at the top, round at the bottom; its size sets its scale. */
@Composable
fun HumidityDrop(humidity: Int, progress: () -> Float, modifier: Modifier) {
    val water = LocalUi.current.cs.tertiary
    Canvas(modifier) {
        val w = size.width; val h = size.height; val r = w / 2
        val drop = Path().apply {
            moveTo(w / 2, 0f)
            cubicTo(w * 0.62f, h * 0.22f, w, h * 0.42f, w, h - r)
            arcTo(Rect(0f, h - w, w, h), 0f, 180f, false)
            cubicTo(0f, h * 0.42f, w * 0.38f, h * 0.22f, w / 2, 0f)
            close()
        }
        val level = h * (1 - humidity / 100f * progress())
        drawPath(drop, water.copy(alpha = 0.18f))
        clipRect(top = level) { drawPath(drop, water) }
        drawPath(drop, water, style = Stroke(1.5.dp.toPx() * w / 40.dp.toPx()))
    }
}

/** The UV index on its five coloured bands, a marker at today's value now. */
@Composable
internal fun UvCard(uv: Double, peak: Double, modifier: Modifier, onClick: () -> Unit) = GlanceCard("clear_day", str(R.string.uv_index), modifier, onClick) { g ->
    // (the level word goes down to the line under the arc when the two won't fit across even shrunk: "8 Very Hi…")
    val full = "${uvShown(uv)} ${uvLevel(uv).label}"
    val fits = textWidth(listOf(full), VALUE_MIN, LocalUi.current.extrabold) <= halfCardText()
    Value(if (fits) full else "${uvShown(uv)}")
    UvArc(uv, g.progress, Modifier.fillMaxWidth().padding(top = 10.dp).height(48.dp))
    val peakNote = str(R.string.today_s_peak_x_x, uvShown(peak), uvLevel(peak).label)
    Note(if (fits) peakNote else "${uvLevel(uv).label} · $peakNote")
}

/** About how wide a half-width card's text can be (the grid's sides and gap, and the card's own padding, taken off the page's width). */
@Composable
private fun halfCardText() = with(androidx.compose.ui.platform.LocalDensity.current) {
    val page = minOf(androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toDp(), COMFORTABLE_WIDTH.dp)
    (page - 52.dp) / 2 - 32.dp
}

/** The UV index on WHO's five coloured bands along a half circle, a marker at [uv]; its height sets its scale. */
@Composable
fun UvArc(uv: Double, progress: () -> Float, modifier: Modifier, hole: Color = LocalUi.current.cs.surfaceContainerHighest) {
    val marker = LocalUi.current.cs.onSurface
    Canvas(modifier) {
        val stroke = 8.dp.toPx() * size.height / 48.dp.toPx(); val r = minOf(size.width / 2, size.height) - stroke
        val box = Rect(center = Offset(center.x, size.height - stroke / 2), radius = r) // a half circle standing on the bottom edge
        // the bands by WHO's grades, as the index is graded (UV_EDGES), along a half circle, with hairline gaps
        val edges = UV_EDGES
        for (i in 0 until 5) {
            val a = 180f + 180f * (edges[i] / 12.5).toFloat(); val b = 180f + 180f * (edges[i + 1] / 12.5).toFloat()
            drawArc(UV_COLORS[i], a + 1.5f, b - a - 3f, false, box.topLeft, box.size, style = Stroke(stroke, cap = StrokeCap.Butt))
        }
        val t = Math.toRadians(180.0 + 180.0 * (uv.coerceAtMost(12.5) / 12.5) * progress())
        val at = Offset(box.center.x + r * cos(t).toFloat(), box.center.y + r * sin(t).toFloat())
        drawCircle(hole, stroke * 0.9f, at); drawCircle(marker, stroke * 0.55f, at)
    }
}

/**
 * The sun's day as an arc over the horizon: where it is now, the part of the day gone solid, the rest dashed. After dark
 * the arc is the night, sunset to sunrise, with tonight's moon (in its phase) where the night is.
 */
@Composable
internal fun SunCard(f: Forecast, ti: Int, now: Long, h24: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val today = f.days[ti]; val next = f.days.getOrNull(ti + 1)
    val sunNext = listOfNotNull(today.sunrise.takeIf { it > now }?.let { str(R.string.sunrise) to it }, today.sunset.takeIf { it > now }?.let { str(R.string.sunset) to it },
        next?.sunrise?.let { str(R.string.sunrise) to it }).firstOrNull { it.second > 0 }
    GlanceCard("wb_twilight", sunNext?.first ?: str(R.string.daylight), modifier, onClick) { g ->
        Value(sunNext?.let { clock(it.second, f.zone, h24) } ?: duration(today.daylight))
        SunArc(f, ti, now, h24, g.progress, Modifier.fillMaxWidth().padding(top = 8.dp).height(80.dp))
    }
}

/**
 * The sun's day as an arc over the horizon at [at] (unix seconds): where it is, the part of the day gone solid, the rest
 * dashed. After dark the arc is the night, sunset to sunrise, with the moon (in its phase) where the night is. Under it,
 * the day's (or the night's) ends and length. Its height sets the sun's and moon's size; [at] moved, it moves with it
 * (the Sun page scrubs it).
 */
@Composable
fun SunArc(f: Forecast, ti: Int, at: Long, h24: Boolean, progress: () -> Float, modifier: Modifier) {
    val ui = LocalUi.current
    val today = f.days[ti]
    val dayAt = sunProgress(at, today.sunrise, today.sunset)
    // after dark the arc is the night's, sunset to sunrise, and the moon travels along it, in its phase
    val night = if (dayAt == null) nightSpan(at, f.days, ti) else null
    val nightAt = night?.let { (a, b) -> (at - a).toFloat() / (b - a) }
    val turn = moon(at).symbolTurn
    val moonLit = if (ui.isDark) ui.cs.onSurface else ui.cs.inverseOnSurface
    val moonDark = if (ui.isDark) ui.cs.surfaceContainerLow else ui.cs.inverseSurface
    val line = ui.cs.outlineVariant; val path = ui.cs.onSurfaceVariant
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            // (the sun and moon a size for the arc: about a seventh of its height)
            val k = size.height / 64.dp.toPx()
            val body = (size.height * 0.15f).coerceAtLeast(9.dp.toPx())
            val horizon = size.height - 6.dp.toPx() * k
            val l = size.width * 0.08f; val rgt = size.width * 0.92f; val top = body * 1.8f
            drawLine(line, Offset(0f, horizon), Offset(size.width, horizon), 1.5.dp.toPx() * k)
            // a half sine from sunrise (left) to sunset (right)
            fun point(t: Float) = Offset(l + (rgt - l) * t, horizon - (horizon - top) * sin(Math.PI * t).toFloat())
            val arc = Path().apply { moveTo(l, horizon); for (i in 1..48) point(i / 48f).let { lineTo(it.x, it.y) } }
            drawPath(arc, path.copy(alpha = 0.45f), style = Stroke(2.dp.toPx() * k, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx() * k, 6.dp.toPx() * k))))
            if (dayAt != null) {
                val t = dayAt * progress()
                val gone = Path().apply { moveTo(l, horizon); for (i in 1..48) { val s = t * i / 48; point(s).let { lineTo(it.x, it.y) } } }
                drawPath(gone, SUN, style = Stroke(3.dp.toPx() * k, cap = StrokeCap.Round))
                val sun = point(t)
                drawCircle(SUN.copy(alpha = 0.25f), body * 1.75f, sun); drawCircle(SUN, body, sun)
            }
            if (nightAt != null) {
                val t = nightAt * progress()
                val gone = Path().apply { moveTo(l, horizon); for (i in 1..48) { val s = t * i / 48; point(s).let { lineTo(it.x, it.y) } } }
                drawPath(gone, moonLit.copy(alpha = 0.7f), style = Stroke(3.dp.toPx() * k, cap = StrokeCap.Round))
                val at2 = point(t)
                drawCircle(moonLit.copy(alpha = 0.18f), body * 1.7f, at2)
                drawMoon(at2, body * 1.1f, turn, moonLit, moonDark)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            val center = androidx.compose.ui.text.style.TextAlign.Center
            if (night != null) {
                // the night's ends: the sunset it began with, the sunrise it ends at
                // (the arrows said as sunset and sunrise: TalkBack read "downwards arrow")
                Txt("↓ " + clock(night.first, f.zone, h24), 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.said(str(R.string.sunset_at_x, clock(night.first, f.zone, h24))), maxLines = 1)
                Txt(str(R.string.night_x, duration((night.second - night.first).toDouble())), 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 1, align = center)
                Txt("↑ " + clock(night.second, f.zone, h24), 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.said(str(R.string.sunrise_at_x, clock(night.second, f.zone, h24))), maxLines = 1)
            } else {
                if (today.sunrise > 0) Txt("↑ " + clock(today.sunrise, f.zone, h24), 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.said(str(R.string.sunrise_at_x, clock(today.sunrise, f.zone, h24))), maxLines = 1)
                Txt(str(R.string.daylight_x, duration(today.daylight)), 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 1, align = center)
                if (today.sunset > 0) Txt("↓ " + clock(today.sunset, f.zone, h24), 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.said(str(R.string.sunset_at_x, clock(today.sunset, f.zone, h24))), maxLines = 1)
            }
        }
    }
}

/** Pressure on a dial from a deep low to a strong high, which way it's heading in the middle. */
@Composable
internal fun PressureCard(c: Current, u: Units, trend: Trend, modifier: Modifier, onClick: () -> Unit) = GlanceCard(trend.symbol, str(R.string.pressure), modifier, onClick) { g ->
    Value(u.press(c.pressure))
    PressureDial(c.pressure, trend, g.progress, 72.dp, Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally))
    Note(trend.label)
}

/** Pressure on a dial [diameter] across, from a deep low to a strong high, which way it's heading in the middle. */
@Composable
fun PressureDial(hpa: Double, trend: Trend, progress: () -> Float, diameter: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val track = ui.cs.surfaceContainerLow; val fill = ui.cs.primary
    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 7.dp.toPx() * size.width / 72.dp.toPx(); val inset = stroke / 2
            val tl = Offset(inset, inset); val sz = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 135f, 270f, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(fill, 135f, 270f * pressureFraction(hpa) * progress(), false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Sym(trend.symbol, 24f * diameter.value / 72f, ui.cs.primary)
    }
}

/** Visibility as horizon lines going into the distance, more lit the farther you can see. */
@Composable
internal fun VisibilityCard(v: Double, u: Units, modifier: Modifier, onClick: () -> Unit) = GlanceCard("visibility", str(R.string.visibility), modifier, onClick) { g ->
    Value(u.dist(v))
    VisibilityLines(v, g.progress, Modifier.fillMaxWidth().padding(top = 10.dp).height(44.dp))
    Note(visibilityWord(v))
}

/** Visibility ([m]) as horizon lines going into the distance, more lit the farther you can see; its height sets its scale. */
@Composable
fun VisibilityLines(m: Double, progress: () -> Float, modifier: Modifier) {
    val ui = LocalUi.current
    val lit = ui.cs.secondary; val dim = ui.cs.outlineVariant.copy(alpha = 0.6f)
    val steps = visibilitySteps(m)
    Canvas(modifier) {
        val k = size.height / 44.dp.toPx()
        // nearest at the bottom and widest; each farther one shorter and higher
        for (i in 0 until 5) {
            val w = size.width * (1f - i * 0.16f); val y = size.height - 3.dp.toPx() * k - i * (size.height - 6.dp.toPx() * k) / 4
            val on = i < (steps * progress()).roundToInt()
            drawLine(if (on) lit else dim, Offset((size.width - w) / 2, y), Offset((size.width + w) / 2, y), (3.5f - i * 0.4f).dp.toPx() * k, StrokeCap.Round)
        }
    }
}

/** Tonight's moon as it looks, its name, how much is lit, and when it's next full. */
@Composable
internal fun MoonCard(now: Long, today: LocalDate, modifier: Modifier, onClick: () -> Unit) = GlanceCard("dark_mode", str(R.string.moon), modifier, onClick) { _ ->
    val m = moon(now)
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        MoonDisc(m.symbolTurn, 52.dp, dark = LocalUi.current.cs.surfaceContainerLow)
        Column(Modifier.padding(start = 12.dp)) {
            Txt(m.name, 16f, LocalUi.current.cs.onSurface, LocalUi.current.bold, maxLines = 2)
            Txt(str(R.string.x_lit, m.illumination), 13f, LocalUi.current.cs.onSurfaceVariant, LocalUi.current.regular)
        }
    }
    Note(if (m.age in 12.92..16.61) str(R.string.full_tonight) else str(R.string.full_moon_x, dayLabel(m.nextFull, today).let { if (m.nextFull <= today.plusDays(1)) com.jlees.miweather.ui.common.lower(it) else it }))
}

/** The air quality index on its six coloured bands, a marker at now. */
@Composable
internal fun AirCard(aqi: Int, us: Boolean, modifier: Modifier, onClick: () -> Unit) = GlanceCard("masks", str(R.string.air_quality), modifier, onClick) { g ->
    val level = if (us) usAqiLevel(aqi) else euAqiLevel(aqi)
    Value("$aqi")
    AqiBar(aqi, us, g.progress, Modifier.fillMaxWidth().padding(top = 12.dp).height(16.dp))
    Note(level.label + if (us) str(R.string.us_aqi) else str(R.string.european_aqi))
}

/** The air quality index on its six coloured bands, a marker at [aqi]; its height sets its scale. */
@Composable
fun AqiBar(aqi: Int, us: Boolean, progress: () -> Float, modifier: Modifier, hole: Color = LocalUi.current.cs.surfaceContainerHighest) {
    val marker = LocalUi.current.cs.onSurface
    Canvas(modifier) {
        val k = size.height / 16.dp.toPx()
        val h = 8.dp.toPx() * k; val y = size.height / 2; val gap = 2.dp.toPx() * k; val seg = (size.width - gap * 5) / 6
        for (i in 0 until 6) drawRoundRect(AQI_COLORS[i], Offset(i * (seg + gap), y - h / 2), Size(seg, h), CornerRadius(h / 2))
        val x = (size.width * aqiFraction(aqi, us) * progress()).coerceIn(8.dp.toPx() * k, size.width - 8.dp.toPx() * k)
        drawCircle(hole, 8.dp.toPx() * k, Offset(x, y)); drawCircle(marker, 5.dp.toPx() * k, Offset(x, y))
    }
}

/** The three strongest pollens as bars, coloured by how much they bother people. */
@Composable
internal fun PollenCard(pollen: Map<String, Double>, modifier: Modifier, onClick: () -> Unit) = GlanceCard("local_florist", str(R.string.pollen), modifier, onClick) { g ->
    val ui = LocalUi.current
    val top = pollen.map { (type, grains) -> type to pollenLevel(type, grains) }.sortedByDescending { it.second.step }.take(3)
    Value(top.first().second.label)
    // (the names' column as wide as the longest name shown, and a gap)
    val nameW = textWidth(top.map { pollenName(it.first) }, 12f, ui.semibold, atLeast = spWidth(64) - 8.dp) + 8.dp
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        top.forEach { (type, level) ->
            // (TalkBack: "Grass: High", the bar silent)
            Row(Modifier.said(str(R.string.label_x_value_x, pollenName(type), level.label)), verticalAlignment = Alignment.CenterVertically) {
                Txt(pollenName(type), 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.width(nameW), maxLines = 1)
                LevelBar(level.step, 4, POLLEN_COLORS[level.step.coerceIn(0, 4)], g.progress, Modifier.weight(1f).height(8.dp))
            }
        }
    }
}

/**
 * Best Time: for a walk, a run and a ride (each its symbol), the next day as a bar of 3-hour blocks, the best stretch
 * brightest, and when as a part of the day ("This afternoon"); the page has it hour by hour (the user's ask,
 * 2026-12-08: the hours and their times crowded the card, and longer words, translated, were cut off).
 */
@Composable
internal fun BestTimeCard(f: Forecast, now: Long, h24: Boolean, modifier: Modifier, onClick: () -> Unit) = GlanceCard("schedule", str(R.string.best_time), modifier, onClick) { g ->
    val ui = LocalUi.current
    val next = upcoming(f, now).take(24)
    val windows = Outing.entries.map { it to bestWindow(it, next, f.zone) }
    val words = windows.map { (_, w) -> w?.let { partOfDayLabel(it, now, f.zone) } ?: str(R.string.no_good_time) }
    // (three columns, so the bars line up: the symbols, the bars, and the words as wide as the longest takes, never cut,
    // however long the language makes them; TalkBack reads them a row at a time, "Walk: This afternoon", not column by column)
    val rowH = 26.dp
    Row(Modifier.padding(top = 10.dp).said(windows.indices.joinToString("; ") { str(R.string.label_x_value_x, windows[it].first.label, words[it]) }),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            windows.forEach { (o, _) -> Box(Modifier.height(rowH), contentAlignment = Alignment.Center) { Sym(o.symbol, 20f, ui.cs.onSurfaceVariant, label = o.label) } }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            windows.forEach { (o, w) -> Box(Modifier.height(rowH), contentAlignment = Alignment.Center) { OutingBar(o, next, f.zone, w, g.progress, Modifier.fillMaxWidth().height(10.dp), block = 3) } }
        }
        Column(Modifier.width(IntrinsicSize.Max).padding(start = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.End) {
            windows.forEachIndexed { i, (_, w) ->
                Box(Modifier.height(rowH), contentAlignment = Alignment.CenterEnd) {
                    Txt(words[i], 13f, if (w != null) ui.cs.onSurface else ui.cs.onSurfaceVariant, ui.bold, maxLines = 1)
                }
            }
        }
    }
}

/**
 * The [hours] for outing [o] as a bar: each good hour filled (fuller the better), the best stretch [best] in full, the
 * rest the track; [lit]: one hour picked, outlined. Its height sets its scale. [block]: hours a slot (the card's 3, the
 * page's 1), a slot as good as its best hour and in the best stretch if any of its hours is.
 */
@Composable
fun OutingBar(o: Outing, hours: List<Hour>, zone: java.time.ZoneId, best: BestWindow?, progress: () -> Float, modifier: Modifier, lit: Int? = null, block: Int = 1) {
    val ui = LocalUi.current
    val track = ui.cs.surfaceContainerLow; val fill = ui.cs.primary; val mark = ui.cs.onSurface
    val slots = remember(hours, o, block) {
        hours.chunked(block).map { hs -> hs.mapNotNull { outingScore(o, it, java.time.Instant.ofEpochSecond(it.time).atZone(zone).hour) }.maxOrNull() to hs }
    }
    Canvas(modifier) {
        if (slots.isEmpty()) return@Canvas
        val slot = size.width / slots.size; val gap = (if (block > 1) 3f else 1.5f).dp.toPx(); val r = CornerRadius(size.height / 3)
        val shown = (slots.size * progress()).toInt()
        slots.forEachIndexed { i, (s, hs) ->
            val x = i * slot
            val inBest = best != null && hs.any { it.time >= best.start && it.time < best.end }
            val color = when { i >= shown -> track; inBest -> fill; s != null && s >= GOOD_OUTING -> fill.copy(alpha = 0.18f + 0.3f * s / 100f); else -> track }
            drawRoundRect(color, Offset(x + gap / 2, 0f), Size(slot - gap, size.height), r)
            if (lit == i) drawRoundRect(mark, Offset(x + gap / 2, 0f), Size(slot - gap, size.height), r, style = Stroke(1.5.dp.toPx()))
        }
    }
}

/** Radar: the rain around the place now on a small map (it also gets the radar ready, so it opens at once); opens the radar. */
@Composable
internal fun RadarCard(vm: WeatherViewModel, p: Place, modifier: Modifier) = GlanceCard("radar", str(R.string.radar), modifier, { vm.open(Page.Radar, up = true) }) {
    com.jlees.miweather.radar.RadarGlance(vm, p, Modifier.padding(top = 12.dp))
}

/** Read by TalkBack as [words], in place of what's drawn inside (arrows, bars, columns read one by one). */
internal fun Modifier.said(words: String) = clearAndSetSemantics { contentDescription = words }
