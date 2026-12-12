// The radar's map, all its own and all on the phone, so it's there at once at any zoom, online or not, and nothing's
// asked of any map service: Natural Earth's (public domain) land, lakes, rivers, country borders, state and province
// lines and cities, drawn in a quiet gray under the radar, the names over it. Medium detail (1:50m, about 0.6 MB) comes
// with the app; the detailed one (1:10m, about 11 MB: every state and province, far more coast, islands, lakes and
// rivers, 7,000 cities, towns' built-up areas and roads, each shown from the zoom it's useful at) is an optional
// download (Settings › Radar › Map). Packed by scripts/build_basemap.py (its format is described there;
// keep the two in step); each island or continent its own shape, so only those on screen are drawn.
package com.jlees.miweather.radar

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.pow

/** The packed files' coordinates: 2^22 across the world. */
private const val Q = (1 shl 22).toFloat()
/** The kinds that are areas (land, lakes, built-up areas): their rings closed. The rest are lines. */
private val AREAS = setOf(0, 1, 6)

/** A shape: its bounding box (world, 0 … 1) and its rings or lines as one path (packed units, [Q] across the world). */
class MapShape(val x0: Double, val y0: Double, val x1: Double, val y1: Double, val path: Path)

/** A city: where it is (world, 0 … 1), how important (0 most … 10), its name, state or province, country and its code. */
class MapCity(val x: Double, val y: Double, val rank: Int, val name: String, val region: String = "", val country: String = "", val cc: String = "")

/**
 * A world map: shapes by kind (0 land, 1 lakes, 2 rivers, 3 borders, 4 states; the detailed one's 6 built-up areas, 7
 * main roads, 8 other roads, 9 smaller rivers) and cities, most important first.
 */
class Basemap(val shapes: Map<Int, List<MapShape>>, val cities: List<MapCity>)

object Basemaps {
    /** Where the detailed map is kept once downloaded: named for the one packed, so an older one isn't taken for it. */
    fun fineFile(ctx: Context) = File(File(ctx.applicationContext.filesDir, "basemap"), "fine-${FINE_SHA256.take(8)}.bin")

    /** Older detailed maps gone (after one's downloaded, removed, or the app's updated to a newer one). */
    // (not this map's download being written, its ".part": the map read for the first time while one was under way deleted it)
    private fun clearOld(ctx: Context) { fineFile(ctx).let { f -> f.parentFile?.listFiles()?.forEach { if (it.name != f.name && it.name != f.name + ".part") it.delete() } } }

    /**
     * The detailed map's address (on mi. Weather's GitHub releases; the app asks GitHub for updates already) and its
     * SHA-256, so a file that isn't the one packed is refused.
     */
    const val FINE_URL = "https://github.com/mi-app-hub/mi-weather/releases/download/offline-map-2/fine.bin"
    const val FINE_SHA256 = "a983adc0603a0d98a1a1323e12e819d0fb1a29ca53b11f538aa91293ad535ed3"
    const val FINE_MB = 11

    // (state: the home card and an open radar follow a download or removal; they kept the old map, the removed one's
    // 11 MB too, until made again, found 2026-12-06)
    private var loaded by androidx.compose.runtime.mutableStateOf<Basemap?>(null)

    /** The map: the detailed one when it's been downloaded, else the one that comes with the app. Off the main thread. */
    fun get(ctx: Context): Basemap? = loaded ?: synchronized(this) {
        loaded ?: run {
            clearOld(ctx)
            val fine = fineFile(ctx).takeIf { it.exists() }?.let { f -> runCatching { read(f.readBytes()) }.getOrNull() }
            fine ?: runCatching { ctx.assets.open("basemap/medium.bin").use { read(it.readBytes()) } }.getOrNull()
        }?.also { loaded = it }
    }

    /** The map if it's been read already (else null: [get] it off the main thread). */
    fun loadedNow(): Basemap? = loaded

    /** The detailed map downloaded or removed: read again next time it's wanted. */
    fun forget() { loaded = null }

    /**
     * Downloads the detailed map, checks it's the one packed, and keeps it. Throws when it can't be had
     * or isn't right. Off the main thread.
     */
    fun download(ctx: Context, wanted: () -> Boolean = { true }) {
        // (Http's own guards: never from debug installs on samples or unit tests, not while the host is turning the app
        // away, counted; never more than the map is, with room; Cancel ([wanted]) stops it between pieces)
        val bytes = com.jlees.miweather.weather.Http.bytes(FINE_URL, "application/octet-stream", limit = (FINE_MB + 2) shl 20, wanted = wanted)
        // (cancelled while it came: dropped, nothing kept)
        if (!wanted()) throw java.util.concurrent.CancellationException("map download cancelled")
        val sum = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
        if (sum != FINE_SHA256) throw java.io.IOException("not the offline map")
        // (the hash proves it's the file packed: it's read once, when it's wanted, not here as well)
        val f = fineFile(ctx); f.parentFile?.mkdirs()
        writeWhole(f, bytes)
        clearOld(ctx); forget()
    }

    /**
     * The detailed map downloading or being removed (Settings › Radar › Map): kept here, for the app, so leaving the page
     * doesn't lose it (the row said "Download" again, and a second tap started a second download).
     */
    var changing by androidx.compose.runtime.mutableStateOf(false)
        private set
    /** The last download or removal failed. */
    var changeFailed by androidx.compose.runtime.mutableStateOf(false)
        private set
    /** Cancel tapped: the download is stopping (within a piece); the row waits for it, so a new one never runs beside it. */
    var cancelling by androidx.compose.runtime.mutableStateOf(false)
        private set
    private val work = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private var job: kotlinx.coroutines.Job? = null

    /** Downloads the detailed map, or removes it when it's here, on the app's own thread; a notice when it's done. Main thread. */
    fun change(ctx: Context) {
        if (changing) return
        changing = true; changeFailed = false
        val app = ctx.applicationContext
        // (ATOMIC: the body always runs, so a Cancel that comes before it starts still ends here and frees the row)
        job = work.launch(start = kotlinx.coroutines.CoroutineStart.ATOMIC) {
            val removing = fineFile(app).exists()
            val ok = runCatching { if (removing) remove(app) else download(app) { isActive } }.isSuccess
            val cancelled = !isActive
            // (cancelled, or failed, a write cut short by a full phone among them: what was read is dropped and any part
            // written deleted, nothing left behind that nothing else clears; cancelled, no notice: Cancel was the person's)
            if (cancelled || !ok) File(fineFile(app).path + ".part").delete()
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.Main) {
                changing = false; cancelling = false; job = null
                if (cancelled) return@withContext
                changeFailed = !ok
                com.jlees.miweather.ui.common.Notices.show(when {
                    ok && removing -> str(R.string.detailed_map_removed)
                    ok -> str(R.string.detailed_map_downloaded)
                    removing -> str(R.string.couldn_t_remove_the_detailed_map)
                    else -> str(R.string.couldn_t_download_the_detailed_map)
                })
            }
        }
    }

    /** Settings › Radar › Map's Cancel: the download stops at its next piece, keeping nothing. Main thread. */
    fun cancel() {
        if (job?.isActive != true) return
        cancelling = true
        job?.cancel()
    }

    /** The detailed map gone (back to the one that comes with the app); throws when it couldn't be deleted. */
    fun remove(ctx: Context) {
        val f = fineFile(ctx)
        if (f.exists() && !f.delete()) throw java.io.IOException("couldn't remove the detailed map")
        clearOld(ctx); forget()
    }

    /** A packed map read (the format in scripts/build_basemap.py); throws on anything that isn't one, never reads past its end. */
    fun read(bytes: ByteArray): Basemap {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun u8() = b.get().toInt() and 0xFF
        fun varint(): Long {
            var shift = 0; var v = 0L
            while (true) {
                val x = u8(); v = v or ((x and 0x7F).toLong() shl shift)
                if (x and 0x80 == 0) return v
                shift += 7; if (shift > 63) throw java.io.IOException("bad number")
            }
        }
        fun count(max: Int): Int { val n = varint(); if (n < 0 || n > max) throw java.io.IOException("bad count"); return n.toInt() }
        if (String(bytes, 0, 4, Charsets.US_ASCII) != "MIBM") throw java.io.IOException("not a map")
        b.position(4)
        if (u8() != 2) throw java.io.IOException("unknown map version")
        val shapes = HashMap<Int, List<MapShape>>(); val cities = ArrayList<MapCity>()
        repeat(u8()) {
            val kind = u8()
            val n = count(1_000_000)
            if (kind == 5) repeat(n) {
                val x = varint() / Q.toDouble(); val y = varint() / Q.toDouble(); val rank = u8()
                fun text() = ByteArray(count(1000)).also { b.get(it) }.decodeToString()
                cities += MapCity(x, y, rank, text(), text(), text(), text())
            } else shapes[kind] = List(n) {
                val x0 = varint() / Q.toDouble(); val y0 = varint() / Q.toDouble(); val x1 = varint() / Q.toDouble(); val y1 = varint() / Q.toDouble()
                val path = Path().apply { fillType = Path.FillType.EVEN_ODD } // (a hole in the land, the Caspian, stays water)
                var px = 0L; var py = 0L
                repeat(count(100_000)) {
                    val pts = count(5_000_000)
                    for (i in 0 until pts) {
                        val dx = varint(); val dy = varint()
                        px += (dx ushr 1) xor -(dx and 1); py += (dy ushr 1) xor -(dy and 1)
                        if (i == 0) path.moveTo(px.toFloat(), py.toFloat()) else path.lineTo(px.toFloat(), py.toFloat())
                    }
                    if (kind in AREAS) path.close()
                }
                MapShape(x0, y0, x1, y1, path)
            }
        }
        return Basemap(shapes, cities)
    }
}

/** Accents, as [java.text.Normalizer] splits them off (made once: a regex a city was made for every search). */
private val MARKS = Regex("\\p{M}+")

/** The copies of the world (-1, 0, 1: one world to the left or right) the view from [left] to [right] reaches. */
internal fun worldCopies(left: Double, right: Double): List<Int> = (-1..1).filter { right - it >= 0 && left - it <= 1 }

/**
 * Place search from the map's own cities (offline, and when the online search can't be had): those whose name starts
 * with what's typed, the most important first; words after a name ("Phoenix Arizona", "Phoenix, AZ", "Paris, France")
 * must match its state, country or country code. Accents and case don't matter.
 */
fun Basemap.search(q: String, limit: Int = 20): List<com.jlees.miweather.weather.Place> {
    fun plain(t: String) = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD).replace(MARKS, "").lowercase().trim()
    val words = plain(q).split(Regex("[,\\s]+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    // (each start of what's typed, made once, not for every city)
    val starts = (words.size downTo 1).map { k -> k to words.take(k).joinToString(" ") }
    val hits = ArrayList<MapCity>()
    for (c in cities) {
        val name = plain(c.name)
        // the longest start of what's typed that the name begins with; the rest has to be where it is
        val n = starts.firstOrNull { (_, s) -> name.startsWith(s) }?.first ?: continue
        if (com.jlees.miweather.weather.inPlace(plain(c.region), plain(c.country), c.cc, words.drop(n))) hits += c
        if (hits.size >= limit * 3) break
    }
    return hits.sortedBy { it.rank }.take(limit).map { c ->
        val lat = Math.toDegrees(kotlin.math.atan(kotlin.math.sinh(Math.PI * (1 - 2 * c.y)))); val lon = c.x * 360 - 180
        com.jlees.miweather.weather.Place("ne:${c.name}:${"%.2f".format(java.util.Locale.US, lat)},${"%.2f".format(java.util.Locale.US, lon)}",
            c.name, c.region, c.country, c.cc, lat, lon)
    }
}

/** The map's colours: a quiet gray, light or [dark], so the radar's colours stand out. */
private class MapPaints(dark: Boolean) {
    val water = if (dark) 0xFF232227.toInt() else 0xFFCDD1D5.toInt()
    val land = Paint().apply { color = if (dark) 0xFF47474A.toInt() else 0xFFE9E9E9.toInt(); isAntiAlias = true }
    val lake = Paint().apply { color = water; isAntiAlias = true }
    val river = Paint().apply { color = water; style = Paint.Style.STROKE; isAntiAlias = true }
    val border = Paint().apply { color = if (dark) 0xFF7A7A7E.toInt() else 0xFF9A9A9E.toInt(); style = Paint.Style.STROKE; isAntiAlias = true }
    val town = Paint().apply { color = if (dark) 0xFF515155.toInt() else 0xFFDEDEE1.toInt(); isAntiAlias = true }
    val road = Paint().apply { color = if (dark) 0xFF58585C.toInt() else 0xFFF6F6F6.toInt(); style = Paint.Style.STROKE; isAntiAlias = true; strokeCap = Paint.Cap.ROUND }
    val mainRoad = Paint().apply { color = if (dark) 0xFF68686C.toInt() else 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; isAntiAlias = true; strokeCap = Paint.Cap.ROUND }
    val state = Paint().apply { color = if (dark) 0xFF5C5C60.toInt() else 0xFFC4C4C8.toInt(); style = Paint.Style.STROKE; isAntiAlias = true; pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f, 4f), 0f) }
    val text = Paint().apply { color = if (dark) 0xFFD0D0D4.toInt() else 0xFF505056.toInt(); isAntiAlias = true }
    val halo = Paint().apply { color = if (dark) 0xFF232227.toInt() else 0xFFF4F4F4.toInt(); isAntiAlias = true; style = Paint.Style.STROKE }
    val dot = Paint().apply { color = text.color; isAntiAlias = true }
}

private val paintsFor = HashMap<Boolean, MapPaints>()

/**
 * [map]'s shapes drawn onto [n] ([w] × [h] px) for the view centred on [cx], [cy] at [zoom]: water, land, lakes, rivers,
 * towns, rivers, roads, state lines, borders, only those on screen. Its own paints, so it can be drawn off the main thread ([MapPicture]).
 */
fun renderShapes(n: android.graphics.Canvas, w: Float, h: Float, map: Basemap, cx: Double, cy: Double, zoom: Float, tileDp: Float, dark: Boolean, density: Float) {
    val p = MapPaints(dark)
    val world = tileDp * 2.0.pow(zoom.toDouble())
    val left = cx - w / 2 / world; val right = cx + w / 2 / world
    val top = cy - h / 2 / world; val bottom = cy + h / 2 / world
    val k = (world / Q).toFloat() // packed units to screen px
    n.drawColor(p.water)
    n.save()
    n.translate((w / 2 - cx * world).toFloat(), (h / 2 - cy * world).toFloat())
    n.scale(k, k)
    // line widths in screen px, whatever the zoom
    val dp = density / k
    p.river.strokeWidth = (if (zoom >= 7) 0.6f else 0.35f) * dp
    p.border.strokeWidth = 0.5f * dp
    p.state.strokeWidth = 0.4f * dp
    p.road.strokeWidth = (if (zoom >= 9) 0.9f else 0.5f) * dp
    p.mainRoad.strokeWidth = (if (zoom >= 8) 1.4f else 0.8f) * dp
    p.state.pathEffect = android.graphics.DashPathEffect(floatArrayOf(2.5f * dp, 1.6f * dp), 0f)
    // each copy of the world the view reaches (it wraps round at the date line: the half of the view past it was bare water)
    for (wrap in worldCopies(left, right)) {
        fun seen(s: MapShape) = s.x1 + wrap >= left && s.x0 + wrap <= right && s.y1 >= top && s.y0 <= bottom
        fun draw(kind: Int, from: Float, paint: Paint) { if (zoom >= from) for (s in map.shapes[kind].orEmpty()) if (seen(s)) n.drawPath(s.path, paint) }
        n.save()
        n.translate(wrap * Q, 0f)
        // (the detailed map's more each from the zoom it's useful at, so zoomed out stays quiet: towns, then main roads,
        // smaller rivers, then every road)
        draw(0, 0f, p.land)
        draw(6, 6f, p.town)
        draw(1, 0f, p.lake)
        draw(2, 4f, p.river)
        draw(9, 6.5f, p.river)
        draw(8, 7.5f, p.road)
        draw(7, 5.5f, p.mainRoad)
        draw(4, 4f, p.state)
        draw(3, 0f, p.border)
        n.restore()
    }
    n.restore()
}

/**
 * The map drawn once into a picture a little bigger than the view, then slid and scaled with it as it pans and zooms
 * (a picture's cheap to draw; the shapes, at the detailed map's detail, aren't, every frame): drawn again, off the main
 * thread, once the view's left it or zoomed [REDRAW_ZOOM] of a level from it, the old one standing in meanwhile. The
 * first is drawn at once, so the map's never blank.
 */
class MapPicture {
    private class Shot(val bitmap: android.graphics.Bitmap, val cx: Double, val cy: Double, val zoom: Float, val map: Basemap, val dark: Boolean)
    @Volatile private var shot: Shot? = null
    private var making = false
    /** Bumped when a new picture's ready, so what draws it draws again. */
    private var version by androidx.compose.runtime.mutableIntStateOf(0)

    private fun make(w: Int, h: Int, map: Basemap, cx: Double, cy: Double, zoom: Float, tileDp: Float, dark: Boolean, density: Float): Shot {
        val bw = (w * MARGIN).toInt(); val bh = (h * MARGIN).toInt()
        val b = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.RGB_565)
        renderShapes(android.graphics.Canvas(b), bw.toFloat(), bh.toFloat(), map, cx, cy, zoom, tileDp, dark, density)
        return Shot(b, cx, cy, zoom, map, dark)
    }

    fun DrawScope.drawMap(map: Basemap, cx: Double, cy: Double, zoom: Float, tileDp: Float, dark: Boolean, scope: kotlinx.coroutines.CoroutineScope) {
        version
        val w = size.width.toInt().coerceAtLeast(1); val h = size.height.toInt().coerceAtLeast(1)
        val world = tileDp * 2.0.pow(zoom.toDouble())
        var s = shot?.takeIf { it.map === map && it.dark == dark } ?: make(w, h, map, cx, cy, zoom, tileDp, dark, density).also { shot = it }
        // where the picture is on screen now
        val sw = tileDp * 2.0.pow(s.zoom.toDouble())
        val bw = s.bitmap.width; val bh = s.bitmap.height
        // (its centre on the copy of the world nearest the view: panning over the date line moves the view a whole world)
        val scx = s.cx + Math.round(cx - s.cx)
        val left = (scx - bw / 2.0 / sw - cx) * world + size.width / 2; val top = (s.cy - bh / 2.0 / sw - cy) * world + size.height / 2
        val scale = world / sw
        val right = left + bw * scale; val bottom = top + bh * scale
        val covered = left <= 0 && top <= 0 && right >= size.width && bottom >= size.height
        if ((!covered || kotlin.math.abs(zoom - s.zoom) > REDRAW_ZOOM) && !making) {
            making = true
            scope.launch(kotlinx.coroutines.Dispatchers.Default) {
                val next = runCatching { make(w, h, map, cx, cy, zoom, tileDp, dark, density) }.getOrNull()
                // (failed, short of memory: tried again in a few seconds, not at the very next frame, as each redraw asked)
                if (next == null) kotlinx.coroutines.delay(5_000)
                // (a redraw after the wait either way: it asks again then, as nothing else may redraw a still card)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { if (next != null) shot = next; making = false; version++ }
            }
        }
        drawIntoCanvas { c ->
            c.nativeCanvas.drawColor(if (dark) 0xFF232227.toInt() else 0xFFCDD1D5.toInt())
            c.nativeCanvas.drawBitmap(s.bitmap, null, RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()), picturePaint)
        }
    }

    private companion object {
        /** The picture's size, of the view's, each way: room to pan a little before it's drawn again. */
        const val MARGIN = 1.35f
        const val REDRAW_ZOOM = 0.4f
        val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    }
}

/**
 * [map]'s cities' names for the view centred on [cx], [cy] (world, 0 … 1) at [zoom] ([tileDp]: a tile's size at zoom 0),
 * the bigger the more zoomed out, never two overlapping, none in the top [clearTop] px (the credits' strip). (Its shapes
 * are [MapPicture]'s.)
 */
fun DrawScope.drawMapLabels(map: Basemap, cx: Double, cy: Double, zoom: Float, tileDp: Float, dark: Boolean, clearTop: Float = 0f, typeface: android.graphics.Typeface? = null, scale: Float = 1f) {
    val p = paintsFor.getOrPut(dark) { MapPaints(dark) }
    val world = tileDp * 2.0.pow(zoom.toDouble())
    val left = cx - size.width / 2 / world; val right = cx + size.width / 2 / world
    val top = cy - size.height / 2 / world; val bottom = cy + size.height / 2 / world
    drawIntoCanvas { c ->
        val n = c.nativeCanvas
        run {
            // which cities show: the most important zoomed out, smaller towns as it zooms in (rank 0 … 10)
            val most = ((zoom - 2.5f) * 1.3f).toInt().coerceIn(0, 10)
            // (in the app's font and the phone's text size, as the rest of the map's words: it was the system's at a fixed size)
            val textPx = 12.5f * density * fontScale * scale // ([scale]: the app's Font Size)
            p.text.textSize = textPx; p.halo.textSize = textPx; p.halo.strokeWidth = 3f * density
            if (typeface != null) { p.text.typeface = typeface; p.halo.typeface = typeface }
            val taken = ArrayList<RectF>()
            val copies = worldCopies(left, right)
            cities@ for (city in map.cities) for (wrap in copies) {
                if (city.rank > most) continue@cities
                if (city.x + wrap !in left..right || city.y !in top..bottom) continue
                val x = ((city.x + wrap - cx) * world + size.width / 2).toFloat(); val y = ((city.y - cy) * world + size.height / 2).toFloat()
                val w = p.text.measureText(city.name)
                val box = RectF(x - 4 * density, y - textPx, x + 8 * density + w, y + 6 * density)
                if (box.top < clearTop || taken.any { RectF.intersects(it, box) }) continue
                taken += box
                n.drawCircle(x, y, 2.5f * density, p.dot)
                n.drawText(city.name, x + 6 * density, y + textPx / 3, p.halo)
                n.drawText(city.name, x + 6 * density, y + textPx / 3, p.text)
                if (taken.size > 60) break@cities
            }
        }
    }
}
