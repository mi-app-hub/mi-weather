// What mi. Weather keeps: places, and for each the last forecast, air quality and alerts it fetched. Every value
// is stored in metric (°C, km/h, mm, hPa, metres) exactly as the sources send it; the Units setting converts only when
// showing it, so a change of units never needs a refetch. These are saved formats (forecasts.json, places.json…):
// change them only by adding fields with defaults.
package com.jlees.miweather.weather

import kotlinx.serialization.Serializable

/** A saved place. [here]: the phone's own location ("My Location"), its coordinates replaced on each fix. */
@Serializable
data class Place(
    val id: String,
    val name: String,
    val region: String = "",
    val country: String = "",
    val countryCode: String = "",
    val lat: Double,
    val lon: Double,
    val here: Boolean = false,
    /** My Location: when its fix was taken (ms; 0 for other places, and before this was saved). */
    val fixedAt: Long = 0,
) {
    /** "Missouri, United States": what tells two Springfields apart. */
    val detail get() = listOf(region, country).filter { it.isNotBlank() && it != name }.joinToString(", ")
    /** NWS covers the US and its territories only. */
    val usAlerts get() = countryCode in US_AND_TERRITORIES
}

/** The weather now. [pressure] is 0 when no source gave one (the stand-in forecast from the NWS alone); [uv] null when none did. */
@Serializable
data class Current(
    val time: Long, val temp: Double, val feels: Double, val humidity: Int, val dew: Double, val code: Int,
    val isDay: Boolean, val precip: Double, val cloud: Int, val pressure: Double, val wind: Double, val windDir: Int,
    val gusts: Double, val visibility: Double?, val uv: Double?,
)

@Serializable
data class Hour(
    /** Unix seconds. */
    val time: Long, val temp: Double, val feels: Double, val pop: Int, val precip: Double, val code: Int,
    val isDay: Boolean, val wind: Double, val windDir: Int, val gusts: Double, val humidity: Int, val dew: Double,
    val uv: Double, val visibility: Double?, val pressure: Double, val cloud: Int,
)

@Serializable
data class Day(
    /** ISO date in the place's own time zone ("2026-11-26"). */
    val date: String, val code: Int, val hi: Double, val lo: Double, val feelsHi: Double, val feelsLo: Double,
    /** Unix seconds; 0 when the sun doesn't rise or set that day (polar day or night). */
    val sunrise: Long, val sunset: Long, val daylight: Double, val uvMax: Double, val precip: Double, val pop: Int,
    val precipHours: Double, val snow: Double, val windMax: Double, val gustMax: Double, val windDir: Int,
)

/**
 * A place's forecast: Open-Meteo's (its [days] and [hours] start yesterday, past_days=1, for "warmer than yesterday"),
 * with Blend averaged with the other sources'; or, when Open-Meteo can't be had, made from the others alone (from today).
 */
@Serializable
data class Forecast(
    val fetchedAt: Long, val utcOffset: Int, val tz: String,
    val current: Current, val hours: List<Hour>, val days: List<Day>,
    /** Made for Settings › Forecast › Model's Blend (the other sources averaged in where they were had), or Best Match. */
    val blended: Boolean = false,
    /** Who it's from ([OPEN_METEO], [MET_NORWAY], [NWS_NAME]); empty in forecasts saved before there were others: Open-Meteo. */
    val sources: List<String> = emptyList(),
) {
    /**
     * The place's time zone, so hours after a daylight-saving change inside the forecast are labelled right. The phone's
     * own rules for it are used only when they agree with the offset Open-Meteo sent: a phone whose time-zone data is
     * older than a country's latest change (Cuba's, in 2026) would otherwise show every hour an hour off, so then the
     * offset Open-Meteo sent wins.
     */
    val zone: java.time.ZoneId get() {
        val sent = java.time.ZoneOffset.ofTotalSeconds(utcOffset)
        val named = runCatching { java.time.ZoneId.of(tz) }.getOrNull() ?: return sent
        return if (named.rules.getOffset(java.time.Instant.ofEpochMilli(fetchedAt)) == sent) named else sent
    }
}

/** One hour (or [span] hours) of another source's forecast (MET Norway, the NWS): metric, null where it doesn't say. */
@Serializable
data class PointHour(
    /** Unix seconds. */
    val time: Long, val temp: Double, val pop: Int? = null,
    /** mm an hour (over the [span]). */
    val precip: Double? = null, val code: Int? = null, val isDay: Boolean? = null,
    /** km/h. */
    val wind: Double? = null, val windDir: Int? = null, val gusts: Double? = null, val humidity: Int? = null, val dew: Double? = null,
    val pressure: Double? = null, val cloud: Int? = null, val uv: Double? = null,
    /** The warmest and coolest over the next six hours, where the source says (MET Norway). */
    val max6: Double? = null, val min6: Double? = null,
    /** How many hours this stands for (1, or 6 where MET Norway's forecast goes six-hourly). */
    val span: Int = 1,
)

/**
 * The other sources' forecasts for a place, kept between fetches (MET Norway asks apps to keep theirs at least 3 hours
 * outside the Nordic countries). [metAt], [nwsAt]: when each was fetched (ms; 0 never).
 */
@Serializable
data class OtherForecasts(
    val metAt: Long = 0, val met: List<PointHour> = emptyList(),
    val nwsAt: Long = 0, val nws: List<PointHour> = emptyList(),
    /** The NWS's hourly forecast address for the place (from its points lookup, asked once) and its time zone. */
    val nwsHourly: String? = null, val nwsZone: String? = null,
)

const val OPEN_METEO = "Open-Meteo"
const val MET_NORWAY = "MET Norway"
const val NWS_NAME = "National Weather Service"

@Serializable
data class AirHour(val time: Long, val usAqi: Int?, val euAqi: Int?)

/** Air quality and pollen (µg/m³ and grains/m³). Pollen is null outside Europe (the model covers only Europe). */
@Serializable
data class Air(
    val fetchedAt: Long, val usAqi: Int?, val euAqi: Int?,
    val pm25: Double?, val pm10: Double?, val ozone: Double?, val no2: Double?, val so2: Double?, val co: Double?,
    /** Pollen type ("Grass") → grains/m³, only those reported. */
    val pollen: Map<String, Double> = emptyMap(),
    val hours: List<AirHour> = emptyList(),
)

/** An NWS alert, its full text kept so it's read in the app. Times are unix seconds (null when not given). */
@Serializable
data class WeatherAlert(
    val id: String, val event: String, val headline: String, val severity: String, val urgency: String,
    val certainty: String, val onset: Long?, val expires: Long?, val ends: Long?, val area: String,
    val description: String, val instruction: String, val sender: String,
)

@Serializable
data class Alerts(val fetchedAt: Long, val list: List<WeatherAlert>)


/** A radar frame from RainViewer: when it was taken, and its tiles' path. */
@Serializable
data class RadarFrame(val time: Long, val path: String)

@Serializable
data class Radar(val host: String, val frames: List<RadarFrame>, val fetchedAt: Long)

/**
 * A warning drawn on the radar (NWS, the US): what it is ([event]: "Tornado Warning"), its text, when it ends (unix
 * seconds), and its outline's rings, each longitude, latitude, longitude, latitude, …
 */
class MapWarning(
    val id: String, val event: String, val headline: String, val area: String, val description: String,
    val instruction: String, val expires: Long?, val rings: List<DoubleArray>,
)

/**
 * The radar's forecast layers: a grid of points over the map ([rows] × [cols], row by row from the north-west), each with
 * GFS's hours: temperature (°C), wind (km/h, [u] toward the east and [v] toward the south, as the screen runs) or a
 * layer's one number ([value]). [times] are unix seconds.
 * Memory only.
 */
data class Grid(
    val rows: Int, val cols: Int, val lats: List<Double>, val lons: List<Double>, val times: List<Long>,
    val temp: List<List<Double?>>, val u: List<List<Double?>>, val v: List<List<Double?>>,
    /** Each point's value for a layer of one number (pressure, hPa). */
    val value: List<List<Double?>> = emptyList(),
)
