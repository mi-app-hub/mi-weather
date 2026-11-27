// The rain radar: the last two hours of rain and snow from RainViewer, looping over Esri's light or dark gray canvas
// map (keyless; CARTO's needs a key now), in the theme's light or dark. A small tile map drawn in a Canvas (no map library): drag to move,
// pinch or double-tap to zoom, the place you're looking at marked with a dot. The map's names sit above the rain so
// they stay readable. Tiles are fetched as they come into view and kept in memory while the page is open.
package com.jlees.miweather.radar

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.pages.Unreachable
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.Http
import com.jlees.miweather.weather.RainViewer
import com.jlees.miweather.weather.clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

/** Web Mercator: a point's position in the world at zoom 0, in tiles (0..1 across). */
internal fun worldX(lon: Double) = (lon + 180) / 360
internal fun worldY(lat: Double): Double { val r = Math.toRadians(lat.coerceIn(-85.0, 85.0)); return (1 - ln(tan(r) + 1 / kotlin.math.cos(r)) / PI) / 2 }
internal fun lonOf(x: Double) = x * 360 - 180
internal fun latOf(y: Double) = Math.toDegrees(atan(sinh(PI * (1 - 2 * y))))

/** Esri's canvas maps go to level 16. */
private const val MAP_MAX_ZOOM = 16

/** An Esri canvas map tile (row before column in its address). */
private fun esri(layer: String, z: Int, x: Int, y: Int) = "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/$layer/MapServer/tile/$z/$y/$x"

private const val MIN_ZOOM = 3f
private const val MAX_ZOOM = 11f

@Composable
fun RadarPage(vm: WeatherViewModel) {
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val h24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val place = vm.place
    val radar = vm.store.radar
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        if (radar != null && System.currentTimeMillis() - radar.fetchedAt < 10 * 60_000) return@LaunchedEffect
        withContext(Dispatchers.IO) { runCatching { RainViewer.frames() } }
            .onSuccess { vm.store.radar = it; failed = false }.onFailure { if (vm.store.radar == null) failed = true }
    }
    if (failed) { Unreachable("RainViewer") { failed = false; attempt++ }; return }

    // the view: the centre in world units (0..1) and the zoom
    var cx by remember { mutableDoubleStateOf(worldX(place?.lon ?: -98.0)) }
    var cy by remember { mutableDoubleStateOf(worldY(place?.lat ?: 39.0)) }
    var zoom by remember { mutableFloatStateOf(if (place != null) 7f else 4f) }
    val frames = radar?.frames.orEmpty()
    var frame by remember(frames.size) { mutableIntStateOf((frames.size - 1).coerceAtLeast(0)) }
    // it plays on its own, unless Android's "Remove animations" is on; and only while the app is in front
    val still = animationsOff()
    var playing by remember { mutableStateOf(!still) }
    val visible = onScreen()
    LaunchedEffect(playing, frames.size, visible) {
        while (playing && visible && frames.isNotEmpty()) {
            delay(if (frame == frames.size - 1) 1500 else 500) // a pause on the latest, then round again
            frame = (frame + 1) % frames.size
        }
    }
    val tiles = remember { Tiles() }
    val dark = ui.isDark
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val tileDp = 256f * density

    Box(Modifier.fillMaxSize().clipToBounds().background(if (dark) Color(0xFF0E1013) else Color(0xFFF2EFE9))) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, z, _ ->
                        val world = tileDp * 2.0.pow(zoom.toDouble())
                        // zoom about the fingers: the point under them stays put
                        val fx = cx + (centroid.x - size.width / 2) / world; val fy = cy + (centroid.y - size.height / 2) / world
                        val nz = (zoom + ln(z.toDouble()).toFloat() / ln(2f)).coerceIn(MIN_ZOOM, MAX_ZOOM)
                        val nw = tileDp * 2.0.pow(nz.toDouble())
                        cx = (fx - (centroid.x - size.width / 2) / nw - pan.x / nw).mod(1.0)
                        cy = (fy - (centroid.y - size.height / 2) / nw - pan.y / nw).coerceIn(0.0, 1.0)
                        zoom = nz
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom = (zoom + 1).coerceAtMost(MAX_ZOOM) }) },
        ) {
            tiles.version // redraw when a tile arrives
            val zi = floor(zoom).toInt().coerceIn(0, 18)
            // the map's tiles are 256 pixels: a level closer in, at half the size, keeps them sharp on today's screens
            val zm = (zi + 1).coerceAtMost(MAP_MAX_ZOOM)
            val style = if (dark) "Dark" else "Light"
            layer(cx, cy, zoom, zm, tileDp, 1f) { x, y -> tiles.get(esri("World_${style}_Gray_Base", zm, x, y), scope) }
            val host = radar?.host
            if (host != null) frames.getOrNull(frame)?.let { f ->
                val zr = minOf(zi, RainViewer.MAX_ZOOM)
                layer(cx, cy, zoom, zr, tileDp, 0.75f) { x, y -> tiles.get(RainViewer.tile(host, f, zr, x, y), scope) }
                // the next frame's tiles, so the loop doesn't wait on them
                frames.getOrNull((frame + 1) % frames.size)?.let { n -> layer(cx, cy, zoom, zr, tileDp, 0f) { x, y -> tiles.get(RainViewer.tile(host, n, zr, x, y), scope) } }
            }
            // the names a level further out, at full size: drawn at the map's half size they're too small to read
            val zl = zi.coerceAtMost(MAP_MAX_ZOOM)
            layer(cx, cy, zoom, zl, tileDp, 1f) { x, y -> tiles.get(esri("World_${style}_Gray_Reference", zl, x, y), scope) }
            // the place's dot
            place?.let { p ->
                val world = tileDp * 2.0.pow(zoom.toDouble())
                val o = Offset(((worldX(p.lon) - cx) * world + this.size.width / 2).toFloat(), ((worldY(p.lat) - cy) * world + this.size.height / 2).toFloat())
                drawCircle(Color.White, 9.dp.toPx(), o)
                drawCircle(ui.mainAction, 6.dp.toPx(), o)
            }
        }

        // the controls: play and the time, a scrubber, and back to the place, above the navigation bar
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp).widthIn(max = 600.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
                Txt("Map: Esri, HERE, Garmin, © OpenStreetMap contributors · Radar: RainViewer", 10f, if (dark) Color.White.copy(alpha = 0.7f) else Color.Black.copy(alpha = 0.6f), ui.regular,
                    Modifier.weight(1f).padding(start = 6.dp), maxLines = 2, scaled = false)
                if (place != null) FilledIconButton(
                    onClick = { cx = worldX(place.lon); cy = worldY(place.lat); zoom = 7f },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = ui.cs.surfaceContainerHigh, contentColor = ui.cs.onSurface),
                    modifier = Modifier.size(48.dp).shadow(6.dp, CircleShape),
                ) { Sym("my_location", 22f, ui.cs.onSurface, label = "Back to ${place.name}") }
            }
            Row(
                Modifier.fillMaxWidth().shadow(10.dp, RoundedCornerShape(35.dp)).clip(RoundedCornerShape(35.dp)).background(ui.pillBar)
                    .height(70.dp).padding(start = 10.dp, end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { playing = !playing }) { Sym(if (playing) "pause" else "play_arrow", 28f, ui.cs.onSurface, label = if (playing) "Pause" else "Play") }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    val f = frames.getOrNull(frame)
                    val offset = place?.let { vm.store.forecasts[it.id]?.zone } ?: java.time.ZoneId.systemDefault()
                    Txt(
                        if (f == null) "Loading radar…" else clock(f.time, offset, h24) + if (frame == frames.size - 1) " · Latest" else " · ${(frames.last().time - f.time) / 60} min earlier",
                        14f, ui.cs.onSurface, ui.semibold, maxLines = 1,
                    )
                    if (frames.size > 1) Slider(
                        value = frame.toFloat(), onValueChange = { playing = false; frame = it.toInt() }, valueRange = 0f..(frames.size - 1).toFloat(),
                        steps = (frames.size - 2).coerceAtLeast(0), modifier = Modifier.height(28.dp),
                    )
                }
            }
        }
    }
}

/**
 * Draws one layer of [z]-level tiles covering the screen for the view (centre [cx],[cy] in world units, [zoom]),
 * each from [tile] (null until it's loaded). [alpha] 0 only asks for the tiles (to have them ready).
 */
private fun DrawScope.layer(cx: Double, cy: Double, zoom: Float, z: Int, tileDp: Float, alpha: Float, tile: (Int, Int) -> ImageBitmap?) {
    val n = 1 shl z
    val px = tileDp * 2.0.pow((zoom - z).toDouble()) // a z-tile's size on screen
    val left = cx * n - size.width / 2 / px; val top = cy * n - size.height / 2 / px
    val x0 = floor(left).toInt(); val y0 = floor(top).toInt()
    val x1 = floor(left + size.width / px).toInt(); val y1 = floor(top + size.height / px).toInt()
    for (y in y0..y1) {
        if (y < 0 || y >= n) continue
        for (x in x0..x1) {
            val img = tile(x.mod(n), y) ?: continue
            if (alpha <= 0f) continue
            val sx = ((x - left) * px).toInt(); val sy = ((y - top) * px).toInt()
            val s = (((x + 1 - left) * px).toInt() - sx)
            drawImage(img, srcSize = IntSize(img.width, img.height), dstOffset = IntOffset(sx, sy), dstSize = IntSize(s, s), alpha = alpha)
        }
    }
}

/** The page's tiles: kept in memory (up to 24 MB of bitmaps), fetched six at a time; a failed one is tried again later. */
private class Tiles {
    private val cache = object : LruCache<String, ImageBitmap>(24 shl 20) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val loading = HashSet<String>()
    /** When a tile last failed: tried again 30 seconds on (a moment offline shouldn't leave holes for good). */
    private val failed = HashMap<String, Long>()
    private val gate = Semaphore(6)
    var version by mutableIntStateOf(0)

    fun get(url: String, scope: kotlinx.coroutines.CoroutineScope): ImageBitmap? {
        cache.get(url)?.let { return it }
        if (url in loading || (failed[url]?.let { System.currentTimeMillis() - it < 30_000 } == true)) return null
        loading += url
        scope.launch {
            val img = gate.withPermit {
                withContext(Dispatchers.IO) { runCatching { Http.bytes(url, "image/png").let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }.getOrNull() }
            }
            loading -= url
            if (img != null) { cache.put(url, img); failed.remove(url) } else failed[url] = System.currentTimeMillis()
            version++
        }
        return null
    }
}
