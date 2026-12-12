// Getting the radar's rain ready, shared by the radar page and the home page's Radar card (which starts it before the
// radar is opened, so it opens at once). It's NOAA's by default (the lower 48: NEXRAD, then HRRR ahead), or with
// Settings › Radar › Source › RainViewer only RainViewer's last two hours, everywhere, and
// then the next hour worked out here: the newest radar carried on along where the rain's been heading, stronger or
// weaker as the place's own forecast expects (smooth/Motion.kt). Nothing's asked of Open-Meteo for it (its free limit is per
// network: the forecast already fetched for the place is all it uses). Smooth draws them all as one set of morphing shapes. A
// quick look first (every frame from tiles a level out, shown frame by frame as they're read: the newest within a
// moment), then the full detail, the shapes sharpening into it (RadarPage, GpuMorph.kt).
package com.jlees.miweather.radar

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.jlees.miweather.weather.GfsField
import com.jlees.miweather.weather.GfsStep
import com.jlees.miweather.radar.smooth.*
import android.content.Context
import com.jlees.miweather.weather.Http
import com.jlees.miweather.weather.Iem
import com.jlees.miweather.weather.RadarFrame
import com.jlees.miweather.weather.RainViewer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.floor
import kotlin.math.roundToInt

/** A radar frame: its time and its tiles' addresses (zoom, x, y, tile size in pixels). */
class RainFrame(val time: Long, val url: (z: Int, x: Int, y: Int, size: Int) -> String)

/** RainViewer's frames as [RainFrame]s. */
fun rainFrames(host: String, frames: List<RadarFrame>) = frames.map { f -> RainFrame(f.time) { z, x, y, s -> RainViewer.tile(host, f, z, x, y, s) } }

/**
 * The moments ahead of the last radar frame ([last], unix seconds): each 10 minutes for an hour, the radar's rain carried
 * on along where it's been heading. A quick idea of what's coming; further than that it's guesswork.
 */
fun aheadOf(last: Long): List<Long> = (1..6).map { last + it * 600L }

/** Whether the US radar covers the place at [lon], [lat] (the composite's box, a little inside its edges). */
fun inUs(lon: Double, lat: Double) = lon in Iem.WEST + 1..Iem.EAST - 1 && lat in Iem.SOUTH + 1..Iem.NORTH - 0.5

/** Whether [a] (world units) meets the US radar's box at all: outside it, NOAA has nothing, and nothing's asked of it. */
fun meetsUs(a: Area): Boolean {
    // (the map wraps round: the copy of the box nearest the area)
    val w = worldX(Iem.WEST); val e = worldX(Iem.EAST)
    val shift = Math.round((a.left + a.right) / 2 - (w + e) / 2).toDouble()
    return a.right > w + shift && a.left < e + shift && a.bottom > worldY(Iem.NORTH) && a.top < worldY(Iem.SOUTH)
}

/** Whether tile [z]/[x]/[y] meets the US radar's box: Iowa State's tiles outside it are blank, so they're never asked for. */
fun inUsTile(z: Int, x: Int, y: Int): Boolean {
    val n = (1 shl z).toDouble()
    return meetsUs(Area(x / n, y / n, (x + 1) / n, (y + 1) / n, z.toFloat()))
}

/**
 * The US radar's timeline (Settings › Radar › Source › NOAA) from the newest composite ([latest]) and HRRR run ([run]),
 * unix seconds: the composite's two hours, every 5 minutes; then the next hour every 15 minutes (carried on, handing
 * over to HRRR); then HRRR at 1.5 and 2 hours and every hour after, as far as the run reaches (18 hours from its start).
 * Each forecast time is one HRRR has (15-minute steps from the run's start). Pure: (radar times, times ahead with their
 * HRRR minute).
 */
fun usTimeline(latest: Long, run: Long?): Pair<List<Long>, List<Pair<Long, Int?>>> {
    val past = (24 downTo 0).map { latest - it * 300L }
    if (run == null) return past to aheadOf(latest).map { it to null }
    fun minuteAt(t: Long) = (Math.round((t - run) / 900.0) * 15).toInt()
    val ahead = (listOf(15, 30, 45, 60, 90, 120) + (3..18).map { it * 60 }).map { latest + it * 60L }
        .map { t -> minuteAt(t) }.filter { it in 0..1080 }.plus(1080).distinct().sorted()
        .map { m -> run + m * 60L to m }.filter { (t, _) -> t > latest }
    return past to ahead
}

/** The newest composite and HRRR run (Iowa State's "newest" files), asked for at most every 2 minutes (null when they can't be had). */
object UsRadar {
    private var at = 0L; private var latest: Long? = null; private var run: Long? = null
    /** What's known already (null: nothing yet), without asking. */
    val known: Pair<Long, Long?>? get() = latest?.let { it to run }
    private val lock = Mutex()
    suspend fun times(): Pair<Long, Long?>? = lock.withLock {
        if (System.currentTimeMillis() - at > 120_000 || latest == null) {
            withContext(Dispatchers.IO) {
                runCatching { Iem.latest() }.getOrNull()?.let { latest = it }
                runCatching { Iem.hrrrRun() }.getOrNull()?.let { run = it }
            }
            if (latest != null) at = System.currentTimeMillis()
        }
        latest?.let { it to run }
    }
}

/** The app's one copy of the map's tiles (the radar page and the Radar card share what's in memory). */
object TileStore {
    @Volatile private var tiles: Tiles? = null
    /** The one copy if it's been made (none made just to empty it). */
    fun made(): Tiles? = tiles
    fun of(ctx: Context): Tiles = tiles ?: synchronized(this) {
        // (and the radar's read tiles, kept apart from the map's, in their own budget)
        StrengthCache.at(File(ctx.applicationContext.cacheDir, "radar"))
        GfsGrids.at(File(ctx.applicationContext.cacheDir, "gfs"))
        tiles ?: Tiles(File(ctx.applicationContext.cacheDir, "pictures")).also { tiles = it }
    }
}

/**
 * The forecast layers' grids, from NOAA's GFS (weather/Gfs.kt): the fields a layer needs ([fieldsOf]) at each 3-hour
 * step the radar's timeline needs, the whole world's at once, kept in memory for the session and on the phone (Keep
 * Radar; cacheDir/gfs, each good for 6 hours, a run's time); each grid is those sampled at points over the map's area,
 * about a degree apart (GFS's own spacing). Quick to show: the step nearest now first, drawn at once ([partial]), then
 * the rest side by side. The map moved or zoomed: a new grid from what's here, nothing asked. A step that can't be had
 * is left out (the map blends across the gap).
 */
object GfsGrids {
    private val kept = java.util.concurrent.ConcurrentHashMap<Pair<Long, GfsField>, com.jlees.miweather.weather.GribField>()
    /** What's in memory let go (the app gone to the background): the phone's copies, 6 hours good, refill it at once. */
    fun trimMemory() = kept.clear()
    private val lock = Mutex()
    @Volatile private var dir: File? = null
    private const val KEPT_MS = 6 * 3_600_000L

    /** Where steps are kept on the phone (set once, from the app's cache folder). */
    fun at(folder: File) { if (dir == null) dir = folder }

    /**
     * [layer] over [area] at every GFS step from [from] to [to] (unix seconds), or null when none can be had; the step
     * nearest now handed to [partial] first, as soon as it's here.
     */
    suspend fun get(area: Area, from: Long, to: Long, layer: RadarLayer, partial: suspend (GridHere) -> Unit = {}): GridHere? = lock.withLock {
        val fields = fieldsOf(layer).ifEmpty { return null }
        val step = com.jlees.miweather.weather.Gfs.STEP
        val times = (from / step * step..(to + step - 1) / step * step step step).toList()
        val now = System.currentTimeMillis() / 1000
        fun have(t: Long) = fields.all { kept[t to it] != null }
        // (each step as it is at this moment: trimMemory, on the main thread, can empty kept between a check and a read)
        fun steps() = times.mapNotNull { t -> GfsStep(t, fields.associateWith { kept[t to it] ?: return@mapNotNull null }) }
        val first = times.minByOrNull { kotlin.math.abs(it - now) } ?: return null
        // (sampling the grid is up to 49 × 49 points a step: on a worker, not the main thread its caller runs on)
        if (!have(first) && load(first, fields) && times.size > 1) partial(GridHere(withContext(Dispatchers.Default) { gfsGrid(area, steps(), layer) }, area))
        // the rest side by side (four at a time: a handful of small requests to Amazon's open data)
        val gate = kotlinx.coroutines.sync.Semaphore(4)
        kotlinx.coroutines.coroutineScope { times.filter { !have(it) }.map { t -> launch { gate.withPermit { load(t, fields) } } } }
        // (only the steps this timeline needs stay in memory: each field is the whole world, about 260 KB, and a long session
        // kept up to 112 of them, about 29 MB)
        kept.keys.filter { it.first !in times }.forEach { kept.remove(it) }
        // (trimmed meanwhile, the app gone to the background: nothing, not fetched all over again; the grid drawn stays)
        val have = steps()
        if (have.isEmpty()) return null
        GridHere(withContext(Dispatchers.Default) { gfsGrid(area, have, layer) }, area)
    }

    /** [fields] at step [t] into memory: each from the phone's copy when it's fresh, the rest fetched (and kept). False when they can't be had. */
    private suspend fun load(t: Long, fields: List<GfsField>): Boolean = withContext(Dispatchers.IO) {
        val folder = dir
        fun file(f: GfsField) = folder?.let { File(it, "$t-${f.short}.grb") }
        for (f in fields) if (kept[t to f] == null) file(f)?.takeIf { StrengthCache.keep && it.exists() && System.currentTimeMillis() - it.lastModified() < KEPT_MS }
            ?.let { com.jlees.miweather.weather.Gfs.fromKept(it.readBytes()) }?.let { kept[t to f] = it }
        val missing = fields.filter { kept[t to it] == null }
        if (missing.isNotEmpty()) runCatching { com.jlees.miweather.weather.Gfs.step(t, missing) }.getOrNull()?.let { s ->
            s.fields.forEach { (f, g) -> kept[t to f] = g }
            if (folder != null && StrengthCache.keep) runCatching {
                folder.mkdirs()
                s.raw.forEach { (f, b) -> file(f)?.let { writeWhole(it, b) } }
                // (Keep Radar switched off, or cleared, while it was written: not left behind, where nothing trims it)
                if (!StrengthCache.keep) s.raw.keys.forEach { f -> file(f)?.delete() }
                // steps past what's ever read again go (only those under KEPT_MS are)
                folder.listFiles()?.forEach { o -> if (System.currentTimeMillis() - o.lastModified() > KEPT_MS) o.delete() }
            }
        }
        fields.all { kept[t to it] != null }
    }
}

/** The GFS fields [layer] is drawn from (none for the radar's own). */
fun fieldsOf(layer: RadarLayer): List<GfsField> = when (layer) {
    RadarLayer.WIND -> listOf(GfsField.WIND_U, GfsField.WIND_V)
    RadarLayer.TEMPERATURE -> listOf(GfsField.TEMP)
    RadarLayer.PRESSURE -> listOf(GfsField.PRESSURE)
    RadarLayer.RAIN, RadarLayer.SNOW -> emptyList()
}

/**
 * [steps] sampled at points over [area], about a degree apart (6 to 48 across and down), as [layer] shows them: the
 * wind as each point's speed (km/h) and where it blows from; the temperature in °C; pressure in hPa
 * ([com.jlees.miweather.weather.Grid.value]).
 */
fun gfsGrid(area: Area, steps: List<GfsStep>, layer: RadarLayer): com.jlees.miweather.weather.Grid {
    val cols = (((area.right - area.left) * 360).roundToInt().coerceIn(6, 48)) + 1
    val rows = ((latOf(area.top) - latOf(area.bottom)).roundToInt().coerceIn(6, 48)) + 1
    val (lats, lons) = gridPoints(area, rows, cols)
    fun each(f: (GfsStep, Int) -> Double?) = List(lats.size) { k -> steps.map { s -> f(s, k) } }
    fun read(s: GfsStep, f: GfsField, k: Int) = s.fields[f]?.at(lats[k], lons[k])?.toDouble()
    val none = List(lats.size) { emptyList<Double?>() }
    val times = steps.map { it.time }
    return when (layer) {
        RadarLayer.WIND -> {
            // GFS's east and north (m/s) as the screen runs, east and south, in km/h
            val u = each { s, k -> read(s, GfsField.WIND_U, k)?.times(3.6) }
            val v = each { s, k -> read(s, GfsField.WIND_V, k)?.times(-3.6) }
            com.jlees.miweather.weather.Grid(rows, cols, lats, lons, times, none, u, v)
        }
        RadarLayer.TEMPERATURE -> com.jlees.miweather.weather.Grid(rows, cols, lats, lons, times, each { s, k -> read(s, GfsField.TEMP, k)?.minus(273.15) }, none, none)
        else -> {
            val f = fieldsOf(layer).firstOrNull()
            val scale = if (layer == RadarLayer.PRESSURE) 0.01 else 1.0
            com.jlees.miweather.weather.Grid(rows, cols, lats, lons, times, none, none, none,
                value = each { s, k -> f?.let { read(s, it, k)?.times(scale) } })
        }
    }
}

/**
 * Where frame position [pos] (0 … [count] - 1) sits along the scrubber (0 … 1): the radar's frames up to [now] over its
 * first half and the frames ahead over the second, so now is in the middle whatever each side holds (Smooth's 10-minute
 * frames and Original's 5-minute ones alike: the user's rule). With nothing ahead (or nothing before), evenly.
 */
fun scrubFraction(pos: Float, now: Int, count: Int): Float = when {
    count < 2 -> 0f
    now !in 1 until count - 1 -> pos / (count - 1)
    pos <= now -> pos / now * 0.5f
    else -> 0.5f + (pos - now) / (count - 1 - now) * 0.5f
}.coerceIn(0f, 1f)

/** [scrubFraction] the other way: the frame position at fraction [f] of the scrubber. */
fun scrubPosition(f: Float, now: Int, count: Int): Float = when {
    count < 2 -> 0f
    now !in 1 until count - 1 -> f * (count - 1)
    f <= 0.5f -> f / 0.5f * now
    else -> now + (f - 0.5f) / 0.5f * (count - 1 - now)
}.coerceIn(0f, (count - 1).toFloat())

/**
 * Where the scrubber's thumb goes for the finger at [v] (0 … [count] - 1): where the finger is, all the way up to now
 * ([now]) through the past, never jumping onto it early; then held at now while the finger goes a little on into
 * what's ahead (4% of the scrubber's width: 8% of the half that's ahead, at least half a frame), so it pauses there and
 * is easy to come back to; past that, the finger has it again (a small skip ahead, which the user's fine with: the
 * user's ask, 2026-12-04). Now at either end needs no catching.
 */
fun snapToNow(v: Float, now: Int, count: Int): Float =
    if (now in 1 until count - 1 && v >= now && v - now <= maxOf(0.5f, (count - 1 - now) * 0.08f)) now.toFloat() else v

/**
 * A picture as its source draws it (the Original style): its time, its tiles' address (512 pixels each: a quarter of
 * the requests 256-pixel ones take, and RainViewer counts every request), the deepest zoom it's made at.
 */
class SourceFrame(
    val time: Long, val maxZoom: Int, val size: Int = 512,
    /** Whether the source has anything at tile (z, x, y) (null: everywhere); tiles it hasn't aren't asked for. */
    val covers: ((z: Int, x: Int, y: Int) -> Boolean)? = null,
    val zoomAt: ((Int) -> Int)? = null,
    val url: (z: Int, x: Int, y: Int) -> String,
) {
    /**
     * The zoom of its tiles for the map at whole zoom [zi]: Smooth's for the same view ([zoomAt]: the very pictures Smooth
     * reads, so switching between the two styles shows what's already here), else 512-pixel tiles a level out, as sharp as
     * 256-pixel ones at it.
     */
    fun z(zi: Int) = (zoomAt?.invoke(zi) ?: if (size == 512) zi - 1 else zi).coerceIn(0, maxZoom)
}

/**
 * Original's timeline, the source's own pictures, and where now is in it: RainViewer's ([rv]), only its rain or [snow]
 * kept, with nothing ahead; or with NOAA ([us]: the newest composite and HRRR run) all its precipitation (NEXRAD can't
 * tell rain from snow, so NOAA's is one layer), NEXRAD's then HRRR's ahead. Nothing of RainViewer's with NOAA.
 */
fun originalFrames(rv: List<RainFrame>, us: Pair<Long, Long?>?, snow: Boolean): Pair<List<SourceFrame>, Int> {
    // (each at Smooth's zoom for the same view: Smooth's pictures are Original's, read once for both, past and ahead)
    val rvFrames = rv.map { f -> SourceFrame(f.time, RainViewer.MAX_ZOOM - 1, zoomAt = { zi -> rainViewerTiles(smoothLevel(zi.toFloat(), false)).first }) { z, x, y -> only(f.url(z, x, y, 512), snow) } }
    if (us == null) return rvFrames to rvFrames.lastIndex
    val (latest, run) = us
    val (all, ahead) = usTimeline(latest, run)
    // the same NEXRAD times as Smooth's (every 10 minutes): one timeline in both styles, the same moment at the same place
    val past = smoothPast(all)
    val radar = past.map { t -> SourceFrame(t, 8, 256, ::inUsTile, zoomAt = { zi -> nexradZoom(smoothLevel(zi.toFloat(), true)) }) { z, x, y -> nexradOnly(Iem.n0q(t, z, x, y), refp = false) } }
    val last = radar.lastOrNull()?.time ?: return emptyList<SourceFrame>() to -1
    val forecast = if (run == null) emptyList() else ahead.mapNotNull { (t, m) ->
        if (m == null || t <= last) null else SourceFrame(t, 7, 256, ::inUsTile, zoomAt = { zi -> hrrrZoom(smoothLevel(zi.toFloat(), true)) }) { z, x, y -> nexradOnly(Iem.refp(run, m, z, x, y), refp = true) }
    }
    return radar + forecast to radar.lastIndex
}

/** The tiles to read for a detail of [level] (the zoom whose 256-pixel tiles it matches): RainViewer's 512-pixel tiles a zoom out. */
internal fun rainViewerTiles(level: Int): Pair<Int, Int> = if (level >= 1) (level - 1) to 512 else 0 to 256

/**
 * The stages the radar's rain is made ready in, shown as the Pill's loading bar: a quick look at every frame, then the
 * frames around now in full detail, then the rest.
 */
enum class LoadStage(@androidx.annotation.StringRes private val labelId: Int) { QUICK(R.string.quick_look), NEAR(R.string.around_now_in_detail), ALL(R.string.everything_in_detail); val label: String get() = str(labelId) }

/**
 * Smooth's timeline, known before any of it's read (the scrubber looks the same from the start, whatever's loaded), and
 * where now is in it: RainViewer's frames ([rv]), then the next hour carried on. The frames the loader makes have these
 * times.
 */
fun smoothTimeline(rv: List<Long>, us: Pair<Long, Long?>? = null): Pair<List<Long>, Int> {
    if (us != null) {
        // NOAA in the lower 48: NEXRAD's two hours (every 10 minutes, [smoothPast]) then HRRR's times ahead
        val (all, ahead) = usTimeline(us.first, us.second)
        val past = smoothPast(all)
        if (past.isNotEmpty()) return past + ahead.map { it.first }.filter { it > past.last() } to past.lastIndex
    }
    if (rv.isEmpty()) return emptyList<Long>() to -1
    return rv + aheadOf(rv.last()) to rv.lastIndex
}

/**
 * The forecast layers' own timeline, when the radar's frame times can't be had (offline, or its source down): the two
 * hours before [now] and the one after, every 10 minutes, now the 10 minutes it's in. GFS draws them all the same (they
 * drew nothing, with an empty Pill, whenever the radar's times were missing).
 */
fun forecastTimeline(now: Long): Pair<List<Long>, Int> { val t0 = now / 600 * 600; return (-12..6).map { t0 + it * 600L } to 12 }

/**
 * The NEXRAD times Smooth reads: every other one, from the newest (10 minutes apart, as RainViewer's are; the morph
 * carries it between). Each frame is about 20 of Iowa State's small tiles, so this halves what's asked of a university
 * server that asks apps to be gentle (the user's default source, 2026-12-02). Original still shows all of them.
 */
fun smoothPast(past: List<Long>): List<Long> = past.filterIndexed { i, _ -> (past.lastIndex - i) % 2 == 0 }

/** A source's frames: the radar's up to [now], then the moments ahead; cells as fine as [detail]'s pictures (zoom, size). */
class Plan(val frames: List<FrameSpec>, val now: Int, val detail: Pair<Int, Int>) {
    /** Every other radar frame, from the newest (the quick look: half the pictures; the morph carries it between), all ahead. */
    fun sparse(): Plan {
        val radar = frames.take(now + 1).filterIndexed { i, _ -> (now - i) % 2 == 0 }
        return Plan(radar + frames.drop(now + 1), radar.size - 1, detail)
    }
}

/**
 * The detail Smooth reads its pictures at for a view at [zoom] (the zoom whose 256-pixel tiles it matches): the view's,
 * and zoomed out a level closer, so a wide area still shows its storms' detail. Original reads at the same, so the two
 * styles share their pictures ([noaa]: NOAA's tiles go a level deeper than RainViewer's).
 */
fun smoothLevel(zoom: Float, noaa: Boolean): Int = minOf(floor(zoom).toInt().coerceIn(0, 18) + if (zoom < 5f) 1 else 0, RainViewer.MAX_ZOOM + if (noaa) 1 else 0)

/** NEXRAD's tiles' zoom for Smooth's [level] (Iowa State's go to 8). */
fun nexradZoom(level: Int) = level.coerceAtMost(8)

/**
 * HRRR's tiles' zoom for Smooth's [level]: a level out from the radar's, about HRRR's own detail (3 km), so Original's
 * forecast (which reads the same) loses nothing to it, and both styles share one set of pictures (the user's ask,
 * 2026-12-05: switching to Original shows the forecast already read).
 */
fun hrrrZoom(level: Int) = (level - 1).coerceIn(0, 7)

/** The frames for a place RainViewer serves: its radar, then the next hour carried on. */
private fun rainViewerFrames(frames: List<RainFrame>, snow: Boolean, level: Int): Plan {
    val (z, size) = rainViewerTiles(level)
    val radar = frames.map { f -> FrameSpec(f.time, listOf(TileLayer(z, size, if (snow) "rv-snow" else "rv-rain", { zz, x, y -> f.url(zz, x, y, size) }) { strengths(it, snow) })) }
    return Plan(radar + aheadOf(frames.last().time).map { FrameSpec(it, emptyList(), carried = 1f) }, radar.size - 1, z to size)
}

/**
 * The frames with NOAA as the source (Iowa State's tiles only, nothing of RainViewer's): all its precipitation, one layer
 * (NEXRAD sees how much is falling, not whether it's rain or snow, and a model's guess at which isn't the radar):
 * NEXRAD's composite every 10 minutes, nothing outside the lower 48; then the next hour carried on, handing over to HRRR
 * (its rain and snow together), and HRRR on.
 */
internal fun usFrames(latest: Long, run: Long?, level: Int): Plan? {
    val (allPast, aheadTimes) = usTimeline(latest, run)
    val pastTimes = smoothPast(allPast)
    val nz = nexradZoom(level)
    val hz = hrrrZoom(level)
    val radar: List<FrameSpec> = pastTimes.map { t ->
        FrameSpec(t, listOf(TileLayer(nz, 256, "n0q", { zz, x, y -> Iem.n0q(t, zz, x, y) }, covers = ::inUsTile) { n0qStrengths(it) }))
    }
    val last = radar.lastOrNull()?.time ?: return null
    val ahead = aheadTimes.filter { (t, _) -> t > last }.map { (t, minute) ->
        val mins = (t - last) / 60f
        val layers = if (run != null && minute != null) listOf(TileLayer(hz, 256, "refp-all", { zz, x, y -> Iem.refp(run, minute, zz, x, y) }, covers = ::inUsTile, nativeKm = 3.0) { refpStrengths(it, snow = null) }) else emptyList()
        // the first hour: the radar carried on, giving way to HRRR as the hour goes; after it, HRRR alone
        FrameSpec(t, layers, carried = if (layers.isEmpty()) 1f else (1 - mins / 60f).coerceIn(0f, 1f))
    }
    return Plan(radar + ahead, radar.size - 1, nz to 256)
}

/**
 * Makes the rain (or [snow]) over the area around [view] ready, starting from [have] (what's showing): a quick look
 * first when there's nothing for this area yet, then (unless [quickOnly]) the full detail; each set handed to [onSet]
 * as it's made. Built again a few times while pictures are missing. [frames] are RainViewer's; [rainAt], the place's
 * own forecast rain at a time ([forecastRain]), for the hour ahead.
 */
suspend fun loadBlobs(
    view: Area, frames: List<RainFrame>, snow: Boolean, have: RainBlobs?, quickOnly: Boolean, tiles: Tiles,
    rainAt: ((Long) -> Float?)?, noaa: Boolean = false, onProgress: (LoadStage, Float) -> Unit = { _, _ -> },
    /** The moment being looked at (null: now): each stage starts there and works outward. */
    focus: () -> Long? = { null },
    /** How long the card waits after its first frame before the rest (the card's [CARD_SETTLE]; nothing waits for it elsewhere). */
    settle: Long = 0L,
    /** How a picture's had ([tiles], unless a test hands its own). */
    fetch: suspend (String) -> android.graphics.Bitmap? = { tiles.fetch(it) },
    onSet: suspend (RainBlobs) -> Unit,
) {
    // (a source that can't tell snow from rain, NOAA's, has no snow of its own: one layer of all of it, [snow] false)
    if (noaa && snow) return
    // NOAA as the source ([noaa], Settings › Radar › Source): its radar only (none outside the lower 48), nothing of
    // RainViewer's; without its newest times (Iowa State out of reach), nothing to make
    val us = if (noaa) UsRadar.times() ?: return else null
    // (NOAA as the source and the map nowhere near the lower 48: nothing to make, nothing asked)
    if (us != null && !meetsUs(view)) return
    if (us == null && frames.isEmpty()) return
    // a set kept for this window (the last, or one packed away when the map moved on): shown at once, then brought up to date
    var cur = have?.takeIf { it.snow == snow && !needsBlobs(it.area, view) } ?: withContext(Dispatchers.Default) { Blobs.find(view, snow) }?.also { onSet(it) } ?: have?.takeIf { it.snow == snow }
    // what's on screen: while a full-detail set covers most of the view, nothing coarser or half read takes its place (the
    // quick look, frames as they're read, the frames around now first): those are worked out on another grid, and
    // swapping to them, then back, made the rain jump about as the map moved (the user's report, 2026-12-04). It stays
    // until the new area's full set is ready, which then takes over (RadarPage blends one into the other)
    var shown = cur
    fun holding() = !quickOnly && shown?.let { it.fine && it.area.covering(view) >= 0.6 } == true
    fun focusIn(p: Plan) = loadFocus(p, focus())
    for (attempt in 0 until 8) {
        val moved = needsBlobs(cur?.area, view)
        val grid = if (moved || cur == null) gridArea(view) else cur.area
        val level = smoothLevel(grid.zoom, us != null)
        fun plan(level: Int) = us?.let { (latest, run) -> usFrames(latest, run, level) } ?: rainViewerFrames(frames, snow, level)
        val whole = plan(level)
        // (a new area: on the pictures' own lattice, so it shares its cells with the one before, [latticeArea])
        val area = if (moved || cur == null) latticeArea(grid, whole.detail) else grid
        // (up to date: its newest radar frame the newest, the same hour ahead; a quick look reads every other frame)
        val current = cur != null && cur.times[cur.now] == whole.frames[whole.now].time && cur.times.size - cur.now == whole.frames.size - whole.now
        if (!moved && current && cur.complete && (cur.fine || quickOnly)) return
        // pictures that couldn't be had: a moment, then again (RainViewer saying "too many": once it may be asked again)
        if (attempt > 0) delay(maxOf(1500L, if (us == null) Http.waitLeft("tilecache.rainviewer.com") else 0L))
        // (the pictures read are kept on the phone with Original's, Keep Radar on: the same RainViewer pictures at full detail,
        // so switching between Smooth and Original reads them from the phone rather than asking again)
        // ([sparse]: every other radar frame, newest first: the quick look, half the pictures; the morph carries it between)
        // ([window]: only the frames this far before and after the one looked at, and now, are read; the rest hold the nearest)
        suspend fun build(level: Int, fine: Boolean, reuse: RainBlobs?, base: RainBlobs? = null, sharpOnly: ((Int) -> Boolean)? = null, stage: LoadStage, sparse: Boolean = false, window: IntRange? = null): RainBlobs? {
            val p = plan(level).let { if (sparse) it.sparse() else it }
            val at = focusIn(p)
            return withContext(engineThreads) {
                runCatching {
                    val part: suspend (RainBlobs) -> Unit = { part -> if ((cur == null || moved) && !holding()) { onSet(part); shown = part } }
                    val only = window?.let { w -> { i: Int -> i == p.now || (i - at) in w } }
                    Blobs.build(area, p.frames, p.now, p.detail, snow, fine, reuse, part, fetch, rainAt, base, sharpOnly, { onProgress(stage, it) }, at, only)
                }.onFailure { e ->
                    // (cancelled: passed on, not turned into "no set")
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    // (out of memory: the caches let go, and no set: the load ends, nothing tried again into the full heap; thrown,
                    // nothing caught it and the app closed)
                    if (e is OutOfMemoryError) { TileStore.made()?.trimMemory(); StrengthCache.trimMemory(); SmoothTiles.clear(); GfsGrids.trimMemory() }
                }.getOrNull()
            }
        }
        // the quick look: when nothing's showing for this area (frames moving on are read into the full set instead)
        val hold = holding()
        if ((cur == null || moved) && !hold) {
            // (on the radar page, only the frames around the one looked at: the rest come sharp in the stages after; the
            // home page's card, quick only, makes them all, for the radar to open with)
            // (the card shows only now: that frame alone first, a handful of pictures, so the app's first moments aren't
            // spent on frames nobody's looking at yet; then, once the app's settled, the rest quietly, nothing shown
            // meanwhile: the user's report of dropped frames at launch, 2026-12-05)
            var quick = build((level - 1).coerceAtLeast(0), fine = false, reuse = null, stage = LoadStage.QUICK, sparse = true, window = if (quickOnly) 0..0 else -3..4) ?: return
            onSet(quick); cur = quick; shown = quick
            if (quickOnly) {
                delay(settle)
                quick = build((level - 1).coerceAtLeast(0), fine = false, reuse = quick, stage = LoadStage.QUICK, sparse = true) ?: return
                onSet(quick); cur = quick; shown = quick
                if (quick.complete) return
            }
        } else if (quickOnly && cur != null) {
            // a set kept for here that's behind (a newer radar frame out, or pictures it lacks): brought up to date, only what
            // it hasn't read asked for (it waited here doing nothing, so the card and Rain Arrival stayed on the old radar for
            // up to two hours). A full-detail one (the radar page's) at its own detail, so its frames are reused and it stays
            // the one kept; a quick look as a quick look
            val q = (if (cur.fine) build(level, fine = true, reuse = cur, stage = LoadStage.ALL)
                else build((level - 1).coerceAtLeast(0), fine = false, reuse = cur, stage = LoadStage.QUICK, sparse = true)) ?: return
            onSet(q); cur = q; shown = q
            if (q.complete) return
        }
        if (!quickOnly) {
            // a set already at full detail (a new frame arriving, pictures that were missing) reads only what it lacks;
            // otherwise the frames around the one looked at come sharp first (now, unless scrubbed elsewhere: the half hour
            // before it, the two hours after), shown at once, the rest standing in from the quick look until the whole set's read
            val q = cur
            if (!hold && q != null && !q.fine && q.area == area) {
                val f = focusIn(whole)
                val near = (f - 6)..(f + 8)
                val first = build(level, fine = false, reuse = Blobs.last, base = q, sharpOnly = { it in near }, stage = LoadStage.NEAR, window = -6..8) ?: return
                onSet(first); cur = first; shown = first
            }
            val full = build(level, fine = true, reuse = cur?.takeIf { it.fine || it.sharp.any { s -> s } } ?: Blobs.last, stage = LoadStage.ALL) ?: return
            onSet(full); cur = full; shown = full
            if (full.complete) return
        }
        delay(900)
    }
}

/** How long the home page's card waits, its own frame showing, before the rest of the radar's quick look is read (ms). */
internal const val CARD_SETTLE = 2000L

/** Where the moment looked at ([focus], null: now) is in [p]'s frames: the nearest frame to it. */
private fun loadFocus(p: Plan, focus: Long?): Int = focus?.let { t -> p.frames.indices.minByOrNull { kotlin.math.abs(p.frames[it].time - t) } } ?: p.now

/**
 * The place's own forecast rain (or [snow]) at a time, on the radar's scale (0 … 255): its hours' amounts, blended
 * between (snow from the hours whose weather is snow, rain from the rest), for the radar's hour ahead. Null without a
 * forecast.
 */
fun forecastRain(f: com.jlees.miweather.weather.Forecast?, snow: Boolean?): ((Long) -> Float?)? {
    val hours = f?.hours?.takeIf { it.size >= 2 } ?: return null
    // ([snow] null: all of it, each on its own scale, for a source that shows rain and snow as one)
    fun at(h: com.jlees.miweather.weather.Hour): Float {
        val snowy = com.jlees.miweather.weather.isSnow(h.code)
        return if (snow != null && snowy != snow) 0f else 255 * (if (snowy) snowStrength(h.precip) else rainStrength(h.precip))
    }
    return { t ->
        val k = hours.indexOfLast { it.time <= t }
        if (k < 0 || k >= hours.lastIndex) null
        else { val a = hours[k]; val b = hours[k + 1]; val w = (t - a.time).toFloat() / (b.time - a.time); at(a) + (at(b) - at(a)) * w }
    }
}

/** The time (unix seconds) at [pos] along [times], between frames as it's scrubbed; null without any. */
fun momentAt(times: List<Long>, pos: Float): Long? {
    if (times.isEmpty()) return null
    val a = floor(pos + 1e-4f).toInt().coerceIn(0, times.lastIndex); val f = (pos - a).coerceIn(0f, 1f)
    return if (a < times.lastIndex) times[a] + ((times[a + 1] - times[a]) * f).toLong() else times[a]
}

/**
 * [momentAt] the other way: where [moment] (unix seconds) falls along [times], between frames; clamped to its ends. So
 * a new timeline (another style, new frames) keeps the moment showing rather than its place on the scrubber.
 */
fun positionAt(times: List<Long>, moment: Long): Float {
    if (times.isEmpty()) return 0f
    if (moment <= times.first()) return 0f
    if (moment >= times.last()) return times.lastIndex.toFloat()
    val a = times.indexOfLast { it <= moment }
    return a + (moment - times[a]).toFloat() / (times[a + 1] - times[a])
}

/**
 * The two of [times] (a set's frames, in order) [moment] falls between, and how far from the first to the second; the
 * last alone at its own time; null outside them (not loaded yet).
 */
fun framesAround(times: List<Long>, moment: Long): Triple<Int, Int, Float>? {
    if (times.isEmpty() || moment < times.first() || moment > times.last()) return null
    if (moment == times.last()) return Triple(times.lastIndex, times.lastIndex, 0f)
    val a = times.indexOfLast { it <= moment }
    return Triple(a, a + 1, ((moment - times[a]).toFloat() / (times[a + 1] - times[a])).coerceIn(0f, 1f))
}

/**
 * How much room the radar takes on the phone (bytes): its pictures, its read tiles and GFS's steps, each file counted as
 * the space it takes on the phone (hundreds of small files: their lengths alone say about half). Off the main thread.
 */
fun radarCacheBytes(ctx: Context): Long =
    listOf("pictures", "radar", "gfs").sumOf { d ->
        File(ctx.cacheDir, d).listFiles()?.sumOf { f -> runCatching { android.system.Os.stat(f.path).st_blocks * 512 }.getOrElse { (f.length() + 4095) / 4096 * 4096 } } ?: 0L
    }

/**
 * The app gone to the background: what the radar holds in memory let go (well over 100 MB at the caps), read back from
 * the phone as it's needed, and the last set packed (Blobs.packLast), so Android has less reason to end the app and the
 * radar still opens at once.
 */
fun trimRadarMemory() {
    Blobs.background = true
    Blobs.packLast(); TileStore.made()?.trimMemory(); StrengthCache.trimMemory(); SmoothTiles.clear(); GfsGrids.trimMemory()
    // (main-thread things: the background check trims from its own thread, where no radar is drawn)
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) { forgetIsobars(); if (gpuMorph) forgetFieldPictures() }
}

/** The radar's settings handed to its engine (Keep Radar, GPU Acceleration): each time they change (WeatherViewModel). */
fun applyRadarSettings(s: com.jlees.miweather.data.Settings) { StrengthCache.keep = s.radarCache }

/** Everything the radar keeps, gone: on the phone and in memory (it fetches again as it's looked at). Off the main thread. */
fun clearRadarCache(ctx: Context) {
    TileStore.of(ctx).clear(); StrengthCache.clear(); Blobs.forget(); SmoothTiles.clear(); GfsGrids.trimMemory()
    File(ctx.cacheDir, "gfs").listFiles()?.forEach { it.delete() }
    radarCacheCleared++
}

/** Counts [clearRadarCache]s: Settings › Radar › Storage measures again after each (it raced the clear, showing the old size). */
var radarCacheCleared by androidx.compose.runtime.mutableIntStateOf(0)
    private set
