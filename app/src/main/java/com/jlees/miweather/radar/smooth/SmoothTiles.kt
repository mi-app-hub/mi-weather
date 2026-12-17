// Smooth's tiles: each of the radar's pictures rounded off once, as a tile, and kept (Blobs.build assembles frames
// from them by copying). The rounding off keeps to the same sums the whole-field one did (the pictures' square pixels never
// show, small showers stay, storms keep their size; the tests hold it to them), worked out on the tile and a margin of its
// neighbours, in arrays each thread keeps: a tile is small enough to stay in the processor's cache, nothing is left
// for the phone to tidy up, and a clear tile (most of them, most days) is no work at all.
package com.jlees.miweather.radar.smooth

import android.util.LruCache
import kotlin.math.roundToInt

/** A clear tile of [size] pixels: one for all of them (never written to), so clear sky is told at a glance and costs nothing. */
internal fun clearTile(size: Int): ByteArray = clearTiles.getOrPut(size) { ByteArray(size * size) }
private val clearTiles = java.util.concurrent.ConcurrentHashMap<Int, ByteArray>()

/** Whether [b] is one of the shared clear tiles ([clearTile]). */
internal fun isClearTile(b: ByteArray) = clearTiles[kotlin.math.sqrt(b.size.toDouble()).toInt()] === b

/** A thread's arrays to work a tile out in ([n] cells each: the tile and its margin; [wide], [m]: with the specks' reach too). */
private class Scratch(val n: Int, val m: Int) {
    val wide = FloatArray(m)
    val f = FloatArray(n); val one = FloatArray(n); val two = FloatArray(n); val peak = FloatArray(n)
    val soft = FloatArray(n); val gain = FloatArray(n); val tmp = FloatArray(n)
}
private val scratch = ThreadLocal<Scratch>()

internal object SmoothTiles {
    /** A tile rounded off, and which of its eight neighbours it was made with ([had]: a bit each, row by row). */
    private class Entry(val bytes: ByteArray, val had: Int)
    private val kept = object : LruCache<String, Entry>(com.jlees.miweather.radar.heapShare(0.1, 32L shl 20)) {
        override fun sizeOf(key: String, value: Entry) = if (isClearTile(value.bytes)) key.length * 2 + 64 else value.bytes.size
    }

    /**
     * The tile kept by [key], if it was made with every neighbour it has in the grid asked for now ([within]: a bit each,
     * row by row): then nothing of it or around it need be read again. Null: to be made ([of]).
     */
    fun kept(key: String, within: Int): ByteArray? = kept.get(key)?.takeIf { it.had and within == within }?.bytes

    /** Every tile kept, gone (the radar cache cleared). */
    fun clear() = kept.evictAll()

    /**
     * Tile ([i], [j]) of [grid] ([tw] × [th] tiles of [size] pixels, 0 … 255, null where missing) rounded off: [r] how far
     * each pass reaches (pixels), [inner] how fully a storm's core is smoothed, as Smooth's roundOff takes them. Kept by
     * [key]; made again only when more of its neighbours are here than it was made with (a tile at the edge of what's
     * read, later inside it). Null when the tile itself is missing. [pxKm] (a pixel's size, km) above 0: the lone specks
     * taken out of the readings first, as the source has them (`dropSpecks`), before rounding off spreads each into a patch
     * that looked like a shower (the user's report, 2026-12-17); read that much further into the neighbours, so a
     * pixel's fate is the same whichever tile works it out (no seams).
     */
    fun of(key: String, grid: List<ByteArray?>, tw: Int, th: Int, i: Int, j: Int, size: Int, r: Int, inner: Float, pxKm: Double = 0.0): ByteArray? {
        val own = grid[j * tw + i] ?: return null
        fun at(di: Int, dj: Int): ByteArray? { val x = i + di; val y = j + dj; return if (x < 0 || y < 0 || x >= tw || y >= th) null else grid[y * tw + x] }
        var have = 0
        for (dj in -1..1) for (di in -1..1) if ((di != 0 || dj != 0) && at(di, dj) != null) have = have or (1 shl ((dj + 1) * 3 + di + 1))
        kept.get(key)?.let { if (it.had and have == have) return it.bytes }
        // the tile and [pad] of each neighbour around it, as numbers (nothing where a neighbour's missing); clear all over:
        // a clear tile. A big tile (RainViewer's 512) is worked out a quarter at a time, each with its own margin: the
        // same sums (a pixel only reaches [pad] around it), in arrays a quarter the size (a 512 tile's were about 7.7 MB
        // a thread, held by up to four, found 2026-12-06)
        val pad = 6 * r
        val parts = if (size > 256) 2 else 1
        val part = size / parts; val w = part + 2 * pad
        // (the specks' reach past the margin: everything rounding off reads is judged with its whole square in view)
        val reach = if (pxKm > 0) kotlin.math.ceil(SPECK_REACH_KM / pxKm).toInt() else 0
        val big = pad + reach; val ww = part + 2 * big
        // (the largest kept, only its first w² cells used: NEXRAD's and HRRR's reaches in one build made them anew at each switch)
        val had = scratch.get()
        val s = had?.takeIf { it.n >= w * w && it.m >= ww * ww } ?: Scratch(maxOf(w * w, had?.n ?: 0), maxOf(ww * ww, had?.m ?: 0)).also { scratch.set(it) }
        val f = s.f; val wide = s.wide
        val clear = clearTile(size)
        var out: ByteArray? = null
        val piece = if (parts == 1) null else ByteArray(part * part)
        for (qy in 0 until parts) for (qx in 0 until parts) {
            wide.fill(0f, 0, ww * ww)
            var any = false
            // (the window's top left in the 3 × 3 tiles' pixels, the tile itself starting at [size], [size])
            val ox = size + qx * part - big; val oy = size + qy * part - big
            for (dj in -1..1) for (di in -1..1) {
                val t = at(di, dj) ?: continue
                if (t === clear) continue
                // (the part of [t] inside the window: its pixels x0 ≤ x < x1, y0 ≤ y < y1)
                val tx = (di + 1) * size; val ty = (dj + 1) * size
                val x0 = maxOf(0, ox - tx); val x1 = minOf(size, ox + ww - tx)
                val y0 = maxOf(0, oy - ty); val y1 = minOf(size, oy + ww - ty)
                if (x0 >= x1 || y0 >= y1) continue
                for (y in y0 until y1) {
                    var from = y * size + x0; var to = (ty + y - oy) * ww + tx + x0 - ox
                    for (x in x0 until x1) { val v = t[from++].toInt() and 0xFF; if (v != 0) { wide[to] = v.toFloat(); any = true }; to++ }
                }
            }
            if (!any) continue
            if (reach > 0) dropSpecks(wide, ww, ww, pxKm)
            // (the window rounding off reads: [reach] in from the wide one's edges)
            any = false
            for (y in 0 until w) {
                System.arraycopy(wide, (y + reach) * ww + reach, f, y * w, w)
                if (!any) for (x in y * w until y * w + w) if (f[x] != 0f) { any = true; break }
            }
            if (!any) continue
            val o = out ?: ByteArray(size * size).also { out = it }
            if (piece == null) roundOffTile(s, w, size, r, inner, o)
            else {
                piece.fill(0); roundOffTile(s, w, part, r, inner, piece)
                for (y in 0 until part) System.arraycopy(piece, y * part, o, (qy * part + y) * size + qx * part, part)
            }
        }
        val result = out ?: clear
        kept.put(key, Entry(result, have))
        return result
    }
}

/**
 * Smooth's roundOff on a tile: [s].f holds the tile ([size] pixels) with a margin of 6 × [r] around it ([w] across in
 * all); the tile's own pixels come out in [out], 0 … 255. The same sums as roundOff (two passes of smoothing, the
 * strongest nearby before and after, small showers raised back by what smoothing took), each pass over one step less
 * of the margin than the last, so the tile's own pixels are exactly as a whole field's would be; and only around the
 * rain: each pass over the box the rain is in, as far out as that pass can reach, the rest left as nothing.
 */
private fun roundOffTile(s: Scratch, w: Int, size: Int, r: Int, inner: Float, out: ByteArray) {
    val f = s.f; val one = s.one; val two = s.two; val peak = s.peak; val soft = s.soft; val gain = s.gain
    // the box the rain is in
    var bx0 = w; var bx1 = 0; var by0 = w; var by1 = 0
    for (y in 0 until w) { val b = y * w; for (x in 0 until w) if (f[b + x] != 0f) { if (x < bx0) bx0 = x; if (x >= bx1) bx1 = x + 1; if (y < by0) by0 = y; by1 = y + 1 } }
    val n = w * w
    one.fill(0f, 0, n); two.fill(0f, 0, n); peak.fill(0f, 0, n); soft.fill(0f, 0, n); gain.fill(0f, 0, n)
    // (a pass reaching [reach] from the rain, kept [edge] in from the margin's own edge)
    fun x0(reach: Int, edge: Int) = maxOf(bx0 - reach, edge)
    fun x1(reach: Int, edge: Int) = minOf(bx1 + reach, w - edge)
    fun y0(reach: Int, edge: Int) = maxOf(by0 - reach, edge)
    fun y1(reach: Int, edge: Int) = minOf(by1 + reach, w - edge)
    box(f, one, s.tmp, w, x0(r, r), x1(r, r), y0(r, r), y1(r, r), r)
    box(one, two, s.tmp, w, x0(2 * r, 2 * r), x1(2 * r, 2 * r), y0(2 * r, 2 * r), y1(2 * r, 2 * r), r)
    top(f, peak, s.tmp, w, x0(2 * r, 2 * r), x1(2 * r, 2 * r), y0(2 * r, 2 * r), y1(2 * r, 2 * r), 2 * r)
    top(two, soft, s.tmp, w, x0(4 * r, 4 * r), x1(4 * r, 4 * r), y0(4 * r, 4 * r), y1(4 * r, 4 * r), 2 * r)
    // how much smoothing dimmed the strongest rain around each pixel (as how far above 1), then smoothed itself
    for (y in y0(4 * r, 4 * r) until y1(4 * r, 4 * r)) { val b = y * w; for (x in x0(4 * r, 4 * r) until x1(4 * r, 4 * r)) { val v = soft[b + x]; soft[b + x] = if (v > 0.5f) (peak[b + x] / v).coerceIn(1f, 9f) - 1f else 0f } }
    box(soft, gain, s.tmp, w, x0(5 * r, 5 * r), x1(5 * r, 5 * r), y0(5 * r, 5 * r), y1(5 * r, 5 * r), r)
    val pad = 6 * r
    for (y in y0(5 * r, pad) until y1(5 * r, pad)) {
        val b = y * w; val o = (y - pad) * size - pad
        for (x in x0(5 * r, pad) until x1(5 * r, pad)) {
            val k = b + x
            if (two[k] == 0f && peak[k] == 0f) continue // (clear here)
            val half = (f[k] + one[k]) / 2
            val edge = one[k] + (two[k] - one[k]) * inner
            val core = maxOf(half + (two[k] - half) * inner, edge)
            out[o + x] = maxOf(core, minOf(two[k] * (1f + gain[k]), peak[k])).roundToInt().coerceIn(0, 255).toByte()
        }
    }
}

/** [dst] over columns [x0] ≤ … < [x1], rows [y0] ≤ … < [y1] of a [w]-wide square: the average of [src] within [r] (across, then down). */
private fun box(src: FloatArray, dst: FloatArray, tmp: FloatArray, w: Int, x0: Int, x1: Int, y0: Int, y1: Int, r: Int) {
    val inv = 1f / ((2 * r + 1) * (2 * r + 1))
    for (y in y0 - r until y1 + r) { val b = y * w; for (x in x0 until x1) { var v = src[b + x]; for (d in 1..r) v += src[b + x - d] + src[b + x + d]; tmp[b + x] = v } }
    for (y in y0 until y1) { val b = y * w; for (x in x0 until x1) { var v = tmp[b + x]; for (d in 1..r) v += tmp[b + x - d * w] + tmp[b + x + d * w]; dst[b + x] = v * inv } }
}

/** [dst] over columns [x0] ≤ … < [x1], rows [y0] ≤ … < [y1] of a [w]-wide square: the largest of [src] within [r] (across, then down). */
private fun top(src: FloatArray, dst: FloatArray, tmp: FloatArray, w: Int, x0: Int, x1: Int, y0: Int, y1: Int, r: Int) {
    for (y in y0 - r until y1 + r) { val b = y * w; for (x in x0 until x1) { var v = src[b + x]; for (d in 1..r) v = maxOf(v, src[b + x - d], src[b + x + d]); tmp[b + x] = v } }
    for (y in y0 until y1) { val b = y * w; for (x in x0 until x1) { var v = tmp[b + x]; for (d in 1..r) v = maxOf(v, tmp[b + x - d * w], tmp[b + x + d * w]); dst[b + x] = v } }
}

/**
 * The pixels of [tiles] ([tw] × [th] tiles of [size], null where missing: clear) from pixel ([x0], [y0]) of the grid,
 * [w] × [h] of them, row after row: copied a run of a tile at a time. Outside the grid, clear.
 */
internal fun region(tiles: List<ByteArray?>, tw: Int, th: Int, size: Int, x0: Int, y0: Int, w: Int, h: Int): ByteArray {
    val out = ByteArray(w * h)
    val shift = Integer.numberOfTrailingZeros(size); val mask = size - 1
    val clear = clearTile(size)
    val end = minOf(w, tw * size - x0)
    for (r in 0 until h) {
        val gy = y0 + r
        if (gy < 0 || gy >= th * size) continue
        var c = maxOf(0, -x0)
        while (c < end) {
            val gx = x0 + c
            val run = minOf(end - c, size - (gx and mask))
            val t = tiles[(gy shr shift) * tw + (gx shr shift)]
            if (t != null && t !== clear) System.arraycopy(t, ((gy and mask) shl shift) + (gx and mask), out, r * w + c, run)
            c += run
        }
    }
    return out
}

/**
 * [src] twice the size, read smoothly between its pixels (as smooth/Fields.kt's enlarge does, in whole numbers): [src]
 * is [fc] × [fr] pixels with one more all round ([fc] + 2 across), so the edges are read from what's really past them.
 */
internal fun twice(src: ByteArray, fc: Int, fr: Int): ByteArray {
    val sw = fc + 2; val cols = 2 * fc
    val out = ByteArray(cols * 2 * fr)
    // each of [src]'s rows across at twice the size (4 times its amounts), three at a time: the row before, this, the next
    var prev = IntArray(cols); var cur = IntArray(cols); var next = IntArray(cols)
    var prevAny = false; var curAny = false; var nextAny = false
    fun across(row: Int, into: IntArray): Boolean {
        val b = row * sw
        var any = false
        for (x in b until b + sw) if (src[x].toInt() != 0) { any = true; break }
        if (!any) return false
        for (i in 0 until fc) {
            val l = src[b + i].toInt() and 0xFF; val m = src[b + i + 1].toInt() and 0xFF; val n = src[b + i + 2].toInt() and 0xFF
            into[2 * i] = l + 3 * m; into[2 * i + 1] = 3 * m + n
        }
        return true
    }
    prevAny = across(0, prev); curAny = across(1, cur)
    for (j in 0 until fr) {
        nextAny = across(j + 2, next)
        if (prevAny || curAny || nextAny) {
            // (a clear row's numbers are whatever was there before: counted as nothing)
            val a = 2 * j * cols; val b = a + cols
            for (x in 0 until cols) {
                val p = if (prevAny) prev[x] else 0; val c = if (curAny) cur[x] else 0; val n = if (nextAny) next[x] else 0
                out[a + x] = ((p + 3 * c + 8) shr 4).toByte(); out[b + x] = ((3 * c + n + 8) shr 4).toByte()
            }
        }
        val t = prev; prev = cur; cur = next; next = t
        prevAny = curAny; curAny = nextAny
    }
    return out
}
