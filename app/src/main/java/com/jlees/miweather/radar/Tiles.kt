// The radar's pictures: fetched six at a time as they come into view, kept in memory (a quarter of the app's heap's size, 16 to 96 MB of pictures) and, as
// each frame's are dated and never change, on the phone too, up to about 50 MB,
// so a place you've looked at comes back at once. While a tile loads, the nearest one already here stands in for it: the
// level above, cropped and enlarged, or the four below, shrunk. So zooming never flashes blank squares.
package com.jlees.miweather.radar

import com.jlees.miweather.radar.smooth.*
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.jlees.miweather.weather.Http
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.math.floor
import kotlin.math.pow

/**
 * What a picture is kept by: its address, but the same frame's the same picture whichever of IEM's caches it came from
 * (its short "cache" for frames under 30 minutes old, its long "c" after), so a frame turning 30 minutes old isn't read
 * and asked for again (found 2026-12-05).
 */
fun tileKey(url: String): String = url.replace("/cache/tile.py/", "/c/tile.py/")

/**
 * A cache folder over [cap] (as the phone counts it, whole 4 KB blocks, at least one a file even when empty, a clear tile:
 * by their lengths, hundreds of small files took twice the cap and more) loses the files unused longest until it's under [to].
 * Each file's size and age read once, and sorted only when it's over (they were read again at every comparison).
 */
internal fun trimFolder(dir: File, cap: Long, to: Long) {
    val files = dir.listFiles()?.map { Triple(it, it.lastModified(), maxOf(4096L, (it.length() + 4095) / 4096 * 4096)) } ?: return
    var total = files.sumOf { it.third }
    if (total <= cap) return
    for ((f, _, n) in files.sortedBy { it.second }) { if (total <= to) break; if (f.delete()) total -= n }
}

/** A cache file's name for [key]: its SHA-1, in hex. */
internal fun cacheName(key: String) = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).toHexString()

/** [bytes] written to [f] whole or not at all (to a file beside it, then put in its place): never a file cut short. */
internal fun writeWhole(f: File, bytes: ByteArray) {
    val part = File(f.parentFile, f.name + ".part")
    part.writeBytes(bytes)
    if (!part.renameTo(f)) { part.delete(); throw java.io.IOException("couldn't keep ${f.name}") }
}

/** The phone's copy of the radar's pictures: capped, the longest unused going first. */
private const val DISK_CAP = 50L shl 20
private const val DISK_TRIM_TO = 40L shl 20

class Tiles(private val dir: File) {
    // room for every radar frame over the view (13 frames of about 8 tiles) and RainViewer's coverage, at two zooms: a
    // quarter of the app's heap's size, 16 to 96 MB (heapShare; the pictures live outside the app's own heap since Android 8). Too little,
    // and the radar's frames push out each other as it's scrubbed: each fetched and read again, round and round,
    // with the map's own tiles waiting behind them
    private val cache = object : LruCache<String, ImageBitmap>(heapShare(0.25, 96L shl 20).coerceAtLeast(16 shl 20)) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val loading = HashSet<String>()
    /** When a tile last failed: tried again 30 seconds on (a moment offline shouldn't leave holes for good). */
    private val failed = java.util.concurrent.ConcurrentHashMap<String, Long>() // (cleared off the main thread)
    // what's on screen has its own queue: tiles asked for ahead of time (the radar's next frames) wait in a smaller one,
    // so the map and the frame showing are never stuck behind dozens of them
    private val gate = Semaphore(6)
    private val ahead = Semaphore(3)
    // the radar's blobs read every frame's pictures before showing them moving: a queue of their own, wider, one a host
    // (RainViewer's and the map's pictures don't wait behind each other)
    private val reading = java.util.concurrent.ConcurrentHashMap<String, Semaphore>()
    private val writes = java.util.concurrent.atomic.AtomicInteger()
    /** Bumped when a tile arrives: the map reads it to redraw. */
    var version by mutableIntStateOf(0)
    /** How many tiles are on their way (the radar's Pill shows it's loading while any are). */
    var pending by mutableIntStateOf(0)

    /** The tile if it's in memory, else null (and it's fetched; from the phone's copy first, with Keep Radar on). */
    fun get(url: String, scope: CoroutineScope, soon: Boolean = true): ImageBitmap? {
        val key = tileKey(url)
        cache.get(key)?.let { return it }
        if (key in loading || (failed[key]?.let { System.currentTimeMillis() - it < 30_000 } == true)) return null
        loading += key
        pending++
        scope.launch {
            val img = try { (if (soon) gate else ahead).withPermit { withContext(Dispatchers.IO) { runCatching { load(url) }.getOrNull() } } } finally { pending--; loading -= key }
            if (img != null) { cache.put(key, img); failed.remove(key) } else failed[key] = System.currentTimeMillis()
            version++
        }
        return null
    }

    /**
     * The tile now, waiting for it (off the main thread): from memory, else the phone's copy, else the network. Not kept
     * in memory (the radar's blobs read a dozen frames of pictures once each; keeping them would push out what's on
     * screen). Null when it can't be had.
     */
    suspend fun fetch(url: String): android.graphics.Bitmap? {
        cache.get(tileKey(url))?.let { return it.asAndroidBitmap() }
        val host = url.substringAfter("://").substringBefore('/')
        return reading.getOrPut(host) { Semaphore(8) }.withPermit { withContext(Dispatchers.IO) { runCatching { load(url)?.asAndroidBitmap() }.getOrNull() } }
    }

    /** Everything kept, in memory and on the phone, gone (Settings › Radar › Storage). */
    fun clear() { generation++; cache.evictAll(); failed.clear(); dir.listFiles()?.forEach { it.delete() } }
    /** Bumped by [clear]: a picture fetched before it (or before Keep Radar went off) isn't written after. */
    @Volatile private var generation = 0

    /** The pictures in memory let go (the phone's copies stay: read back as they're needed). */
    fun trimMemory() = cache.evictAll()

    /** Only what's in memory already: what stands in while the right tile loads. */
    fun peek(url: String): ImageBitmap? = cache.get(tileKey(url))

    private fun load(url: String): ImageBitmap? {
        val keep = StrengthCache.keep // (Settings › Radar › Keep Radar off: nothing on the phone)
        val gen = generation
        // a radar tile marked "#rain" or "#snow" ([only]) is the same picture, with only that kept
        val source = url.substringBefore('#'); val kind = url.substringAfter('#', "")
        val f = File(dir, cacheName(tileKey(source)))
        val opts = BitmapFactory.Options().apply { inMutable = kind.isNotEmpty(); inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }
        fun decode(b: ByteArray) = if (b.isEmpty()) null else BitmapFactory.decodeByteArray(b, 0, b.size, opts)
        fun fetch() = Http.bytes(source, "image/*").also { b -> if (keep && StrengthCache.keep && gen == generation) runCatching {
            dir.mkdirs(); writeWhole(f, b)
            // (cleared, or Keep Radar switched off, while it was being written: not left behind, where nothing trims it)
            if (!StrengthCache.keep || gen != generation) f.delete() else if (writes.incrementAndGet() % 40 == 1) trimFolder(dir, DISK_CAP, DISK_TRIM_TO)
        } }
        // the phone's copy, if it reads (one cut short, from the app stopped mid-write, is thrown away and fetched again,
        // rather than standing in for the tile for good)
        val kept = if (keep && f.exists()) runCatching { f.readBytes() }.getOrNull()?.also { f.setLastModified(System.currentTimeMillis()) } else null
        val bmp = kept?.let { decode(it) } ?: run { if (kept != null) f.delete(); decode(fetch()) } ?: return null
        if (kind.isNotEmpty()) {
            val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            // RainViewer's ("rain", "snow"), read by its colours
            // (or RainViewer's coverage, "cover": the map's shade where it has no radar)
            // (or NOAA's, "n0q" / "refp": what's too faint to be rain or snow taken out, IemPalette.kt's floor)
            when (kind) { "cover" -> shadeOf(px); "n0q", "refp" -> dropUnderFloor(px, refp = kind == "refp"); else -> keepOnly(px, snow = kind == "snow") }
            // what's taken out is see-through: a picture decoded as opaque would draw it black
            bmp.setHasAlpha(true)
            bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        }
        return bmp.asImageBitmap()
    }

}

/**
 * Draws one layer of [z]-level tiles covering the screen for the view (centre [cx],[cy] in world units, [zoom]), each from
 * [url]. A tile not loaded yet is drawn from what's in memory instead: [held] (the same tile of the frame before, so a
 * looping radar holds its last picture rather than blinking), else the nearest level (above, cropped; else below, its
 * quarters), so zooming shows a softer picture for a moment rather than gaps. [alpha] 0 only asks for the tiles.
 * [covers]: where the source has anything; tiles elsewhere are skipped, never asked for.
 */
internal fun DrawScope.tileLayer(
    tiles: Tiles, scope: CoroutineScope, cx: Double, cy: Double, zoom: Float, z: Int, tileDp: Float, alpha: Float,
    held: ((z: Int, x: Int, y: Int) -> String)? = null, covers: ((z: Int, x: Int, y: Int) -> Boolean)? = null,
    url: (z: Int, x: Int, y: Int) -> String,
) {
    val n = 1 shl z
    val px = tileDp * 2.0.pow((zoom - z).toDouble()) // a z-tile's size on screen
    val left = cx * n - size.width / 2 / px; val top = cy * n - size.height / 2 / px
    val x0 = floor(left).toInt(); val y0 = floor(top).toInt()
    val x1 = floor(left + size.width / px).toInt(); val y1 = floor(top + size.height / px).toInt()
    for (y in y0..y1) {
        if (y < 0 || y >= n) continue
        for (x in x0..x1) {
            val tx = x.mod(n)
            if (covers?.invoke(z, tx, y) == false) continue // nothing there (outside the source's radar): not asked for
            val img = tiles.get(url(z, tx, y), scope, soon = alpha > 0f)
            if (alpha <= 0f) continue
            // floored, not truncated: a tile partly off the left or top edge would come out a pixel short, and leave a seam
            val sx = floor((x - left) * px).toInt(); val sy = floor((y - top) * px).toInt()
            val w = floor((x + 1 - left) * px).toInt() - sx; val h = floor((y + 1 - top) * px).toInt() - sy
            val shown = img ?: held?.let { tiles.peek(it(z, tx, y)) }
            if (shown != null) { drawImage(shown, srcSize = IntSize(shown.width, shown.height), dstOffset = IntOffset(sx, sy), dstSize = IntSize(w, h), alpha = alpha); continue }
            // a stand-in: up to three levels above, the part of it this tile covers
            var drawn = false
            for (k in 1..3) {
                val up = tiles.peek(url(z - k, tx shr k, y shr k)) ?: held?.let { tiles.peek(it(z - k, tx shr k, y shr k)) } ?: continue
                val part = up.width shr k
                val ox = (tx and ((1 shl k) - 1)) * part; val oy = (y and ((1 shl k) - 1)) * part
                drawImage(up, srcOffset = IntOffset(ox, oy), srcSize = IntSize(part, part), dstOffset = IntOffset(sx, sy), dstSize = IntSize(w, h), alpha = alpha)
                drawn = true; break
            }
            // or the level below (zooming out): whichever of its four quarters are here
            if (!drawn) for (q in 0 until 4) {
                val dx = q % 2; val dy = q / 2
                val down = tiles.peek(url(z + 1, tx * 2 + dx, y * 2 + dy)) ?: held?.let { tiles.peek(it(z + 1, tx * 2 + dx, y * 2 + dy)) } ?: continue
                val hw = w / 2; val hh = h / 2 // the left (top) quarter's size; the right (bottom) one takes the rest
                drawImage(down, srcSize = IntSize(down.width, down.height), dstOffset = IntOffset(sx + dx * hw, sy + dy * hh),
                    dstSize = IntSize(if (dx == 0) hw else w - hw, if (dy == 0) hh else h - hh), alpha = alpha)
            }
        }
    }
}
