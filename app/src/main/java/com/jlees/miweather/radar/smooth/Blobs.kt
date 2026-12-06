// Smooth: the engine that makes the radar's rain (or snow) overlay, drawn as shapes that morph from one radar frame into
// the next, never two pictures fading into each other. Its own folder, apart from the radar page that shows it:
//  - Blobs.kt (here): the sets (a field a frame over the map's area, and the motion between them), built as the map
//    asks (Blobs.build: newest frame first, the rest filling in), kept and packed away for the windows looked at lately.
//    The build hangs everything on the radar's own tiles, not the view: each tile's picture read once (StrengthCache.kt)
//    and rounded off once as a tile (SmoothTiles.kt), kept; a frame over an area is those tiles' pixels copied into
//    place (the forecast's coarser pictures doubled; zoomed past the pictures' detail, curved between: Fields.kt's
//    fieldFrom), so moving the map, a later stage, or the radar opened again rounds nothing off twice, and clear sky is
//    one shared tile and no work (rewritten 2026-12-05 to do as little as it can: the user's ask);
//  - SmoothTiles.kt: a picture rounded off as a tile, so its square pixels never show and small showers stay;
//  - Fields.kt: reading pictures into fields between or over their pixels, enlarging, and smoothing (for the motion);
//  - Motion.kt: where each part of the rain went between each frame and the next, coarse to fine and to a fraction of
//    a cell, and the hour ahead carried on along it;
//  - GpuMorph.kt (the graphics chip) and Morpher.kt (the processor): any moment between two frames as one field, both
//    frames carried along the motion to that moment and their amounts mixed, so a shower slides, turns, grows or
//    shrinks, and one that's ending thins until it's gone rather than a ghost fading out over its next place;
//  - GpuCompute.kt: reading the pictures on the chip where that's quicker; StrengthCache.kt: what's been read, kept.
// Pleasing more than exact: the rest of the app is the accurate part.
package com.jlees.miweather.radar.smooth

import com.jlees.miweather.radar.*

import android.graphics.Bitmap
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withPermit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The blobs' fields: a cell per pixel of the radar's pictures over the area (their own detail), within these bounds
 * across, as many down as keeps cells square.
 */
internal const val MIN_COLS = 320
internal const val MAX_COLS = 800
/**
 * The lattice a set's area sits on, in its cells ([latticeArea]): every way a field is made (a grid 2, 3 or 4 times
 * coarser, enlarged; the motion's blocks of [BLOCK] × [DOWN]) divides it, so two sets at the same detail have the very
 * same cells where they overlap.
 */
internal const val LATTICE = 12

/**
 * [a] grown onto the [LATTICE] of [detail]'s pictures' pixels (zoom, tile size), when its cells are those pixels (not
 * so wide or narrow that [MIN_COLS] or [MAX_COLS] decides): the same view gives the same area as ever, and areas for
 * views nearby share their cells exactly. Otherwise [a] as it is.
 */
fun latticeArea(a: Area, detail: Pair<Int, Int>): Area {
    val per = (1 shl detail.first).toDouble() * detail.second
    val w = (a.right - a.left) * per
    if (w < MIN_COLS || w > MAX_COLS - 2 * LATTICE) return a
    fun down(v: Double) = floor(v * per / LATTICE) * LATTICE / per
    fun up(v: Double) = kotlin.math.ceil(v * per / LATTICE) * LATTICE / per
    return Area(down(a.left), down(a.top).coerceAtLeast(0.0), up(a.right), up(a.bottom).coerceAtMost(1.0), a.zoom)
}

/**
 * The engine's own threads: half the phone's cores (2 to 4), each a step below the app's own in priority ([ENGINE_NICE]),
 * so making the rain never takes a core the screen needs, nor runs every core hot (the user's ask, 2026-12-05: cooler,
 * and no dropped frames while it builds). Idle, they go.
 */
val engineThreads: kotlinx.coroutines.CoroutineDispatcher = java.util.concurrent.ThreadPoolExecutor(
    (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4), (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4),
    20, java.util.concurrent.TimeUnit.SECONDS, java.util.concurrent.LinkedBlockingQueue(),
) { r -> Thread({ runCatching { android.os.Process.setThreadPriority(ENGINE_NICE) }; r.run() }, "radar-smooth").apply { isDaemon = true } }
    .apply { allowCoreThreadTimeOut(true) }.asCoroutineDispatcher()

/**
 * The engine's threads' niceness (the app's own are 0, its screen's -10; 10 and up is Android's background group, the
 * small cores only: cooler still, but the radar would load several times slower). The knob to turn if a phone runs warm.
 */
private const val ENGINE_NICE = 5

/** Motion is worked out on a field a third the size (and first on one a sixth the size), in blocks of 4 of its cells. */
internal const val DOWN = 3
/**
 * The rain over [area] for every frame: its field ([cols] × [rows], 0 … 255 for none … the most), and the motion from
 * it to the next, per block ([blocksX] × [blocksY] over the area), in field cells (the last frame's none: there's nothing
 * after it). [times]: the frames' (the radar's, then the moments ahead); [fine]: at full detail.
 */
class RainBlobs(
    val snow: Boolean, val fine: Boolean, val area: Area, val cols: Int, val rows: Int, val fields: List<ByteArray>,
    val blocksX: Int, val blocksY: Int, val moveX: List<FloatArray>, val moveY: List<FloatArray>, val times: List<Long>,
    /** The last radar frame: the ones after it are ahead (carried on, then the forecast). */
    val now: Int,
    /** Each frame had all its pictures (those are kept when it's built again for the ones that didn't). */
    val whole: List<Boolean>,
    /** Each frame read at this set's own detail (else standing in from a quicker look, until it's read). */
    val sharp: List<Boolean> = List(whole.size) { true },
    /** Each frame's [FrameSpec.key]: what it was made from. */
    val keys: List<String> = emptyList(),
    /** Shown while it's still being read (only the frames read so far: never complete). */
    val partial: Boolean = false,
) {
    val complete get() = !partial && whole.all { it }
    /**
     * Its newest radar frame is still within [KEPT_FOR] (2 hours, the radar's own span): worth showing at once while the
     * frames since are read into it (only those).
     */
    fun fresh() = System.currentTimeMillis() / 1000 - times[now] < KEPT_FOR
}

/**
 * Where a frame's pictures come from: [size]-pixel tiles at zoom [z], each one's address from [url], and how a picture's
 * pixels read ([read]: 0 … 255 a pixel; [kind] names that reading, so what it made can be kept and found again).
 */
class TileLayer(
    val z: Int, val size: Int, val kind: String, val url: (z: Int, x: Int, y: Int) -> String,
    /** The same reading done on the graphics chip (GpuCompute.kt; null where it can't, or it failed). */
    val chip: ((Bitmap) -> ByteArray?)? = null,
    /** Whether the source has anything at tile (z, x, y) (null: everywhere); a tile it hasn't is clear, never asked for. */
    val covers: ((z: Int, x: Int, y: Int) -> Boolean)? = null,
    /** How fine the source itself is (km; 0: its pictures' own pixels): HRRR's 3 km, however finely its tiles are drawn. */
    val nativeKm: Double = 0.0,
    val read: (IntArray) -> ByteArray,
)

/**
 * One frame: its [time], the [layers] read for it, and how their fields (0 … 255 a cell, null where they couldn't be
 * read) make the frame's ([combine]; with one layer, it alone). [carried] above 0: a moment ahead, the last radar frame
 * carried on, that much of it, the rest from the layers (a forecast; none: all carried).
 */
class FrameSpec(
    val time: Long, val layers: List<TileLayer>, val carried: Float = 0f,
    val combine: ((List<FloatArray?>, Area, Int, Int) -> FloatArray?)? = null,
) {
    /** What it's made from (its layers' readings and pictures): the same key, the same frame (by [tileKey]: NOAA's frame
     * changing address at 30 minutes old was made again, its motion too). */
    val key: String = layers.joinToString("|") { it.kind + "@" + tileKey(it.url(0, 0, 0)) } + if (carried > 0f) "~$time~$carried" else ""
}

/**
 * Which moves up to frame [now] the rain's heading is worked out from: those between two frames both read ([held]: a frame
 * standing in for one not read). A held frame's "standing still" slowed the rain carried ahead, or stopped it.
 */
internal fun movesRead(held: BooleanArray, now: Int): List<Int> = (0 until now).filter { !held[it] && !held[it + 1] }

/** A thread's array for a picture's [n] pixels, kept (each tile read made one, 256 KB to 1 MB): exactly [n], as readers go by its size. */
private val pixelArrays = ThreadLocal<IntArray>()
private fun pixels(n: Int): IntArray = pixelArrays.get()?.takeIf { it.size == n } ?: IntArray(n).also { pixelArrays.set(it) }

object Blobs {
    /** Whether the graphics chip may read the pictures and work out the motion (Settings › Radar › GPU Acceleration). */
    @Volatile var gpu = true
    /** The app is in the background (MainActivity): sets built meanwhile are kept packed. */
    @Volatile var background = false

    /** The last set built, kept while the app runs: the radar opened again over the same place shows it at once. */
    @Volatile var last: RainBlobs? = null
        private set

    /**
     * Sets for other windows looked at lately, compressed (a few MB each, up to [PACKED_BYTES] in all): panning back to
     * one shows it at once, while it's still relevant (its radar under 2 hours old).
     */
    private val recent = ArrayDeque<Packed>()
    private val packing = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + engineThreads)

    /** Bumped by [forget]: a build or packing begun before it (the other source's, say) keeps nothing. */
    @Volatile var generation = 0
        private set

    /**
     * [set] is the newest: the one it replaces, a whole set for another window, packed away among the recent. (Locked with
     * [packLast]: one landing between this one's check and its write left a whole set held in the background.)
     */
    @Synchronized fun keep(set: RainBlobs, gen: Int = generation) {
        if (gen != generation) return
        // (the app in the background: a build finishing then is packed away, not held whole, as packLast did the last)
        if (background) { if (set.fine && set.fresh()) pack(set); return }
        val old = last
        // (a quick look finishing late, the home page's card's, never takes the place of the full detail over the same area)
        if (old != null && old.fine && !set.fine && old.area == set.area && old.snow == set.snow && old.fresh()) return
        last = set
        if (old != null && old.fine && old.area != set.area) pack(old)
    }

    /** [old] compressed in among the recent (off the main thread). */
    private fun pack(old: RainBlobs): kotlinx.coroutines.Job { val gen = generation; return packing.launch {
        val p = Packed(old)
        synchronized(recent) {
            if (gen != generation) return@launch
            recent.removeAll { (it.area == old.area && it.snow == old.snow) || !it.fresh() }
            recent.addFirst(p)
            while (recent.size > RECENT || recent.sumOf { it.bytes } > PACKED_BYTES) recent.removeLast()
        }
    } }

    /**
     * The app gone to the background: the last set let go whole and kept packed instead (a few MB, not tens), so the
     * radar opened again over the same place still finds it ([find] unpacks it). Its packing, when there's one to wait on.
     */
    @Synchronized fun packLast(): kotlinx.coroutines.Job? {
        val old = last ?: return null
        last = null
        return if (old.fine && old.fresh()) pack(old) else null
    }

    /** Every set kept, gone (the radar cache cleared). */
    @Synchronized fun forget() { generation++; last = null; synchronized(recent) { recent.clear() } }

    /** A set kept for the window around [view] (the last, or one packed away), for [snow], still recent; or null. Unpacks: off the main thread. */
    fun find(view: Area, snow: Boolean): RainBlobs? {
        last?.takeIf { it.snow == snow && it.fresh() && !needsBlobs(it.area, view) }?.let { return it }
        val p = synchronized(recent) { recent.firstOrNull { it.snow == snow && it.fresh() && !needsBlobs(it.area, view) } } ?: return null
        return p.unpack()
    }

    /**
     * Builds the set over [area] for [frames], the radar's frames up to [now], then the moments ahead; cells as fine as [detail]'s pictures; pictures from [tile]; what's read
     * handed to [onPart] as it comes when there's nothing of this area to show meanwhile; asked for outward from [focus];
     * [only] the frames to read this time; [reuse] a set over this same area whose frames and motion are kept; [base] a
     * quicker look standing in for the frames [sharpOnly] doesn't name. Off the main thread.
     */
    suspend fun build(
        area: Area, frames: List<FrameSpec>, now: Int, detail: Pair<Int, Int>, snow: Boolean, fine: Boolean,
        reuse: RainBlobs?, onPart: suspend (RainBlobs) -> Unit, tile: suspend (String) -> Bitmap?,
        rainAt: ((Long) -> Float?)? = null,
        base: RainBlobs? = null, sharpOnly: ((Int) -> Boolean)? = null, progress: (Float) -> Unit = {},
        focus: Int = now, only: ((Int) -> Boolean)? = null,
    ): RainBlobs = coroutineScope {
        val gen = Blobs.generation
        val (dz, dsize) = detail
        val cols = ((area.right - area.left) * (1 shl dz) * dsize).roundToInt().coerceIn(MIN_COLS, MAX_COLS)
        val rows = (cols * (area.bottom - area.top) / (area.right - area.left)).roundToInt().coerceIn(40, 1600)
        val bx = cols / DOWN / BLOCK; val by = rows / DOWN / BLOCK
        val times = frames.map { it.time }
        val cellKm = (area.right - area.left) * 40_075.0 * cos(Math.toRadians(latOf((area.top + area.bottom) / 2))) / cols
        val chip = Blobs.gpu && gpuMorph
        val empty = ByteArray(cols * rows)
        val still = FloatArray(bx * by); val noMove = still to still

        // ---- a frame's field: its tiles read, rounded off (each once, kept), and put in place

        suspend fun raw(l: TileLayer, x: Int, y: Int): ByteArray? {
            // outside where the source has radar: clear, and had, without asking
            if (l.covers?.invoke(l.z, x, y) == false) return clearTile(l.size)
            val url = l.url(l.z, x, y); val key = l.kind + "@" + tileKey(url)
            return StrengthCache.get(key, l.size) ?: tile(url)?.takeIf { it.width == l.size && it.height == l.size }?.let { bmp ->
                val cpu = { runCatching { l.read(pixels(l.size * l.size).also { px -> bmp.getPixels(px, 0, l.size, 0, 0, l.size, l.size) }) }.getOrNull() }
                if (chip && l.chip != null) Quicker.reads.run({ l.chip.invoke(bmp) }, cpu, trial = fine) else cpu()
            }?.let { if (it.all { b -> b == 0.toByte() }) clearTile(l.size) else it } // (all clear: the one shared clear tile, no work after)
                ?.also { StrengthCache.put(key, it) }
        }

        // one layer over the area (0 … 255 a cell), and whether every picture was there
        suspend fun layer(l: TileLayer): Pair<ByteArray, Boolean> {
            val n = 1 shl l.z
            val tx0 = floor(area.left * n).toInt(); val tx1 = floor(area.right * n).toInt()
            val ty0 = floor(area.top * n).toInt().coerceIn(0, n - 1); val ty1 = floor(area.bottom * n).toInt().coerceIn(0, n - 1)
            val tw = tx1 - tx0 + 1; val th = ty1 - ty0 + 1
            // how many of the area's cells one of the pictures' pixels spans
            val span = cols / ((area.right - area.left) * n * l.size)
            // how many pixels the source's own detail spans at tile [k] (HRRR's 3 km; else a pixel), by the tile's own
            // latitude: the same tile is the same whatever area asks for it
            fun px(k: Int) = maxOf(1f, (l.nativeKm / (40_075.0 * cos(Math.toRadians(latOf((ty0 + k / tw + 0.5) / n))) / (n * l.size))).toFloat())
            // (a storm's core smoothed fully once the detail spans a cell and a half, as Smooth has it: zoomed in, or HRRR's)
            fun full(k: Int) = span * px(k) >= 1.5
            fun key(k: Int) = l.kind + "@" + tileKey(l.url(l.z, (tx0 + k % tw).mod(n), ty0 + k / tw)) + if (full(k)) "#full" else ""
            // the tiles rounded off already, kept: nothing of theirs is read again. The rest are made from their own
            // readings and their neighbours', so only those are read (kept on the phone, or fetched): a pan reads the
            // new edge's tiles and the ones beside them, not every tile of every frame
            val smooth = arrayOfNulls<ByteArray>(tw * th)
            val reads = BooleanArray(tw * th)
            for (k in 0 until tw * th) {
                val i = k % tw; val j = k / tw
                var within = 0
                for (dj in -1..1) for (di in -1..1) if ((di != 0 || dj != 0) && i + di in 0 until tw && j + dj in 0 until th) within = within or (1 shl ((dj + 1) * 3 + di + 1))
                smooth[k] = SmoothTiles.kept(key(k), within)
                if (smooth[k] == null) for (dj in -1..1) for (di in -1..1) if (i + di in 0 until tw && j + dj in 0 until th) reads[(j + dj) * tw + i + di] = true
            }
            val grid = coroutineScope { (0 until tw * th).map { k -> async { if (reads[k]) raw(l, (tx0 + k % tw).mod(n), ty0 + k / tw) else null } }.awaitAll() }
            currentCoroutineContext().ensureActive()
            for (k in 0 until tw * th) if (smooth[k] == null) smooth[k] = SmoothTiles.of(key(k), grid, tw, th, k % tw, k / tw, l.size, spread(px(k)), if (full(k)) 1f else inner(px(k)))
            // where the area's corner is among the tiles' pixels, and a cell's size in them
            val ox = area.left * n * l.size - tx0.toDouble() * l.size; val oy = area.top * n * l.size - ty0.toDouble() * l.size
            val step = 1 / span
            val onPixels = abs(ox - Math.round(ox)) < 1e-6 && abs(oy - Math.round(oy)) < 1e-6 && abs(rows * step - (area.bottom - area.top) * n * l.size) < 1e-6
            val x0 = Math.round(ox).toInt(); val y0 = Math.round(oy).toInt()
            val tiles = smooth.asList()
            val field = when {
                // a cell a pixel: the tiles' pixels, copied
                onPixels && abs(step - 1.0) < 1e-9 -> region(tiles, tw, th, l.size, x0, y0, cols, rows)
                // two cells a pixel (the forecast's pictures, a zoom out): doubled, smoothly
                onPixels && abs(step - 0.5) < 1e-9 && cols % 2 == 0 && rows % 2 == 0 -> twice(region(tiles, tw, th, l.size, x0 - 1, y0 - 1, cols / 2 + 2, rows / 2 + 2), cols / 2, rows / 2)
                // any other (zoomed past the pictures' detail, or far out): read between or over the pixels, as Smooth does
                else -> bytes(fieldFrom(tiles, tw, th, tx0, ty0, n, area, cols, rows, l.size))
            }
            return field to tiles.none { it == null }
        }

        // one frame from its layers, and whether all its pictures were there (no layers: nothing of its own)
        suspend fun read(i: Int): Pair<ByteArray?, Boolean> {
            currentCoroutineContext().ensureActive() // given up on (the map moved on): stop
            val spec = frames[i]
            if (spec.layers.isEmpty()) return null to true
            val combine = spec.combine
            if (combine == null || spec.layers.size < 2) return layer(spec.layers[0])
            val parts = spec.layers.map { layer(it) }
            val made = combine(parts.map { (f) -> FloatArray(f.size) { (f[it].toInt() and 0xFF).toFloat() } }, area, cols, rows) ?: return null to false
            return bytes(made) to parts.all { it.second }
        }

        // ---- what's here already

        val fields = arrayOfNulls<ByteArray>(frames.size)
        val whole = BooleanArray(frames.size)
        val sharp = BooleanArray(frames.size) { true }
        val moves = arrayOfNulls<Pair<FloatArray, FloatArray>>(frames.size) // each frame's to the next
        // frames [reuse] has whole, over this same area and look (not the hour carried on: that follows the newest radar),
        // and the motion between any two of them that follow each other there
        val same = reuse?.takeIf { it.area == area && it.snow == snow && it.cols == cols && it.rows == rows }
        if (same != null) {
            val from = IntArray(frames.size) { i -> if (frames[i].carried > 0f) -1 else same.keys.indexOf(frames[i].key).takeIf { it >= 0 && same.whole[it] && same.sharp[it] } ?: -1 }
            for (i in frames.indices) if (from[i] >= 0) { fields[i] = same.fields[from[i]]; whole[i] = true }
            for (i in 0 until frames.size - 1) if (from[i] >= 0 && from[i + 1] == from[i] + 1) moves[i] = same.moveX[from[i]] to same.moveY[from[i]]
        }
        // frames not asked for at this detail yet: the quicker look's, enlarged, stand in until they're read, with its motion
        val stand = base?.takeIf { it.area == area && it.snow == snow && sharpOnly != null }
        if (stand != null) {
            val from = IntArray(frames.size) { i -> if (fields[i] != null || sharpOnly!!(i)) -1 else stand.times.indexOf(times[i]) }
            for (i in frames.indices) if (from[i] >= 0) { fields[i] = enlarge(stand.fields[from[i]], stand.cols, stand.rows, cols, rows); whole[i] = stand.whole[from[i]]; sharp[i] = false }
            val up = cols.toFloat() / stand.cols
            fun mine(m: FloatArray) = enlarge(m, stand.blocksX, stand.blocksY, bx, by).also { for (k in it.indices) it[k] *= up }
            for (i in 0 until frames.size - 1) if (from[i] >= 0 && from[i + 1] == from[i] + 1 && stand.moveX[from[i]].size == stand.blocksX * stand.blocksY)
                moves[i] = mine(stand.moveX[from[i]]) to mine(stand.moveY[from[i]])
        }

        // ---- reading: outward from the frame looked at, the first on its own (it's what shows first), then three at a time

        val wanted = { i: Int -> fields[i] == null && only?.invoke(i) != false }
        val radarOrder = (now downTo 0).filter(wanted)
        val aheadOrder = (now + 1 until frames.size).filter(wanted)
        val f0 = focus.coerceIn(0, frames.lastIndex)
        val asked = (radarOrder + aheadOrder.filter { frames[it].layers.isNotEmpty() }).sortedBy { abs(it - f0) * 2 + if (it > f0) 1 else 0 }
        val gate = Semaphore(3)
        val jobs = java.util.concurrent.ConcurrentHashMap<Int, Deferred<Pair<ByteArray?, Boolean>>>()
        fun start(i: Int) { jobs[i] = async { gate.withPermit { read(i) } } }
        asked.firstOrNull()?.let { start(it) }
        val rest = async { asked.firstOrNull()?.let { jobs.getValue(it).join() }; for (i in asked.drop(1)) start(i) }
        var done = 0
        fun tick() { done++; progress(0.95f * done / (radarOrder.size + aheadOrder.size).coerceAtLeast(1)) }
        progress(0f)

        // ---- motion (smooth/Motion.kt), each frame's smaller copy made once

        // (the dozen last used: a frame's copy serves its motion in and out, worked out near each other; every frame's kept
        // to the build's end held up to about 44 MB, found 2026-12-05)
        val thirds = java.util.Collections.synchronizedMap(object : LinkedHashMap<ByteArray, FloatArray>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ByteArray, FloatArray>?) = size > 12
        })
        suspend fun moveOf(i: Int, j: Int, prior: Pair<FloatArray, FloatArray>? = null): Pair<FloatArray, FloatArray> {
            currentCoroutineContext().ensureActive()
            return motionBetween(fields[i]!!, fields[j]!!, cols, rows, cellKm, (times[j] - times[i]).coerceAtLeast(60), prior, third = { f: ByteArray -> thirds.getOrPut(f) { shrink(f, cols, rows, DOWN) } })
        }

        // ---- showing what's read so far, when there's nothing of this area to show meanwhile

        val showing = same == null && stand == null
        fun heldAt(k: Int): ByteArray {
            for (d in 0 until frames.size) { fields.getOrNull(k - d)?.let { return it }; fields.getOrNull(k + d)?.let { return it } }
            return empty
        }
        var shownAt = 0L
        // (the radar's frames older than the oldest read, [lo], hold it; then the frames ahead read so far, up to [hi])
        suspend fun show(lo: Int, hi: Int, always: Boolean) {
            if (!showing || (!always && System.currentTimeMillis() - shownAt < 350)) return
            shownAt = System.currentTimeMillis()
            val mv = (0..hi).map { if (it < lo || it == hi) noMove else moves[it] ?: noMove }
            onPart(RainBlobs(snow, fine, area, cols, rows, (0..hi).map { heldAt(maxOf(it, lo)) }, bx, by, mv.map { it.first }, mv.map { it.second },
                times.take(hi + 1), now, List(hi + 1) { false }, partial = true))
        }

        // ---- the radar: newest first, each one's motion to the next as it comes

        for (i in radarOrder) {
            if (jobs[i] == null) rest.await()
            val (f, ok) = jobs.getValue(i).await()
            fields[i] = f ?: empty; whole[i] = ok; tick()
            if (i < now && fields[i + 1] != null) moves[i] = moveOf(i, i + 1, moves.getOrNull(i + 1))
            show(i, now, always = i == now || i == 0)
        }
        // frames not read this time hold the nearest that is, standing still, until a later build reads them
        val held = BooleanArray(frames.size)
        fun hold(i: Int) { if (fields[i] == null) { fields[i] = heldAt(i); held[i] = true; whole[i] = false; sharp[i] = false } }
        suspend fun restOfMoves(until: Int) {
            for (i in 0 until until) if (held[i] || held[i + 1]) moves[i] = noMove
            (0 until until).filter { moves[it] == null }.map { i -> i to async { moveOf(i, i + 1) } }.forEach { (i, d) -> moves[i] = d.await() }
        }
        for (i in 0..now) hold(i)
        restOfMoves(now)

        // ---- ahead: the newest radar carried on along where the rain's been heading, stronger or weaker as the place's
        // forecast expects; where the forecast has pictures of its own (HRRR), handing over to them through the first hour

        val step = if (now >= 1) (times[now] - times[now - 1]).coerceAtLeast(60) else 600L
        val head = heading(movesRead(held, now).map { moves[it]!! }) ?: noMove
        val atNow = rainAt?.invoke(times[now])
        if (aheadOrder.any { frames[it].layers.isNotEmpty() }) rest.await()
        for (i in now + 1 until frames.size) {
            val spec = frames[i]
            val before = (times[i - 1] - times[now]).toFloat() / step; val steps = (times[i] - times[now]).toFloat() / step
            // (carried on from a frame carried on: its move is the heading itself)
            val carriedOnly = spec.layers.isEmpty() && (i - 1 == now || frames[i - 1].layers.isEmpty())
            if (carriedOnly) moves[i - 1] = FloatArray(bx * by) { head.first[it] * (steps - before) } to FloatArray(bx * by) { head.second[it] * (steps - before) }
            if (fields[i] != null || only?.invoke(i) == false) continue // (standing in already, or not this time: held below)
            val got = jobs[i]?.await()
            val its = got?.first
            val carried = if (spec.carried > 0f) advect(fields[now]!!, cols, rows, head.first, head.second, bx, by, steps) else null
            val f = when {
                carried != null && its != null -> ByteArray(carried.size) { (carried[it] * spec.carried + (its[it].toInt() and 0xFF) * (1 - spec.carried)).roundToInt().coerceIn(0, 255).toByte() }
                carried != null -> bytes(carried.also { c -> if (atNow != null) rainAt(times[i])?.let { trend(c, atNow, it, (times[i] - times[now]) / 3600f) } })
                else -> its
            }
            // a forecast frame that couldn't be had (a new run not out yet): the one before's for that time, until it is
            val stale = if (f == null || got?.second == false) same?.let { r -> r.times.indexOf(spec.time).takeIf { it > r.now }?.let { r.fields[it] } } else null
            fields[i] = stale ?: f ?: empty; whole[i] = carried != null || got?.second != false
            if (!carriedOnly && fields[i - 1] != null) moves[i - 1] = moveOf(i - 1, i, moves.getOrNull(i - 2))
            tick()
            show(0, i, always = i == frames.size - 1)
        }
        for (i in now + 1 until frames.size) hold(i)
        restOfMoves(frames.size - 1)
        val each = (0 until frames.size).map { if (it == frames.size - 1) noMove else moves[it]!! } // (the last has nothing after it)
        progress(1f)
        RainBlobs(snow, fine, area, cols, rows, fields.map { it!! }, bx, by, each.map { it.first }, each.map { it.second }, times, now, whole.toList(), sharp.toList(), frames.map { it.key })
            .also { Blobs.keep(it, gen) }
    }

    private fun bytes(f: FloatArray) = ByteArray(f.size) { f[it].roundToInt().coerceIn(0, 255).toByte() }
}

/**
 * Which way of doing one of the build's jobs is quicker on this phone, the graphics chip's or the processor's. Until
 * it's known, the processor's answer is used, and the chip's way is timed beside it, off to one side, one at a time (so
 * trying it never holds the radar up; and only while the full detail's read, behind what's showing already); after a
 * few (the chip's very first, while its shader's made, not counted) the quicker is kept for the session. Phones differ
 * a lot: a chip's round trip can cost more than a light job takes the processor. The chip failing (no answer) settles it
 * for the processor.
 */
internal class Quicker(private val aside: (() -> Unit) -> Unit = { job -> trials.launch { job() } }) {
    private var tries = 0; private var chipNs = 0L; private var cpuNs = 0L
    private val trying = java.util.concurrent.atomic.AtomicBoolean()
    @Volatile private var chip: Boolean? = null

    /** [onChip] or [onCpu], whichever's known to be quicker; still trying, the processor's, the chip's tried if [trial]. */
    fun <T> run(onChip: () -> T?, onCpu: () -> T, trial: Boolean = true): T {
        // (the chip failing once chosen: the processor from then on, not a failed try before every read)
        when (chip) { true -> return onChip() ?: onCpu().also { chip = false }; false -> return onCpu(); null -> {} }
        val t0 = System.nanoTime(); val p = onCpu(); val cpu = System.nanoTime() - t0
        if (trial && trying.compareAndSet(false, true)) aside {
            try {
                val t1 = System.nanoTime(); val c = runCatching(onChip).getOrNull(); val onIt = System.nanoTime() - t1
                synchronized(this) {
                    if (chip == null) {
                        if (c == null) chip = false
                        else if (tries++ > 0) { chipNs += onIt; cpuNs += cpu; if (tries > TRIES) chip = chipNs < cpuNs }
                    }
                }
            } finally { trying.set(false) }
        }
        return p
    }

    companion object {
        internal const val TRIES = 4
        private val trials = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO) // (it waits on the chip)
        /** Reading pictures to strengths. */
        val reads = Quicker()
    }
}

/** How many other windows' sets are kept packed away, at most (fewer when they're big: [PACKED_BYTES]). */
internal const val RECENT = 16

/** A [RainBlobs] with its fields compressed (mostly clear sky): kept for a window looked at lately. */
class Packed(set: RainBlobs) {
    val area = set.area; val snow = set.snow
    // the little things as they are; the fields and the motion compressed (not the set itself: that would keep them whole)
    private val fine = set.fine; private val cols = set.cols; private val rows = set.rows
    private val blocksX = set.blocksX; private val blocksY = set.blocksY
    private val times = set.times; private val now = set.now; private val whole = set.whole; private val sharp = set.sharp; private val keys = set.keys
    private val packed = set.fields.map { deflate(it) }
    private val moveX = set.moveX.map { deflate(floatBytes(it)) }; private val moveY = set.moveY.map { deflate(floatBytes(it)) }
    /** How much it holds, compressed. */
    val bytes = packed.sumOf { it.size.toLong() } + moveX.sumOf { it.size.toLong() } + moveY.sumOf { it.size.toLong() }
    /** Its newest radar frame is still within [KEPT_FOR]. */
    fun fresh() = System.currentTimeMillis() / 1000 - times[now] < KEPT_FOR
    /** The set again, as it was. */
    fun unpack() = RainBlobs(snow, fine, area, cols, rows, packed.map { inflate(it) }, blocksX, blocksY,
        moveX.map { bytesFloat(inflate(it)) }, moveY.map { bytesFloat(inflate(it)) }, times, now, whole, sharp, keys)
}

private fun floatBytes(f: FloatArray): ByteArray = java.nio.ByteBuffer.allocate(f.size * 4).also { it.asFloatBuffer().put(f) }.array()
private fun bytesFloat(b: ByteArray): FloatArray = FloatArray(b.size / 4).also { java.nio.ByteBuffer.wrap(b).asFloatBuffer().get(it) }

/** How long a set stays worth showing (its newest radar frame's age): the radar's own two hours. */
internal const val KEPT_FOR = 2 * 3600L

/** At most this much (compressed) of other windows' sets is kept. */
private const val PACKED_BYTES = 40L * 1024 * 1024

/** Whether [have] no longer serves [view]: none yet, the map gone past it, or zoomed a level or more away. */
fun needsBlobs(have: Area?, view: Area): Boolean = have == null || abs(have.zoom - view.zoom) >= 1f || !have.contains(view)
