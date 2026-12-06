// The home header's temperature, dressed for the weather (the user's asks, 2026-12-06):
// HeroTemperature: rain running down the digits and off them, snow settled on their tops, icicles and a glaze in ice and
// hard frost, fog swallowing its base, a storm's flash, sunlight on its tops, warmth and shimmer in great heat (TempLook, Rules.kt;
// the type itself never changes). Each effect sits on the digits' own outline, read once from the glyphs (DigitShape).
// They move while the header is open and on screen with animations on, fading as it folds; folded into the bar, nothing.
package com.jlees.miweather.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.TempLook
import kotlin.math.PI
import kotlin.math.sin

/**
 * The digits' outline, column by column ([step] px apart): where each column's ink starts ([top]) and ends ([bottom]),
 * -1 where it has none, and how [solid] it is between (1: a stroke all the way, as a drip can run down). Read once from
 * the number drawn into a mask exactly as it's drawn on screen (the glyphs' outline, getPathForRange, covered the whole
 * box with this variable font, and the snow and icicles ran along its edges: found 2026-12-06).
 */
private class DigitShape(val width: Int, val height: Int, val step: Int, val top: IntArray, val bottom: IntArray, val solid: FloatArray) {
    val inkTop = top.filter { it >= 0 }.minOrNull() ?: 0
    val inkBottom = bottom.maxOrNull()?.coerceAtLeast(0) ?: height
    val inkHeight get() = (inkBottom - inkTop).coerceAtLeast(1)
    // where each effect can sit, found once (they were searched for again every frame):
    /** Columns of solid strokes a drop can run down (a stroke from near the top to the base), spread across the number. */
    val runnable by lazy { solid.indices.filter { solid[it] > 0.85f && bottom[it] - top[it] > inkHeight * 0.5f } }
    /** Columns on the bottom edge (where the ink reaches the base, the edge carrying on either side) a drop can hang from. */
    val edges by lazy { bottom.indices.filter { c -> bottom[c] >= inkBottom - inkHeight * 0.04f && (c - 2 >= 0 && bottom[c - 2] >= bottom[c] - 2) && (c + 2 < bottom.size && bottom[c + 2] >= bottom[c] - 2) } }
    /** Places along the bottom edge at least [gap] columns apart: where drops hang without sitting on each other. */
    fun slots(gap: Int): IntArray = slotsFor.getOrPut(gap) { var last = -gap; edges.filter { c -> (c - last >= gap).also { far -> if (far) last = c } }.toIntArray() }
    private val slotsFor = HashMap<Int, IntArray>()
    /** Columns along the tops, where the sky's rain splashes. */
    val tops by lazy { top.indices.filter { top[it] >= 0 && top[it] <= inkTop + inkHeight * 0.12f } }

    companion object {
        fun of(layout: TextLayoutResult, density: androidx.compose.ui.unit.Density): DigitShape {
            val w = layout.size.width.coerceAtLeast(1); val h = layout.size.height.coerceAtLeast(1)
            val image = androidx.compose.ui.graphics.ImageBitmap(w, h, androidx.compose.ui.graphics.ImageBitmapConfig.Alpha8)
            androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(density, androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(image), Size(w.toFloat(), h.toFloat())) {
                drawText(layout, Color.Black)
            }
            val mask = image.asAndroidBitmap()
            // (rows as Android lays them out: padded to a multiple of 4 bytes, so a row is [stride] long, not [w]; read as
            // [w] they slid sideways a little more each row, and the snow, ice and drips landed off the digits)
            val stride = mask.rowBytes
            val px = ByteArray(stride * h); mask.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(px)); mask.recycle()
            val step = 2; val cols = w / step
            val top = IntArray(cols) { -1 }; val bottom = IntArray(cols) { -1 }; val solid = FloatArray(cols)
            for (c in 0 until cols) {
                val x = c * step; var filled = 0
                for (y in 0 until h) if ((px[y * stride + x].toInt() and 0xFF) > 96) { if (top[c] < 0) top[c] = y; bottom[c] = y; filled++ }
                if (top[c] >= 0) solid[c] = filled / (bottom[c] - top[c] + 1f)
            }
            return DigitShape(w, h, step, top, bottom, solid)
        }
    }
}

/**
 * The big temperature [text] at [sp] (scaled by Font Size), dressed as [look] says (null: plain); [moving] while the
 * header's open (until it's all but folded) and on screen; [shown] how open it is (1 open … 0 folded), the effects fading with it. Dressed, it
 * sits in the weather rather than over it (the user's ask, 2026-12-06): a soft shadow behind it, lit by the day's light
 * (warm sun on its tops, a clear night's cool light), wet and darker at the base in rain with the sky's rain splashing on
 * its tops and running and dripping off it, a few drops passing in front; snow drifting in front of it and settled on
 * it; fog swallowing its base; heat shimmering off it; frost on its edges.
 */
@Composable
fun HeroTemperature(text: String, sp: Float, look: TempLook?, moving: Boolean, shown: () -> Float, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = (sp * ui.fontScale).sp, fontFamily = ui.font, fontWeight = ui.extrabold, color = ui.cs.onSurface)
    val layout = remember(text, style) { measurer.measure(text, style, maxLines = 1) }
    val density = LocalDensity.current
    val shape = remember(layout, look?.any) { if (look?.any == true && text.isNotEmpty()) DigitShape.of(layout, density) else null }
    // (ticking only for a look with something that moves: a sunny day's, a clear night's, fog's and frost's are still,
    // and were drawn again every frame all the same)
    val animated = look != null && (look.drips > 0 || look.snow || look.warm || look.flash)
    // (60 a second where something falls, 30 where it only drifts: warmth's shimmer alone)
    val clock = rememberSeconds(moving && animated, if (look?.let { it.drips > 0 || it.snow || it.flash } == true) 60 else 30)
    val dark = ui.isDark
    val ink = ui.cs.onSurface
    // (one path for every drop, reset for each: nothing made anew a frame)
    val drop = remember { Path() }
    Box(modifier.size(with(density) { layout.size.width.toDp() }, with(density) { layout.size.height.toDp() }).semantics { contentDescription = text }) {
        // a glow round it only in fog (pale, as fog lights round things) and on a clear sunny day (warm): not in rain or
        // the rest (the user's choice, 2026-12-06). A blurred copy, on a layer reaching well past the number's box, so the
        // glow isn't cut off at its edges (Android 12 and up, as blurring a layer needs; older phones go without)
        val glow = when { look?.mist == true -> if (dark) Color(0xFFD6DEE6) else Color.White; look?.sunny == true -> Color(0xFFFFD98A); else -> null }
        if (glow != null && android.os.Build.VERSION.SDK_INT >= 31) {
            val unit = (shape?.inkHeight ?: layout.size.height).toFloat()
            val room = unit * 0.3f
            Canvas(Modifier.requiredSize(with(density) { (layout.size.width + 2 * room).toDp() }, with(density) { (layout.size.height + 2 * room).toDp() }).graphicsLayer {
                renderEffect = androidx.compose.ui.graphics.BlurEffect(unit * 0.07f, unit * 0.07f, androidx.compose.ui.graphics.TileMode.Decal)
                alpha = shown().coerceIn(0f, 1f)
            }) { translate(room, room) { drawText(layout, glow.copy(alpha = if (look?.mist == true) 0.55f else 0.4f)) } }
        }
        // (drawn apart, so light and glints fall only on what's already inked: SrcAtop)
        // (a buffer of its own only for rain's sheen, which needs one: every number kept one, effects or none)
        Canvas(Modifier.matchParentSize().graphicsLayer { compositingStrategy = if ((look?.drips ?: 0) > 0) androidx.compose.ui.graphics.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.CompositingStrategy.Auto }) {
            val l = look; val s = shape
            val a = shown().coerceIn(0f, 1f)
            if (l == null || s == null || a <= 0.01f) { drawText(layout); return@Canvas }
            val top = s.inkTop.toFloat(); val base = s.inkBottom.toFloat()
            // the number in the day's light: deepest at the base, as heat, frost, wet and fog sit low
            // (as strong as the header's open: folding, it eases back to the plain number the bar shows, where it used to
            // stay full and snap plain at the very end)
            fun lit(vararg stops: Pair<Float, Color>) = Brush.verticalGradient(*Array(stops.size) { stops[it].first to lerp(ink, stops[it].second, a) }, startY = top, endY = base)
            val brush = when {
                l.warm -> lit(0f to ink, 1f to lerp(ink, Color(0xFFFF8A3D), 0.72f))
                l.icy -> lit(0f to lerp(ink, Color.White, 0.25f), 1f to lerp(ink, Color(0xFF8FD3FF), 0.6f))
                l.mist -> lit(0f to ink, 0.55f to ink.copy(alpha = 0.9f), 1f to ink.copy(alpha = 0.35f))
                l.drips > 0 -> lit(0f to ink, 1f to lerp(ink, Color(0xFF7FA9D1), if (dark) 0.45f else 0.3f))
                l.sunny -> lit(0f to lerp(ink, Color(0xFFFFE2A8), if (dark) 0.35f else 0.25f), 0.6f to ink)
                l.night -> lit(0f to ink, 1f to lerp(ink, Color(0xFFB9CCFF), 0.3f))
                l.snow -> lit(0f to lerp(ink, Color.White, 0.2f), 1f to ink)
                else -> null
            }
            if (brush != null) drawText(layout, brush) else drawText(layout)
            // a wet sheen along its tops in rain
            if (l.drips > 0) drawRect(lit(0f to Color.White.copy(alpha = 0.22f * a), 0.12f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop)
        }
        // what's settled on it and hangs off it, still: drawn once, not with every frame of what moves over it
        if (look != null && (look.icicles || look.snow)) Canvas(Modifier.matchParentSize()) {
            val s = shape ?: return@Canvas
            val a = shown().coerceIn(0f, 1f)
            if (a <= 0.01f) return@Canvas
            val unit = s.inkHeight.toFloat()
            if (look.icicles) { icicles(s, unit, a); frost(s, unit, a) }
            if (look.snow) snowCap(s, unit, dark, a)
        }
        // what falls from it and drifts past it, unclipped (the layer above keeps to the number's box, and cut falling
        // drops off square)
        // (on a layer of its own, so its frames redraw only it: sharing the number's, the still canvas above and its icicles
        // and snow were drawn again every frame)
        if (animated) Canvas(Modifier.matchParentSize().graphicsLayer()) {
            val l = look; val s = shape ?: return@Canvas
            val a = shown().coerceIn(0f, 1f)
            if (a <= 0.01f) return@Canvas
            val t = clock(); val unit = s.inkHeight.toFloat()
            // a storm's flash over the number (here, so the lit number isn't drawn again offscreen every frame for it)
            if (l.flash && moving) stormFlash().takeIf { it > 0f }?.let { k -> drawText(layout, Color.White.copy(alpha = 0.8f * k * a)) }
            val top = s.inkTop.toFloat(); val base = s.inkBottom.toFloat()
            if (l.warm) shimmer(s, unit, t, moving, a)
            if (l.drips > 0) {
                val r = unit * (if (l.small) 0.024f else 0.032f)
                splashes(s, unit, t, moving, a, r)
                runners(drop, s, unit, if (l.small) 1 else 2, t, moving, a, r)
                drippers(drop, s, unit, l.drips, t, moving, a, r)
                streaks(unit, top, base, t, moving, a, l.drips)
            }
            if (l.snow) flakes(unit, top, base, t, moving, a)
        }
    }
}

/** Snow settled along the digits' tops where they're flat enough to hold it: a soft, lumpy cap with a faint shadow. */
private fun DrawScope.snowCap(s: DigitShape, unit: Float, dark: Boolean, a: Float) {
    val snow = if (dark) Color.White else Color(0xFFFBFDFF)
    val shade = Color(0xFF476A8C).copy(alpha = 0.28f * a)
    val n = s.top.size; var c = 0
    while (c < n) {
        // a run of columns whose tops are level (a few px between neighbours)
        if (s.top[c] < 0) { c++; continue }
        var e = c
        while (e + 1 < n && s.top[e + 1] >= 0 && kotlin.math.abs(s.top[e + 1] - s.top[e]) <= maxOf(2, (unit * 0.025f).toInt())) e++
        if ((e - c + 1) * s.step >= unit * 0.12f) {
            fun x(i: Int) = (i * s.step).toFloat()
            // (thickest in the middle of a run, thinning to its ends, with a gentle lumpiness across it)
            fun thick(i: Int) = unit * (0.05f + 0.012f * sin(i * s.step / (unit * 0.09f))) * (1f - 0.75f * (kotlin.math.abs((i - c) - (e - c) / 2f) / ((e - c) / 2f + 1)).let { it * it * it })
            val cap = Path().apply {
                moveTo(x(c), s.top[c] + 1f)
                for (i in c..e) lineTo(x(i), s.top[i] - thick(i))
                for (i in e downTo c) lineTo(x(i), s.top[i] + 1.5f)
                close()
            }
            translate(0f, unit * 0.012f) { drawPath(cap, shade) }
            drawPath(cap, snow.copy(alpha = 0.96f * a))
        }
        c = e + 1
    }
}

/** Thin icicles hanging from the digits' bottom edges (where the ink reaches the baseline), longer and shorter by turns. */
private fun DrawScope.icicles(s: DigitShape, unit: Float, a: Float) {
    val ice = Color(0xFFD9F2FF); val edge = Color(0xFF8FC9EE)
    val gap = unit * 0.07f; var lastX = -1e9f
    val rnd = java.util.Random(11)
    for (c in s.bottom.indices) {
        val b = s.bottom[c]; if (b < 0 || b < s.inkBottom - unit * 0.05f) continue
        val x = (c * s.step).toFloat(); if (x - lastX < gap) continue
        // (only where the edge carries on either side: not off the very tip of a curve)
        val both = (c - 2 >= 0 && s.bottom[c - 2] >= b - 2) && (c + 2 < s.bottom.size && s.bottom[c + 2] >= b - 2)
        if (!both) continue
        lastX = x
        val len = unit * (0.07f + 0.13f * rnd.nextFloat()); val w = unit * (0.028f + 0.014f * rnd.nextFloat())
        val p = Path().apply { moveTo(x - w / 2, b.toFloat()); lineTo(x + w / 2, b.toFloat()); lineTo(x + w * 0.1f, b + len); lineTo(x - w * 0.1f, b + len * 0.96f); close() }
        drawPath(p, ice.copy(alpha = 0.92f * a))
        drawLine(edge.copy(alpha = 0.6f * a), Offset(x - w * 0.3f, b.toFloat()), Offset(x, b + len * 0.9f), 1f)
    }
}

/** Frost along the digits' edges in hard cold: fine white specks where the ink starts and ends. */
private fun DrawScope.frost(s: DigitShape, unit: Float, a: Float) {
    val rnd = java.util.Random(5)
    for (c in s.top.indices step 3) {
        if (s.top[c] < 0) continue
        val x = (c * s.step).toFloat()
        if (rnd.nextFloat() < 0.5f) drawCircle(Color.White.copy(alpha = 0.75f * a), unit * (0.006f + 0.006f * rnd.nextFloat()), Offset(x, s.top[c] + unit * 0.01f))
        if (rnd.nextFloat() < 0.3f) drawCircle(Color.White.copy(alpha = 0.6f * a), unit * 0.006f, Offset(x, s.bottom[c] - unit * 0.01f))
    }
}

/** Heat shimmering up off the digits' tops: faint wavering lines rising and fading. */
private fun DrawScope.shimmer(s: DigitShape, unit: Float, t: Float, moving: Boolean, a: Float) {
    if (!moving) return
    val tops = s.tops
    for (i in 0 until 4) {
        // (rising off the digits' own tops, spread along them: at fixed places across the box, some rose from empty air beside the number)
        val x0 = if (tops.isEmpty()) size.width * (0.15f + 0.23f * i) else (tops[(tops.size * (i + 0.5f) / 4).toInt()] * s.step).toFloat()
        val p = ((t * 0.35f) + i * 0.27f) % 1f
        // (easing in as it leaves the number and out as it rises: it used to appear at full strength)
        val strength = 0.26f * sin(p * PI).toFloat() * a
        val y0 = s.inkTop - unit * 0.05f - unit * 0.35f * p
        var x = x0; var y = y0
        for (k in 0 until 6) {
            val nx = x0 + sin((t * 2.2f + k * 0.9f + i) * 1.0).toFloat() * unit * 0.025f; val ny = y - unit * 0.035f
            drawLine(Color(0xFFFFE0C2).copy(alpha = strength), Offset(x, y), Offset(nx, ny), unit * 0.008f, StrokeCap.Round)
            x = nx; y = ny
        }
    }
}

/**
 * A teardrop of water at [x], [y] (its round bottom's middle), radius [r]: pointed at the top, round at the bottom, light
 * from the upper left (a bright glint, a darker rim); [stretch] above 1 draws its point out, as a drop pulling away.
 */
private fun DrawScope.teardrop(p: Path, x: Float, y: Float, r: Float, alpha: Float, stretch: Float = 1f) {
    if (r <= 0.3f || alpha <= 0.01f) return
    // (drawn as a drop of radius 1 at the origin, the canvas moved and scaled to it: one gradient for every drop, where a
    // new one was made for each drop every frame)
    withTransform({ translate(x, y); scale(r, r, Offset.Zero) }) {
        val tip = 2.3f * stretch
        p.reset()
        p.moveTo(0f, -tip)
        p.cubicTo(0.15f, -tip * 0.6f, 1f, -0.75f, 1f, 0f)
        p.cubicTo(1f, 0.56f, 0.56f, 1f, 0f, 1f)
        p.cubicTo(-0.56f, 1f, -1f, 0.56f, -1f, 0f)
        p.cubicTo(-1f, -0.75f, -0.15f, -tip * 0.6f, 0f, -tip)
        p.close()
        drawPath(p, DROP_LIGHT, alpha = alpha)
        drawPath(p, DROP_RIM, alpha = 0.35f * alpha, style = androidx.compose.ui.graphics.drawscope.Stroke(maxOf(1f, r * 0.12f) / r))
        drawOval(Color.White, Offset(-0.55f, -0.55f), Size(0.42f, 0.6f), alpha = 0.9f * alpha)
    }
}

private val DROP_WATER = Color(0xFFB5DCFF)
private val DROP_RIM = Color(0xFF2E5C86)
/** A drop's light, from the upper left, for a drop of radius 1 at the origin ([teardrop]). */
private val DROP_LIGHT = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.95f), DROP_WATER.copy(alpha = 0.8f), DROP_WATER.copy(alpha = 0.55f)), Offset(-1f, -2.3f), Offset(1f, 1f))

/** A well-mixed number from two (a drop's slot and its turn), never negative: each turn of each drop its own place and pace. */
private fun mix(a: Int, b: Int): Int {
    var h = a * 0x27d4eb2d xor (b * 0x165667b1)
    h = h xor (h ushr 15); h *= -0x7a143595; h = h xor (h ushr 13)
    return h and 0x7fffffff
}

/**
 * Where drop [i] is in its own rhythm at [t]: its turn (a new place each time) plus how far through it (0 … 1), so the
 * whole number is the turn and the fraction the phase; NaN while it rests between turns (no pair made a drop a frame). Each drop keeps its own pace and rests a different while each turn, so none repeats in
 * step with another (heavy rain read as a pattern going round: the user's report, 2026-12-06).
 */
private fun dropTurn(i: Int, t: Float, base: Float): Float {
    val period = base * (0.8f + 0.5f * (mix(i, 7) % 1000) / 1000f)
    val x = t / period + (mix(i, 3) % 1000) / 1000f
    val turn = x.toInt(); val p = x - turn
    val busy = 0.6f + 0.4f * (mix(i, turn) % 1000) / 1000f // the rest of the turn it waits
    return if (p < busy) turn + minOf(p / busy, 0.999f) else Float.NaN
}

/**
 * Drops running down the digits' strokes as teardrops (no trail: it looked wrong on some digits), gathering into the
 * edge at the bottom. Held part way when not [moving].
 */
private fun DrawScope.runners(p: Path, s: DigitShape, unit: Float, n: Int, t: Float, moving: Boolean, a: Float, r: Float) {
    val cols = s.runnable; if (cols.isEmpty()) return
    for (i in 0 until n) {
        // (a new stroke each turn; still, each where it was put)
        val v = if (moving) dropTurn(100 + i, t, 4.4f) else i + 0.45f
        if (v.isNaN()) continue
        val turn = v.toInt(); val phase = v - turn
        val c = cols[mix(100 + i, turn) % cols.size]
        val x = (c * s.step).toFloat(); val from = s.top[c] + unit * 0.12f; val to = s.bottom[c] - r
        // easing in as it gathers, sliding, slowing into the edge
        val k = phase * phase * (3 - 2 * phase)
        val y = from + (to - from) * k
        val fade = minOf(1f, phase * 6f, (1f - phase) * 8f) * a
        teardrop(p, x, y, r, fade)
    }
}

/**
 * Drops gathering on the digits' bottom edges (where the ink reaches the base): swelling, pulling away on a thin neck,
 * then breaking off and falling, fading. Held swelling when not [moving].
 */
private fun DrawScope.drippers(p: Path, s: DigitShape, unit: Float, n: Int, t: Float, moving: Boolean, a: Float, r: Float) {
    // places a drop's width and a half apart, each drop keeping to its own share of them (every [live]th), so no two
    // hang on top of each other (heavy rain piled five drops on one spot); as many drops as there are places for
    val slots = s.slots(maxOf(1, (r * 3f / s.step).toInt())); if (slots.isEmpty()) return
    val live = minOf(n, slots.size)
    for (i in 0 until live) {
        // (a new place of its own each turn, at its own pace with its own rests; still, spread along the edge)
        val v = if (moving) dropTurn(i, t, 3.9f) else i + 0.35f
        if (v.isNaN()) continue
        val turn = v.toInt(); val phase = v - turn
        val c = if (moving) slots[i + live * (mix(i, turn) % ((slots.size - 1 - i) / live + 1))] else slots[(slots.size * (i + 0.5f) / live).toInt().coerceIn(0, slots.size - 1)]
        val x = (c * s.step).toFloat(); val b = s.bottom[c].toFloat()
        when {
            phase < 0.6f -> { // swelling, hanging from the edge (its point at the edge)
                val g = phase / 0.6f; val rr = r * (0.35f + 0.65f * g)
                teardrop(p, x, b + rr * 1.3f, rr, a)
            }
            phase < 0.7f -> { // pulling away: the drop sinks on a thinning neck
                val g = (phase - 0.6f) / 0.1f
                val y = b + r * (1.3f + 1.6f * g)
                drawLine(Color(0xFFB5DCFF).copy(alpha = 0.5f * (1 - g) * a), Offset(x, b), Offset(x, y - r), r * 0.25f * (1 - g) + 0.5f, StrokeCap.Round)
                teardrop(p, x, y, r, a, stretch = 1f + 0.5f * g)
            }
            else -> { // falling, faster and faster, fading
                val g = (phase - 0.7f) / 0.3f
                teardrop(p, x, b + r * 2.9f + unit * 0.35f * g * g, r * 0.95f, (1f - g) * a)
            }
        }
    }
}

/** The sky's rain splashing on the digits' tops: now and then, a tiny crown of spray at a top edge. */
private fun DrawScope.splashes(s: DigitShape, unit: Float, t: Float, moving: Boolean, a: Float, r: Float) {
    if (!moving) return
    val tops = s.tops; if (tops.isEmpty()) return
    for (i in 0 until 4) {
        val period = 1.3f + i * 0.37f
        val cycle = ((t / period) + i * 0.23f).toInt(); val phase = ((t / period) + i * 0.23f) % 1f
        if (phase > 0.22f) continue
        // (a new spot each time it splashes)
        val c = tops[((cycle * 7919 + i * 104729) % tops.size + tops.size) % tops.size]
        val x = (c * s.step).toFloat(); val y = s.top[c].toFloat()
        val g = phase / 0.22f; val fade = (1f - g) * a
        for (k in -1..1) {
            val dx = k * r * 1.6f * g; val dy = -r * 2.2f * g * (1.2f - g) - r * 0.2f
            drawCircle(Color(0xFFDDF0FF).copy(alpha = 0.85f * fade), r * 0.22f, Offset(x + dx, y + dy))
        }
        drawLine(Color(0xFFDDF0FF).copy(alpha = 0.5f * fade), Offset(x - r * 1.2f * g, y), Offset(x + r * 1.2f * g, y), r * 0.18f, StrokeCap.Round)
    }
}

/** A few of the sky's raindrops passing in front of the number (its slant, its speed): the number's in the rain. */
private fun DrawScope.streaks(unit: Float, top: Float, base: Float, t: Float, moving: Boolean, a: Float, heavy: Int) {
    if (!moving) return
    val n = 3 + heavy
    val len = unit * 0.16f; val span = (base - top) + unit * 0.6f
    for (i in 0 until n) {
        val speed = 0.55f + 0.09f * (i % 4)
        val y = top - unit * 0.3f + ((t * speed + i * 0.37f) % 1f) * span
        val x = size.width * ((i * 0.618f) % 1f)
        drawLine(Color(0xFFCFE6FF).copy(alpha = 0.35f * a), Offset(x, y), Offset(x - len * 0.18f, y + len), unit * 0.006f + 1f, StrokeCap.Round)
    }
}

/** Snow drifting down in front of the number, as the sky's does behind it. */
private fun DrawScope.flakes(unit: Float, top: Float, base: Float, t: Float, moving: Boolean, a: Float) {
    val span = (base - top) + unit * 0.5f
    for (i in 0 until 9) {
        val speed = 0.07f + 0.02f * (i % 3)
        val y = top - unit * 0.25f + (((if (moving) t else 0f) * speed + i * 0.31f) % 1f) * span
        val x = size.width * ((i * 0.618f) % 1f) + sin(((if (moving) t else 0f) * 0.22f + i) * 1.0).toFloat() * unit * 0.05f // (a slow sway)
        drawCircle(Color.White.copy(alpha = 0.85f * a), unit * (0.012f + 0.006f * (i % 3)), Offset(x, y))
    }
}
