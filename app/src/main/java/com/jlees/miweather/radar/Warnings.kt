// The NWS's warnings on the radar (the US): each storm-based warning's outline (tornado, severe thunderstorm, flash
// flood and the like, as its forecaster drew it round the storm) over the rain, in the colours NWS draws them in; tapped,
// what it says (the user's ask, 2026-12-04). The whole country's are fetched in one request (weather/Sources.kt,
// Nws.mapWarnings: no place sent) when the radar opens or comes back over the lower 48, at most every 2 minutes.
// Warnings for whole forecast zones (winter storms, wind, fog) come without an outline and aren't drawn: a place's own
// alerts are on its page.
package com.jlees.miweather.radar

import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.sp
import com.jlees.miweather.R
import com.jlees.miweather.ui.common.str
import com.jlees.miweather.weather.MapWarning
import com.jlees.miweather.weather.Nws
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.pow

/** The warnings drawn on the radar, kept for the session: fetched again only when 2 minutes old. */
object MapWarnings {
    @Volatile var list: List<MapWarning> = emptyList(); private set
    private var at = 0L
    private val lock = Mutex()

    /** The warnings now (fetched if those kept are 2 minutes old; what was had, when they can't be). */
    suspend fun get(): List<MapWarning> = lock.withLock {
        if (System.currentTimeMillis() - at < 2 * 60_000L) return list
        withContext(Dispatchers.IO) { runCatching { Nws.mapWarnings() } }.onSuccess { list = it; at = System.currentTimeMillis() }
        list
    }
}

/** NWS's colour for a kind of warning (as its own maps draw them); others a neutral amber. */
fun warningColor(event: String): Int = when (event) {
    "Tornado Warning" -> 0xFFFF0000.toInt()
    "Severe Thunderstorm Warning" -> 0xFFFFA500.toInt()
    "Flash Flood Warning" -> 0xFF8B0000.toInt()
    "Flood Warning" -> 0xFF00FF00.toInt()
    "Flood Advisory" -> 0xFF00FF7F.toInt()
    "Snow Squall Warning" -> 0xFFC71585.toInt()
    "Extreme Wind Warning" -> 0xFFFF8C00.toInt()
    "Dust Storm Warning" -> 0xFFFFE4C4.toInt()
    "Special Marine Warning" -> 0xFFFFA500.toInt()
    "Special Weather Statement" -> 0xFFFFE4B5.toInt()
    else -> 0xFFFFC107.toInt()
}

/** A warning type's name as Warning Types lists it, in the app's language, without "Warning"; NWS's own event name stays the data. */
fun warningTypeName(event: String): String = when (event) {
    "Tornado Warning" -> str(R.string.warn_tornado)
    "Severe Thunderstorm Warning" -> str(R.string.warn_severe_thunderstorm)
    "Flash Flood Warning" -> str(R.string.warn_flash_flood)
    "Flood Warning" -> str(R.string.warn_flood)
    "Flood Advisory" -> str(R.string.warn_flood_advisory)
    "Snow Squall Warning" -> str(R.string.warn_snow_squall)
    "Extreme Wind Warning" -> str(R.string.warn_extreme_wind)
    "Dust Storm Warning" -> str(R.string.warn_dust_storm)
    "Special Marine Warning" -> str(R.string.warn_special_marine)
    "Special Weather Statement" -> str(R.string.warn_special_weather_statement)
    else -> event.removeSuffix(" Warning")
}

/** Whether [event] is a lesser notice (an advisory or a statement), drawn dashed so it's told from a warning without its colour. */
fun isAdvisory(event: String) = event.endsWith("Advisory") || event.endsWith("Statement")

// (made when first drawn: finding a warning needs none of them)
private val fill by lazy { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
private val edge by lazy { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeJoin = android.graphics.Paint.Join.ROUND } }
private val path by lazy { android.graphics.Path() }
private val labelFill by lazy { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true } }
private val labelHalo by lazy { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC000000.toInt(); textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true; style = android.graphics.Paint.Style.STROKE; strokeJoin = android.graphics.Paint.Join.ROUND } }

/**
 * [warnings] still in force at [now] (unix seconds) drawn for the view centred on [cx], [cy] (world, 0 … 1) at [zoom]:
 * each outline in its colour, lightly filled, edged dark so it reads over any rain; advisories and statements dashed,
 * and each outline big enough on screen named in its middle (so they're told apart without their colours).
 */
internal fun DrawScope.drawWarnings(warnings: List<MapWarning>, now: Long, cx: Double, cy: Double, zoom: Float, tileDp: Float) {
    if (warnings.isEmpty()) return
    val world = tileDp * 2.0.pow(zoom.toDouble())
    val w2 = size.width / 2; val h2 = size.height / 2
    val left = cx - w2 / world; val right = cx + w2 / world; val top = cy - h2 / world; val bottom = cy + h2 / world
    val dash = android.graphics.DashPathEffect(floatArrayOf(6f * density, 4f * density), 0f)
    labelFill.textSize = 11.sp.toPx(); labelHalo.textSize = labelFill.textSize; labelHalo.strokeWidth = 3f * density
    drawIntoCanvas { c ->
        val nc = c.nativeCanvas
        // the most serious drawn last, on top (sorted, and put in world units, once a list: Outlines)
        for (o in outlinesOf(warnings)) {
            if ((o.wn.expires ?: Long.MAX_VALUE) < now) continue
            path.rewind()
            var any = false
            o.rings.forEachIndexed { i, r ->
                // (the copy of each outline nearest the view: the map wraps round at the antimeridian)
                val shift = if (r.size >= 2) Math.round(cx - r[0]).toDouble() else 0.0
                val b = o.bounds[i]
                // (one off the screen isn't traced)
                if (b[1] + shift < left || b[0] + shift > right || b[3] < top || b[2] > bottom) return@forEachIndexed
                any = true
                for (k in 0 until r.size / 2) {
                    val x = ((r[2 * k] + shift - cx) * world + w2).toFloat(); val y = ((r[2 * k + 1] - cy) * world + h2).toFloat()
                    if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            if (!any) continue
            val color = warningColor(o.wn.event)
            fill.color = (color and 0xFFFFFF) or (0x2E shl 24); nc.drawPath(path, fill)
            edge.pathEffect = if (isAdvisory(o.wn.event)) dash else null
            edge.color = 0x80000000.toInt(); edge.strokeWidth = 3.5f * density; nc.drawPath(path, edge)
            edge.color = color; edge.strokeWidth = 2f * density; nc.drawPath(path, edge)
            edge.pathEffect = null
            // its name in the middle of its first ring's box, when that's wide and tall enough on screen to hold it
            val b = o.bounds.firstOrNull()?.takeIf { o.rings[0].size >= 2 } ?: continue
            val shift = Math.round(cx - o.rings[0][0]).toDouble()
            val bw = (b[1] - b[0]) * world; val bh = (b[3] - b[2]) * world
            if (bh < labelFill.textSize * 3) continue
            val name = o.label
            if (bw < labelFill.measureText(name) * 1.3f) continue
            val x = (((b[0] + b[1]) / 2 + shift - cx) * world + w2).toFloat(); val y = (((b[2] + b[3]) / 2 - cy) * world + h2).toFloat() + labelFill.textSize / 3
            nc.drawText(name, x, y, labelHalo); nc.drawText(name, x, y, labelFill)
        }
    }
}

/** A warning's outline in world units (0 … 1), each ring's x, y pairs, and each ring's bounds (left, right, top, bottom). */
private class Outline(val wn: MapWarning, val rings: List<DoubleArray>, val bounds: List<DoubleArray>) {
    /** Its name as drawn (looked up when first drawn, not each frame). */
    val label by lazy { warningTypeName(wn.event) }
}
private var outlinesFor: List<MapWarning>? = null
private var outlines: List<Outline> = emptyList()

/** [warnings], least serious first, in world units: worked out once a list (they were sorted and projected every frame). Main thread. */
private fun outlinesOf(warnings: List<MapWarning>): List<Outline> {
    if (warnings !== outlinesFor) {
        outlines = warnings.sortedBy { rank(it.event) }.map { wn ->
            val rings = wn.rings.map { r -> DoubleArray(r.size / 2 * 2) { if (it % 2 == 0) worldX(r[it]) else worldY(r[it]) } }
            Outline(wn, rings, rings.map { r ->
                var x0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
                for (k in 0 until r.size / 2) { x0 = minOf(x0, r[2 * k]); x1 = maxOf(x1, r[2 * k]); y0 = minOf(y0, r[2 * k + 1]); y1 = maxOf(y1, r[2 * k + 1]) }
                doubleArrayOf(x0, x1, y0, y1)
            })
        }
        outlinesFor = warnings
    }
    return outlines
}

/**
 * [warnings] still in force at [now] whose outline reaches into the view [left] … [right], [top] … [bottom] (world, 0 … 1),
 * the most serious first: what TalkBack is told is in view, and offered to open. Main thread.
 */
internal fun warningsIn(warnings: List<MapWarning>, now: Long, left: Double, right: Double, top: Double, bottom: Double): List<MapWarning> =
    outlinesOf(warnings).asReversed().filter { o ->
        (o.wn.expires ?: Long.MAX_VALUE) >= now && o.rings.indices.any { i ->
            val r = o.rings[i]; val b = o.bounds[i]
            val shift = if (r.size >= 2) Math.round((left + right) / 2 - r[0]).toDouble() else 0.0
            b[1] + shift >= left && b[0] + shift <= right && b[3] >= top && b[2] <= bottom
        }
    }.map { it.wn }

/** How serious a kind of warning is, for drawing order: tornadoes on top. */
private fun rank(event: String) = Nws.MAP_EVENTS.size - Nws.MAP_EVENTS.indexOf(event).let { if (it < 0) Nws.MAP_EVENTS.size else it }

/** How near a warning has to be to show with Settings › Radar › Warnings › Near Me (km). */
const val WARNINGS_NEAR_KM = 80.0

/**
 * The warnings the radar shows: the kinds not switched off ([hidden], NWS's event names), and with [near] (a spot's
 * latitude, longitude) only those reaching within [WARNINGS_NEAR_KM] of it: its outline's box, widened by that much.
 */
fun shownWarnings(warnings: List<MapWarning>, hidden: Set<String>, near: Pair<Double, Double>?): List<MapWarning> = warnings.filter { w ->
    if (w.event in hidden) return@filter false
    val (lat, lon) = near ?: return@filter true
    val dLat = WARNINGS_NEAR_KM / 111.0; val dLon = WARNINGS_NEAR_KM / (111.0 * kotlin.math.cos(Math.toRadians(lat)).coerceAtLeast(0.1))
    w.rings.any { r ->
        val lons = (0 until r.size / 2).map { r[2 * it] }; val lats = (0 until r.size / 2).map { r[2 * it + 1] }
        lons.isNotEmpty() && lat in (lats.min() - dLat)..(lats.max() + dLat) && lon in (lons.min() - dLon)..(lons.max() + dLon)
    }
}

/** The warning (still in force at [now]) whose outline holds the world point [wx], [wy], the most serious first; or null. */
fun warningAt(warnings: List<MapWarning>, now: Long, wx: Double, wy: Double): MapWarning? =
    warnings.filter { (it.expires ?: Long.MAX_VALUE) >= now }.sortedByDescending { rank(it.event) }.firstOrNull { wn ->
        // inside an odd number of rings' edges, counting crossings of a line out to the east
        var inside = false
        for (r in wn.rings) {
            val n = r.size / 2
            val shift = if (n > 0) Math.round(wx - worldX(r[0])).toDouble() else 0.0 // (the outline's copy nearest the point)
            for (k in 0 until n) {
                val j = (k + n - 1) % n
                val xk = worldX(r[2 * k]) + shift; val yk = worldY(r[2 * k + 1]); val xj = worldX(r[2 * j]) + shift; val yj = worldY(r[2 * j + 1])
                if ((yk > wy) != (yj > wy) && wx < (xj - xk) * (wy - yk) / (yj - yk) + xk) inside = !inside
            }
        }
        inside
    }
