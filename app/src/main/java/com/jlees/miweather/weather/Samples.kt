// Debug installs only: saved sample answers from the weather services (the debug build's assets, samples/), used instead
// of asking them, so testing (looks, the blend, the radar's hour ahead) never spends their free limits. Settings ›
// Developer › Live Weather Data (debug installs only) turns it off. Any place gets the nearest sample city's weather,
// moved on by whole days to today, so its hours and days line up with now. The radar (RainViewer) stays live: its
// pictures are kept on the phone as it's used. Fill or refresh the samples with scripts/fetch_samples.py.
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

    /** A sample city: its folder under samples/, where it is, and whether it has the NWS's answers (US). */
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
            fetchedAt = now, current = current.copy(time = current.time + s),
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

    fun alerts(lat: Double, lon: Double): Alerts =
        Alerts(System.currentTimeMillis(), runCatching { Nws.parseAlerts(nearest(lat, lon, "alerts.json")) }.getOrDefault(emptyList()))

    private fun List<PointHour>.movedOn(): List<PointHour> {
        val s = firstOrNull()?.let { shiftFor(it.time) } ?: return this
        return map { it.copy(time = it.time + s) }
    }
}
