// Where mi. Weather's data comes from, all keyless public sources asked straight from the phone (no server of mi.'s own):
// Open-Meteo (forecast, air quality and pollen, place search, the historical archive), the US National Weather Service
// (alerts) and RainViewer (radar frames; the map under them is CARTO's, see radar/). Each call sends only a place's
// rounded coordinates or the name being searched, with no cookies and the platform's own user agent (NWS alone gets one
// naming the app: it refuses Android's default, see Nws.USER_AGENT). Reading the
// answers is the parse* functions below: pure, so they're tested against real answers in app/src/test/resources.
package com.jlees.miweather.weather

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.Locale
import java.util.zip.GZIPInputStream

object Http {
    /** The text at [url]; throws IOException on any failure (no network, a timeout, an error status). Never on the main thread. */
    fun get(url: String, accept: String = "application/json", userAgent: String? = null): String = bytes(url, accept, userAgent).decodeToString()

    fun bytes(url: String, accept: String = "*/*", userAgent: String? = null): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 30_000
            c.useCaches = false
            c.setRequestProperty("Accept-Encoding", "gzip")
            c.setRequestProperty("Accept", accept)
            userAgent?.let { c.setRequestProperty("User-Agent", it) }
            val code = c.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return (if (c.contentEncoding == "gzip") GZIPInputStream(c.inputStream) else c.inputStream).use { it.readBytes() }
        } finally { c.disconnect() }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

/** Coordinates as sent: two decimals (about a kilometre), enough for a forecast and no more precise than that. */
fun coord(v: Double): String = String.format(Locale.US, "%.2f", v)

private val json = Json { ignoreUnknownKeys = true }

object OpenMeteo {
    private const val HOURLY = "temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,precipitation_probability," +
        "precipitation,weather_code,is_day,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,visibility,pressure_msl,cloud_cover"
    private const val CURRENT = "temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,precipitation,weather_code," +
        "is_day,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,visibility,pressure_msl,cloud_cover"
    private const val DAILY = "weather_code,temperature_2m_max,temperature_2m_min,apparent_temperature_max,apparent_temperature_min," +
        "sunrise,sunset,daylight_duration,uv_index_max,precipitation_sum,precipitation_probability_max,precipitation_hours," +
        "snowfall_sum,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant"
    private val POLLEN = listOf("alder" to "Alder", "birch" to "Birch", "olive" to "Olive", "grass" to "Grass", "mugwort" to "Mugwort", "ragweed" to "Ragweed")

    fun forecast(lat: Double, lon: Double): Forecast = parseForecast(Http.get(
        "https://api.open-meteo.com/v1/forecast?latitude=${coord(lat)}&longitude=${coord(lon)}&current=$CURRENT&hourly=$HOURLY" +
            "&daily=$DAILY&timezone=auto&forecast_days=16&past_days=1&timeformat=unixtime",
    ), System.currentTimeMillis())

    fun air(lat: Double, lon: Double): Air = parseAir(Http.get(
        "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=${coord(lat)}&longitude=${coord(lon)}" +
            "&current=us_aqi,european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide,sulphur_dioxide,carbon_monoxide," +
            POLLEN.joinToString(",") { "${it.first}_pollen" } +
            "&hourly=us_aqi,european_aqi&timezone=auto&forecast_days=4&timeformat=unixtime",
    ), System.currentTimeMillis())

    fun search(q: String): List<Place> = parseSearch(Http.get(
        "https://geocoding-api.open-meteo.com/v1/search?name=${Http.enc(q)}&count=10&language=${Locale.getDefault().language}&format=json",
    ))

    /** Every day since 1940 to the end of last year: about 230 KB, fetched once a year per place. */
    fun climate(lat: Double, lon: Double, today: LocalDate = LocalDate.now()): Climate {
        val last = today.year - 1
        return parseClimate(Http.get(
            "https://archive-api.open-meteo.com/v1/archive?latitude=${coord(lat)}&longitude=${coord(lon)}&start_date=1940-01-01" +
                "&end_date=$last-12-31&daily=temperature_2m_max,temperature_2m_min,precipitation_sum&timezone=auto&timeformat=unixtime",
        ), System.currentTimeMillis())
    }

    // ---- reading the answers

    fun parseForecast(text: String, now: Long): Forecast {
        val o = json.parseToJsonElement(text).jsonObject
        val c = o.obj("current"); val h = o.obj("hourly"); val d = o.obj("daily")
        val offset = o.num("utc_offset_seconds")?.toInt() ?: 0
        val ht = h.longs("time")
        // the model's last hours and day can come back empty (null): dropped, rather than read as 0°
        val hours = ht.indices.filter { h.dn("temperature_2m", it) != null && h.dn("weather_code", it) != null }.map { i ->
            Hour(
                ht[i], h.d("temperature_2m", i), h.d("apparent_temperature", i), h.i("precipitation_probability", i),
                h.d("precipitation", i), h.i("weather_code", i), h.i("is_day", i) == 1, h.d("wind_speed_10m", i),
                h.i("wind_direction_10m", i), h.d("wind_gusts_10m", i), h.i("relative_humidity_2m", i), h.d("dew_point_2m", i),
                h.d("uv_index", i), h.dn("visibility", i), h.d("pressure_msl", i), h.i("cloud_cover", i),
            )
        }
        val dt = d.longs("time")
        val days = dt.indices.filter { d.dn("temperature_2m_max", it) != null && d.dn("temperature_2m_min", it) != null }.map { i ->
            Day(
                dateOf(dt[i], offset).toString(), d.i("weather_code", i),
                d.d("temperature_2m_max", i), d.d("temperature_2m_min", i), d.d("apparent_temperature_max", i),
                d.d("apparent_temperature_min", i), d.l("sunrise", i), d.l("sunset", i), d.d("daylight_duration", i),
                d.d("uv_index_max", i), d.d("precipitation_sum", i), d.i("precipitation_probability_max", i),
                d.d("precipitation_hours", i), d.d("snowfall_sum", i), d.d("wind_speed_10m_max", i),
                d.d("wind_gusts_10m_max", i), d.i("wind_direction_10m_dominant", i),
            )
        }
        val current = Current(
            c.num("time")?.toLong() ?: (now / 1000), c.num("temperature_2m") ?: 0.0, c.num("apparent_temperature") ?: 0.0,
            c.num("relative_humidity_2m")?.toInt() ?: 0, c.num("dew_point_2m") ?: 0.0, c.num("weather_code")?.toInt() ?: 0,
            c.num("is_day") == 1.0, c.num("precipitation") ?: 0.0, c.num("cloud_cover")?.toInt() ?: 0,
            c.num("pressure_msl") ?: 0.0, c.num("wind_speed_10m") ?: 0.0, c.num("wind_direction_10m")?.toInt() ?: 0,
            c.num("wind_gusts_10m") ?: 0.0, c.num("visibility"), c.num("uv_index"),
        )
        if (hours.isEmpty() || days.isEmpty()) throw IOException("empty forecast")
        return Forecast(now, offset, (o["timezone"] as? JsonPrimitive)?.content ?: "UTC", current, hours, days)
    }

    fun parseAir(text: String, now: Long): Air {
        val o = json.parseToJsonElement(text).jsonObject
        val c = o.obj("current"); val h = o.obj("hourly")
        val ht = h.longs("time")
        return Air(
            now, c.num("us_aqi")?.toInt(), c.num("european_aqi")?.toInt(), c.num("pm2_5"), c.num("pm10"), c.num("ozone"),
            c.num("nitrogen_dioxide"), c.num("sulphur_dioxide"), c.num("carbon_monoxide"),
            POLLEN.mapNotNull { (k, name) -> c.num("${k}_pollen")?.let { name to it } }.toMap(),
            ht.indices.map { AirHour(ht[it], h.dn("us_aqi", it)?.toInt(), h.dn("european_aqi", it)?.toInt()) },
        )
    }

    fun parseSearch(text: String): List<Place> {
        val o = json.parseToJsonElement(text).jsonObject
        val results = (o["results"] as? JsonArray) ?: return emptyList()
        return results.mapNotNull { r ->
            val x = r.jsonObject
            val lat = x.num("latitude") ?: return@mapNotNull null
            val lon = x.num("longitude") ?: return@mapNotNull null
            Place(
                "om:${x.num("id")?.toLong() ?: "${coord(lat)},${coord(lon)}"}", x.str("name") ?: return@mapNotNull null,
                x.str("admin1").orEmpty(), x.str("country").orEmpty(), x.str("country_code").orEmpty(), lat, lon,
            )
        }
    }

    fun parseClimate(text: String, now: Long): Climate {
        val d = json.parseToJsonElement(text).jsonObject.obj("daily")
        val offset = json.parseToJsonElement(text).jsonObject.num("utc_offset_seconds")?.toInt() ?: 0
        val t = d.longs("time")
        val rows = t.indices.mapNotNull { i ->
            val hi = d.dn("temperature_2m_max", i) ?: return@mapNotNull null
            val lo = d.dn("temperature_2m_min", i) ?: return@mapNotNull null
            ClimateRow(dateOf(t[i], offset), hi, lo, d.dn("precipitation_sum", i) ?: 0.0)
        }
        return climateOf(rows, now)
    }
}

/**
 * The date of a daily value: Open-Meteo gives each day as its local midnight in unix seconds, but [offset] is today's
 * offset, an hour off on the far side of a daylight-saving change; reading it at 6am keeps it on the right date.
 */
fun dateOf(midnight: Long, offset: Int): LocalDate = java.time.Instant.ofEpochSecond(midnight + offset + 6 * 3600).atOffset(java.time.ZoneOffset.UTC).toLocalDate()

/** One day of the archive. */
data class ClimateRow(val date: LocalDate, val hi: Double, val lo: Double, val precip: Double)

/**
 * Normals (1991–2020 averages, smoothed over the 7 days around each date so a single odd year doesn't show) and records
 * (the whole archive) for every calendar day. Feb 29 takes Feb 28's normals with its own records.
 */
fun climateOf(rows: List<ClimateRow>, now: Long): Climate {
    val byMd = rows.groupBy { md(it.date) }
    val normalYears = rows.filter { it.date.year in 1991..2020 }
    val normalByDoy = normalYears.groupBy { doy(it.date) }
    val days = (1..366).map { n ->
        val date = LocalDate.ofYearDay(2024, n) // a leap year, so every day of the year exists
        val key = md(date)
        val near = (-3..3).flatMap { off -> normalByDoy[((n - 1 + off + 366) % 366) + 1].orEmpty() }
        val all = byMd[key].orEmpty().ifEmpty { byMd[md(date.minusDays(1))].orEmpty() }
        val recHi = all.maxByOrNull { it.hi }; val recLo = all.minByOrNull { it.lo }
        ClimateDay(
            key, near.map { it.hi }.averageOr(0.0), near.map { it.lo }.averageOr(0.0), near.map { it.precip }.averageOr(0.0),
            recHi?.hi ?: 0.0, recHi?.date?.year ?: 0, recLo?.lo ?: 0.0, recLo?.date?.year ?: 0,
        )
    }
    return Climate(now, rows.minOfOrNull { it.date.year } ?: 0, rows.maxOfOrNull { it.date.year } ?: 0, days)
}

/** Day of year in a leap-year layout (Feb 29 is 60 every year, so dates line up across years). */
private fun doy(d: LocalDate) = LocalDate.of(2024, d.monthValue, d.dayOfMonth).dayOfYear
fun md(d: LocalDate): String = "%02d-%02d".format(d.monthValue, d.dayOfMonth)
private fun List<Double>.averageOr(v: Double) = if (isEmpty()) v else average()

object Nws {
    /**
     * NWS refuses requests without a user agent naming the app (Android's default "Dalvik/…" gets 403 Forbidden), so
     * its requests say which app they're from, and nothing about the phone or the person.
     */
    const val USER_AGENT = "mi-weather (github.com/mi-app-hub/mi-weather)"

    /** Active alerts for a point (US places only: NWS answers 404 or 400 elsewhere). */
    fun alerts(lat: Double, lon: Double): Alerts = Alerts(System.currentTimeMillis(), parseAlerts(
        Http.get("https://api.weather.gov/alerts/active?point=${coord(lat)},${coord(lon)}", "application/geo+json", USER_AGENT),
    ))

    fun parseAlerts(text: String): List<WeatherAlert> {
        val features = (json.parseToJsonElement(text).jsonObject["features"] as? JsonArray) ?: return emptyList()
        return features.mapNotNull { f ->
            val p = (f.jsonObject["properties"] as? JsonObject) ?: return@mapNotNull null
            if (p.str("status") != "Actual") return@mapNotNull null // exercises and tests aren't for people
            WeatherAlert(
                p.str("id") ?: return@mapNotNull null, p.str("event").orEmpty(), p.str("headline").orEmpty(),
                p.str("severity").orEmpty(), p.str("urgency").orEmpty(), p.str("certainty").orEmpty(),
                p.time("onset") ?: p.time("effective"), p.time("expires"), p.time("ends"), p.str("areaDesc").orEmpty(),
                p.str("description").orEmpty().unwrap(), p.str("instruction").orEmpty().unwrap(), p.str("senderName").orEmpty(),
            )
        }.sortedBy { severityRank(it.severity) }
    }

    private fun JsonObject.time(k: String) = str(k)?.let { runCatching { OffsetDateTime.parse(it).toEpochSecond() }.getOrNull() }

    /** NWS wraps its text at about 70 characters; joined back into paragraphs so it fits any screen. */
    private fun String.unwrap() = split(Regex("\n\\s*\n")).joinToString("\n\n") { it.replace(Regex("\\s*\n\\s*"), " ").trim() }.trim()
}

object RainViewer {
    fun frames(): Radar = parseRadar(Http.get("https://api.rainviewer.com/public/weather-maps.json"), System.currentTimeMillis())

    fun parseRadar(text: String, now: Long): Radar {
        val o = json.parseToJsonElement(text).jsonObject
        val r = o.obj("radar")
        val frames = listOf("past", "nowcast").flatMap { k -> (r[k] as? JsonArray).orEmpty() }.mapNotNull { f ->
            val x = f.jsonObject
            RadarFrame(x.num("time")?.toLong() ?: return@mapNotNull null, x.str("path") ?: return@mapNotNull null)
        }
        return Radar(o.str("host") ?: "https://tilecache.rainviewer.com", frames, now)
    }

    /** RainViewer's free tiles stop at zoom 7: closer in, the zoom-7 tile is scaled up. */
    const val MAX_ZOOM = 7
    fun tile(host: String, f: RadarFrame, z: Int, x: Int, y: Int) = "$host${f.path}/256/$z/$x/$y/2/1_1.png"
}

// ---- small JSON helpers (lenient: a missing or null value is a default, never a crash)

private fun JsonObject.obj(k: String) = (this[k] as? JsonObject) ?: JsonObject(emptyMap())
private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
private fun JsonObject.num(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull
private fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray) ?: emptyList()
private fun JsonObject.longs(k: String) = arr(k).map { (it as? JsonPrimitive)?.longOrNull ?: 0L }
private fun JsonObject.dn(k: String, i: Int) = (arr(k).getOrNull(i) as? JsonPrimitive)?.doubleOrNull
private fun JsonObject.d(k: String, i: Int) = dn(k, i) ?: 0.0
private fun JsonObject.i(k: String, i: Int) = dn(k, i)?.toInt() ?: 0
private fun JsonObject.l(k: String, i: Int) = dn(k, i)?.toLong() ?: 0L
