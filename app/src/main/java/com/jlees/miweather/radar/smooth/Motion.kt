// Smooth's motion: where each part of the rain went between two radar frames (motionBetween: coarse to fine, as far as
// a fast storm goes, a storm's clumps moving as one), and the hour ahead carried on from it (advect, along where the
// rain's been heading; made stronger or weaker as the place's forecast expects: trend). Blobs.kt builds the sets with
// these.
package com.jlees.miweather.radar.smooth

import kotlin.math.abs
import kotlin.math.roundToInt

internal const val BLOCK = 4

/**
 * [f] ([cols] × [rows], 0 … 255) carried [steps] times along its motion ([mx], [my] per block, [bx] × [by], in cells a
 * step): where each cell's rain comes from, read back along the motion.
 */
fun advect(f: ByteArray, cols: Int, rows: Int, mx: FloatArray, my: FloatArray, bx: Int, by: Int, steps: Float): FloatArray {
    val out = FloatArray(cols * rows)
    // only where rain can come from: patches of 16 cells with any in them, and those within the motion's reach of one
    // (elsewhere it's nothing carried from nothing: most of the map, most of the time)
    val p = 16; val pw = (cols + p - 1) / p; val ph = (rows + p - 1) / p
    val has = BooleanArray(pw * ph)
    for (y in 0 until rows) { val base = y * cols; val py = y / p * pw; for (x in 0 until cols) if (f[base + x].toInt() != 0) has[py + x / p] = true }
    var far = 0f
    for (k in mx.indices) far = maxOf(far, abs(mx[k]), abs(my[k]))
    val d = (kotlin.math.ceil(far * abs(steps)).toInt() + 1 + p - 1) / p
    val near = BooleanArray(pw * ph)
    for (py in 0 until ph) for (px in 0 until pw) if (has[py * pw + px])
        for (yy in maxOf(0, py - d)..minOf(ph - 1, py + d)) for (xx in maxOf(0, px - d)..minOf(pw - 1, px + d)) near[yy * pw + xx] = true
    val sx = bx.toFloat() / cols; val sy = by.toFloat() / rows
    val rowX = FloatArray(bx); val rowY = FloatArray(bx)
    for (r in 0 until rows) {
        val py = r / p * pw
        var live = false
        for (px in 0 until pw) if (near[py + px]) { live = true; break }
        if (!live) continue
        // the motion along this row, at each block's middle (worked out once a row, as [morph] does)
        val fy = ((r + 0.5f) * sy - 0.5f).coerceIn(0f, (by - 1).toFloat())
        val j0 = fy.toInt().coerceAtMost(maxOf(by - 2, 0)); val j1 = minOf(j0 + 1, by - 1); val ty = fy - j0
        for (i in 0 until bx) {
            rowX[i] = mx[j0 * bx + i] + (mx[j1 * bx + i] - mx[j0 * bx + i]) * ty
            rowY[i] = my[j0 * bx + i] + (my[j1 * bx + i] - my[j0 * bx + i]) * ty
        }
        for (px in 0 until pw) {
            if (!near[py + px]) continue
            for (c in px * p until minOf(cols, px * p + p)) {
                val fx = ((c + 0.5f) * sx - 0.5f).coerceIn(0f, (bx - 1).toFloat())
                val i0 = fx.toInt().coerceAtMost(maxOf(bx - 2, 0)); val i1 = minOf(i0 + 1, bx - 1); val tx = fx - i0
                out[r * cols + c] = sample(f, cols, rows, c - steps * (rowX[i0] + (rowX[i1] - rowX[i0]) * tx), r - steps * (rowY[i0] + (rowY[i1] - rowY[i0]) * tx))
            }
        }
    }
    return out
}

/**
 * Where the rain's been heading, per block: the radar's moves between its frames ([moves], oldest first) averaged, each
 * counting three quarters as much as the one after it (the last half hour or so says most), so a turn shows but one odd
 * frame doesn't throw it. Null without any.
 */
fun heading(moves: List<Pair<FloatArray, FloatArray>>): Pair<FloatArray, FloatArray>? {
    if (moves.isEmpty()) return null
    val n = moves[0].first.size
    val x = FloatArray(n); val y = FloatArray(n)
    var total = 0f; var w = 1f
    for ((mx, my) in moves.asReversed()) {
        for (k in 0 until n) { x[k] += mx[k] * w; y[k] += my[k] * w }
        total += w; w *= 0.75f
    }
    for (k in 0 until n) { x[k] /= total; y[k] /= total }
    return x to y
}

/**
 * [f], the radar carried on [lead] of an hour (0 … 1), made stronger or weaker as the place's forecast rain grows or
 * fades from now ([atNow]) to then ([atThen]), both 0 … 255: by as much as the forecast changes, at most half again or
 * down to 0.6, eased in over the hour. Rain the forecast has from nowhere isn't added: the shapes stay the radar's.
 */
fun trend(f: FloatArray, atNow: Float, atThen: Float, lead: Float) {
    val ratio = 1 + (((atThen + 24f) / (atNow + 24f)).coerceIn(0.6f, 1.5f) - 1) * lead.coerceIn(0f, 1f)
    for (k in f.indices) if (f[k] != 0f) f[k] = (f[k] * ratio).coerceAtMost(255f)
}

/** The fastest storm followed (km/h): the motion's search reaches as far as this goes between two frames, at any zoom. */
internal const val MAX_STORM_KMH = 130.0
/** How far around each part of the rain its motion is shared (km): a storm's clumps travel as one, not each its own way. */
internal const val STORM_KM = 25.0

/**
 * Where the rain in [a] went by [b] ([cols] × [rows], 0 … 255; [cellKm] a cell across, [stepS] seconds apart), per block
 * of the field a third the size, in field cells. Searched coarse to fine over as many halvings as it takes to reach as
 * far as a fast storm goes in [stepS] (so zoomed in, where cells are small, a storm moving far is still followed rather
 * than fading out here and in there), starting from [prior] (the frames either side's motion: storms keep going the way
 * they were) when given; then each block's move shared with the rain within [STORM_KM], weighted by how much rain
 * each has, so a storm's clumps move together. [moved] is one level's search ([motion], or the chip's).
 */
fun motionBetween(
    a: ByteArray, b: ByteArray, cols: Int, rows: Int, cellKm: Double, stepS: Long, prior: Pair<FloatArray, FloatArray>? = null,
    /** A frame's field a third the size (a build keeps each frame's: it's wanted for the motion into it and out of it). */
    third: (ByteArray) -> FloatArray = { shrink(it, cols, rows, DOWN) },
): Pair<FloatArray, FloatArray> {
    val sc = cols / DOWN; val sr = rows / DOWN; val bx = sc / BLOCK; val by = sr / BLOCK
    // (no rain to follow, clear sky: it goes nowhere; nothing to work out)
    var any = false
    for (v in a) if (v.toInt() != 0) { any = true; break }
    if (!any) return FloatArray(bx * by) to FloatArray(bx * by)
    val la = arrayListOf(third(a)); val lb = arrayListOf(third(b))
    val lc = arrayListOf(sc); val lr = arrayListOf(sr)
    // how far a fast storm goes between the frames, in this field's cells; a level halved each time its search (4 of its
    // cells, twice the last's) still falls short, while it keeps a few blocks across
    val far = MAX_STORM_KMH * stepS / 3600.0 / (cellKm * DOWN)
    var cover = 2.0
    while (cover < far && lc.last() / 2 / BLOCK >= 3 && lr.last() / 2 / BLOCK >= 3) {
        la += shrink(la.last(), lc.last(), lr.last(), 2); lb += shrink(lb.last(), lc.last(), lr.last(), 2)
        lc += lc.last() / 2; lr += lr.last() / 2
        cover += 4.0 * (1 shl la.lastIndex)
    }
    val top = la.lastIndex
    var gx: FloatArray? = null; var gy: FloatArray? = null
    // the frames either side's motion, where the coarsest search starts (in its own cells and blocks)
    if (prior != null && prior.first.size == bx * by) {
        val k = 1 shl top; val cbx = lc[top] / BLOCK; val cby = lr[top] / BLOCK
        fun at(v: FloatArray) = FloatArray(cbx * cby) { q ->
            val i = ((q % cbx) * k + k / 2).coerceIn(0, bx - 1); val j = ((q / cbx) * k + k / 2).coerceIn(0, by - 1)
            v[j * bx + i] / (DOWN * k)
        }
        gx = at(prior.first); gy = at(prior.second)
    }
    var mx = FloatArray(bx * by); var my = FloatArray(bx * by)
    for (lv in top downTo 0) {
        val (x, y) = motion(la[lv], lb[lv], lc[lv], lr[lv], BLOCK, if (lv == 0 && top > 0) 2 else 4, gx, gy)
        mx = x; my = y
        if (lv > 0) {
            // to the next level's blocks, its cells half the size
            val cbx = lc[lv] / BLOCK; val cby = lr[lv] / BLOCK; val fbx = lc[lv - 1] / BLOCK; val fby = lr[lv - 1] / BLOCK
            fun up(v: FloatArray) = FloatArray(fbx * fby) { q -> v[((q / fbx) / 2).coerceIn(0, cby - 1) * cbx + ((q % fbx) / 2).coerceIn(0, cbx - 1)] * 2 }
            gx = up(x); gy = up(y)
        }
    }
    // each block's move shared with the rain around it, the rainiest counting most
    val r = (STORM_KM / (BLOCK * DOWN * cellKm)).roundToInt().coerceIn(1, 8)
    val f0 = la[0]
    val mass = FloatArray(bx * by) { q ->
        val x0 = (q % bx) * BLOCK; val y0 = (q / bx) * BLOCK
        var m = 0.02f
        for (yy in y0 until y0 + BLOCK) for (xx in x0 until x0 + BLOCK) m += f0[yy * sc + xx]
        m
    }
    val weight = blur(blur(mass, bx, by, r), bx, by, r)
    fun shared(v: FloatArray): FloatArray {
        val sum = blur(blur(FloatArray(v.size) { v[it] * mass[it] }, bx, by, r), bx, by, r)
        return FloatArray(v.size) { sum[it] / weight[it] * DOWN }
    }
    return shared(mx) to shared(my)
}

/**
 * Where the rain in [a] went by [b] ([cols] × [rows]), per block of [block] cells: the move within [reach] cells each way
 * (around [guessX], [guessY], when given: a coarser look's answer) whose block in [b] matches best, then to a fraction
 * of a cell (the best's neighbours fitted with a curve). Blocks with too little rain to tell take the moves of those that
 * could (the median: a storm moves together), then each is averaged with its neighbours, twice, so the morph bends
 * smoothly. Cells, x and y.
 */
fun motion(
    a: FloatArray, b: FloatArray, cols: Int, rows: Int, block: Int, reach: Int, guessX: FloatArray? = null, guessY: FloatArray? = null,
): Pair<FloatArray, FloatArray> {
    val bx = cols / block; val by = rows / block
    val mx = FloatArray(bx * by); val my = FloatArray(bx * by); val known = BooleanArray(bx * by)
    val w = 2 * reach + 1
    val sads = FloatArray(w * w)
    for (j in 0 until by) for (i in 0 until bx) {
        val x0 = i * block; val y0 = j * block
        var mass = 0f
        for (y in y0 until y0 + block) for (x in x0 until x0 + block) mass += a[y * cols + x]
        if (mass < 0.4f) continue
        val gx = guessX?.get(j * bx + i)?.roundToInt() ?: 0; val gy = guessY?.get(j * bx + i)?.roundToInt() ?: 0
        var best = Float.MAX_VALUE; var bi = 0; var bj = 0
        for (oy in 0 until w) for (ox in 0 until w) {
            val dx = gx + ox - reach; val dy = gy + oy - reach
            val sad = run {
                var sum = 0f
                for (y in y0 until y0 + block) for (x in x0 until x0 + block) {
                    val nx = (x + dx).coerceIn(0, cols - 1); val ny = (y + dy).coerceIn(0, rows - 1)
                    sum += abs(a[y * cols + x] - b[ny * cols + nx])
                }
                // a hair of preference for staying put, so empty-ish matches don't wander
                sum + 0.002f * (abs(dx) + abs(dy))
            }
            sads[oy * w + ox] = sad
            if (sad < best) { best = sad; bi = ox; bj = oy }
        }
        // between cells: the low point of a curve through the best and its neighbours, each way
        fun sub(l: Float, m: Float, r: Float): Float { val d = l - 2 * m + r; return if (d > 1e-6f) ((l - r) / (2 * d)).coerceIn(-0.5f, 0.5f) else 0f }
        val fx = if (bi in 1 until w - 1) sub(sads[bj * w + bi - 1], best, sads[bj * w + bi + 1]) else 0f
        val fy = if (bj in 1 until w - 1) sub(sads[(bj - 1) * w + bi], best, sads[(bj + 1) * w + bi]) else 0f
        mx[j * bx + i] = gx + bi - reach + fx; my[j * bx + i] = gy + bj - reach + fy; known[j * bx + i] = true
    }
    val count = known.count { it }
    fun median(v: FloatArray): Float { val k = FloatArray(count); var at = 0; for (i in v.indices) if (known[i]) k[at++] = v[i]; k.sort(); return k.getOrElse(count / 2) { 0f } }
    val medX = median(mx); val medY = median(my)
    for (i in mx.indices) if (!known[i]) { mx[i] = medX; my[i] = medY }
    fun smooth(v: FloatArray) = FloatArray(v.size) { i ->
        val x = i % bx; val y = i / bx
        var s = 0f; var c = 0
        for (dy in -1..1) for (dx in -1..1) { val nx = x + dx; val ny = y + dy; if (nx in 0 until bx && ny in 0 until by) { s += v[ny * bx + nx]; c++ } }
        s / c
    }
    return smooth(smooth(mx)) to smooth(smooth(my))
}
