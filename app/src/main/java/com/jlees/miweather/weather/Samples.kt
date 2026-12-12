// Debug installs only: saved sample answers from the weather services (the debug build's assets, samples/), used instead
// of asking them, so testing (looks, the blend, the radar's hour ahead) never spends their free limits. Settings ›
// Developer › Live Weather Data (debug installs only) turns it off. Any place gets the nearest sample city's weather,
// moved on by whole days to today, so its hours and days line up with now. Nothing else is asked either: the radar,
// (Http.bytes), GitHub and the geocoder too (Updates, WhatsNew and Locate check it). Fill or refresh the samples with scripts/fetch_samples.py.
package com.jlees.miweather.weather

import android.content.res.AssetManager
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.Json
import java.time.LocalDate
import kotlin.math.cos

object Samples {
    /** Whether the weather services' answers come from the samples (debug installs, Live Weather Data off). */
    @Volatile var on = false
    @Volatile private var assets: AssetManager? = null

    /** A sample city: its folder under samples/, and where it is. */
    private class City(val dir: String, val lat: Double, val lon: Double)

    private val cities: List<City> by lazy {
        val text = read("samples/index.json") ?: return@lazy emptyList()
        Json.parseToJsonElement(text).jsonArray.map { e ->
            val o = e.jsonObject
            City(o["dir"]!!.jsonPrimitive.content, o["lat"]!!.jsonPrimitive.double, o["lon"]!!.jsonPrimitive.double)
        }
    }

    /** Where the samples are read from (the app's own assets), once. */
    fun init(a: AssetManager) { if (assets == null) assets = a }

    private fun read(path: String): String? = runCatching { assets?.open(path)?.use { it.readBytes().decodeToString() } }.getOrNull()

    /** The sample city nearest [lat], [lon] that has [file], and the file's text; IOException when there's none. */
    private fun nearest(lat: Double, lon: Double, file: String): String {
        val k = cos(Math.toRadians(lat))
        return cities.sortedBy { c -> val dx = (c.lon - lon) * k; val dy = c.lat - lat; dx * dx + dy * dy }
            .firstNotNullOfOrNull { read("samples/${it.dir}/$file") } ?: throw java.io.IOException("no sample $file")
    }

    /** Whole days, in seconds, from when a sample was saved ([then], unix seconds) to now: what moves it on to today. */
    fun shiftFor(then: Long, now: Long = System.currentTimeMillis() / 1000): Long = Math.floorDiv(now - then, 86_400L) * 86_400L

    private fun Forecast.movedOn(now: Long): Forecast {
        val s = shiftFor(current.time, now / 1000); val days = s / 86_400
        fun t(v: Long) = if (v == 0L) 0L else v + s
        return copy(
            // (its current conditions are now's, whatever the time: a sample's "current" an hour or more old read as old news,
            // and what depends on it, the rain block, Rain Arrival, came and went with the clock)
            fetchedAt = now, current = current.copy(time = now / 1000),
            hours = hours.map { it.copy(time = it.time + s) },
            days = this.days.map { it.copy(date = LocalDate.parse(it.date).plusDays(days).toString(), sunrise = t(it.sunrise), sunset = t(it.sunset)) },
        )
    }

    fun forecast(lat: Double, lon: Double): Forecast =
        System.currentTimeMillis().let { now -> OpenMeteo.parseForecast(nearest(lat, lon, "forecast.json"), now).movedOn(now) }

    fun air(lat: Double, lon: Double): Air {
        val now = System.currentTimeMillis()
        val a = OpenMeteo.parseAir(nearest(lat, lon, "air.json"), now)
        val s = a.hours.firstOrNull()?.let { shiftFor(it.time) } ?: 0L
        return a.copy(hours = a.hours.map { it.copy(time = it.time + s) })
    }

    fun met(lat: Double, lon: Double): List<PointHour> = MetNo.parse(nearest(lat, lon, "met.json")).movedOn()

    fun nwsHourly(lat: Double, lon: Double): Triple<String, String?, List<PointHour>> =
        Triple("sample", null, Nws.parseHourly(nearest(lat, lon, "nws_hourly.json")).movedOn())

    // (test alerts read as begun an hour ago, whenever it is: kept as they were written, they'd long have ended)
    fun alerts(lat: Double, lon: Double): Alerts {
        val list = runCatching { Nws.parseAlerts(nearest(lat, lon, "alerts.json")) }.getOrDefault(emptyList())
        val now = System.currentTimeMillis() / 1000
        return Alerts(System.currentTimeMillis(), list.map { a ->
            val s = a.onset?.let { now - 3600 - it } ?: 0L
            a.copy(onset = a.onset?.plus(s), expires = a.expires?.plus(s), ends = a.ends?.plus(s))
        })
    }

    private fun List<PointHour>.movedOn(): List<PointHour> {
        val s = firstOrNull()?.let { shiftFor(it.time) } ?: return this
        return map { it.copy(time = it.time + s) }
    }
}

/**
 * Settings › Developer › Preview Weather (debug installs only): a weather to dress the home page in, so every look of
 * the living sky and the temperature can be seen and played with whatever the samples hold.
 */
class Preview(val key: String, @androidx.annotation.StringRes val label: Int, val code: Int, val isDay: Boolean = true, val feels: Double = 10.0, val cloud: Int = 90, val visibility: Double = 20_000.0)

val PREVIEWS = listOf(
    Preview("drizzle", com.jlees.miweather.R.string.preview_drizzle, 53),
    Preview("rain", com.jlees.miweather.R.string.preview_rain, 63),
    Preview("downpour", com.jlees.miweather.R.string.preview_heavy_rain, 65, cloud = 100),
    Preview("storm", com.jlees.miweather.R.string.preview_storm, 95, feels = 20.0, cloud = 100),
    Preview("snow", com.jlees.miweather.R.string.preview_snow, 73, feels = -2.0),
    Preview("blizzard", com.jlees.miweather.R.string.preview_heavy_snow_hard_frost, 75, feels = -12.0, cloud = 100),
    Preview("glaze", com.jlees.miweather.R.string.preview_freezing_rain, 66, feels = -1.0),
    Preview("frost", com.jlees.miweather.R.string.preview_hard_frost, 3, feels = -12.0, cloud = 70),
    Preview("fog", com.jlees.miweather.R.string.preview_fog, 45, visibility = 300.0),
    Preview("sun", com.jlees.miweather.R.string.preview_clear_day, 0, cloud = 5, feels = 18.0),
    Preview("night", com.jlees.miweather.R.string.preview_clear_night, 0, isDay = false, cloud = 5),
    Preview("heat", com.jlees.miweather.R.string.preview_great_heat, 0, cloud = 5, feels = 38.0),
    Preview("cloud", com.jlees.miweather.R.string.preview_cloudy, 3, cloud = 60),
)

/** This forecast with its weather now dressed as the preview [key] (itself when there's none by that name). */
fun Forecast.previewed(key: String): Forecast {
    val p = PREVIEWS.firstOrNull { it.key == key } ?: return this
    return copy(current = current.copy(code = p.code, isDay = p.isDay, temp = p.feels + 1, feels = p.feels, cloud = p.cloud, visibility = p.visibility))
}
