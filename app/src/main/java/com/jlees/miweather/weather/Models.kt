// What mi. Weather keeps: places, and for each the last forecast, air quality, alerts and climate it fetched. Every value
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
) {
    /** "Missouri, United States": what tells two Springfields apart. */
    val detail get() = listOf(region, country).filter { it.isNotBlank() && it != name }.joinToString(", ")
    /** NWS covers the US and its territories only. */
    val usAlerts get() = countryCode in setOf("US", "PR", "GU", "VI", "AS", "MP")
}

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

/** Open-Meteo's forecast for a place. [days] and [hours] start yesterday (past_days=1), for "warmer than yesterday". */
@Serializable
data class Forecast(
    val fetchedAt: Long, val utcOffset: Int, val tz: String,
    val current: Current, val hours: List<Hour>, val days: List<Day>,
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

/**
 * A calendar day's climate at a place, from the daily record since 1940 (ERA5 reanalysis via Open-Meteo's archive):
 * normals are the 1991–2020 averages, records the extremes in the whole record.
 */
@Serializable
data class ClimateDay(
    /** "11-26". */
    val md: String, val normHi: Double, val normLo: Double, val normPrecip: Double,
    val recHi: Double, val recHiYear: Int, val recLo: Double, val recLoYear: Int,
)

@Serializable
data class Climate(val fetchedAt: Long, val firstYear: Int, val lastYear: Int, val days: List<ClimateDay>) {
    operator fun get(md: String) = days.firstOrNull { it.md == md }
}

/** A radar frame from RainViewer: when it was taken, and its tiles' path. */
@Serializable
data class RadarFrame(val time: Long, val path: String)

@Serializable
data class Radar(val host: String, val frames: List<RadarFrame>, val fetchedAt: Long)
