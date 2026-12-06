// Where the radar showing has radar, so the map can say so: shaded everywhere else. RainViewer's own coverage map (its
// pictures, kept on the phone like the radar's), or with NOAA as the source (Settings › Radar › Source) the reach of
// NEXRAD's sites in the lower 48 (460 km each: the range of the base reflectivity Iowa State's composite is made from,
// so past it the composite can show nothing; far out, the beam is high and sees only tall storms), cut to the edges of
// the composite. The hours ahead are HRRR's, a model with no sites: its whole box. The sites are NOAA's (from Iowa
// State's NEXRAD list, checked 2026-12-04: all 144 in the box); they rarely change.
package com.jlees.miweather.radar

import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.jlees.miweather.weather.Iem
import com.jlees.miweather.weather.RainViewer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow

/** NEXRAD's sites in the lower 48: latitude, longitude, latitude, longitude, … */
private val SITES = floatArrayOf(
    45.46f, -98.41f, 35.15f, -106.82f, 36.98f, -77.01f, 35.23f, -101.71f, 25.61f, -80.41f, 44.91f, -84.72f, 43.82f,
    -91.19f, 48.20f, -122.50f, 39.50f, -121.63f, 42.20f, -75.98f, 40.50f, -124.29f, 46.77f, -100.76f, 45.85f, -108.61f,
    33.17f, -86.77f, 41.96f, -71.14f, 25.92f, -97.42f, 42.95f, -78.74f, 24.60f, -81.70f, 33.95f, -81.12f, 46.04f,
    -67.81f, 43.49f, -116.24f, 40.92f, -78.00f, 41.41f, -81.86f, 32.66f, -81.04f, 27.78f, -97.51f, 44.51f, -73.17f,
    41.15f, -104.81f, 38.50f, -121.68f, 37.76f, -99.97f, 29.27f, -100.28f, 32.28f, -89.98f, 39.95f, -74.41f, 46.84f,
    -92.21f, 41.73f, -93.72f, 38.83f, -75.44f, 42.70f, -83.47f, 41.61f, -90.58f, 32.54f, -99.25f, 38.81f, -94.26f,
    31.89f, -110.63f, 42.59f, -74.06f, 31.46f, -85.46f, 31.87f, -106.70f, 35.70f, -114.89f, 30.57f, -85.92f, 29.70f,
    -98.03f, 35.10f, -117.56f, 37.02f, -80.27f, 34.36f, -98.98f, 34.63f, -103.62f, 33.36f, -84.57f, 43.59f, -96.73f,
    34.57f, -111.20f, 39.79f, -104.55f, 32.57f, -97.30f, 48.21f, -106.62f, 39.06f, -108.21f, 39.37f, -101.70f, 44.50f,
    -88.11f, 30.72f, -97.38f, 42.89f, -85.55f, 34.88f, -82.22f, 33.90f, -88.33f, 43.89f, -70.26f, 30.52f, -90.41f,
    33.08f, -106.12f, 29.47f, -95.08f, 36.31f, -119.63f, 36.74f, -87.28f, 34.93f, -86.08f, 37.65f, -97.44f, 37.59f,
    -112.86f, 39.42f, -83.82f, 40.15f, -89.34f, 39.71f, -86.28f, 36.17f, -95.56f, 33.29f, -111.67f, 41.36f, -85.70f,
    30.48f, -81.70f, 32.67f, -83.35f, 37.59f, -83.31f, 33.65f, -101.81f, 30.12f, -93.22f, 47.12f, -124.11f, 30.34f,
    -89.83f, 41.96f, -100.58f, 41.60f, -88.08f, 40.74f, -116.80f, 38.70f, -90.68f, 33.99f, -78.43f, 37.98f, -85.94f,
    38.98f, -77.49f, 34.84f, -92.26f, 31.94f, -102.19f, 42.08f, -122.72f, 48.39f, -100.86f, 34.78f, -76.88f, 42.97f,
    -88.55f, 28.11f, -80.65f, 30.68f, -88.24f, 44.85f, -93.56f, 46.53f, -87.55f, 36.17f, -83.40f, 47.04f, -113.99f,
    41.26f, -112.45f, 37.16f, -121.90f, 47.53f, -97.33f, 32.54f, -85.79f, 32.92f, -117.04f, 35.34f, -89.87f, 41.32f,
    -96.37f, 36.25f, -86.56f, 40.87f, -72.86f, 47.68f, -117.63f, 37.07f, -88.77f, 40.53f, -80.22f, 45.69f, -118.85f,
    31.16f, -92.98f, 38.46f, -104.18f, 35.66f, -78.49f, 39.75f, -119.46f, 43.07f, -108.48f, 38.31f, -81.72f, 45.72f,
    -122.97f, 43.11f, -112.69f, 37.23f, -93.40f, 32.45f, -93.84f, 31.37f, -100.49f, 33.82f, -117.64f, 35.29f, -94.36f,
    27.70f, -82.40f, 47.46f, -111.39f, 30.40f, -84.33f, 35.33f, -97.28f, 39.00f, -96.23f, 43.76f, -75.68f, 44.12f,
    -102.83f, 40.32f, -98.44f, 30.89f, -83.00f, 34.84f, -120.40f, 36.74f, -98.13f, 34.41f, -119.18f, 38.26f, -87.72f,
    32.49f, -114.66f
)

/** How far a site's radar reaches for the map (km): its base reflectivity's range (248 nautical miles). (230 km, the
 * old short-range product's, left storms showing past the shade: 5% of the rain on 2026-12-04 was beyond it.) */
private const val REACH_KM = 460.0
/** The deepest zoom of RainViewer's coverage pictures asked for (512 pixels each, so as sharp as 256-pixel ones a level in): it's soft-edged anyway. */
private const val COVER_MAX_Z = 6
/** The world's width in the reach's own units (so the path's numbers aren't tiny). */
private const val UNITS = 1024f

/** Every site's reach, in world units × [UNITS]: circles on the map (Mercator keeps small circles round). */
private val reach: android.graphics.Path by lazy {
    android.graphics.Path().apply {
        for (k in SITES.indices step 2) {
            val lat = SITES[k].toDouble(); val lon = SITES[k + 1].toDouble()
            val r = REACH_KM / (40_075.017 * cos(Math.toRadians(lat)))
            addCircle(worldX(lon).toFloat() * UNITS, worldY(lat).toFloat() * UNITS, (r * UNITS).toFloat(), android.graphics.Path.Direction.CW)
        }
    }
}
// (reused frame to frame: drawn as the map pans)
private val box = android.graphics.RectF()
private val shade = android.graphics.Paint()

/**
 * The shade beyond NEXRAD's sites' reach (inside the composite's box), drawn once into a picture a little bigger than
 * the view, at half its resolution (it's one soft shade), then slid and scaled with the map as it pans and zooms, as
 * the map's own picture is (Basemap.kt's MapPicture). Cutting the screen to 144 circles' outline every frame was the
 * dearest thing drawn while panning (the user's ask, 2026-12-05: cooler); a picture is next to nothing. Drawn again,
 * off the main thread, once the view's left it or zoomed [REDRAW_ZOOM] of a level from it, the old one standing in.
 */
/**
 * One per map that shows the shade (each caller keeps its own, `remember { ReachPicture() }`): shared, two maps (the
 * Radar cards on neighbouring home pages) redrew each other's picture about 60 times a second, found 2026-12-05.
 */
class ReachPicture {
    private class Shot(val bitmap: android.graphics.Bitmap, val cx: Double, val cy: Double, val zoom: Float, val shift: Double)
    @Volatile private var shot: Shot? = null
    @Volatile private var making = false
    private var version by androidx.compose.runtime.mutableIntStateOf(0)
    private val dst = android.graphics.RectF()

    private fun make(w: Int, h: Int, cx: Double, cy: Double, zoom: Float, tileDp: Float, shift: Double): Shot {
        val bw = (w * MARGIN / 2).toInt().coerceAtLeast(1); val bh = (h * MARGIN / 2).toInt().coerceAtLeast(1)
        val b = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ALPHA_8)
        val world = tileDp * 2.0.pow(zoom.toDouble()) / 2
        fun sx(x: Double) = ((x + shift - cx) * world + bw / 2.0).toFloat()
        fun sy(y: Double) = ((y - cy) * world + bh / 2.0).toFloat()
        val place = android.graphics.Matrix().apply { setScale((world / UNITS).toFloat(), (world / UNITS).toFloat()); postTranslate(sx(0.0), sy(0.0)) }
        val shown = android.graphics.Path().also { reach.transform(place, it) }
        android.graphics.Canvas(b).apply {
            clipRect(sx(worldX(Iem.WEST)), sy(worldY(Iem.NORTH)), sx(worldX(Iem.EAST)), sy(worldY(Iem.SOUTH)))
            clipOutPath(shown)
            drawColor(android.graphics.Color.BLACK)
        }
        return Shot(b, cx, cy, zoom, shift)
    }

    /** The shade at [alpha] (0 … 255) for the view. */
    fun DrawScope.draw(scope: CoroutineScope, cx: Double, cy: Double, zoom: Float, tileDp: Float, shift: Double, alpha: Int) {
        version
        val w = size.width.toInt().coerceAtLeast(1); val h = size.height.toInt().coerceAtLeast(1)
        val world = tileDp * 2.0.pow(zoom.toDouble())
        fun remake() {
            if (making) return
            making = true
            // (cleared however the job ends: the map's screen gone mid-job used to leave it set, and the shade never redrawn)
            scope.launch(kotlinx.coroutines.Dispatchers.Default) {
                val next = runCatching { make(w, h, cx, cy, zoom, tileDp, shift) }.getOrNull()
                // (failed, short of memory: tried again in a few seconds, not at the very next frame)
                if (next == null) kotlinx.coroutines.delay(5_000)
                // (a redraw after the wait either way: it asks again then, as nothing else may redraw a still card)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { if (next != null) shot = next; making = false; version++ }
            }.invokeOnCompletion { making = false }
        }
        // (none yet for this view: made off the main thread, nothing shaded for that moment; the first was made here, a
        // bitmap most of the screen's size cut to 144 circles, as the map opened)
        val s = shot?.takeIf { it.shift == shift } ?: run { remake(); return }
        // where the picture is on screen now (a pixel of it is two of the screen's at its own zoom)
        val scale = world / (tileDp * 2.0.pow(s.zoom.toDouble())) * 2
        val left = (s.cx - cx) * world + size.width / 2 - s.bitmap.width / 2.0 * scale; val top = (s.cy - cy) * world + size.height / 2 - s.bitmap.height / 2.0 * scale
        dst.set(left.toFloat(), top.toFloat(), (left + s.bitmap.width * scale).toFloat(), (top + s.bitmap.height * scale).toFloat())
        val covered = dst.left <= 0 && dst.top <= 0 && dst.right >= size.width && dst.bottom >= size.height
        if (!covered || kotlin.math.abs(zoom - s.zoom) > REDRAW_ZOOM) remake()
        shade.color = android.graphics.Color.argb(alpha, 0, 0, 0)
        drawIntoCanvas { it.nativeCanvas.drawBitmap(s.bitmap, null, dst, shade) }
    }

    private companion object {
        const val MARGIN = 1.35f
        const val REDRAW_ZOOM = 0.4f
    }
}

/**
 * The map (centre [cx],[cy] in world units, [zoom]) shaded where the source showing has no radar: with [noaa], beyond
 * NEXRAD's sites' reach or the composite's edges; else where RainViewer's coverage map says it has none. [ahead]: how
 * far into HRRR's hours the moment showing is (0 … 1, Smooth moving from the radar into them): there only the box counts.
 */
internal fun DrawScope.drawCoverage(tiles: Tiles, scope: CoroutineScope, reach: ReachPicture, cx: Double, cy: Double, zoom: Float, tileDp: Float, noaa: Boolean, dark: Boolean, ahead: Float = 0f) {
    val alpha = if (dark) 0.5f else 0.3f
    if (!noaa) {
        tileLayer(tiles, scope, cx, cy, zoom, (floor(zoom).toInt() - 1).coerceIn(0, COVER_MAX_Z), tileDp, alpha) { z, x, y -> RainViewer.coverage(z, x, y, 512) + "#cover" }
        return
    }
    val world = tileDp * 2.0.pow(zoom.toDouble())
    // (the copy of the US nearest the view: the map wraps round)
    val shift = Math.round(cx - (worldX(Iem.WEST) + worldX(Iem.EAST)) / 2).toDouble()
    fun sx(x: Double) = ((x + shift - cx) * world + size.width / 2).toFloat()
    fun sy(y: Double) = ((y - cy) * world + size.height / 2).toFloat()
    box.set(sx(worldX(Iem.WEST)), sy(worldY(Iem.NORTH)), sx(worldX(Iem.EAST)), sy(worldY(Iem.SOUTH)))
    val inBox = 1f - ahead.coerceIn(0f, 1f)
    drawIntoCanvas {
        val c = it.nativeCanvas
        // past the composite's edges (and below, inside them but beyond every site's reach: the two never overlap, one shade)
        shade.color = android.graphics.Color.argb((alpha * 255).toInt(), 0, 0, 0)
        c.save(); c.clipOutRect(box); c.drawPaint(shade); c.restore()
    }
    // inside them but beyond every site's reach: a picture of it, slid with the map (the caller's own)
    if (inBox > 0f) with(reach) {
        draw(scope, cx, cy, zoom, tileDp, shift, (alpha * inBox * 255).toInt())
    }
}

/** RainViewer's coverage pixels ([px], in place) as the map's shade: see-through where it has radar, black where it hasn't. */
fun shadeOf(px: IntArray) { for (k in px.indices) px[k] = if (px[k] ushr 24 < 128) 0 else 0xFF000000.toInt() }
