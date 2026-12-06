// Smooth's rain drawn on the processor (GPU Acceleration off, or before Android 13; GpuMorph.kt is the same on the
// graphics chip): a moment between two frames worked out cell by cell ([morph]: both frames carried along their motion
// toward each other and mixed) and coloured ([blobArgb]), into pictures drawn over the map.
package com.jlees.miweather.radar.smooth

import com.jlees.miweather.radar.*

import android.graphics.Bitmap
import kotlin.math.roundToInt

/**
 * Draws [RainBlobs] moments into pictures on the processor, in [ramp]'s colours (Smooth with GPU Acceleration off, or
 * before Android 13; else GpuMorph.kt): one at a time, off the main thread, only the part asked for (what's on screen),
 * into three pictures taken in turn (the one showing, and the one just shown, are never written over).
 */
class Morpher(blobs: RainBlobs, val ramp: Ramp) {
    /** The set drawn: a newer one of the same size takes its place, its pictures reused (partial sets came every 350 ms). */
    var blobs = blobs
    // (each made when first drawn into: a single moment, as the home page's Radar card draws, needs only one)
    private val pool = arrayOfNulls<Bitmap>(3)
    private var next = 0
    private val px = IntArray(blobs.cols * blobs.rows)
    private val colors = IntArray(1024) { blobArgb(it / 1023f, ramp) }

    /**
     * Frame [a] morphed [t] of the way into frame [to], along a's motion (to is a + 1, or the first frame from the last),
     * its rain at [grow] of its strength (below 1 as it first appears: each shower swells up from nothing), for the cells
     * [c0] ≤ column < [c1], [r0] ≤ row < [r1].
     */
    fun render(a: Int, to: Int, t: Float, grow: Float, c0: Int, r0: Int, c1: Int, r1: Int): Bitmap {
        val b = blobs
        val scale = grow * 1023f / 255f
        morph(b.fields[a], b.fields[to], b.cols, b.rows, b.moveX[a], b.moveY[a], b.blocksX, b.blocksY, if (a == to) 0f else t, c0, r0, c1, r1) { k, v ->
            px[k] = colors[(v * scale).toInt().coerceIn(0, 1023)]
        }
        val bmp = pool[next] ?: Bitmap.createBitmap(b.cols, b.rows, Bitmap.Config.ARGB_8888).also { pool[next] = it }
        next = (next + 1) % pool.size
        if (c1 > c0 && r1 > r0) bmp.setPixels(px, r0 * b.cols + c0, b.cols, c0, r0, c1 - c0, r1 - r0)
        return bmp
    }
}

/**
 * The field [t] (0 … 1) of the way from [a] to [b] ([cols] × [rows], 0 … 255), for the cells [c0] ≤ column < [c1],
 * [r0] ≤ row < [r1], each handed to [out] (its index, its amount): each cell takes what's coming to it from [a]
 * (carried t of the way along the motion) and from [b] (carried back the rest of the way), mixed by t. A shower that
 * moved shows once, in between, at its full strength; one that's growing or dying grows or thins in place. The motion
 * ([mx], [my], in cells) is per block ([bx] × [by] over the field), smoothly read between blocks (worked out once a row).
 * GpuMorph's shader is this, a pixel at a time.
 */
inline fun morph(
    a: ByteArray, b: ByteArray, cols: Int, rows: Int, mx: FloatArray, my: FloatArray, bx: Int, by: Int, t: Float,
    c0: Int = 0, r0: Int = 0, c1: Int = cols, r1: Int = rows, out: (Int, Float) -> Unit,
) {
    val sx = bx.toFloat() / cols; val sy = by.toFloat() / rows
    val rowX = FloatArray(bx); val rowY = FloatArray(bx)
    for (r in r0.coerceAtLeast(0) until r1.coerceAtMost(rows)) {
        // the motion along this row, at each block's middle
        val fy = ((r + 0.5f) * sy - 0.5f).coerceIn(0f, (by - 1).toFloat())
        val j0 = fy.toInt().coerceAtMost(maxOf(by - 2, 0)); val j1 = minOf(j0 + 1, by - 1); val ty = fy - j0
        for (i in 0 until bx) {
            rowX[i] = mx[j0 * bx + i] + (mx[j1 * bx + i] - mx[j0 * bx + i]) * ty
            rowY[i] = my[j0 * bx + i] + (my[j1 * bx + i] - my[j0 * bx + i]) * ty
        }
        for (c in c0.coerceAtLeast(0) until c1.coerceAtMost(cols)) {
            val fx = ((c + 0.5f) * sx - 0.5f).coerceIn(0f, (bx - 1).toFloat())
            val i0 = fx.toInt().coerceAtMost(maxOf(bx - 2, 0)); val i1 = minOf(i0 + 1, bx - 1); val tx = fx - i0
            val ux = rowX[i0] + (rowX[i1] - rowX[i0]) * tx; val uy = rowY[i0] + (rowY[i1] - rowY[i0]) * tx
            val va = if (t >= 1f) 0f else sample(a, cols, rows, c - t * ux, r - t * uy)
            val vb = if (t <= 0f) 0f else sample(b, cols, rows, c + (1 - t) * ux, r + (1 - t) * uy)
            out(r * cols + c, va * (1 - t) + vb * t)
        }
    }
}

/**
 * One cell's colour for [i] (0 … 1) of rain or snow on [ramp]: clear below a trace (the ramp's first stop), then the
 * ramp, its opacity easing in over a short edge, so a shower thinning away shrinks rather than going see-through.
 */
fun blobArgb(i: Float, ramp: Ramp): Int {
    val start = ramp.stops[0]
    if (i < start) return 0
    val e = ((i - start) / 0.07f).coerceIn(0f, 1f)
    val a = (255 * 0.9f * e * e * (3 - 2 * e)).roundToInt()
    return (a shl 24) or (ramp.at(i) and 0xFFFFFF)
}
