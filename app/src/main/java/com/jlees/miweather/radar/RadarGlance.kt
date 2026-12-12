// The home page's Radar card: the rain around the place right now on a small map, as the radar draws it (Smooth's
// shapes in the Colors pack (Settings › Radar), or with Original RainViewer's own picture). Making it is the radar's own
// quick look for the place (RadarLoad.kt), at the view the radar opens on, so opening the radar from here shows the rain at once.
package com.jlees.miweather.radar

import com.jlees.miweather.R

import com.jlees.miweather.radar.smooth.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.data.RadarStyle
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.Place
import com.jlees.miweather.weather.radarSnow
import com.jlees.miweather.weather.RainViewer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.floor
import kotlin.math.pow

/** How close the card's map is: a little wider than the radar's first view, inside the area made for it. */
private const val CARD_ZOOM = 6.6f

/** The rain around [p] now, on a small map, [modifier] sizing it; it also gets the radar ready for [p]. */
@Composable
fun RadarGlance(vm: WeatherViewModel, p: Place, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val tiles = remember { TileStore.of(ctx) }
    val reach = remember { ReachPicture() }
    val radar = vm.store.radar
    // the source (Settings › Radar › Source), the only one used: RainViewer's, or NOAA's (the lower 48)
    val noaa = vm.settings.radarSource == com.jlees.miweather.data.RadarSource.NOAA
    val rain = remember(radar, noaa) { if (noaa) emptyList() else radar?.let { rainFrames(it.host, it.frames) }.orEmpty() }
    val window = LocalWindowInfo.current.containerSize
    val tileDp = 256f * LocalDensity.current.density
    val cx = worldX(p.lon); val cy = worldY(p.lat)
    val smooth = vm.settings.radarStyle != RadarStyle.ORIGINAL
    var us by remember(p.id, noaa) { mutableStateOf<Pair<Long, Long?>?>(null) }
    var usFailed by remember(p.id, noaa) { mutableStateOf(false) } // (NOAA's times couldn't be had: said on the card)
    // (asked again each time the app comes up, as RainViewer's list is, so the card never stays on old radar)
    val visible = com.jlees.miweather.ui.common.onScreen()
    LaunchedEffect(p.id, noaa, visible) {
        if (!visible) return@LaunchedEffect
        val asks = noaa && inUs(p.lon, p.lat)
        us = if (asks) UsRadar.times() else null
        usFailed = asks && us == null
    }
    val useGpu = vm.settings.radarGpu && gpuMorph
    // (with a source that tells snow apart, RainViewer's, snow when it's snowing at the place: the card showed only rain)
    val snow = snowingAt(vm, p)
    val ramp = remember(vm.settings.radarColors, ui.cs, snow) { paletteOf(vm.settings.radarColors, ui.cs).let { if (snow) it.snow else it.rain } }
    var set by remember(p.id, noaa) { mutableStateOf<RainBlobs?>(null) } // (each source alone: another's never left drawn)
    // the radar's own first view here (its zoom, the screen's size), so what's made is what it opens on
    // (only for the place showing: the pager keeps the places either side ready too, and each made a whole set at launch)
    val showing = vm.place?.id == p.id
    LaunchedEffect(p.id, rain, us, smooth, showing, snow) {
        if (!showing || !smooth || window.width == 0) return@LaunchedEffect
        if (if (noaa) us == null else rain.isEmpty()) { set = null; return@LaunchedEffect }
        val view = viewArea(cx, cy, 7f, window.width.toFloat(), window.height.toFloat(), tileDp)
        val have = withContext(Dispatchers.Default) { Blobs.find(view, snow) }
        set = have
        loadBlobs(view, rain, snow = snow, have, quickOnly = true, tiles, rainAt = forecastRain(vm.store.forecasts[p.id], snow = snow.takeIf { vm.settings.radarSource.snowApart }), noaa = noaa, settle = CARD_SETTLE) { s ->
            // (the card draws only now: a set whose now is the one showing changes nothing here, so nothing's drawn again)
            withContext(Dispatchers.Main) { if (set?.let { it.area == s.area && it.fields[it.now] === s.fields.getOrNull(s.now) } != true) set = s }
        }
    }
    // drawn on the graphics chip (GPU Acceleration), else once on the processor
    // the map: the radar's own (Basemap.kt), on the phone
    // (the map as it is now: a download or removal in Settings reaches it at once)
    val basemap = Basemaps.loadedNow()
    val typeface = androidx.compose.ui.platform.LocalFontFamilyResolver.current.resolve(ui.font).value as? android.graphics.Typeface
    val mapPicture = remember { MapPicture() }
    LaunchedEffect(basemap == null) { if (basemap == null) withContext(Dispatchers.IO) { Basemaps.get(ctx) } }
    val gpu = remember(set, useGpu) { if (gpuMorph && useGpu) set?.let(::GpuMorph) else null }
    var picture by remember { mutableStateOf<Pair<RainBlobs, android.graphics.Bitmap>?>(null) }
    LaunchedEffect(set, ramp, useGpu) {
        // (none, or drawn on the chip: no picture, never the last one left standing: another source's rain, say)
        val s = set?.takeIf { !useGpu } ?: run { picture = null; return@LaunchedEffect }
        picture = s to withContext(Dispatchers.Default) { Morpher(s, ramp).render(s.now, s.now, 0f, 1f, 0, 0, s.cols, s.rows) }
    }
    val paint = remember { android.graphics.Paint().apply { isFilterBitmap = true } }
    val dot = ui.mainAction
    // NOAA's radar, a place outside its reach: said so on the card, not a blank shaded map
    val outside = noaa && !inUs(p.lon, p.lat)
    androidx.compose.foundation.layout.Box(modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp))) {
    Canvas(Modifier.matchParentSize()) {
        // redraw as tiles arrive, but not while a sheet covers the card (the radar opened from it draws hundreds of
        // tiles: each would redraw this, unseen); it's drawn again as the sheet goes
        if (vm.sheet == com.jlees.miweather.Sheet.NONE) tiles.version
        val world = tileDp * 2.0.pow(CARD_ZOOM.toDouble())
        val zi = floor(CARD_ZOOM).toInt()
        basemap?.let { with(mapPicture) { drawMap(it, cx, cy, CARD_ZOOM, tileDp, ui.isDark, scope) } } // (a picture made once: every land, lake and road was drawn again at each redraw)
        // (the shade and the source's pictures only for the place showing: the cards either side, kept ready by the pager,
        // asked for theirs too, unseen, against IEM's ask to be gentle and RainViewer's limit; found 2026-12-06)
        if (showing) drawCoverage(tiles, scope, reach, cx, cy, CARD_ZOOM, tileDp, noaa, ui.isDark) // (shaded where the source has no radar)
        fun sx(x: Double) = ((x - cx) * world + size.width / 2).toFloat()
        fun sy(y: Double) = ((y - cy) * world + size.height / 2).toFloat()
        if (smooth) {
            if (gpuMorph && useGpu) gpu?.let { g ->
                val a = g.blobs.area
                drawIntoCanvas { g.draw(it.nativeCanvas, g.blobs.now, g.blobs.now, 0f, 1f, ramp, android.graphics.RectF(sx(a.left), sy(a.top), sx(a.right), sy(a.bottom)), android.graphics.RectF(0f, 0f, size.width, size.height)) }
            } else picture?.let { (s, bmp) ->
                drawIntoCanvas { it.nativeCanvas.drawBitmap(bmp, null, android.graphics.RectF(sx(s.area.left), sy(s.area.top), sx(s.area.right), sy(s.area.bottom)), paint) }
            }
        } else if (showing) originalFrames(rain, us, snow = snow).let { (frames, now) -> frames.getOrNull(now) }?.let { f ->
            tileLayer(tiles, scope, cx, cy, CARD_ZOOM, f.z(zi), tileDp, 0.85f, covers = f.covers, url = f.url)
        }
        basemap?.let { drawMapLabels(it, cx, cy, CARD_ZOOM, tileDp, ui.isDark, typeface = typeface, scale = ui.fontScale) }
        val o = Offset(size.width / 2, size.height / 2)
        drawCircle(Color.White, 7.dp.toPx(), o)
        drawCircle(dot, 4.5.dp.toPx(), o)
    }
    // (with the other source a tap away: outside the lower 48, NOAA's has nothing to show, RainViewer's does)
    if (outside) androidx.compose.foundation.layout.Column(Modifier.align(androidx.compose.ui.Alignment.Center).padding(horizontal = 16.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        Txt(str(R.string.noaa_s_radar_covers_the_lower), 13f, ui.cs.onSurface, ui.semibold, align = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
        androidx.compose.material3.TextButton(onClick = { vm.updateSettings { copy(radarSource = com.jlees.miweather.data.RadarSource.RAINVIEWER) } }) {
            Txt(str(R.string.use_x, com.jlees.miweather.data.RadarSource.RAINVIEWER.label), 14f, ui.cs.primary, ui.bold, maxLines = 1)
        }
    } else if (showing) {
        // what the map shows, in a corner: still loading, couldn't be had, or the time of the radar drawn (an empty map
        // alone read as "no rain")
        val time = if (!smooth) originalFrames(rain, us, snow = snow).let { (f, now) -> f.getOrNull(now)?.time }
            else if ((if (gpuMorph && useGpu) gpu else picture) != null) set?.let { it.times.getOrNull(it.now) } else null
        val chip = when {
            usFailed -> com.jlees.miweather.weather.Http.failure("mesonet.agron.iastate.edu", str(R.string.iowa_state))
            !noaa && radar == null && RainViewerReach.failed -> com.jlees.miweather.weather.Http.failure("api.rainviewer.com", str(R.string.rainviewer))
            time == null -> str(R.string.loading_radar)
            else -> com.jlees.miweather.weather.clock(time, vm.store.forecasts[p.id]?.zone ?: java.time.ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(ctx))
        }
        Txt(chip, 11f, ui.cs.onSurfaceVariant, ui.semibold,
            Modifier.align(androidx.compose.ui.Alignment.TopStart).padding(6.dp)
                .background(ui.cs.surfaceContainerHigh.copy(alpha = 0.85f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1, pan = false)
    }
    }
}

/**
 * Whether RainViewer's frame list couldn't be had the last time it was asked (the app coming up, or the radar): the card
 * says so, rather than "Loading" for ever. Set where the list is fetched; main thread.
 */
object RainViewerReach { var failed by mutableStateOf(false) }

/**
 * Whether the radar shows [p] as snow: with a source that tells snow apart (RainViewer's) and snow falling there, or
 * coming next while it's dry ([radarSnow], the rule Rain Arrival goes by too).
 * The card and the radar it opens both go by it (the card showed snow and opened on Rain, with nothing on it).
 */
fun snowingAt(vm: WeatherViewModel, p: Place): Boolean =
    vm.settings.radarSource.snowApart && vm.store.forecasts[p.id]?.let(::radarSnow) == true
