// Rain arrival (the user's ask, 2026-12-06): when the rain the radar sees reaches the place, or stops there, from the frames
// the radar already works out ahead (the newest radar carried along where it's been heading, then NOAA's HRRR). On the
// home page ("Rain in about 25 minutes", Home Page › Rain Arrival) and in Rain Soon's notification. The radar is asked only
// when the place's own forecast already expects rain or snow within three hours (radarWorthAsking), so it costs nothing
// on a dry day; when it is, it reads what the home page's Radar card reads on opening, kept and shared with it.
package com.jlees.miweather.radar

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str
import com.jlees.miweather.ui.common.plural

import android.content.Context
import com.jlees.miweather.data.RadarSource
import com.jlees.miweather.data.Settings
import com.jlees.miweather.radar.smooth.Blobs
import com.jlees.miweather.radar.smooth.RainBlobs
import com.jlees.miweather.weather.Forecast
import com.jlees.miweather.weather.Place
import com.jlees.miweather.weather.Radar
import com.jlees.miweather.weather.clock
import com.jlees.miweather.weather.radarSnow
import com.jlees.miweather.weather.rainSoon
import com.jlees.miweather.weather.snowy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * What the radar says is coming: [raining] now or not; when it [starts] or [ends] (unix seconds) within two hours; [snow];
 * and how far ahead it looked ([reach], seconds: RainViewer's set and NOAA's without HRRR reach an hour, not two).
 */
data class RainArrival(val raining: Boolean, val starts: Long?, val ends: Long?, val snow: Boolean, val reach: Long = AHEAD_S)

/** A radar cell's strength (0 … 255) that's rain: about 16 dBZ, light rain (Palette's [strength] scale). */
private const val RAIN_AT = 60

/** How far ahead the radar's own timing is trusted (after that its "ahead" is a model's, and the forecast says it as well). */
private const val AHEAD_S = 2 * 3600L

/**
 * When rain reaches the world point [x], [y] (0 … 1 across, down) in [set], or stops there: the strongest of the cells
 * round it (so a shower's edge a cell away still counts), frame by frame from the newest radar on, up to two hours ahead.
 * Null when it's outside the set; dry ([RainArrival.raining] false, no [RainArrival.starts]) when nothing comes in that
 * time: the radar read the place, and saw no rain (Rain Soon then trusts it over the forecast).
 */
fun arrivalAt(set: RainBlobs, x: Double, y: Double, snow: Boolean = set.snow): RainArrival? {
    val a = set.area
    if (x < a.left || x > a.right || y < a.top || y > a.bottom || set.fields.isEmpty()) return null
    val col = ((x - a.left) / (a.right - a.left) * set.cols).toInt().coerceIn(0, set.cols - 1)
    val row = ((y - a.top) / (a.bottom - a.top) * set.rows).toInt().coerceIn(0, set.rows - 1)
    fun at(k: Int): Int {
        val f = set.fields[k]; var best = 0
        for (r in maxOf(0, row - 1)..minOf(set.rows - 1, row + 1)) for (c in maxOf(0, col - 1)..minOf(set.cols - 1, col + 1))
            best = maxOf(best, f[r * set.cols + c].toInt() and 0xFF)
        return best
    }
    val now = set.now.coerceIn(0, set.fields.lastIndex)
    val raining = at(now) >= RAIN_AT
    val t0 = set.times[now]
    val reach = (set.times.last() - t0).coerceIn(0, AHEAD_S)
    var starts: Long? = null
    for (k in now + 1 until set.fields.size) {
        if (set.times[k] > t0 + AHEAD_S) break
        val wet = at(k) >= RAIN_AT
        if (raining && !wet) return RainArrival(true, null, set.times[k], snow, reach)
        if (!raining && starts == null && wet) starts = set.times[k]
        else if (!raining && starts != null && !wet) return RainArrival(false, starts, set.times[k], snow, reach)
    }
    return RainArrival(raining, starts, null, snow, reach)
}

/**
 * What [a] says in words at [now] (unix seconds): "Rain in about 25 minutes, for about 40 minutes", "Snow around 3:40
 * PM", "Rain stopping in about 20 minutes", "Rain for two hours or more" (or an hour: as far as the radar looked); null when there's nothing to say (it's passed).
 */
fun arrivalWords(a: RainArrival, now: Long, zone: ZoneId, h24: Boolean): String? {
    val what = if (a.snow) str(R.string.snow) else str(R.string.rain)
    fun inAbout(t: Long): String {
        val m = ((t - now) / 60.0 / 5).let { kotlin.math.round(it) * 5 }.toInt()
        return when { m < 5 -> str(R.string.any_minute_now); m <= 60 -> plural(R.plurals.in_about_minutes, m); else -> str(R.string.around_x, clock(t, zone, h24)) }
    }
    fun lasting(s: Long, e: Long): String {
        val m = ((e - s) / 60.0 / 10).let { kotlin.math.round(it) * 10 }.toInt().coerceAtLeast(10)
        return when { m < 60 -> plural(R.plurals.for_about_minutes, m); m < 90 -> str(R.string.for_about_an_hour); else -> plural(R.plurals.for_about_hours, (m + 30) / 60) }
    }
    return when {
        a.raining && a.ends != null -> if (a.ends <= now) null else str(R.string.x_stopping_x, what, inAbout(a.ends))
        a.raining -> str(R.string.x_for_x_or_more, what, str(if (a.reach >= 2 * 3600 - 600) R.string.two_hours else R.string.an_hour))
        a.starts != null && a.starts + 600 < now -> null // (it should have come by now: an old reading)
        a.starts != null -> str(R.string.x_x_rain_starts, what, inAbout(a.starts)).let { said -> a.ends?.let { str(R.string.x_comma_y, said, lasting(a.starts, it)) } ?: said }
        else -> null
    }
}

/**
 * The radar's arrival for [p] (its forecast [f], the radar [settings], RainViewer's frame list [frames] when that's the
 * source): read as the home page's Radar card reads it (its quick look, kept and shared), or found among the sets kept.
 * Off the main thread. Null when the radar can't say (out of its reach, or nothing to read); dry when nothing's coming.
 */
suspend fun radarArrival(ctx: Context, p: Place, f: Forecast, settings: Settings, frames: Radar?): RainArrival? = withContext(Dispatchers.Default) {
    val noaa = settings.radarSource == RadarSource.NOAA
    val x = worldX(p.lon); val y = worldY(p.lat)
    if (noaa && !inUs(p.lon, p.lat)) return@withContext null
    // (snow when that's what's falling or coming: RainViewer keeps them apart; NOAA's is one layer of both)
    val snow = !noaa && settings.radarSource.snowApart && radarSnow(f)
    val density = ctx.resources.displayMetrics.density
    // the card's own window round the place (its zoom, a screen's width), so the set it made is the one found
    val px = ctx.resources.displayMetrics.widthPixels.toFloat()
    val view = viewArea(x, y, 7f, px, px, 256f * density)
    val rain = if (noaa) emptyList() else frames?.let { rainFrames(it.host, it.frames) }.orEmpty()
    var made: RainBlobs? = Blobs.find(view, snow)
    loadBlobs(view, rain, snow = snow, have = made, quickOnly = true, tiles = TileStore.of(ctx),
        rainAt = forecastRain(f, snow = snow.takeIf { settings.radarSource.snowApart }), noaa = noaa) { s -> if (!s.partial) made = s }
    val set = made?.takeIf { readNow(it, System.currentTimeMillis() / 1000) } ?: return@withContext null
    val a = arrivalAt(set, x, y, snow = if (noaa) radarSnow(f) else snow) ?: return@withContext null
    // (RainViewer's pictures are clear where it has no radar too: dry by it is no reading there; NOAA's reach is checked above)
    if (!noaa && !a.raining && a.starts == null) null else a
}

/**
 * Whether [set] is a reading of the radar now ([now], unix seconds): its newest radar frame read and under 25 minutes old,
 * and the frames ahead it carries read (not standing in for pictures that couldn't be had). A set kept from hours ago, or
 * one half read, said "dry" and stopped Rain Soon's notice; can't say, then, and the forecast decides.
 */
fun readNow(set: RainBlobs, now: Long): Boolean {
    val n = set.now
    if (set.partial || !set.whole[n] || now - set.times[n] > 25 * 60) return false
    return (n + 1 until set.times.size).all { k -> set.times[k] > set.times[n] + AHEAD_S || set.whole[k] }
}

/** Rain Soon's notice: when the rain [starts] (unix seconds), whether it's [snow], its [title] and [words]. */
data class SoonNotice(val starts: Long, val snow: Boolean, val title: String, val words: String)

/**
 * Rain Soon's notice at [now] from the radar's reading [radar] (null: it couldn't say) or else the forecast [f]. The radar,
 * when it read the place, is trusted both ways: raining already or nothing coming within 90 minutes says nothing (the
 * forecast's notice was posted then, "Rain soon" while it rained). Null: nothing to tell.
 */
fun rainSoonNotice(radar: RainArrival?, f: Forecast, now: Long, zone: ZoneId, h24: Boolean): SoonNotice? {
    if (radar != null) {
        val starts = radar.starts?.takeIf { !radar.raining && it - now <= 90 * 60 } ?: return null
        val words = arrivalWords(radar, now, zone, h24) ?: return null
        return SoonNotice(starts, radar.snow, if (radar.snow) str(R.string.snow_soon) else str(R.string.rain_soon), words)
    }
    val h = rainSoon(f, now) ?: return null
    val what = if (snowy(h)) str(R.string.snow) else str(R.string.rain)
    return SoonNotice(h.time, snowy(h), str(R.string.x_soon, what), str(R.string.x_likely_from_around_x_x, what, clock(h.time, zone, h24), h.pop))
}
