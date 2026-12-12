// What the radar page can show over its map: rain and snow (smooth/, RadarLoad.kt), or a forecast layer drawn here from a
// grid of points over the map, NOAA GFS sampled there (GfsGrids): the wind as streaks moving with it over the plain map
// (no colours, no numbers: the user's choice, 2026-12-04); temperature as colour (the Colors pack) with its numbers,
// spaced out; pressure as lines of equal pressure, colour-coded low (red) to high (blue) over a soft wash of the same,
// with its highs and lows (the user's asks, 2026-12-04/05).
package com.jlees.miweather.radar

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jlees.miweather.weather.Grid
import com.jlees.miweather.weather.Units
import kotlin.math.pow

enum class RadarLayer(@androidx.annotation.StringRes private val labelId: Int, val icon: String, val forecast: Boolean = false, val radar: Boolean = false) {
    RAIN(R.string.rain, "rainy", radar = true), SNOW(R.string.snow, "weather_snowy", radar = true),
    WIND(R.string.wind, "air", true), TEMPERATURE(R.string.temperature, "thermostat", true), PRESSURE(R.string.pressure, "compress", true);
    val label: String get() = str(labelId)
}

/** A grid and the part of the world it was made for. */
class GridHere(val grid: Grid, val area: Area)

/**
 * The forecast at one moment, anywhere between two of its hours: each grid point's temperature (°C) and wind as its
 * motion on screen (km/h east and south), NaN where unknown. Wind is blended as motion, not as speed and direction, so
 * a wind turning from north-west to north-east swings through north rather than spinning round through south.
 */
class Moment(val temp: FloatArray, val u: FloatArray, val v: FloatArray, val value: FloatArray = FloatArray(temp.size) { Float.NaN })

/** [g] at [f] of the way from hour [ha] to hour [hb] (indices into its hours). */
fun momentOf(g: Grid, ha: Int, hb: Int, f: Float): Moment {
    val n = g.rows * g.cols
    val temp = FloatArray(n); val u = FloatArray(n); val v = FloatArray(n); val value = FloatArray(n)
    fun mix(a: Double?, b: Double?): Float = when { a == null -> b?.toFloat() ?: Float.NaN; b == null -> a.toFloat(); else -> (a + (b - a) * f).toFloat() }
    for (i in 0 until n) {
        temp[i] = mix(g.temp.getOrNull(i)?.getOrNull(ha), g.temp.getOrNull(i)?.getOrNull(hb))
        value[i] = mix(g.value.getOrNull(i)?.getOrNull(ha), g.value.getOrNull(i)?.getOrNull(hb))
        u[i] = mix(g.u.getOrNull(i)?.getOrNull(ha), g.u.getOrNull(i)?.getOrNull(hb))
        v[i] = mix(g.v.getOrNull(i)?.getOrNull(ha), g.v.getOrNull(i)?.getOrNull(hb))
    }
    return Moment(temp, u, v, value)
}

/**
 * A forecast layer at the moment [m]: a smooth wash of colour between the grid's points (temperature, pressure), with each
 * point's temperature on top, pressure's isobars, or still (animations off) the wind's arrows. [picture] is the wash
 * ([washFor]); the wind has none.
 */
internal fun DrawScope.forecastLayer(
    g: GridHere, layer: RadarLayer, m: Moment, picture: ImageBitmap?, cx: Double, cy: Double, zoom: Float, tilePx: Float,
    u: Units, text: TextMeasurer, font: FontFamily, alpha: Float = 1f, arrows: Boolean = true,
    wash: Boolean = true, marks: Boolean = true,
    /** The marks' colour: white over a wash or a dark map; [windInk] over the plain map. */
    ink: Color = Color.White,
) {
    if (alpha <= 0f) return
    val world = tilePx * 2.0.pow(zoom.toDouble())
    fun sx(x: Double) = ((x - cx) * world + size.width / 2).toFloat()
    fun sy(y: Double) = ((y - cy) * world + size.height / 2).toFloat()
    val a = g.area; val rows = g.grid.rows; val cols = g.grid.cols
    // the wash: each picture pixel is a point, so it reaches half a step past the outer points
    if (wash && picture != null) {
        val cw = (sx(a.right) - sx(a.left)) / (cols - 1); val ch = (sy(a.bottom) - sy(a.top)) / (rows - 1)
        drawImage(
            picture, srcSize = IntSize(cols, rows),
            // (floored, not truncated: off the left or top edge, truncating moved it a pixel against the numbers as it panned)
            dstOffset = IntOffset(kotlin.math.floor(sx(a.left) - cw / 2).toInt(), kotlin.math.floor(sy(a.top) - ch / 2).toInt()),
            dstSize = IntSize((cw * cols).toInt(), (ch * rows).toInt()),
            alpha = alpha, filterQuality = FilterQuality.Low,
        )
    }
    if (!marks) return
    // (a halo of the opposite shade, so the numbers read over anything)
    val haloInk = if (ink.luminance() > 0.5f) Color.Black else Color.White
    // (measured at full strength and drawn at its share, halo included: a style with the fading alpha in it missed the
    // measure cache every frame of a fade, and drawText's alpha alone left the halo at full strength)
    val fullStyle = TextStyle(fontSize = 12.sp, color = ink, fontFamily = font, fontWeight = FontWeight.Bold, shadow = Shadow(haloInk.copy(alpha = 0.7f), blurRadius = 6f))
    val halo = Shadow(haloInk.copy(alpha = 0.7f * alpha), blurRadius = 6f)
    if (layer == RadarLayer.PRESSURE) { drawIsobars(g, m, ::sx, ::sy, u, text, fullStyle, alpha, halo); return }
    // (a number or arrow every so many points, so they're never closer than about 56dp, however far out it's zoomed)
    val cell = kotlin.math.abs(sx(a.right) - sx(a.left)) / (cols - 1)
    val every = kotlin.math.ceil(56.dp.toPx() / cell.coerceAtLeast(1f)).toInt().coerceAtLeast(1)
    for (r in 0 until rows) for (c in 0 until cols) {
        if (r % every != 0 || c % every != 0) continue
        val i = r * cols + c
        val p = Offset(sx(a.left + (a.right - a.left) * c / (cols - 1)), sy(a.top + (a.bottom - a.top) * r / (rows - 1)))
        if (p.x < -40 || p.y < -40 || p.x > size.width + 40 || p.y > size.height + 40) continue
        when (layer) {
            RadarLayer.TEMPERATURE -> m.temp[i].takeIf { !it.isNaN() }?.let { v ->
                val t = text.measure(u.t(v.toDouble()), fullStyle)
                drawText(t, topLeft = Offset(p.x - t.size.width / 2, p.y - t.size.height / 2), alpha = alpha, shadow = halo)
            }
            RadarLayer.WIND -> {
                // the moving streaks show the way it blows; still (animations off), an arrow does; no numbers (the
                // user's choice, 2026-12-04)
                if (m.u[i].isNaN() || m.v[i].isNaN() || !arrows) continue
                val white = ink.copy(alpha = alpha)
                val len = 11.dp.toPx(); val head = 6.dp.toPx()
                // pointing where it blows
                rotate(Math.toDegrees(kotlin.math.atan2(m.u[i].toDouble(), -m.v[i].toDouble())).toFloat(), p) {
                    drawLine(white, Offset(p.x, p.y + len), Offset(p.x, p.y - len + head / 2), 2.5.dp.toPx(), StrokeCap.Round)
                    drawPath(Path().apply { moveTo(p.x, p.y - len - head / 2); lineTo(p.x - head * 0.75f, p.y - len + head); lineTo(p.x + head * 0.75f, p.y - len + head); close() }, white)
                }
            }
            else -> {}
        }
    }
}

/**
 * The wash for the moment [m] as a tiny picture, one pixel per grid point, enlarged smoothly when drawn: temperature and
 * pressure in their colour scales.
 */
fun washFor(m: Moment, layer: RadarLayer, rows: Int, cols: Int, palette: RadarPalette): ImageBitmap? {
    if (layer !in WASHED) return null
    val px = IntArray(rows * cols) { i ->
        val v = m.value[i]
        when (layer) {
            RadarLayer.TEMPERATURE -> m.temp[i].takeIf { !it.isNaN() }?.let { palette.temp.at(tempOnRamp(it.toDouble())) } ?: 0
            RadarLayer.PRESSURE -> if (v.isNaN()) 0 else pressureArgb(v)
            else -> 0
        }
    }
    return Bitmap.createBitmap(px, cols, rows, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** The layers drawn as colour (a wash): the wind is streaks over the plain map. */
val WASHED = setOf(RadarLayer.TEMPERATURE, RadarLayer.PRESSURE)

/** Pressure's colours, as weather maps draw them: low red, about normal (1013 hPa) grey, high blue. */
val PRESSURE_RAMP = Ramp(floatArrayOf(0f, 0.33f, 0.55f, 0.77f, 1f), intArrayOf(0xD32F2F, 0xFF8A65, 0xB0B0B4, 0x64B5F6, 0x1E63C4))

/** The pressures [PRESSURE_RAMP]'s ends stand for (hPa), for the key. */
const val PRESSURE_LOW = 980.0
const val PRESSURE_HIGH = 1040.0

/** Where a pressure (hPa) sits on [PRESSURE_RAMP]. */
fun pressureOnRamp(hpa: Double) = ((hpa - PRESSURE_LOW) / (PRESSURE_HIGH - PRESSURE_LOW)).toFloat().coerceIn(0f, 1f)

/** Pressure as a soft wash: none about normal, its colour growing toward the lows and highs (20 hPa off: its fullest). */
fun pressureArgb(hpa: Float): Int {
    val a = ((kotlin.math.abs(hpa - 1013f) / 20f).coerceIn(0f, 1f) * 110).toInt()
    return (a shl 24) or (PRESSURE_RAMP.at(pressureOnRamp(hpa.toDouble())) and 0xFFFFFF)
}

/**
 * The pressure layer: lines of equal pressure every 4 hPa (isobars, found between the grid's points: where each line
 * crosses each square of four), each in its pressure's colour, and the highs and lows marked H (blue) and L (red) with
 * their pressure, all at [alpha] (the labels measured in [style] at full strength, their halo [halo] at [alpha]); [sx], [sy]
 * place a world point on screen.
 */
internal fun DrawScope.drawIsobars(g: GridHere, m: Moment, sx: (Double) -> Float, sy: (Double) -> Float, u: Units, text: TextMeasurer, style: TextStyle, alpha: Float, halo: Shadow) {
    val a = g.area; val rows = g.grid.rows; val cols = g.grid.cols
    val v = m.value
    if (v.size < rows * cols || rows < 2 || cols < 2) return
    fun px(c: Float) = sx(a.left + (a.right - a.left) * c / (cols - 1))
    fun py(r: Float) = sy(a.top + (a.bottom - a.top) * r / (rows - 1))
    // the lines and the highs and lows worked out once a moment (it's drawn every frame), the lines kept as shapes on
    // the map itself, so a frame only moves and scales them
    val shapes = isobarShapes.getOrPut(g to m) {
        fun wx(c: Float) = ((a.left + (a.right - a.left) * c / (cols - 1)) * ISOBAR_UNITS).toFloat()
        fun wy(r: Float) = ((a.top + (a.bottom - a.top) * r / (rows - 1)) * ISOBAR_UNITS).toFloat()
        val levels = isobars(v, rows, cols, 4f).groupBy { it[4] }.map { (level, segs) ->
            Color(PRESSURE_RAMP.at(pressureOnRamp(level.toDouble()))) to Path().apply { for (s in segs) { moveTo(wx(s[0]), wy(s[1])); lineTo(wx(s[2]), wy(s[3])) } }
        }
        IsobarShapes(levels, extremes(v, rows, cols))
    }
    // each level's line in its colour (low red, high blue: PRESSURE_RAMP), opaque, so the pieces' round ends don't show
    val world = sx(1.0) - sx(0.0)
    val k = (world / ISOBAR_UNITS).toFloat()
    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6f * density / k, cap = StrokeCap.Round)
    withTransform({ translate(sx(0.0), sy(0.0)); scale(k, k, Offset.Zero) }) {
        for ((color, path) in shapes.levels) drawPath(path, color.copy(alpha = alpha), style = stroke)
    }
    // highs and lows: H in blue, L in red, their pressure under them
    for ((r, c, high) in shapes.marks) {
        val x = px(c.toFloat()); val y = py(r.toFloat())
        if (x < -40 || y < -40 || x > size.width + 40 || y > size.height + 40) continue
        val big = text.measure(if (high) "H" else "L", style.copy(fontSize = 24.sp, color = Color(if (high) 0xFF42A5F5 else 0xFFEF5350)))
        // (fading with the grid: H and L stayed at full strength, the old grid's and the new one's both showing)
        drawText(big, topLeft = Offset(x - big.size.width / 2, y - big.size.height / 2), alpha = alpha, shadow = halo)
        val t = text.measure(u.pressNumber(v[r * cols + c].toDouble()), style)
        drawText(t, topLeft = Offset(x - t.size.width / 2, y + big.size.height / 2), alpha = alpha, shadow = halo)
    }
}

/** The world's size in the pressure lines' kept shapes (world units × this: numbers big enough to stay sharp). */
private const val ISOBAR_UNITS = 1024.0

/** A moment's pressure lines (each level's colour and shape, in world units × [ISOBAR_UNITS]) and its highs and lows. */
private class IsobarShapes(val levels: List<Pair<Color, Path>>, val marks: List<Triple<Int, Int, Boolean>>)

/** The last few moments' pressure shapes (drawn on the main thread only; let go with the radar's memory, [forgetIsobars]). */
private val isobarShapes = object : LinkedHashMap<Pair<GridHere, Moment>, IsobarShapes>(8, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<GridHere, Moment>, IsobarShapes>?) = size > 6
}

/** The pressure shapes kept, let go (the radar's memory trimmed: the app gone to the background). */
internal fun forgetIsobars() = isobarShapes.clear()

/**
 * The lines of equal value every [step] through [v] ([rows] × [cols], NaN unknown), each piece within one square of four
 * points as x0, y0, x1, y1 in grid units (column, row), then its level: where the level crosses each side, found
 * between its two points.
 */
fun isobars(v: FloatArray, rows: Int, cols: Int, step: Float): List<FloatArray> {
    // (worked out on the main thread at each new moment while scrubbing: nothing made anew in the loops but the pieces
    // themselves; it made about 180,000 small arrays a step, found 2026-12-06)
    var lo = Float.POSITIVE_INFINITY; var hi = Float.NEGATIVE_INFINITY
    for (x in v) if (!x.isNaN()) { if (x < lo) lo = x; if (x > hi) hi = x }
    if (lo > hi) return emptyList()
    val out = ArrayList<FloatArray>()
    val p = FloatArray(4); val xs = FloatArray(4); val ys = FloatArray(4); val cross = FloatArray(8)
    var level = kotlin.math.ceil(lo / step) * step
    while (level <= hi) {
        for (r in 0 until rows - 1) for (c in 0 until cols - 1) {
            p[0] = v[r * cols + c]; p[1] = v[r * cols + c + 1]; p[2] = v[(r + 1) * cols + c + 1]; p[3] = v[(r + 1) * cols + c]
            if (p[0].isNaN() || p[1].isNaN() || p[2].isNaN() || p[3].isNaN()) continue
            // the corners (top left, top right, bottom right, bottom left) and where the level crosses each side between them
            xs[0] = c.toFloat(); xs[1] = c + 1f; xs[2] = c + 1f; xs[3] = c.toFloat(); ys[0] = r.toFloat(); ys[1] = r.toFloat(); ys[2] = r + 1f; ys[3] = r + 1f
            var n = 0
            for (e in 0 until 4) {
                val q = (e + 1) % 4
                if ((p[e] < level) != (p[q] < level)) {
                    val f = (level - p[e]) / (p[q] - p[e])
                    cross[n++] = xs[e] + (xs[q] - xs[e]) * f; cross[n++] = ys[e] + (ys[q] - ys[e]) * f
                }
            }
            // two crossings: one piece; four (a saddle): two, paired by the square's middle
            if (n == 4) out += floatArrayOf(cross[0], cross[1], cross[2], cross[3], level)
            else if (n == 8) {
                val mid = (p[0] + p[1] + p[2] + p[3]) / 4
                if ((mid < level) == (p[0] < level)) { out += floatArrayOf(cross[0], cross[1], cross[6], cross[7], level); out += floatArrayOf(cross[2], cross[3], cross[4], cross[5], level) }
                else { out += floatArrayOf(cross[0], cross[1], cross[2], cross[3], level); out += floatArrayOf(cross[4], cross[5], cross[6], cross[7], level) }
            }
        }
        level += step
    }
    return out
}

/** The highs and lows in [v] ([rows] × [cols]): points higher (or lower) than every other within 3 points, not at the edge. */
fun extremes(v: FloatArray, rows: Int, cols: Int, reach: Int = 3): List<Triple<Int, Int, Boolean>> {
    val out = ArrayList<Triple<Int, Int, Boolean>>()
    for (r in 1 until rows - 1) for (c in 1 until cols - 1) {
        val x = v[r * cols + c]; if (x.isNaN()) continue
        var high = true; var low = true
        for (dr in -reach..reach) for (dc in -reach..reach) {
            if (dr == 0 && dc == 0) continue
            val rr = r + dr; val cc = c + dc
            if (rr !in 0 until rows || cc !in 0 until cols) continue
            val y = v[rr * cols + cc]; if (y.isNaN()) continue
            if (y >= x) high = false; if (y <= x) low = false
        }
        if (high || low) out += Triple(r, c, high)
    }
    return out
}

/** The wind's streaks and arrows over the plain map: white on the dark map, near-black on the light one. */
fun windInk(dark: Boolean) = if (dark) Color.White else Color(0xFF2A2A2E)

/**
 * The wind, moving: several hundred trails drifting with it across the map, as weather apps' wind maps draw it. Each
 * lives a few seconds and is born again somewhere on screen; its trail is where it has just been, so it shows the
 * wind's path and speed at once. Positions are kept in world units, so they stay with the map as it's dragged; they
 * move at a speed the eye can follow, the same at every zoom (a light breeze still drifts, a gale streams). Only the
 * trails are redrawn each frame (their own Canvas, not the map's).
 */
class WindFlow(private val count: Int = 1000, private val rnd: java.util.Random = java.util.Random()) {
    private val trail = TRAIL // positions each trail remembers
    private val x = DoubleArray(count * trail); private val y = DoubleArray(count * trail)
    private val head = IntArray(count); private val filled = IntArray(count)
    private val age = FloatArray(count); private val life = FloatArray(count)
    private var seeded = false
    private var sinceRecord = 0f
    /** The wind on the grid at the moment showing, as screen motion (east and south, km/h). */
    private var u = FloatArray(0); private var v = FloatArray(0); private var grid: GridHere? = null
    // a trail's picture: a white line, see-through at its tail (left) to solid at its head (right), soft along its
    // sides (reused trail to trail, frame to frame)
    private val sprite: Bitmap by lazy {
        val rows = floatArrayOf(0f, 0.2f, 0.75f, 1f, 1f, 0.75f, 0.2f, 0f)
        Bitmap.createBitmap(IntArray(SPRITE_W * SPRITE_H) { k ->
            val a = (255 * rows[k / SPRITE_W] * (k % SPRITE_W) / (SPRITE_W - 1f)).toInt()
            (a shl 24) or 0xFFFFFF
        }, SPRITE_W, SPRITE_H, Bitmap.Config.ARGB_8888)
    }
    // a trail on screen, and the strip it's drawn on (two rows of points: one side, then the other)
    private val px = FloatArray(TRAIL); private val py = FloatArray(TRAIL)
    private val strip = FloatArray(TRAIL * 4)
    private val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    private var inkNow: Color? = null

    /** The wind at the moment showing ([m], on [g]'s grid): the streaks follow it, changing as the moment moves on. */
    fun windFor(g: GridHere, m: Moment) {
        grid = g
        u = FloatArray(m.u.size) { if (m.u[it].isNaN()) 0f else m.u[it] }; v = FloatArray(m.v.size) { if (m.v[it].isNaN()) 0f else m.v[it] }
    }

    /** The wind (screen km/h east, south) at a world point, blended from the four grid points around it; false off the grid. */
    private fun at(wx: Double, wy: Double, out: FloatArray): Boolean {
        val g = grid ?: return false; val a = g.area; val rows = g.grid.rows; val cols = g.grid.cols
        val fc = (wx - a.left) / (a.right - a.left) * (cols - 1); val fr = (wy - a.top) / (a.bottom - a.top) * (rows - 1)
        if (fc < 0 || fr < 0 || fc > cols - 1 || fr > rows - 1) return false
        val c0 = fc.toInt().coerceAtMost(cols - 2); val r0 = fr.toInt().coerceAtMost(rows - 2)
        val tx = (fc - c0).toFloat(); val ty = (fr - r0).toFloat()
        fun lerp2(f: FloatArray): Float {
            val i = r0 * cols + c0
            val top = f[i] + (f[i + 1] - f[i]) * tx; val bot = f[i + cols] + (f[i + cols + 1] - f[i + cols]) * tx
            return top + (bot - top) * ty
        }
        out[0] = lerp2(u); out[1] = lerp2(v); return true
    }

    /** Where streak [i] is now (world units), for tests. */
    internal fun position(i: Int) = x[i * trail + head[i]] to y[i * trail + head[i]]

    private fun respawn(i: Int, view: Area) {
        val px = view.left + rnd.nextDouble() * (view.right - view.left); val py = view.top + rnd.nextDouble() * (view.bottom - view.top)
        head[i] = 0; filled[i] = 1; x[i * trail] = px; y[i * trail] = py
        age[i] = 0f; life[i] = 1.8f + rnd.nextFloat() * 2.4f
    }

    /** Whether trail point [k] is on screen ([view]). */
    private fun seen(k: Int, view: Area) = x[k] >= view.left && x[k] <= view.right && y[k] >= view.top && y[k] <= view.bottom

    /**
     * Moves every streak on by [dt] seconds over [view] at [worldPx] pixels per world unit ([density]: px per dp). They
     * live over a little more than the view ([MARGIN] of it past each edge): born there, they flow in already moving and
     * flow out rather than fading at the edges, and the map panned shows streaks already on their way.
     */
    fun step(dt: Float, screen: Area, worldPx: Double, density: Float = 1f) {
        val mx = (screen.right - screen.left) * MARGIN; val my = (screen.bottom - screen.top) * MARGIN
        val view = Area(screen.left - mx, screen.top - my, screen.right + mx, screen.bottom + my, screen.zoom)
        if (!seeded) { for (i in 0 until count) { respawn(i, view); age[i] = rnd.nextFloat() * life[i] }; seeded = true }
        val w = FloatArray(2)
        // a trail point every sixtieth of a second (the trail the last third of a second): close enough that the
        // trail is one smooth curve, not a few straight pieces
        sinceRecord += dt
        val record = sinceRecord >= RECORD_S
        if (record) sinceRecord = 0f
        for (i in 0 until count) {
            age[i] += dt
            val b = i * trail; val hx = x[b + head[i]]; val hy = y[b + head[i]]
            val inView = hx >= view.left && hx <= view.right && hy >= view.top && hy <= view.bottom
            if (age[i] > life[i]) { respawn(i, view); continue } // (faded out by then)
            // gone off screen: it carries on until its whole trail has followed it out, then it's born again (so a tail
            // never vanishes at the edge); past the wind's grid it stops, its trail drawing into it, then it's born again
            if (!inView && !seen(b + (head[i] - filled[i] + 1 + trail) % trail, view)) { respawn(i, view); continue }
            val moving = at(hx, hy, w)
            if (!moving && (0 until filled[i]).all { s -> x[b + s] == hx && y[b + s] == hy }) { respawn(i, view); continue }
            val speed = if (moving) kotlin.math.hypot(w[0], w[1]) else 0f
            if (speed < 0.01f) { if (record) { head[i] = (head[i] + 1) % trail; if (filled[i] < trail) filled[i]++; x[b + head[i]] = hx; y[b + head[i]] = hy }; continue }
            // dp a second: 14 for the faintest breeze, about 1.8 more for each km/h, so it's always seen to move
            val dps = 14f + 1.8f * speed
            val k = dps * density * dt / worldPx / speed
            val nx = hx + w[0] * k; val ny = hy + w[1] * k
            if (record) { head[i] = (head[i] + 1) % trail; if (filled[i] < trail) filled[i]++ }
            x[b + head[i]] = nx; y[b + head[i]] = ny
        }
    }

    /**
     * The trails in [ink]: each a soft line along its last positions, curving as the wind does, fading smoothly toward
     * its tail and in and out over its life. Each is the same small fading-line picture, made once, bent along the
     * trail (a strip of points down its middle, the picture's width either side): one quick draw a trail, nothing made
     * anew each frame (an outline and a gradient a trail, every frame, was slow; drawn as pieces, they showed beads and
     * seams; stretched straight from tail to head, they didn't curve).
     */
    fun DrawScope.draw(cx: Double, cy: Double, worldPx: Double, ink: Color = Color.White) {
        val sprite = sprite
        if (ink != inkNow) { inkNow = ink; line.colorFilter = if (ink == Color.White) null else android.graphics.PorterDuffColorFilter(ink.toArgb(), android.graphics.PorterDuff.Mode.SRC_IN) }
        // half the strip's width: the picture's whole height, its solid middle the line's width
        val half = 1.8f * density / CORE * SPRITE_H / 2
        val w2 = size.width / 2; val h2 = size.height / 2
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            for (i in 0 until count) {
                val n = filled[i]; if (n < 2) continue
                val fade = kotlin.math.min(age[i] / 0.4f, (life[i] - age[i]) / 0.6f).coerceIn(0f, 1f)
                if (fade <= 0f) continue
                val b = i * trail
                // the trail on screen, tail (the picture's see-through end) to head
                for (k in 0 until n) {
                    val j = (head[i] - (n - 1 - k) + trail) % trail
                    px[k] = ((x[b + j] - cx) * worldPx + w2).toFloat(); py[k] = ((y[b + j] - cy) * worldPx + h2).toFloat()
                }
                if (kotlin.math.abs(px[n - 1] - px[0]) + kotlin.math.abs(py[n - 1] - py[0]) < 0.5f) continue
                // (off screen, both ends past the same edge: there, moving, but not drawn)
                if ((px[0] < 0 && px[n - 1] < 0) || (py[0] < 0 && py[n - 1] < 0) || (px[0] > size.width && px[n - 1] > size.width) || (py[0] > size.height && py[n - 1] > size.height)) continue
                // each point's sideways: across the way the trail goes there (kept from the point before where it's still)
                var nx = 0f; var ny = 1f
                for (k in 0 until n) {
                    val dx = px[minOf(k + 1, n - 1)] - px[maxOf(k - 1, 0)]; val dy = py[minOf(k + 1, n - 1)] - py[maxOf(k - 1, 0)]
                    val d = kotlin.math.hypot(dx, dy)
                    if (d > 1e-3f) { nx = -dy / d; ny = dx / d }
                    strip[2 * k] = px[k] + nx * half; strip[2 * k + 1] = py[k] + ny * half
                    strip[2 * (n + k)] = px[k] - nx * half; strip[2 * (n + k) + 1] = py[k] - ny * half
                }
                line.alpha = (0.85f * fade * 255).toInt()
                nc.drawBitmapMesh(sprite, n - 1, 1, strip, 0, null, 0, line)
            }
        }
    }

    private companion object {
        const val RECORD_S = 1f / 60
        const val TRAIL = 20
        /** How far past each edge of the view the streaks live, of its size. */
        const val MARGIN = 0.15
        /** The trail's picture: [SPRITE_W] along, [SPRITE_H] across, its solid middle [CORE] rows (drawn the line's width). */
        const val SPRITE_W = 64
        const val SPRITE_H = 8
        const val CORE = 4.5f
    }
}
