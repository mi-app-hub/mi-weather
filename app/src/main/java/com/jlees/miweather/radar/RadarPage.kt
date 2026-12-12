// The radar page: a map drawn in a Canvas (no map library), its own and on the phone (Basemap.kt: Natural Earth),
// shaded where the source has no radar (Coverage.kt), with a layer on it, picked just above its Pill: rain or snow
// (NOAA's in the lower 48 by default, or RainViewer's last two hours worldwide: Settings › Radar › Source), as mi.'s shapes morphing from
// frame to frame (Smooth's engine, smooth/) or as the source's own pictures (Settings › Radar › Style), with NWS's warnings
// over it in the US (Warnings.kt); or a forecast layer from NOAA's GFS (the world's at once, GfsGrids; drawn by Layers.kt):
// wind, temperature, pressure. Drag to move, pinch or double-tap to zoom; the place you're
// looking at is marked with a dot, and the map's names sit on top so they stay readable.
// Time is one continuous position, scrubbed with the whole Pill (no play button: the user's choice), and between two
// frames the rain morphs from one frame's shapes into the next (Original cuts between its pictures). Layers crossfade; a
// missing tile holds what was there (Tiles.kt). Its Pill grows out of the home bar's Pill as the radar comes up, and
// back into it as it goes.
package com.jlees.miweather.radar

import com.jlees.miweather.R

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import com.jlees.miweather.radar.smooth.*
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.data.RadarStyle
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.ui.settings.segment
import com.jlees.miweather.weather.RainViewer
import com.jlees.miweather.weather.clock
import com.jlees.miweather.weather.dateAt
import com.jlees.miweather.weather.dayLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

/** Web Mercator: a point's position in the world at zoom 0, in tiles (0..1 across). */
internal fun worldX(lon: Double) = (lon + 180) / 360
internal fun worldY(lat: Double): Double { val r = Math.toRadians(lat.coerceIn(-85.0, 85.0)); return (1 - ln(tan(r) + 1 / kotlin.math.cos(r)) / PI) / 2 }
internal fun lonOf(x: Double) = x * 360 - 180
/** [d], a distance across the world (0..1 wide), as the shortest way round: the map wraps, the view's centre with it. */
internal fun wrapDx(d: Double) = d - Math.round(d)
internal fun latOf(y: Double) = Math.toDegrees(atan(sinh(PI * (1 - 2 * y))))


private const val MIN_ZOOM = 3f
private const val MAX_ZOOM = 11f
/**
 * A moment of the rain asked of the [Morpher] (GPU Acceleration off): frame [a] [step] / [MORPH_STEPS] of the way into
 * [to], grown [grow] / [GROW_STEPS], for the cells on screen ([c0] ≤ column < [c1], [r0] ≤ row < [r1]).
 */
data class BlobMoment(val set: RainBlobs, val ramp: Ramp, val a: Int, val to: Int, val step: Int, val grow: Int, val c0: Int, val r0: Int, val c1: Int, val r1: Int)
const val MORPH_STEPS = 64
const val GROW_STEPS = 24

/** The radar's usual zoom over a place: where it opens, and where holding the way back to the place returns to. */
private const val PLACE_ZOOM = 7f




@OptIn(FlowPreview::class)
@Composable
fun RadarPage(vm: WeatherViewModel) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    /** A double-tap's zoom gliding, cancelled by the next gesture. */
    val glide = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val h24 = android.text.format.DateFormat.is24HourFormat(ctx)
    val place = vm.place
    val zone = place?.let { vm.store.forecasts[it.id]?.zone } ?: java.time.ZoneId.systemDefault()
    // (opens on Snow where the Radar card shows it: snowingAt)
    var layer by rememberSaveable { mutableStateOf(if (place != null && snowingAt(vm, place)) RadarLayer.SNOW else RadarLayer.RAIN) }
    val radarStyle = vm.settings.radarStyle
    val useGpu = vm.settings.radarGpu && gpuMorph // Settings › Radar › GPU Acceleration (Android 13 and up)
    val palette = remember(vm.settings.radarColors, ui.cs) { paletteOf(vm.settings.radarColors, ui.cs) }
    val radar = vm.store.radar
    // the source (Settings › Radar › Source), the only one asked: RainViewer, or NOAA (Iowa State's NEXRAD and HRRR, the
    // lower 48; its newest times known before anything's read)
    val noaa = vm.settings.radarSource == com.jlees.miweather.data.RadarSource.NOAA
    // a source that can't tell snow from rain has no Snow layer: on it, the one Precipitation layer (RadarLayer.RAIN)
    LaunchedEffect(vm.settings.radarSource) { if (!vm.settings.radarSource.snowApart && layer == RadarLayer.SNOW) layer = RadarLayer.RAIN }
    var usTimes by remember(noaa) { mutableStateOf(if (noaa) UsRadar.known else null) }
    var failed by remember(noaa) { mutableStateOf(false) }
    // (a refresh that failed with older radar kept: the Pill says it's offline, and it's tried again the same way)
    var offline by remember(noaa) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    // (asked only while the radar's in front: offline and in the background, it doesn't keep trying)
    val inFront = onScreen()
    LaunchedEffect(attempt, noaa, inFront) {
        if (!inFront) return@LaunchedEffect
        if (noaa) {
            val t = UsRadar.times()
            if (t != null) { usTimes = t; failed = false } else if (usTimes == null) failed = true
        } else if (radar == null || System.currentTimeMillis() - radar.fetchedAt >= 10 * 60_000) {
            withContext(Dispatchers.IO) { runCatching { RainViewer.frames() } }
                .onSuccess { vm.store.radar = it; failed = false; offline = false; RainViewerReach.failed = false }
                .onFailure { if (vm.store.radar == null) failed = true else offline = true; RainViewerReach.failed = true }
        }
        // couldn't (offline), or NOAA's newest still old: the map still shows, and it's tried again now and then, quietly
        // (UsRadar asks at most every 2 minutes)
        val stale = noaa && usTimes?.let { staleMinutes(it.first, System.currentTimeMillis() / 1000) } != null
        if (failed || offline || stale) { delay(30_000); attempt++ }
    }

    // the view: the centre in world units (0..1) and the zoom
    var cx by remember { mutableDoubleStateOf(worldX(place?.lon ?: -98.0)) }
    var cy by remember { mutableDoubleStateOf(worldY(place?.lat ?: 39.0)) }
    var zoom by remember { mutableFloatStateOf(if (place != null) PLACE_ZOOM else 4f) }
    var viewPx by remember { mutableStateOf(IntSize.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val tileDp = 256f * density
    // where the controls at the bottom begin (px from the map's top): the map's own room is above them
    var controlsTop by remember { mutableFloatStateOf(0f) }
    /** Centres the map on [p] at [z], in the middle of the room above the controls (not of the whole map, which they cover). */
    fun centreOn(p: com.jlees.miweather.weather.Place, z: Float) {
        glide[0]?.cancel() // (a double-tap's glide still running would undo it)
        zoom = z
        val world = tileDp * 2.0.pow(z.toDouble())
        val target = if (controlsTop > 0f) controlsTop / 2 else viewPx.height / 2f
        cx = worldX(p.lon); cy = worldY(p.lat) - (target - viewPx.height / 2f) / world
    }
    // opening, the same: once the controls are measured
    var centred by remember { mutableStateOf(false) }
    LaunchedEffect(controlsTop, viewPx) {
        if (!centred && controlsTop > 0f && viewPx != IntSize.Zero) { place?.let { centreOn(it, zoom) }; centred = true }
    }

    // NOAA as the source and the map nowhere near the lower 48: nothing there to show, and the Pill says so (worked out
    // as the map moves, but only a change of answer redraws anything)
    val outsideUs by remember(noaa, viewPx) {
        derivedStateOf { noaa && viewPx != IntSize.Zero && !meetsUs(viewArea(cx, cy, zoom, viewPx.width.toFloat(), viewPx.height.toFloat(), tileDp)) }
    }

    // ---- the frames: the rain's times, or the forecast's hours (every third)
    // (RainViewer's: none with NOAA as the source)
    val rain = remember(radar, noaa) { if (noaa) emptyList() else radar?.let { rainFrames(it.host, it.frames) }.orEmpty() }
    val rainTimes = rain.map { it.time }
    // the rain as blobs (smooth/Blobs.kt, RadarLoad.kt), when Smooth: its frames are the radar's and then the hours ahead
    var blobs by remember(noaa) { mutableStateOf<RainBlobs?>(null) } // (the other source's: gone, never shown a moment)
    var building by remember { mutableStateOf(false) }
    // how far the rain's made ready: the stage, and how far through it (the Pill's loading bar)
    var loadStage by remember { mutableStateOf<LoadStage?>(null) }
    var loadPart by remember { mutableFloatStateOf(0f) }
    val blobGrow = remember { Animatable(1f) } // the first set grows in from nothing (its showers swelling up, not fading)
    val tiles = remember { TileStore.of(ctx) }
    val reach = remember { ReachPicture() }
    // the map: the radar's own (Basemap.kt), on the phone, so it's there at once at any zoom, online or not
    // (the map as it is now: a download or removal in Settings reaches it at once)
    val basemap = Basemaps.loadedNow()
    val typeface = androidx.compose.ui.platform.LocalFontFamilyResolver.current.resolve(ui.font).value as? android.graphics.Typeface
    LaunchedEffect(basemap == null) { if (basemap == null) withContext(Dispatchers.IO) { Basemaps.get(ctx) } }
    val mapPicture = remember { MapPicture() }
    val smooth = layer.radar && radarStyle != RadarStyle.ORIGINAL
    // (each forecast layer its own grid: another layer's has none of this one's fields, and drew nothing; each kept, so
    // the layer left fades out under the new one rather than vanishing; three small grids at most)
    val grids = remember { androidx.compose.runtime.mutableStateMapOf<RadarLayer, GridHere>() }
    var oldGrid by remember(layer) { mutableStateOf<GridHere?>(null) } // the grid before, fading out under the new one
    // (the fetch that's loading: a cancelled one, still finishing, mustn't say the next one's done)
    var loadingBy by remember { mutableStateOf<Any?>(null) }
    val gridLoading = loadingBy != null
    var gridFailed by remember(layer) { mutableStateOf(false) }
    var gridAttempt by remember { mutableIntStateOf(0) } // (Try Again on the Pill: the grid asked again at once)
    // Original: the sources' own pictures
    val originals = if (layer.radar && radarStyle == RadarStyle.ORIGINAL) remember(rain, usTimes, layer) { originalFrames(rain, usTimes, layer == RadarLayer.SNOW) } else null
    // Smooth's timeline is the source's, fixed before anything's read: frames not ready yet are just not drawn
    val smoothLine = if (smooth) remember(rainTimes, usTimes) { smoothTimeline(rainTimes, usTimes) } else null
    // temperature and wind on the rain's own timeline (the same scrubber, the same now), mixed from the forecast's hours
    // (their own when the radar's times can't be had: forecastTimeline)
    // (its own moves on every 10 minutes, as a radar's frames would)
    val tenMinutes = System.currentTimeMillis() / 600_000
    val rainLine = if (layer.forecast) remember(rainTimes, usTimes, tenMinutes) { smoothTimeline(rainTimes, usTimes).takeIf { it.first.isNotEmpty() } ?: forecastTimeline(System.currentTimeMillis() / 1000) } else null
    val times: List<Long> = when { originals != null -> originals.first.map { it.time }; rainLine != null -> rainLine.first; smoothLine != null -> smoothLine.first; else -> rainTimes }
    val count = times.size
    /** Where now is on the timeline: the latest radar frame (the moments ahead come after it). */
    val nowAt = originals?.second ?: rainLine?.second ?: smoothLine?.second ?: (rain.size - 1)

    // ---- time as one continuous position (0 … count-1): the rain starts at the latest radar frame, the forecast at now
    // (one for the page, not one a layer: a new layer opens at the moment showing, as a new style does, not back at now)
    var pos by remember { mutableFloatStateOf(if (count > 0) nowAt.coerceAtLeast(0).toFloat() else -1f) }
    var atLatest by remember { mutableStateOf(true) }
    // the timeline last shown, so a new one (another layer or style, newer frames) keeps the moment, not the scrubber's place
    val lastTimes = remember { arrayOfNulls<List<Long>>(1) }
    LaunchedEffect(layer, times) {
        if (count == 0) return@LaunchedEffect
        val before = lastTimes[0]; lastTimes[0] = times
        // at now (or nothing yet): stay at now; elsewhere: the same moment on the new timeline
        pos = if (pos < 0f || atLatest || before == null) nowAt.coerceAtLeast(0).toFloat()
            else positionAt(times, momentAt(before, pos) ?: times[nowAt.coerceAtLeast(0)])
    }
    // it opens still, at now, and moves only as it's scrubbed
    val still = animationsOff()
    val visible = inFront
    // ---- layers and new grids crossfade (with "Remove animations" on, they cut)
    var fromLayer by remember { mutableStateOf(layer) }
    val layerFade = remember { Animatable(1f) }
    LaunchedEffect(layer) {
        if (still || fromLayer == layer) { fromLayer = layer; layerFade.snapTo(1f); return@LaunchedEffect }
        // (switched again mid-fade: the layer mostly showing is the one faded from next, not the one before it, which
        // vanished)
        try { layerFade.snapTo(0f); layerFade.animateTo(1f, Motion.enter(350)) } finally { if (layerFade.value >= 0.5f) fromLayer = layer }
    }
    // how far the layer showing has faded in: none before its fade starts (its first frame drew it whole)
    fun fadeIn(): Float = if (fromLayer == layer) 1f else if (layerFade.isRunning) layerFade.value else 0f
    val gridFade = remember { Animatable(1f) }
    // a forecast layer: a grid over the map, made only while one's showing, again only once the map has moved or zoomed
    // away from it (after it settles); the old one stays drawn until the new one is here, then fades into it
    // (NOAA GFS over the timeline's span, GfsGrids; the world's fetched once a step, so moving the map only makes a new
    // grid from what's here)
    val windSpan = rainLine?.first?.takeIf { layer.forecast && it.isNotEmpty() }?.let { it.first() to it.last() }
    LaunchedEffect(layer, viewPx, windSpan, gridAttempt) {
        if (!layer.forecast || viewPx == IntSize.Zero || windSpan == null) return@LaunchedEffect
        var firstView = true
        var fresh = true // (a new span or layer: made again whatever area the last grid covered)
        snapshotFlow { viewArea(cx, cy, zoom, viewPx.width.toFloat(), viewPx.height.toFloat(), tileDp) }.debounce { if (firstView) { firstView = false; 0L } else 350L }.collect { view ->
            if (!fresh && !needsGrid(grids[layer]?.area, view)) return@collect
            fresh = false
            val area = gridArea(view)
            val mine = Any(); loadingBy = mine
            // (finally: a fetch cancelled by the layer or span changing left it saying "loading")
            try {
                runCatching {
                    // (the step nearest now drawn the moment it's here, the rest filling in)
                    GfsGrids.get(area, windSpan.first, windSpan.second, layer) { part -> if (grids[layer] == null) { grids[layer] = part; gridFailed = false } } ?: throw java.io.IOException("no grid")
                }
                    .onSuccess {
                        oldGrid = grids[layer]; grids[layer] = it; gridFailed = false
                        if (oldGrid != null && !still) { gridFade.snapTo(0f); gridFade.animateTo(1f, Motion.enter(450)) } else gridFade.snapTo(1f)
                        oldGrid = null
                    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; gridFailed = true }
            } finally { if (loadingBy === mine) loadingBy = null }
        }
    }
    // (the timeline as it is now, for the loads already going: where the moment looked at is)
    val focusTimes = rememberUpdatedState(times)
    // NWS's warnings (Warnings.kt): fetched while a radar layer's showing over the lower 48 and the radar's in front
    // (each time the map comes over it, at most every 2 minutes)
    var fetched by remember { mutableStateOf(MapWarnings.list) }
    // (the kinds switched on, everywhere or only near you: Settings › Radar › Warnings)
    val near = if (vm.settings.radarWarningsWhere == com.jlees.miweather.data.WarningsWhere.NEAR)
        (vm.places[com.jlees.miweather.location.Locate.ID] ?: place)?.let { it.lat to it.lon } else null
    val warnings = remember(fetched, vm.settings.radarWarningsHidden, near) { shownWarnings(fetched, vm.settings.radarWarningsHidden, near) }
    // (the map's tap handler starts once: it reads these as they are now, not the list it began with, empty on the first
    // opening, so a warning couldn't be tapped open; found 2026-12-06)
    val warningsNow by rememberUpdatedState(warnings)
    // (they're as of now: scrubbed more than half an hour back, hidden rather than drawn over rain they weren't about;
    // derived, so a scrub redraws them only as it crosses that)
    val warningsInTime by remember { derivedStateOf { momentAt(focusTimes.value, pos)?.let { System.currentTimeMillis() / 1000 - it > WARNINGS_PAST_S } != true } }
    fun warningsShowing() = layer.radar && vm.settings.radarWarnings && warningsInTime
    /** A warning opened: what it says (tapped, or TalkBack's action for it). */
    fun openWarning(w: com.jlees.miweather.weather.MapWarning) {
        vm.ask = com.jlees.miweather.Ask(w.event, listOf(w.headline, w.area, w.description, w.instruction).filter { it.isNotBlank() }.joinToString("\n\n"))
    }
    /** The warnings showing with an outline in view, the most serious first (for TalkBack). */
    fun warningsInView(): List<com.jlees.miweather.weather.MapWarning> {
        if (!warningsShowing() || viewPx == IntSize.Zero) return emptyList()
        val v = viewArea(cx, cy, zoom, viewPx.width.toFloat(), viewPx.height.toFloat(), tileDp)
        return warningsIn(warningsNow, System.currentTimeMillis() / 1000, v.left, v.right, v.top, v.bottom)
    }
    LaunchedEffect(layer.radar, inFront, viewPx, vm.settings.radarWarnings) {
        if (!layer.radar || !inFront || viewPx == IntSize.Zero || !vm.settings.radarWarnings) return@LaunchedEffect
        // (asked again every 2 minutes while it stays over the US: a new tornado warning shows without panning away)
        snapshotFlow { meetsUs(viewArea(cx, cy, zoom, viewPx.width.toFloat(), viewPx.height.toFloat(), tileDp)) }.collectLatest { over ->
            while (over) { fetched = MapWarnings.get(); delay(120_000) }
        }
    }
    // ---- the rain as blobs: made ready for the area around the view (a quick look, then full detail), off the main
    // thread; again when the map has moved or zoomed well away, when a new frame arrives (only it is read), or as missing
    // pictures arrive. The last set is kept while the app runs (and the home page's Radar card starts it), so opening the
    // radar over the same place shows it at once.
    // (keyed on the frames' times: the list fetched again, the same frames, carries on rather than starting over)
    // (and not in the background: it went on fetching, up to hundreds of pictures, into the memory just let go; what's
    // read is on the phone, so coming back carries on cheaply)
    LaunchedEffect(layer, viewPx, rainTimes, usTimes, radarStyle, inFront) {
        if (!smooth || !inFront || viewPx == IntSize.Zero || (if (noaa) usTimes == null else rain.isEmpty())) return@LaunchedEffect
        val snow = layer == RadarLayer.SNOW
        val view0 = viewArea(cx, cy, zoom, viewPx.width.toFloat(), viewPx.height.toFloat(), tileDp)
        // the other layer's (rain for snow): gone. Kept from before (this place, these frames): shown at once
        if (blobs?.snow != snow) blobs = withContext(Dispatchers.Default) { Blobs.find(view0, snow) } // (unpacking: off the main thread)
        suspend fun growIn() { if (still) blobGrow.snapTo(1f) else { blobGrow.snapTo(0f); blobGrow.animateTo(1f, Motion.enter(450)) } }
        var firstView = true // the first look at the view is made at once; moves after it are let settle first
        // (a move the area being made still covers, as the map settles onto the place, leaves it be rather than starting over)
        var making: Area? = null
        snapshotFlow { viewArea(cx, cy, zoom, viewPx.width.toFloat(), viewPx.height.toFloat(), tileDp) }
            .filter { v -> making.let { it == null || needsBlobs(it, v) } }
            .debounce { if (firstView) { firstView = false; 0L } else 350L }.collectLatest { view ->
            making = blobs?.area?.takeIf { blobs?.snow == snow && !needsBlobs(it, view) } ?: gridArea(view)
            building = true
            try {
                loadStage = null // (until the first stage starts: a spinner, never the last load's finished bar)
                loadBlobs(view, rain, snow, blobs, quickOnly = false, tiles, rainAt = forecastRain(place?.let { vm.store.forecasts[it.id] }, snow.takeIf { vm.settings.radarSource.snowApart }), noaa = noaa,
                    onProgress = { stage, part -> loadStage = stage; loadPart = part },
                    // (the moment showing, scrubbed or now: each stage starts there)
                    focus = { if (atLatest) null else momentAt(focusTimes.value, pos) }) { set ->
                    // swapped in whole: the same moment, the same shapes, so nothing to fade (the very first set grows in)
                    withContext(Dispatchers.Main) { val first = blobs == null; blobs = set; if (first) scope.launch { growIn() } }
                }
            } finally { building = false }
        }
    }
    // the set's drawer: with GPU Acceleration, every moment worked out on the graphics chip as it's drawn (GpuMorph.kt)
    val gpu = remember(blobs, useGpu) { if (gpuMorph && useGpu) blobs?.let(::GpuMorph) else null }
    // a set with more detail taking over one with less (the same area: the quick look sharpening, frames standing in read
    // in full) sharpens in place over half a second, the shapes morphing from one to the other; frames arriving as
    // they're read, or a set for somewhere else, just take over
    var shown by remember { mutableStateOf<GpuMorph?>(null) }
    var sharpening by remember { mutableStateOf<GpuMorph?>(null) }
    // the Smooth overlay drawn once while panning (see where it's drawn): its picture on the chip, and what and where it was drawn
    val overlay = androidx.compose.ui.graphics.rememberGraphicsLayer().apply { compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen }
    val overlayAt = remember { OverlayKept() }
    val detail = remember { Animatable(1f) }
    LaunchedEffect(gpu) {
        val old = shown; shown = gpu
        val o = old?.blobs; val n = gpu?.blobs
        // (and a set for another area taking over, as the map moves: blended from the one showing, not cut, where they meet)
        if (o == null || n == null || still || o.snow != n.snow || o.area.covering(n.area) < 0.3 || (o.area == n.area && o.cols == n.cols && o.sharp.all { it })) { sharpening = null; detail.snapTo(1f); return@LaunchedEffect }
        sharpening = old; detail.snapTo(0f)
        try { detail.animateTo(1f, Motion.enter(500)) } finally { sharpening = null }
    }
    // without it, the moment showing as one picture, morphed off the main thread: the newest asked for is drawn next (Morpher)
    val wanted = remember { kotlinx.coroutines.flow.MutableStateFlow<BlobMoment?>(null) }
    var morphed by remember { mutableStateOf<Pair<BlobMoment, android.graphics.Bitmap>?>(null) }
    LaunchedEffect(useGpu) {
        if (useGpu) { morphed = null; return@LaunchedEffect }
        var morpher: Morpher? = null
        wanted.collect { w ->
            if (w == null) return@collect
            val bmp = withContext(Dispatchers.Default) {
                // (the same size and colours: reused, the newer set swapped in, rather than new pictures for each)
                val mo = morpher?.takeIf { it.ramp === w.ramp && it.blobs.cols == w.set.cols && it.blobs.rows == w.set.rows }?.also { it.blobs = w.set }
                    ?: Morpher(w.set, w.ramp).also { morpher = it }
                mo.render(w.a, w.to, w.step / MORPH_STEPS.toFloat(), w.grow / GROW_STEPS.toFloat(), w.c0, w.r0, w.c1, w.r1)
            }
            morphed = w to bmp
        }
    }
    val blobPaint = remember { android.graphics.Paint().apply { isFilterBitmap = true } }
    // (RainViewer out of reach: the map stays, the Pill says why)
    val dark = ui.isDark
    val text = rememberTextMeasurer(cacheSize = 128) // (the numbers on the map, measured once, not every frame)
    // each (grid, moment)'s numbers and washes, made once: a moment between two hours is mixed from both, in 1/16ths
    val moments = remember(dark, palette) { HashMap<List<Any>, Triple<Moment, androidx.compose.ui.graphics.ImageBitmap?, androidx.compose.ui.graphics.ImageBitmap?>>() }
    fun forecastAt(g: GridHere, t: Long, l: RadarLayer = layer): Triple<Moment, androidx.compose.ui.graphics.ImageBitmap?, androidx.compose.ui.graphics.ImageBitmap?>? {
        // the forecast's hours around [t] (its grid hourly, from three hours back), and how far between them
        val ts = g.grid.times; if (ts.isEmpty()) return null
        val a = ts.indexOfLast { it <= t }.coerceIn(0, ts.lastIndex); val b = minOf(a + 1, ts.lastIndex)
        val q = if (b == a) 0 else (((t - ts[a]).toFloat() / (ts[b] - ts[a])).coerceIn(0f, 1f) * 16).roundToInt()
        if (moments.size > 160) moments.clear()
        return moments.getOrPut(listOf(g, a, q, l)) {
            val m = momentOf(g.grid, a, b, q / 16f)
            // (the wind has no wash: just its streaks over the map, the user's choice, 2026-12-04)
            Triple(m, washFor(m, l, g.grid.rows, g.grid.cols, palette), null)
        }
    }
    val flow = remember { WindFlow() }
    var flowTick by remember { mutableIntStateOf(0) }
    // the wind's streaks follow the moment showing, mixed between hours as it's scrubbed
    // (past now or not, for the key: derived, so a scrub recomposes the page only when it crosses now; keyed on the layer,
    // whose own pos it reads: a new layer's is a new state)
    val ahead by remember(layer, nowAt) { derivedStateOf { pos > nowAt + 0.5f } }
    // (derived: it changes every 5 minutes of the timeline, so a scrub doesn't recompose the whole page with each step)
    val flowAt by remember(layer, times) { derivedStateOf { momentAt(times, pos.coerceAtLeast(0f))?.let { it / 300 * 300 } } }
    LaunchedEffect(layer, grids[layer], flowAt) { val t = flowAt ?: return@LaunchedEffect; grids[layer]?.let { g -> forecastAt(g, t)?.let { flow.windFor(g, it.first) } } }
    // they move only while the Wind layer is showing, the app is in front, and animations are on
    LaunchedEffect(layer, grids[layer], visible, still, viewPx) {
        if (grids[layer] == null || layer != RadarLayer.WIND || !visible || still || viewPx == IntSize.Zero) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { t ->
            // (at most 60 times a second: on a 120 Hz screen, every other frame, which looks the same and costs half)
            if (last != 0L && t - last < 15_000_000L) return@withFrameNanos
            val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(0.05f); last = t
            flow.step(dt, viewArea(cx, cy, zoom, viewPx.width.toFloat(), viewPx.height.toFloat(), tileDp), tileDp * 2.0.pow(zoom.toDouble()), density)
            flowTick++
        }
    }

    // ---- the morph: as the radar comes up from the home page, its Pill grows out of the home bar's Pill (and back)
    val back = LocalSheetBack.current
    val morphFrom = back?.morphFrom?.invoke()
    val m = if (morphFrom != null) kotlin.math.abs(back.slide()).coerceIn(0f, 1f) else 0f
    var pillRest by remember { mutableStateOf<Rect?>(null) }

    // not clipped: while the radar slides up, its Pill holds at the bottom of the screen, above the page's own top, and
    // must still show there (each map canvas clips itself instead)
    Box(Modifier.fillMaxSize().background(if (dark) Color(0xFF0E1013) else Color(0xFFF2EFE9)).onSizeChanged { viewPx = it }) {

        /**
         * One weather layer, at the current moment while it's the layer showing (else its resting frame), into a canvas of
         * its own, then laid over the map (crossfading only from one layer to another).
         */
        // ([res]: the canvas's pixels to the screen's: Smooth on the graphics chip is drawn at half, see below)
        fun DrawScope.drawLayer(l: RadarLayer, res: Float = 1f) {
            val zi = floor(zoom).toInt().coerceIn(0, 18) // (the whole zoom level for the view)
            val current = l == layer
            when (l) {
                RadarLayer.RAIN, RadarLayer.SNOW -> {
                    if (count == 0) return
                    val snow = l == RadarLayer.SNOW
                    if (radarStyle != RadarStyle.ORIGINAL) {
                        // the blobs: one picture of the moment, the frame before morphed toward the next; nothing until
                        // the first set is read (the set showing may be one from before, its frames a step behind, until
                        // the new one's ready)
                        val b = blobs?.takeIf { it.snow == snow } ?: return
                        // the moment on the timeline, found among the set's own frames by its time (a moment it has no
                        // frames for yet, ahead of what's loaded: nothing drawn); not the layer showing: its now
                        val (from, to, t) = if (!current) Triple(b.now, b.now, 0f) else framesAround(b.times, momentAt(times, pos) ?: return) ?: return
                        val ramp = if (snow) palette.snow else palette.rain
                        val world = tileDp * 2.0.pow(zoom.toDouble()) * res
                        val ar = b.area
                        // (the copy of the world the set is on: panned across 180°, the view's x wraps but the set's doesn't,
                        // and the rain went blank until a new set was made; the place dot wraps the same way, wrapDx)
                        val ax = cx + Math.round((ar.left + ar.right) / 2 - cx)
                        fun sx(x: Double) = ((x - ax) * world + size.width / 2).toFloat()
                        fun sy(y: Double) = ((y - cy) * world + size.height / 2).toFloat()
                        if (gpuMorph && useGpu) {
                            val g = gpu?.takeIf { it.blobs === b } ?: return
                            // (the set being sharpened from, at the same moment among its own frames)
                            val old = sharpening?.takeIf { detail.value < 1f }
                            val om = old?.let { o -> if (!current) Triple(o.blobs.now, o.blobs.now, 0f) else momentAt(times, pos)?.let { framesAround(o.blobs.times, it) } }
                            drawIntoCanvas {
                                g.draw(it.nativeCanvas, from, to, t, blobGrow.value, ramp,
                                    android.graphics.RectF(sx(ar.left), sy(ar.top), sx(ar.right), sy(ar.bottom)), android.graphics.RectF(0f, 0f, size.width, size.height),
                                    old = if (om != null) old else null, oa = om?.first ?: 0, oto = om?.second ?: 0, ot = om?.third ?: 0f, detail = detail.value,
                                    oldDst = old?.blobs?.area?.let { oa -> android.graphics.RectF(sx(oa.left), sy(oa.top), sx(oa.right), sy(oa.bottom)) })
                            }
                            return
                        }
                        // on the processor: only the cells on screen (a little past, in steps of 16, so small moves of the
                        // map don't ask again), drawn once the Morpher has them
                        if (current) {
                            val v = viewArea(ax, cy, zoom, size.width, size.height, tileDp)
                            fun col(x: Double) = (x - ar.left) / (ar.right - ar.left) * b.cols
                            fun row(y: Double) = (y - ar.top) / (ar.bottom - ar.top) * b.rows
                            val c0 = (floor(col(v.left) / 16).toInt() * 16 - 16).coerceIn(0, b.cols); val c1 = (kotlin.math.ceil(col(v.right) / 16).toInt() * 16 + 16).coerceIn(0, b.cols)
                            val r0 = (floor(row(v.top) / 16).toInt() * 16 - 16).coerceIn(0, b.rows); val r1 = (kotlin.math.ceil(row(v.bottom) / 16).toInt() * 16 + 16).coerceIn(0, b.rows)
                            wanted.value = BlobMoment(b, ramp, from, to, (t * MORPH_STEPS).roundToInt(), (blobGrow.value * GROW_STEPS).roundToInt(), c0, r0, c1, r1)
                        }
                        val (mo, bmp) = morphed?.takeIf { it.first.set.snow == snow } ?: return
                        val ma = mo.set.area
                        val cw = (ma.right - ma.left) / mo.set.cols; val ch = (ma.bottom - ma.top) / mo.set.rows
                        if (mo.c1 > mo.c0 && mo.r1 > mo.r0) drawIntoCanvas {
                            it.nativeCanvas.drawBitmap(bmp, android.graphics.Rect(mo.c0, mo.r0, mo.c1, mo.r1),
                                android.graphics.RectF(sx(ma.left + mo.c0 * cw), sy(ma.top + mo.r0 * ch), sx(ma.left + mo.c1 * cw), sy(ma.top + mo.r1 * ch)), blobPaint)
                        }
                        return
                    }
                    // Original: the sources' own pictures (only the rain, or snow, kept), one frame at a time (the nearest),
                    // cut from one to the next as they are; at rest, now
                    val src = (if (current) originals else null) ?: originalFrames(rain, usTimes, snow)
                    val frames = src.first; val no = frames.size; if (no == 0) return
                    val k = if (current) (pos + 0.5f).toInt().coerceIn(0, no - 1) else src.second.coerceIn(0, no - 1)
                    val zr = frames[k].z(zi)
                    // a tile not here yet holds the frame before's, rather than a hole
                    tileLayer(tiles, scope, cx, cy, zoom, zr, tileDp, 0.85f, held = frames[maxOf(k - 1, 0)].url, covers = frames[k].covers, url = frames[k].url)
                }
                else -> {
                    if (count == 0) return
                    // the moment showing: numbers and colours mixed between the hours, so scrubbing glides instead of
                    // jumping; at rest, now
                    val moments = listOf((if (current) pos else nowAt.toFloat()) to 1f)
                    // (pressure's wash carries its own strength, fading out about normal; temperature's is part see-through)
                    val washAlpha = if (l == RadarLayer.PRESSURE) 1f else 0.4f
                    val gf = gridFade.value
                    // the grid before fading out under the new one, each moment's wash added in with its share (a
                    // layer fading out: its own grid alone)
                    val old = oldGrid?.takeIf { l == layer && gf < 1f }
                    val grids = listOfNotNull(old?.let { it to 1f - gf }, grids[l]?.let { it to if (old != null) gf else 1f })
                    if (l in WASHED) grids.forEach { (g, a) -> moments.forEach { (p, w) -> momentAt(times, p)?.let { forecastAt(g, it, l) }?.let { (m, t) ->
                        forecastLayer(g, l, m, t, cx, cy, zoom, tileDp, vm.units, text, ui.font, a * w * washAlpha, marks = false)
                    } } }
                    // the numbers (or arrows) on top, each as strong as its share
                    grids.forEach { (g, a) -> moments.forEach { (p, w) -> momentAt(times, p)?.let { forecastAt(g, it, l) }?.let { (m) ->
                        forecastLayer(g, l, m, null, cx, cy, zoom, tileDp, vm.units, text, ui.font, a * w, arrows = still, wash = false, ink = windInk(dark))
                    } } }
                }
            }
        }

    // TalkBack's description of the map: the moment showing and the warnings in view, worked out here (derived) so a pan or
    // scrub updates it; only with touch exploration on, as a scrub step then recomposes the page
        val talkBack = remember { (ctx.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)?.isTouchExplorationEnabled == true }
        val spokenMoment by remember(nowAt, zone, h24) { derivedStateOf { momentLine(focusTimes.value, pos, nowAt, zone, h24) } }
        val spokenWarnings by remember(tileDp) { derivedStateOf { warningsInView() } }
        val moment = if (talkBack) spokenMoment else ""
        val inView = if (talkBack) spokenWarnings else emptyList()

    // the map, with the gestures
        Canvas(
            Modifier.fillMaxSize().clipToBounds()
                // a picture to TalkBack: what it shows (the time is read from the controls below)
                .semantics {
                    // (with the moment showing, and the warnings in view, each one an action that opens it as a tap does)
                    contentDescription = str(R.string.x_map, if (layer == RadarLayer.RAIN && !vm.settings.radarSource.snowApart) str(R.string.precipitation) else layer.label) + (place?.let { str(R.string.around_x_2, it.name) } ?: "") + str(R.string.pinch_to_zoom_drag_to_move) +
                        (if (moment.isNotEmpty()) str(R.string.showing_x, moment) else "") + (if (inView.isNotEmpty()) plural(R.plurals.storm_warnings_in_view, inView.size) else "")
                    // (TalkBack: the same moves as the fingers make)
                    fun move(dx: Double, dy: Double): Boolean { glide[0]?.cancel(); val world = tileDp * 2.0.pow(zoom.toDouble()); cx = (cx + dx * viewPx.width / world).mod(1.0); cy = (cy + dy * viewPx.height / world).coerceIn(0.0, 1.0); return true }
                    customActions = listOf(
                        CustomAccessibilityAction(str(R.string.zoom_in)) { glide[0]?.cancel(); zoom = (zoom + 1).coerceAtMost(MAX_ZOOM); true },
                        CustomAccessibilityAction(str(R.string.zoom_out)) { glide[0]?.cancel(); zoom = (zoom - 1).coerceAtLeast(MIN_ZOOM); true },
                        CustomAccessibilityAction(str(R.string.move_north)) { move(0.0, -0.4) }, CustomAccessibilityAction(str(R.string.move_south)) { move(0.0, 0.4) },
                        CustomAccessibilityAction(str(R.string.move_west)) { move(-0.4, 0.0) }, CustomAccessibilityAction(str(R.string.move_east)) { move(0.4, 0.0) },
                    ) + inView.map { w ->
                        // (two of a kind told apart by where they are: the first of the places NWS lists)
                        val name = warningTypeName(w.event)
                        val label = if (inView.count { it.event == w.event } > 1 && w.area.isNotBlank()) str(R.string.x_comma_y, name, w.area.substringBefore(';').trim()) else name
                        CustomAccessibilityAction(label) { openWarning(w); true }
                    }
                }
                // (keyed on the tile size: a Display size change, the activity kept, left pinches and taps on the old one)
                .pointerInput(tileDp) {
                    detectTransformGestures { centroid, pan, z, _ ->
                        glide[0]?.cancel() // (the fingers take over from a double-tap's glide: both moved the map, and it jumped)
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
                .pointerInput(tileDp) {
                    detectTapGestures(
                        // zoomed about the tap, gliding there (the point under the finger stays put, as a pinch keeps it)
                        onDoubleTap = { o ->
                            val world0 = tileDp * 2.0.pow(zoom.toDouble())
                            val fx = cx + (o.x - size.width / 2) / world0; val fy = cy + (o.y - size.height / 2) / world0
                            val from = zoom; val to = (zoom + 1).coerceAtMost(MAX_ZOOM)
                            glide[0]?.cancel()
                            glide[0] = scope.launch {
                                androidx.compose.animation.core.animate(from, to, animationSpec = Motion.spatial()) { z, _ ->
                                    val nw = tileDp * 2.0.pow(z.toDouble())
                                    cx = (fx - (o.x - size.width / 2) / nw).mod(1.0); cy = (fy - (o.y - size.height / 2) / nw).coerceIn(0.0, 1.0); zoom = z
                                }
                            }
                        },
                        // a warning tapped: what it says
                        onTap = { o ->
                            if (!warningsShowing()) return@detectTapGestures
                            val world = tileDp * 2.0.pow(zoom.toDouble())
                            warningAt(warningsNow, System.currentTimeMillis() / 1000, cx + (o.x - size.width / 2) / world, cy + (o.y - size.height / 2) / world)?.let(::openWarning)
                        },
                    )
                },
        ) {
            basemap?.let { with(mapPicture) { drawMap(it, cx, cy, zoom, tileDp, dark, scope) } }
            // shaded where the source has no radar (Coverage.kt)
            // (NEXRAD's reach up to now, fading into HRRR's whole box over the step into the hours ahead)
            if (layer.radar) { tiles.version; drawCoverage(tiles, scope, reach, cx, cy, zoom, tileDp, noaa, dark, ahead = if (usTimes != null) pos - nowAt else 0f) }
        }
        // the layer going (while layers crossfade) and the layer showing, each in a layer of its own over the map
        if (fromLayer != layer && fadeIn() < 1f) Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = 1f - fadeIn() }) {
            tiles.version; drawLayer(fromLayer)
        }
        // Smooth on the graphics chip: worked out at half the screen's resolution and scaled up as it's put on screen, a
        // quarter of the pixels each frame as it's panned or scrubbed (its fields are coarser than the screen anyway: a
        // cell is two or three pixels), so it runs cooler (the user's ask, 2026-12-05); everything else at full
        val half = layer.radar && smooth && gpuMorph && useGpu
        if (half) Canvas(Modifier.halfResolution { fadeIn() }.fillMaxSize()) {
            // panned or zoomed with the moment the same: the overlay drawn once over a little more than the view, kept on
            // the chip as a picture (overlay), and only slid and scaled each frame, not worked out again pixel by pixel
            // (the user's ask, 2026-12-05: cooler while panning); drawn afresh as soon as what it shows changes
            val shows = listOf(layer, blobs, gpu, sharpening, detail.value, blobGrow.value, momentAt(times, pos), palette)
            val world = tileDp * 2.0.pow(zoom.toDouble()) * 0.5
            val kept = overlayAt
            if (shows != kept.shows) {
                // (what it shows is changing, scrubbed or arriving: drawn as it is, kept once it holds still)
                kept.shows = shows; kept.drawn = false
                drawLayer(layer, res = 0.5f)
                return@Canvas
            }
            if (!kept.drawn || !kept.serves(cx, cy, zoom, size.width, size.height, world)) {
                val w = (size.width * OVERLAY_MARGIN).toInt().coerceAtLeast(1); val h = (size.height * OVERLAY_MARGIN).toInt().coerceAtLeast(1)
                overlay.record(androidx.compose.ui.unit.IntSize(w, h)) { drawLayer(layer, res = 0.5f) }
                kept.drawn = true; kept.cx = cx; kept.cy = cy; kept.zoom = zoom; kept.w = w; kept.h = h; kept.world = world
            }
            // where its middle (the camera it was drawn at) is now, and how much larger
            val s = (world / kept.world).toFloat()
            val mx = ((kept.cx - cx) * world + size.width / 2).toFloat(); val my = ((kept.cy - cy) * world + size.height / 2).toFloat()
            withTransform({ translate(mx - s * kept.w / 2, my - s * kept.h / 2); scale(s, s, Offset.Zero) }) { drawLayer(overlay) }
        } else Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = fadeIn() }) {
            tiles.version; drawLayer(layer)
        }
        // the wind's streaks, on a canvas of their own: only they are redrawn each frame, not the map
        if (layer == RadarLayer.WIND && !still) Canvas(Modifier.fillMaxSize().clipToBounds().graphicsLayer { alpha = fadeIn() }) {
            flowTick
            with(flow) { draw(cx, cy, tileDp * 2.0.pow(zoom.toDouble()), windInk(dark)) }
        }
        // the map's names on top, so they stay readable, and the place's dot
        Canvas(Modifier.fillMaxSize().clipToBounds()) {
            // NWS's warnings over the rain, under the names
            if (warningsShowing()) drawWarnings(warnings, System.currentTimeMillis() / 1000, cx, cy, zoom, tileDp)
            basemap?.let { drawMapLabels(it, cx, cy, zoom, tileDp, dark, clearTop = 64.dp.toPx(), typeface = typeface, scale = ui.fontScale) }
            place?.let { p ->
                val world = tileDp * 2.0.pow(zoom.toDouble())
                val o = Offset((wrapDx(worldX(p.lon) - cx) * world + this.size.width / 2).toFloat(), ((worldY(p.lat) - cy) * world + this.size.height / 2).toFloat())
                drawCircle(Color.White, 9.dp.toPx(), o)
                drawCircle(ui.mainAction, 6.dp.toPx(), o)
            }
        }

        // the credits, along the top of the map: out of the way of the controls and the key at the bottom
        val credit = str(R.string.map_natural_earth) + when (layer) {
            RadarLayer.RAIN, RadarLayer.SNOW -> if (noaa) str(R.string.radar_noaa_nexrad_and_hrrr_iowa) else if (radarStyle == RadarStyle.ORIGINAL) str(R.string.radar_rainviewer) else str(R.string.radar_rainviewer_forecast_open_meteo_com)
            else -> str(R.string.forecast_noaa_gfs)
        }
        // (on a backing of its own: faint text straight on the map was hard to read over land and rain)
        Txt(credit, 10f, ui.cs.onSurfaceVariant, ui.regular,
            Modifier.align(Alignment.TopStart).padding(start = 8.dp, end = 52.dp, top = 6.dp)
                .background(ui.cs.surfaceContainerHigh.copy(alpha = 0.8f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 3.dp), maxLines = 2, scaled = false)
        // how much of RainViewer's per-minute limit is in use (the radar waits rather than going over), in the corner
        // (placed by a box of its own: the ring's disc stays a true circle)
        if (vm.settings.usageRings) Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 4.dp)) { com.jlees.miweather.ui.UsageRing(
            vm, { if (layer.forecast) com.jlees.miweather.weather.ApiUses.noaaGfs() else if (noaa) com.jlees.miweather.weather.ApiUses.iowaState() else com.jlees.miweather.weather.ApiUses.rainViewer() },
            Modifier.shadow6().background(ui.cs.surfaceContainerHigh, CircleShape).padding(3.dp),
            ring = 30.dp, text = 9f,
            // the radar's: which source this is, its use, and the other one a tap away (Settings › Radar › Source, here too)
            onTap = if (!layer.radar) null else { u ->
                vm.ask = com.jlees.miweather.Ask(str(R.string.radar_source), "${u.meaning}\n\n${u.about}", below = { close -> SourceChoice(vm, close) })
            },
        ) }

        // ---- the controls, above the navigation bar: the credit and the way back to the place, the layers, then the Pill.
        // While the radar slides, they hold still (only the Pill moves, to meet the home bar's Pill), fading as it morphs.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .onGloballyPositioned { controlsTop = it.positionInParent().y }
                .graphicsLayer { if (morphFrom != null && back.vertical) translationY = -back.offset() }
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp).widthIn(max = PILL_MAX_WIDTH.dp),
        ) {
            Column(Modifier.graphicsLayer { alpha = (1f - m * 2f).coerceIn(0f, 1f) }) {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
                    // (the key takes what the Style and back-to-the-place buttons leave, a gap short of them)
                    Column(Modifier.weight(1f).padding(start = 6.dp, end = 12.dp)) {
                        // the key: what the colours mean, whatever the pack (or RainViewer's own scale, in Original); the
                        // wind has no colours, so no key
                        val key = when (layer) {
                            RadarLayer.RAIN, RadarLayer.SNOW -> {
                                val snow = layer == RadarLayer.SNOW
                                // Original: the picture's own scale (NEXRAD's, or ahead HRRR's, with NOAA in the lower 48; else RainViewer's)
                                val ramp = when {
                                    radarStyle != RadarStyle.ORIGINAL -> if (snow) palette.snow else palette.rain
                                    usTimes != null && ahead -> hrrrRamp(snow)
                                    usTimes != null && !snow -> n0qRamp()
                                    else -> originalRamp(snow)
                                }
                                ramp to (str(R.string.light_end) to str(R.string.heavy_end))
                            }
                            RadarLayer.TEMPERATURE -> palette.temp to (vm.units.t(TEMP_LOW) to vm.units.t(TEMP_HIGH))
                            RadarLayer.PRESSURE -> PRESSURE_RAMP to (str(R.string.low_2) + vm.units.press(PRESSURE_LOW) to str(R.string.high_3) + vm.units.press(PRESSURE_HIGH))
                            RadarLayer.WIND -> null
                        }
                        // (tapped: the Colors pack where the key shows it, and on the rain and snow the warnings switch,
                        // chosen right here, the same settings as Settings › Radar)
                        val packed = layer == RadarLayer.TEMPERATURE || (layer.radar && radarStyle != RadarStyle.ORIGINAL)
                        key?.let { (ramp, ends) ->
                            // (its tap said for what it opens: the colors, or on the rain and snow the radar's menu: the
                            // colors where the key shows the pack, the warnings and the source, so switching source isn't
                            // only the usage ring's; Original's the same menu, without the colors it doesn't use)
                            val tapLabel = if (!layer.radar) str(R.string.change_the_radar_s_colors) else str(R.string.change_the_radar_s_colors_warnings_source)
                            ColorKey(ramp, ends.first, ends.second, tapLabel, onTap = if (!packed && !layer.radar) null else { {
                                val title = if (!layer.radar) str(R.string.radar_colors) else str(R.string.radar)
                                val what = if (!layer.radar) str(R.string.how_the_radar_colors_rain_snow).replaceFirstChar { it.uppercase() } + str(R.string.the_same_as_settings_radar)
                                    else if (packed) str(R.string.radar_menu_about) else str(R.string.radar_menu_about_original)
                                vm.ask = com.jlees.miweather.Ask(title, what, below = { close ->
                                    Column {
                                        if (packed) com.jlees.miweather.ui.settings.RadarColorsItem(vm)
                                        if (layer.radar) {
                                            com.jlees.miweather.ui.settings.RadarWarningsItem(vm)
                                            Spacer(Modifier.height(12.dp))
                                            SourceChoice(vm, close)
                                        }
                                    }
                                })
                            } })
                        }
                    }
                    // the radar's Style, right here as well as in Settings › Radar: a tap switches between Original and Smooth
                    if (layer.radar) {
                        val haptics = LocalHaptics.current
                        val next = RadarStyle.entries[(radarStyle.ordinal + 1) % RadarStyle.entries.size]
                        Row(
                            Modifier.padding(end = 8.dp).height(48.dp).shadow6().background(ui.cs.surfaceContainerHigh, CircleShape)
                                .semantics { contentDescription = str(R.string.radar_style_x, radarStyle.label) }
                                .clickable(onClickLabel = str(R.string.change_to_x, next.label)) { haptics?.tick(); vm.updateSettings { copy(radarStyle = next) } }
                                .padding(start = 14.dp, end = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Sym("auto_awesome", 20f, ui.cs.onSurface)
                            Txt(radarStyle.label, 14f, ui.cs.onSurface, ui.semibold, Modifier.padding(start = 6.dp), maxLines = 1, pan = false)
                        }
                    }
                    // back to the place: a tap keeps the zoom you're at, holding it goes back to the radar's usual zoom too
                    if (place != null) {
                        val haptics = LocalHaptics.current
                        Box(
                            Modifier.size(48.dp).shadow6().clip(CircleShape).background(ui.cs.surfaceContainerHigh)
                                .semantics { contentDescription = str(R.string.back_to_x, place.name) }
                                .combinedClickable(
                                    onClickLabel = str(R.string.back_to_x, place.name), onLongClickLabel = str(R.string.back_to_x_at_the_usual, place.name),
                                    onLongClick = { haptics?.tick(); centreOn(place, PLACE_ZOOM) },
                                ) { centreOn(place, zoom) },
                            contentAlignment = Alignment.Center,
                        ) { Sym("my_location", 22f, ui.cs.onSurface) }
                    }
                }
                // the layers, just above the Pill: each an icon with its name under it
                Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    // (rain and snow, then NOAA GFS's: wind, temperature, pressure)
                    // (what the source can tell: Rain and Snow from one that tells them apart, one Precipitation layer from one
                    // that can't, NOAA's; RadarSource.snowApart)
                    val apart = vm.settings.radarSource.snowApart
                    LayerChoice(
                        RadarLayer.entries.filter { apart || it != RadarLayer.SNOW }
                            .map { Triple(it, if (it == RadarLayer.RAIN && !apart) str(R.string.precipitation) else it.label, it.icon) },
                        layer,
                    ) { layer = it }
                }
            }
            // its Pill, swiped down, sends the radar back down where it came from, with the finger (as every sheet's Pill)
            Box(
                Modifier.fillMaxWidth()
                    .onGloballyPositioned { if (back == null || back.width() > 0f) pillRest = Rect(it.positionInWindow(), it.size.toSize()) }
                    .morphToward(if (pillRest != null) morphFrom else null, pillRest, m)
                    .downSwipe(
                        enabled = back?.vertical == true, // (not off while it slides: its own drag slides it, and taking it away mid-drag ended the drag)
                        onMove = { dy -> back?.let { b -> if (b.width() > 0f) b.close.drag((dy * density / b.width()).coerceIn(0f, 1f)) } },
                        onRelease = { dy, v ->
                            back?.let { b ->
                                val h = b.width().coerceAtLeast(1f)
                                // the Pill sits near the bottom, with little room under it: a short pull (48dp) or a flick
                                // sends it down; a flick back up keeps it, whatever the pull (swipeFinishes), and sends it
                                // down never with a speed back up
                                val finish = swipeFinishes(dy * density / h, RADAR_CLOSE_DP * density / h, v * 1000f * density, RADAR_FLICK_DP_PER_S * density, minProgress = RADAR_CLOSE_MIN_DP * density / h)
                                val speed = v * 1000f * density / h
                                b.close.release(finish, if (finish) speed.coerceAtLeast(0f) else speed)
                            }
                        },
                    )
                    .graphicsLayer {
                        // fully round while it morphs, its shadow easing to the home bar Pill's
                        val pillRadius = 35.dp.toPx()
                        shape = RoundedCornerShape(if (m > 0f) size.height / 2 else minOf(pillRadius, size.height / 2))
                        shadowElevation = androidx.compose.ui.util.lerp(10f, 6f, m).dp.toPx(); clip = true
                        // the frames before its own place is known: hidden, never drawn unmorphed
                        alpha = if (morphFrom != null && pillRest == null && m > 0f) 0f else 1f
                    }
                    .background(androidx.compose.ui.graphics.lerp(ui.pillBar, ui.cs.surfaceContainerHigh, m))
                    // (70dp, taller only when a message and its button need it, at large text: never cut off; the morph
                    // goes from the size it's measured at)
                    .heightIn(min = 70.dp),
                contentAlignment = Alignment.Center,
            ) {
                val haptics = LocalHaptics.current
                /**
                 * The finger at [v] (frames along the timeline): the moment there, now holding the thumb a moment as it
                 * passes into what's ahead (a tick as it catches, or as a quick drag goes across it without stopping).
                 */
                fun scrubTo(v: Float) {
                    val was = atLatest; val before = pos
                    pos = snapToNow(v.coerceIn(0f, (count - 1).toFloat()), nowAt, count)
                    atLatest = kotlin.math.abs(pos - nowAt) < 1e-3f
                    if ((atLatest && !was) || (!atLatest && before >= 0f && (before < nowAt) != (pos < nowAt))) haptics?.tick()
                }
                // the whole Pill is the scrubber: a tap or a sideways drag anywhere on it is that moment (swiping it down
                // still closes the radar: only sideways drags are taken here)
                // (not while the Pill says the map's outside NOAA's reach: there's nothing to scrub, and its button's there)
                val quiet = layer.radar && outsideUs
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 70.dp)
                        .pointerInput(count, nowAt, quiet) {
                            if (count < 2 || quiet) return@pointerInput
                            // the track's ends, as the slider has them (its thumb's half width in from the row's padding)
                            val inset = 24.dp.toPx() + 10.dp.toPx()
                            fun at(x: Float) = scrubPosition(((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f), nowAt, count)
                            detectHorizontalDragGestures(onDragStart = { scrubTo(at(it.x)) }) { change, _ -> change.consume(); scrubTo(at(change.position.x)) }
                        }
                        .pointerInput(count, nowAt, quiet) {
                            if (count < 2 || quiet) return@pointerInput
                            val inset = 24.dp.toPx() + 10.dp.toPx()
                            detectTapGestures { o -> scrubTo(scrubPosition(((o.x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f), nowAt, count)) }
                        }
                        .padding(horizontal = 24.dp).graphicsLayer { alpha = (1f - m * 2f).coerceIn(0f, 1f) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // (its own scope: the time, the loading bar and the slider follow every scrub step and every picture
                        // read; read here, only they redo, not the whole page with its controls)
                    com.jlees.miweather.ui.common.OwnScope { Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        val radarFailed = layer.radar && failed && times.isEmpty()
                        val outside = layer.radar && times.isNotEmpty() && outsideUs
                        val gridDown = layer.forecast && gridFailed && grids[layer] == null
                        // (Smooth scrubbed onto a moment it hasn't read yet: the map's empty because it's loading, not dry)
                        val unread = smooth && !atLatest && momentAt(times, pos)?.let { t -> blobs?.takeIf { it.snow == (layer == RadarLayer.SNOW) }?.let { framesAround(it.times, t) } } == null
                        val line = when {
                            // (and that it's trying again, quietly every 30 seconds; a tap tries at once)
                            radarFailed -> str(R.string.x_trying_again, if (noaa) com.jlees.miweather.weather.Http.failure("mesonet.agron.iastate.edu", str(R.string.iowa_state)) else com.jlees.miweather.weather.Http.failure("api.rainviewer.com", str(R.string.rainviewer)))
                            layer.radar && times.isEmpty() -> str(R.string.loading_radar)
                            outside -> str(R.string.noaa_s_radar_covers_the_lower)
                            gridDown -> com.jlees.miweather.weather.Http.failure(com.jlees.miweather.weather.Gfs.HOST, "NOAA")
                            else -> momentLine(times, pos, nowAt, zone, h24, loading = layer.radar && unread, offline = layer.radar && offline)
                        }
                        // a message's next step, beside it: the other source (outside NOAA's reach, or the source out of
                        // reach), or the forecast asked again
                        val other = com.jlees.miweather.data.RadarSource.entries.first { it != vm.settings.radarSource }
                        val action: Pair<String, () -> Unit>? = when {
                            // (NOAA offered only where it covers the view: elsewhere, just the line's tap to try again)
                            outside || (radarFailed && (noaa || meetsUs(viewArea(cx, cy, zoom, viewPx.width.toFloat(), viewPx.height.toFloat(), tileDp)))) ->
                                str(R.string.use_x, other.label) to { vm.updateSettings { copy(radarSource = other) } }
                            gridDown -> str(R.string.try_again) to { gridAttempt++ }
                            else -> null
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // the time takes the row; the loading bar (or spinner) pinned at its end, still however the time's width changes
                            // (just a message, with nothing to play: in the middle of the Pill)
                            Txt(line, 14f, ui.cs.onSurface, ui.semibold,
                                Modifier.weight(1f).then(if (radarFailed) Modifier.clickable(onClickLabel = str(R.string.try_again)) { attempt++ } else Modifier),
                                // (a message is shown whole, however large the text: the Pill grows to hold it)
                                maxLines = if (radarFailed || action != null) Int.MAX_VALUE else 1,
                                align = if (count > 0) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.Center)
                            // still loading tiles or the forecast: a small spinner beside the time, nothing over the map
                            // Smooth making its rain ready: which stage, and how far through; anything else loading: a spinner
                            val stage = loadStage
                            if (smooth && building && stage != null) LoadBar(stage, loadPart, Modifier.padding(start = 8.dp, end = 4.dp))
                            else if (tiles.pending > 0 || (layer.forecast && gridLoading) || building) androidx.compose.material3.CircularProgressIndicator(Modifier.padding(start = 8.dp, end = 4.dp).size(14.dp), strokeWidth = 2.dp)
                        }
                        // a message's next step under it, where the slider would be (beside it, at large text it was cut off)
                        action?.let { (label, act) ->
                            androidx.compose.material3.TextButton(onClick = act, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)) { Txt(label, 14f, ui.cs.primary, ui.bold) }
                        }
                        // the slider glides through the frames, the blobs (or pictures) between them following the finger
                        if (count > 1 && action == null) Box {
                            Slider(
                                // (the past over its first half, what's ahead over its second: now in the middle in every style)
                                value = scrubFraction(pos.coerceIn(0f, (count - 1).toFloat()), nowAt, count),
                                onValueChange = { v -> scrubTo(scrubPosition(v, nowAt, count)) },
                                // (TalkBack reads the moment, "4:35 PM · Forecast", not a percentage)
                                valueRange = 0f..1f, modifier = Modifier.height(28.dp).semantics { stateDescription = line },
                            )
                            // now: a mark under the track (where the radar ends and the forecast begins; on the wind, the
                            // wind as it is), the thumb catching on it
                            if (nowAt in 1 until count - 1) {
                                val mark = ui.cs.onSurfaceVariant
                                Canvas(Modifier.matchParentSize()) {
                                    val x = size.width * scrubFraction(nowAt.toFloat(), nowAt, count)
                                    drawRoundRect(mark, Offset(x - 1.dp.toPx(), size.height - 5.dp.toPx()), androidx.compose.ui.geometry.Size(2.dp.toPx(), 5.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()))
                                }
                            }
                        }
                    } }
                }
                // the home bar's buttons, fading in as the Pill becomes the home bar's
                if (m > 0.5f) Box(Modifier.wrapContentSize(unbounded = true).graphicsLayer { alpha = (m - 0.5f) * 2f }) { back?.morphContent?.invoke() }
            }
        }
    }
}

/**
 * The rain's loading bar: a segment for each stage ([LoadStage]: a quick look at every frame, the frames around now in
 * detail, then the rest), the ones done full, the one under way filling as its frames are read ([part]).
 */
@Composable
private fun LoadBar(stage: LoadStage, part: Float, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    // (each stage's own: shared, the next segment started full from the last one's and emptied)
    val fill = key(stage) { androidx.compose.animation.core.animateFloatAsState(part, Motion.enter(200), label = "load").value }
    val pct = (part * 100).roundToInt()
    Row(
        modifier.semantics { contentDescription = str(R.string.loading_the_radar_x_x, stage.label, pct) },
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        LoadStage.entries.forEach { s ->
            val f = when { s.ordinal < stage.ordinal -> 1f; s == stage -> fill; else -> 0f }
            Box(Modifier.width(16.dp).height(5.dp).clip(CircleShape).background(ui.cs.onSurfaceVariant.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(f.coerceIn(0f, 1f)).background(ui.cs.primary, CircleShape))
            }
        }
    }
}

/**
 * A colour key: [ramp] from its first stop to its end as a bar, what its ends mean under it, on a small card of its own
 * (over the map's numbers it must stay readable).
 */
@Composable
private fun ColorKey(ramp: Ramp, low: String, high: String, tapLabel: String = str(R.string.change_the_radar_s_colors), onTap: (() -> Unit)? = null) {
    val ui = LocalUi.current
    val text = ui.cs.onSurfaceVariant
    val colors = remember(ramp) { List(9) { Color(ramp.at(ramp.stops[0] + (1 - ramp.stops[0]) * it / 8f)) } }
    Row(
        Modifier.padding(bottom = 6.dp).fillMaxWidth().shadow6(RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp)).background(ui.cs.surfaceContainerHigh)
            .then(if (onTap != null) Modifier.clickable(onClickLabel = tapLabel, onClick = onTap) else Modifier)
            .padding(horizontal = 10.dp, vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = str(R.string.color_key_x_to_x, low, high) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Brush.horizontalGradient(colors)))
            Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                Txt(low, 11f, text, ui.semibold, maxLines = 1, scaled = false, pan = false)
                Spacer(Modifier.weight(1f))
                Txt(high, 11f, text, ui.semibold, maxLines = 1, scaled = false, pan = false)
            }
        }
        // (tappable: a chevron says so; it opened a menu with nothing showing it would)
        if (onTap != null) Sym("chevron_right", 18f, text, Modifier.padding(start = 4.dp))
    }
}

/** The overlay's picture is drawn over this much of the view each way (a little panning before it's drawn again). */
private const val OVERLAY_MARGIN = 1.6f

/** What the Smooth overlay's kept picture shows ([shows]) and where it was drawn: the camera ([cx], [cy], [zoom]), its size. */
internal class OverlayKept {
    var shows: List<Any?>? = null
    var drawn = false
    var cx = 0.0; var cy = 0.0; var zoom = 0f; var w = 0; var h = 0; var world = 1.0
    /** Whether the picture still serves a view at [x], [y], [z] ([vw] × [vh] px, [nowWorld] px a world unit): it covers it, not stretched past 15%. */
    fun serves(x: Double, y: Double, z: Float, vw: Float, vh: Float, nowWorld: Double): Boolean {
        val s = nowWorld / world
        if (s > 1.15 || s < 0.5) return false
        // the view's half size and the picture's, in world units, and the picture's middle from the view's
        val vx = vw / 2 / nowWorld; val vy = vh / 2 / nowWorld; val px = w / 2 / world; val py = h / 2 / world
        return kotlin.math.abs(x - cx) + vx <= px && kotlin.math.abs(y - cy) + vy <= py
    }
}

/**
 * What's in it drawn at half the resolution of the space it fills, into a layer of its own ([alpha] its strength), then
 * scaled up twice as it's put on screen: a quarter of the pixels to work out each time it's drawn.
 */
private fun Modifier.halfResolution(alpha: () -> Float) = this.then(Modifier.layout { m, c ->
    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed((c.maxWidth + 1) / 2, (c.maxHeight + 1) / 2))
    layout(c.maxWidth, c.maxHeight) {
        p.placeWithLayer(0, 0) {
            scaleX = 2f; scaleY = 2f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
            compositingStrategy = CompositingStrategy.Offscreen; this.alpha = alpha()
        }
    }
})

/** A floating control's shadow (mi.'s 6dp for round floating bars and buttons). */
private fun Modifier.shadow6(shape: androidx.compose.ui.graphics.Shape = CircleShape) = this.shadow(6.dp, shape)

/**
 * What the Pill says about the moment [pos] among [times]: the time it is there (gliding between frames as it plays or
 * is scrubbed, to 5 minutes or the hour), with its day when it isn't today; "Now" at now, and the radar's moments ahead
 * marked as the forecast.
 */
// ([loading]: the moment's frames not read yet, "Loading 5:00 PM…"; [offline]: the last refresh failed, older radar kept;
// the newest frame old: "Latest, 35 min ago" rather than "Now")
private fun momentLine(times: List<Long>, pos: Float, nowAt: Int, zone: java.time.ZoneId, h24: Boolean, loading: Boolean = false, offline: Boolean = false): String {
    if (times.isEmpty()) return ""
    val t = momentAt(times, pos) ?: return ""
    val now = System.currentTimeMillis() / 1000
    // the time the moment shows (roughly: to 5 minutes, and a quarter hour more than an hour ahead), with its day when
    // it isn't today; now and the forecast said so (to the minute, it flickered as it played, its end jumping)
    val latest = times[nowAt.coerceIn(0, times.lastIndex)]
    val shown = if (t - latest > 3600) t / 900 * 900 else t / 300 * 300
    val day = dateAt(shown, zone).let { d -> if (d == dateAt(now, zone)) "" else dayLabel(d, dateAt(now, zone)) + " " }
    val atNow = kotlin.math.abs(pos - nowAt) < 1e-3f
    val time = if (atNow) clock(latest, zone, h24) else day + clock(shown, zone, h24)
    if (loading) return str(R.string.loading_x, time)
    val line = when {
        atNow -> time + (staleMinutes(latest, now)?.let { if (it < 60) str(R.string.latest_x_min_ago, it) else str(R.string.latest_x_hr_ago, it / 60) } ?: str(R.string.now_2))
        pos < nowAt -> time
        else -> time + str(R.string.forecast_2)
    }
    return if (offline) line + str(R.string.offline_2) else line
}

/** How old the newest radar is, in minutes, when it's old enough not to be called now (over [STALE_MINUTES]); else null. */
internal fun staleMinutes(latest: Long, now: Long): Long? = ((now - latest) / 60).takeIf { it > STALE_MINUTES }
private const val STALE_MINUTES = 20

/** Warnings are as of now: scrubbed further back than this (seconds), they're hidden. */
private const val WARNINGS_PAST_S = 30 * 60

/** Every radar source, as Settings lists rows: the one in use checked, another a tap away (closing the box it's in, [close]). */
@Composable
private fun SourceChoice(vm: WeatherViewModel, close: () -> Unit) {
    val ui = LocalUi.current
    Column {
        val all = com.jlees.miweather.data.RadarSource.entries
        all.forEachIndexed { i, s ->
            val on = s == vm.settings.radarSource
            Box(Modifier.segment(i, all.size)) {
                com.jlees.miweather.ui.settings.Item(s.icon, s.label, s.detail, onClick = {
                    close()
                    if (!on) vm.updateSettings { copy(radarSource = s) }
                }, trailing = { if (on) Sym("check", 22f, ui.cs.primary) })
            }
        }
    }
}

/**
 * The radar's layers as connected buttons, each its icon with its name under it (an icon alone, as all but the chosen
 * one were, didn't say what Wind, Temperature or Pressure were); a long name shrinks to fit its button.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LayerChoice(options: List<Triple<RadarLayer, String, String>>, value: RadarLayer, onPick: (RadarLayer) -> Unit) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(androidx.compose.material3.ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, (v, label, icon) ->
            androidx.compose.material3.ToggleButton(
                checked = v == value, onCheckedChange = { onPick(v) },
                modifier = Modifier.weight(1f).semantics { role = androidx.compose.ui.semantics.Role.RadioButton },
                shapes = when (i) {
                    0 -> androidx.compose.material3.ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> androidx.compose.material3.ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> androidx.compose.material3.ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                // (the unchosen ones in the floating buttons' colour, over the map)
                colors = androidx.compose.material3.ToggleButtonDefaults.colors(containerColor = ui.cs.surfaceContainerHigh),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val ink = androidx.compose.material3.LocalContentColor.current
                    Sym(icon, 20f, ink)
                    // (sized in dp, not grown with the system's font size: a name in a fifth of the row has no room to grow
                    // into, and TalkBack reads each button's name)
                    val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale
                    androidx.compose.foundation.text.BasicText(
                        label, maxLines = 1,
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(color = ink),
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = (8f / fs).sp, maxFontSize = (11f / fs).sp),
                    )
                }
            }
        }
    }
}

/** The radar's Pill swiped down closes it past this much (dp): it sits near the bottom, with little room below it. */
const val RADAR_CLOSE_DP = 48f
/** …or flicked down at least this fast (dp a second), after [RADAR_CLOSE_MIN_DP] of travel. The walkthrough's practice radar closes the same way. */
const val RADAR_FLICK_DP_PER_S = 300f
const val RADAR_CLOSE_MIN_DP = 8f
