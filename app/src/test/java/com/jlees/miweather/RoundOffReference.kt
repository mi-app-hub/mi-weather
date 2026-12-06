// The whole-field rounding off Smooth first made its frames with, kept here as the reference the engine's own (a tile at
// a time, radar/smooth/SmoothTiles.kt) is held to, number for number (BlobsBuildTest), and its behaviour pinned down
// (RadarTest): the pictures' square pixels never show, small showers stay, storms keep their size. Not in the app.
package com.jlees.miweather

import com.jlees.miweather.radar.smooth.blur
import com.jlees.miweather.radar.smooth.inner
import com.jlees.miweather.radar.smooth.spread

/**
 * [f] ([cols] × [rows], 0 … 255) rounded off, so the pictures' square pixels never show, every small shower stays,
 * and the storms keep their size, as the source has them (the user's asks, 2026-12-04). [px]: how many cells one of
 * the pictures' pixels spans; each smoothing pass reaches about three quarters of one ([spread]), so zoomed in past the
 * pictures' own detail it spans the pixel, not just a cell.
 *  - Along a shower's edge, smoothed fully: two passes (where they're the larger, outside the rain itself).
 *  - A storm's heavy pockets only half smoothed (a pass), so they keep their place and nearly all their strength;
 *    zoomed in, where a pixel spans several cells, fully, as there's nothing finer in the pictures to keep and their
 *    square outlines would show as the core's colours change.
 *  - A shower too small for the smoothing (a pixel or two, which two passes would thin away below the lightest colour)
 *    brought back to its own strength: wherever smoothing has dimmed the strongest rain nearby (within two passes'
 *    reach) by much, it's raised by as much, never past what the pictures had. A storm big enough isn't dimmed, so it's
 *    left as it is: nothing's widened, nothing added to its size.
 * (Each part smooth, and kept by the larger: no seam where one takes over.)
 */
fun roundOff(f: FloatArray, cols: Int, rows: Int, px: Float = 1f) {
    // (clear sky, most frames most days: nothing to round off)
    var any = false
    for (v in f) if (v != 0f) { any = true; break }
    if (!any) return
    val r = spread(px)
    // (one array to work in for every pass, cleared before each blur: far less for the phone to tidy up after)
    val tmp = FloatArray(f.size)
    val one = blur(f, cols, rows, r, tmp)
    tmp.fill(0f); val two = blur(one, cols, rows, r, tmp)
    val inner = inner(px)
    // how much smoothing dimmed the strongest rain around each cell: 1 for a storm, up to 9 for a lone pixel's shower
    val peak = widen(f, cols, rows, 2 * r, tmp); val soft = widen(two, cols, rows, 2 * r, tmp)
    // (blurred as how far above 1, so it's nothing away from rain and the blur can skip the empty map)
    for (k in soft.indices) soft[k] = if (soft[k] > 0.5f) (peak[k] / soft[k]).coerceIn(1f, 9f) - 1f else 0f
    tmp.fill(0f); val gain = blur(soft, cols, rows, r, tmp)
    for (k in f.indices) {
        val half = (f[k] + one[k]) / 2
        // (the rain itself half smoothed, or fully zoomed in; its light edges a pass, two zoomed in past the pictures'
        // detail: zoomed out, a cell already spans pixels, so one is smooth enough and keeps the edges crisp)
        val edge = one[k] + (two[k] - one[k]) * inner
        val core = maxOf(half + (two[k] - half) * inner, edge)
        f[k] = maxOf(core, minOf(two[k] * (1f + gain[k]), peak[k]))
    }
}

/** [f] ([cols] × [rows]) widened: each cell the strongest within [r] (a plain search: the reference, not the fast way). */
@Suppress("UNUSED_PARAMETER") fun widen(f: FloatArray, cols: Int, rows: Int, r: Int, tmp: FloatArray? = null): FloatArray = FloatArray(f.size) { k ->
    val x = k % cols; val y = k / cols
    var m = 0f
    for (yy in maxOf(0, y - r)..minOf(rows - 1, y + r)) for (xx in maxOf(0, x - r)..minOf(cols - 1, x + r)) m = maxOf(m, f[yy * cols + xx])
    m
}
