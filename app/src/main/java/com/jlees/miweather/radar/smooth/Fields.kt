// Smooth's fields: a frame's radar pictures read into a field of how much rain or snow there is over the map's area
// (fieldFrom: between the pictures' pixels smoothly when a cell is finer than a pixel, the strongest of them when it
// spans several, so no small shower is skipped), from tiles rounded off once each so their square pixels never show and
// small showers stay (SmoothTiles.kt); and the forecast's rain on the radar's scale, for where the radar can't reach. Blobs.kt builds the
// sets from these; Motion.kt works out how they move.
package com.jlees.miweather.radar.smooth

import com.jlees.miweather.radar.*
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The field ([cols] × [rows] over [area]) read from a grid of tiles' values ([grid], [tw] × [th] tiles of [size] pixels from
 * tile [tx0], [ty0] at a zoom of [n] tiles across the world; null where missing). A cell finer than a pixel: its centre
 * found among the tiles' pixels (their centres at whole numbers) and read from the four around it. A cell spanning
 * pixels: halfway between their average and their strongest, so a small shower between cells' centres is never
 * skipped, yet a storm's edge isn't pushed out to every cell it touches (the strongest alone added volume).
 */
fun fieldFrom(grid: List<ByteArray?>, tw: Int, th: Int, tx0: Int, ty0: Int, n: Int, area: Area, cols: Int, rows: Int, size: Int = 256): FloatArray {
    val f = FloatArray(cols * rows)
    val px0 = tx0.toDouble() * size; val py0 = ty0.toDouble() * size
    val shift = Integer.numberOfTrailingZeros(size); val mask = size - 1
    val w = tw * size; val h = th * size
    val stepX = (area.right - area.left) * n * size / cols; val stepY = (area.bottom - area.top) * n * size / rows
    // (a cell a pixel exactly, an area on the pictures' own lattice, never comes here: Blobs.layer copies those, region)
    if (stepX > 1.0 || stepY > 1.0) {
        // each cell's pixels: those whose centres are in it (each pixel in one cell), at least the nearest
        fun span(at: Double, step: Double, max: Int): Pair<Int, Int> {
            val a = kotlin.math.ceil(at - 0.5).toInt(); val b = kotlin.math.ceil(at + step - 0.5).toInt()
            return if (b > a) a.coerceIn(0, max) to b.coerceIn(0, max) else (at + step / 2 - 0.5).roundToInt().coerceIn(0, max - 1).let { it to it + 1 }
        }
        val xs = Array(cols) { c -> span(area.left * n * size - px0 + c * stepX, stepX, w) }
        for (r in 0 until rows) {
            val (y0, y1) = span(area.top * n * size - py0 + r * stepY, stepY, h)
            for (c in 0 until cols) {
                val (x0, x1) = xs[c]
                var m = 0; var sum = 0
                for (gy in y0 until y1) {
                    val row = gy shr shift
                    for (gx in x0 until x1) {
                        val t = grid[row * tw + (gx shr shift)] ?: continue
                        val v = t[((gy and mask) shl shift) + (gx and mask)].toInt() and 0xFF
                        m = maxOf(m, v); sum += v
                    }
                }
                if (m > 0) f[r * cols + c] = (sum.toFloat() / ((y1 - y0) * (x1 - x0)) + m) / 2
            }
        }
        return f
    }
    // each column's pixel to its left, and how far on toward the next, and its four pixels' weights (Catmull-Rom: a
    // curve through the pixels, not straight lines between them, so its contours have no corners where pixels meet and
    // little smoothing is needed after: the pixels' detail kept, not blurred away, the user's ask, 2026-12-05): the
    // same on every row, so worked out once
    val xi = IntArray(cols); val xf = FloatArray(cols); val wx = FloatArray(cols * 4)
    for (c in 0 until cols) {
        val gx = (area.left + (area.right - area.left) * (c + 0.5) / cols) * n * size - px0 - 0.5
        val x0 = floor(gx).toInt(); xi[c] = x0; xf[c] = (gx - x0).toFloat(); catmullRom(xf[c], wx, c * 4)
    }
    val wy = FloatArray(4)
    fun at(gx: Int, gy: Int): Int {
        if (gx < 0 || gy < 0 || gx >= w || gy >= h) return 0
        val t = grid[(gy shr shift) * tw + (gx shr shift)] ?: return 0
        return t[((gy and mask) shl shift) + (gx and mask)].toInt() and 0xFF
    }
    for (r in 0 until rows) {
        val gy = (area.top + (area.bottom - area.top) * (r + 0.5) / rows) * n * size - py0 - 0.5
        val y0 = floor(gy).toInt(); val fy = (gy - y0).toFloat()
        catmullRom(fy, wy, 0)
        val base = r * cols
        for (c in 0 until cols) {
            val x0 = xi[c]
            val a = at(x0, y0); val b = at(x0 + 1, y0); val cc = at(x0, y0 + 1); val d = at(x0 + 1, y0 + 1)
            if (a or b or cc or d == 0) continue // clear here (most of the map, most of the time)
            // the curve through the 4 × 4 pixels around, kept within the four nearest (no ring of overshoot round a storm)
            var v = 0f
            for (j in 0..3) {
                val yy = y0 - 1 + j
                var line = 0f
                for (i in 0..3) line += wx[c * 4 + i] * at(x0 - 1 + i, yy)
                v += wy[j] * line
            }
            f[base + c] = v.coerceIn(minOf(minOf(a, b), minOf(cc, d)).toFloat(), maxOf(maxOf(a, b), maxOf(cc, d)).toFloat())
        }
    }
    return f
}

/** Catmull-Rom's weights for a point [t] (0 … 1) of the way from one pixel to the next: the pixel before, those two, the one after. */
private fun catmullRom(t: Float, out: FloatArray, at: Int) {
    val t2 = t * t; val t3 = t2 * t
    out[at] = (-t3 + 2 * t2 - t) / 2; out[at + 1] = (3 * t3 - 5 * t2 + 2) / 2
    out[at + 2] = (-3 * t3 + 4 * t2 + t) / 2; out[at + 3] = (t3 - t2) / 2
}

/** [f] ([fc] × [fr]) enlarged to [cols] × [rows] over the same area, read smoothly between its cells. */
fun enlarge(f: FloatArray, fc: Int, fr: Int, cols: Int, rows: Int): FloatArray {
    val out = FloatArray(cols * rows)
    for (r in 0 until rows) {
        val y = (r + 0.5f) * fr / rows - 0.5f
        for (c in 0 until cols) out[r * cols + c] = sample(f, fc, fr, (c + 0.5f) * fc / cols - 0.5f, y)
    }
    return out
}

/** [f] ([fc] × [fr], 0 … 255) enlarged (or shrunk) to [cols] × [rows] over the same area, read smoothly between its cells. */
fun enlarge(f: ByteArray, fc: Int, fr: Int, cols: Int, rows: Int): ByteArray {
    val out = ByteArray(cols * rows)
    // ([sample]'s own sums, each column's place among [f]'s worked out once, and clear sky passed over)
    val xi = IntArray(cols); val xt = FloatArray(cols)
    for (c in 0 until cols) {
        val cx = ((c + 0.5f) * fc / cols - 0.5f).coerceIn(0f, (fc - 1).toFloat())
        xi[c] = cx.toInt().coerceAtMost(maxOf(fc - 2, 0)); xt[c] = cx - xi[c]
    }
    for (r in 0 until rows) {
        val cy = ((r + 0.5f) * fr / rows - 0.5f).coerceIn(0f, (fr - 1).toFloat())
        val y0 = cy.toInt().coerceAtMost(maxOf(fr - 2, 0)); val y1 = minOf(y0 + 1, fr - 1); val ty = cy - y0
        for (c in 0 until cols) {
            val x0 = xi[c]; val x1 = minOf(x0 + 1, fc - 1)
            val a = f[y0 * fc + x0].toInt() and 0xFF; val b = f[y0 * fc + x1].toInt() and 0xFF
            val cc = f[y1 * fc + x0].toInt() and 0xFF; val d = f[y1 * fc + x1].toInt() and 0xFF
            if (a or b or cc or d == 0) continue
            val top = a + (b - a) * xt[c]
            out[r * cols + c] = (top + (cc + (d - cc) * xt[c] - top) * ty).roundToInt().coerceIn(0, 255).toByte()
        }
    }
    return out
}

/**
 * How strong forecast rain of [mmPerHour] reads, on the radar's scale (0 … 1): its reflectivity by the usual rule for
 * rain (Z = 200 R^1.6), read as [strength] reads the radar's. A trace (under 0.1 mm) is none.
 */
fun rainStrength(mmPerHour: Double): Float =
    if (mmPerHour < 0.1) 0f else ((23.0 + 16 * kotlin.math.log10(mmPerHour) - 2) / 58).toFloat().coerceIn(0f, 1f)

/** The same for forecast snowfall of [cmPerHour] (about a millimetre of water a centimetre; Z = 2000 R^2 for snow). */
fun snowStrength(cmPerHour: Double): Float =
    if (cmPerHour < 0.1) 0f else ((33.0 + 20 * kotlin.math.log10(cmPerHour) + 2) / 40).toFloat().coerceIn(0f, 1f)

/** [f] ([cols] × [rows]) read at a point between cells (cell centres at whole numbers), from the four around it. */
fun sample(f: FloatArray, cols: Int, rows: Int, x: Float, y: Float): Float {
    val cx = x.coerceIn(0f, (cols - 1).toFloat()); val cy = y.coerceIn(0f, (rows - 1).toFloat())
    val x0 = cx.toInt().coerceAtMost(maxOf(cols - 2, 0)); val y0 = cy.toInt().coerceAtMost(maxOf(rows - 2, 0))
    val x1 = minOf(x0 + 1, cols - 1); val y1 = minOf(y0 + 1, rows - 1)
    val tx = cx - x0; val ty = cy - y0
    val top = f[y0 * cols + x0] + (f[y0 * cols + x1] - f[y0 * cols + x0]) * tx
    return top + (f[y1 * cols + x0] + (f[y1 * cols + x1] - f[y1 * cols + x0]) * tx - top) * ty
}

/** [f] ([cols] × [rows], 0 … 255) read at a point between cells (cell centres at whole numbers), from the four around it. */
fun sample(f: ByteArray, cols: Int, rows: Int, x: Float, y: Float): Float {
    val cx = x.coerceIn(0f, (cols - 1).toFloat()); val cy = y.coerceIn(0f, (rows - 1).toFloat())
    val x0 = cx.toInt().coerceAtMost(maxOf(cols - 2, 0)); val y0 = cy.toInt().coerceAtMost(maxOf(rows - 2, 0))
    val x1 = minOf(x0 + 1, cols - 1); val y1 = minOf(y0 + 1, rows - 1)
    val tx = cx - x0; val ty = cy - y0
    val a = f[y0 * cols + x0].toInt() and 0xFF; val b = f[y0 * cols + x1].toInt() and 0xFF
    val c = f[y1 * cols + x0].toInt() and 0xFF; val d = f[y1 * cols + x1].toInt() and 0xFF
    val top = a + (b - a) * tx
    return top + (c + (d - c) * tx - top) * ty
}

/** The patches ([PATCH] cells square) a pass is worked out in. */
private const val PATCH = 16

/**
 * Which patches of [f] ([cols] × [rows]) a pass reaching [r] can change: those with anything but nothing in them, and
 * those within [r] of one (both ways, so one map serves a pass across and the pass down after it). Rain covers a small
 * part of the map most of the time, in scattered storms: the rest is left as it is, nothing.
 */
private fun nearRain(f: FloatArray, cols: Int, rows: Int, r: Int): BooleanArray {
    val pw = (cols + PATCH - 1) / PATCH; val ph = (rows + PATCH - 1) / PATCH
    val has = BooleanArray(pw * ph)
    for (y in 0 until rows) { val base = y * cols; val py = y / PATCH * pw; for (x in 0 until cols) if (f[base + x] != 0f) has[py + x / PATCH] = true }
    val d = (r + PATCH - 1) / PATCH
    if (d == 0) return has
    val out = BooleanArray(pw * ph)
    for (py in 0 until ph) for (px in 0 until pw) if (has[py * pw + px])
        for (yy in maxOf(0, py - d)..minOf(ph - 1, py + d)) for (xx in maxOf(0, px - d)..minOf(pw - 1, px + d)) out[yy * pw + xx] = true
    return out
}

/** Each row's stretches through patches [near] marks (from, to, in cells), handed to [each] (row, from, to). */
private inline fun acrossNear(near: BooleanArray, cols: Int, rows: Int, each: (Int, Int, Int) -> Unit) {
    val pw = (cols + PATCH - 1) / PATCH
    for (y in 0 until rows) {
        val py = y / PATCH * pw; var px = 0
        while (px < pw) {
            if (!near[py + px]) { px++; continue }
            val start = px; while (px < pw && near[py + px]) px++
            each(y, start * PATCH, minOf(cols, px * PATCH) - 1)
        }
    }
}

/** Each column's stretches through patches [near] marks (from, to, in cells), handed to [each] (column, from, to). */
private inline fun downNear(near: BooleanArray, cols: Int, rows: Int, each: (Int, Int, Int) -> Unit) {
    val pw = (cols + PATCH - 1) / PATCH; val ph = (rows + PATCH - 1) / PATCH
    for (x in 0 until cols) {
        val px = x / PATCH; var py = 0
        while (py < ph) {
            if (!near[py * pw + px]) { py++; continue }
            val start = py; while (py < ph && near[py * pw + px]) py++
            each(x, start * PATCH, minOf(rows, py * PATCH) - 1)
        }
    }
}

/** How far around a speck [dropSpecks] looks for other rain (km), and how much it needs to find there (km², itself included). */
internal const val SPECK_REACH_KM = 10.0
internal const val SPECK_AREA_KM2 = 40.0

/**
 * [f] (the source's readings, [cols] × [rows] pixels [cellKm] across) without the specks NOAA's radar scatters on a dry
 * day (clutter, the odd cloud): rain with less than [SPECK_AREA_KM2] of rain within [SPECK_REACH_KM] of it (a square
 * that far each way) is taken out. A storm, its edge and the showers near it have the storm around them, and stay (the
 * user's ask, 2026-12-15). Judged on the readings as the source has them (SmoothTiles.of), never on what rounding off
 * made of them: it spreads a one-pixel speck into a patch big enough to pass (2026-12-17). Near the edge (where nothing
 * more was read) only the part of the square inside is looked in, and needs its share of that.
 */
fun dropSpecks(f: FloatArray, cols: Int, rows: Int, cellKm: Double) {
    if (f.all { it == 0f }) return
    val r = (SPECK_REACH_KM / cellKm).roundToInt().coerceAtLeast(1)
    // (the rain needed in a whole square, as a share of its cells)
    val share = SPECK_AREA_KM2 / (cellKm * cellKm) / ((2 * r + 1) * (2 * r + 1))
    val src = f.copyOf()
    fun wet(k: Int) = if (src[k] != 0f) 1 else 0
    // the rain in each column within r rows of the row being looked at, then summed along the row within r columns
    val down = IntArray(cols)
    for (y in 0 until minOf(rows, r)) for (x in 0 until cols) down[x] += wet(y * cols + x)
    for (y in 0 until rows) {
        if (y + r < rows) for (x in 0 until cols) down[x] += wet((y + r) * cols + x)
        if (y - r - 1 >= 0) for (x in 0 until cols) down[x] -= wet((y - r - 1) * cols + x)
        val tall = minOf(rows - 1, y + r) - maxOf(0, y - r) + 1
        var sum = 0
        for (x in 0 until minOf(cols, r)) sum += down[x]
        for (x in 0 until cols) {
            if (x + r < cols) sum += down[x + r]
            if (x - r - 1 >= 0) sum -= down[x - r - 1]
            val k = y * cols + x
            if (src[k] != 0f && sum < share * tall * (minOf(cols - 1, x + r) - maxOf(0, x - r) + 1)) f[k] = 0f
        }
    }
}

/** How far each of a tile's two smoothing passes reaches (SmoothTiles.kt; cells): about half a picture's pixel ([px] cells), at least one. */
internal fun spread(px: Float) = (px * 0.55f).roundToInt().coerceAtLeast(1)

/** How fully a tile's rounding off smooths a storm's core (0: half; 1: fully): fully once a pixel spans two cells. */
internal fun inner(px: Float) = (px - 1f).coerceIn(0f, 1f)

/** [f] ([cols] × [rows]) softened: each cell the average of those within [r] (a box blur, across then down). */
fun blur(f: FloatArray, cols: Int, rows: Int, r: Int, tmp: FloatArray = FloatArray(f.size)): FloatArray {
    // ([tmp]: an array of nothing to work in)
    val out = FloatArray(f.size)
    // (only in the patches near anything, as [nearRain] finds them: the average of nothing is nothing, as the rest is
    // left; rain covers a small part of the map most of the time)
    val near = nearRain(f, cols, rows, r)
    acrossNear(near, cols, rows) { y, s, e ->
        val base = y * cols
        var sum = 0f
        for (x in maxOf(0, s - r)..minOf(cols - 1, s + r)) sum += f[base + x]
        for (x in s..e) {
            tmp[base + x] = sum / (minOf(cols - 1, x + r) - maxOf(0, x - r) + 1)
            val add = x + r + 1; val drop = x - r
            if (add < cols) sum += f[base + add]
            if (drop >= 0) sum -= f[base + drop]
        }
    }
    downNear(near, cols, rows) { x, s, e ->
        var sum = 0f
        for (y in maxOf(0, s - r)..minOf(rows - 1, s + r)) sum += tmp[y * cols + x]
        for (y in s..e) {
            out[y * cols + x] = sum / (minOf(rows - 1, y + r) - maxOf(0, y - r) + 1)
            val add = y + r + 1; val drop = y - r
            if (add < rows) sum += tmp[add * cols + x]
            if (drop >= 0) sum -= tmp[drop * cols + x]
        }
    }
    return out
}

/** [f] (0 … 255) shrunk by [k] (each small cell the average of k × k), as 0 … 1. */
fun shrink(f: ByteArray, cols: Int, rows: Int, k: Int): FloatArray {
    val sc = cols / k; val sr = rows / k
    val out = FloatArray(sc * sr)
    val sums = IntArray(sc)
    val scale = 255f * k * k
    for (j in 0 until sr) {
        sums.fill(0)
        for (y in j * k until j * k + k) { var at = y * cols; for (i in 0 until sc) { var s = 0; repeat(k) { s += f[at++].toInt() and 0xFF }; sums[i] += s } }
        for (i in 0 until sc) out[j * sc + i] = sums[i] / scale
    }
    return out
}

/** [f] shrunk by [k] (each small cell the average of k × k). */
fun shrink(f: FloatArray, cols: Int, rows: Int, k: Int): FloatArray {
    val sc = cols / k; val sr = rows / k
    return FloatArray(sc * sr) { i ->
        val x0 = (i % sc) * k; val y0 = (i / sc) * k
        var s = 0f
        for (y in y0 until y0 + k) for (x in x0 until x0 + k) s += f[y * cols + x]
        s / (k * k)
    }
}
