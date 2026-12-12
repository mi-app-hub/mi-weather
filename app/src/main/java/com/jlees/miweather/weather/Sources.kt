// Where mi. Weather's data comes from, all keyless public sources asked straight from the phone (no server of mi.'s own):
// Open-Meteo (forecast, air quality and pollen, place search), MET Norway (forecast, for Blend), the US National Weather
// Service (alerts and the hourly forecast), the Iowa Environmental Mesonet (NOAA's radar, the default source) or with
// Settings › Radar › Source › RainViewer, RainViewer (worldwide; the map under it is the app's own, radar/Basemap.kt). Each call sends only a place's
// rounded coordinates or the name being searched, with no cookies and the platform's own user agent (the NWS and MET
// Norway get one naming the app: the NWS refuses Android's default, MET's terms ask for it; Nws.USER_AGENT,
// MetNo.USER_AGENT). Reading the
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

/** Whether this is a unit test run (JUnit on the class path: never in the app). */
internal val inUnitTests: Boolean = runCatching { Class.forName("org.junit.runner.JUnitCore") }.isSuccess

object Http {
    /** The text at [url]; throws IOException on any failure (no network, a timeout, an error status). Never on the main thread. */
    fun get(url: String, accept: String = "application/json", userAgent: String? = null, limit: Int = Int.MAX_VALUE): String = bytes(url, accept, userAgent, limit = limit).decodeToString()

    init {
        // connections kept open for the next request to the same host (the radar asks for a couple of hundred pictures
        // from one host: each new connection is a fresh encrypted handshake), up to this many idle at once
        System.setProperty("http.maxConnections", "12")
    }

    /** The bytes at [url] ([range]: only those bytes of it, as GFS's fields are read out of its big files). */
    fun bytes(url: String, accept: String = "*/*", userAgent: String? = null, range: LongRange? = null, limit: Int = Int.MAX_VALUE, wanted: () -> Boolean = { true }): ByteArray {
        val host = url.substringAfter("://").substringBefore('/')
        // debug installs on saved samples ask no server at all, every API the app uses (the radar's tiles, NOAA's newest
        // times, RainViewer, GFS and the NWS's warnings went to the real servers from emulators, Iowa State's included:
        // the user's rule, 2026-12-06: testing never pings the servers, or the app gets blocked); Settings › Developer ›
        // Live Weather Data on, they're asked as on a phone
        // (and unit tests never: a test calling a real fetch by mistake is refused, not sent)
        if (Samples.on || inUnitTests) throw IOException("sample data: $host not asked")
        // a host that said "too many" isn't asked again until it said it may be (nothing sent meanwhile)
        if (limited(host)) throw IOException("HTTP 429: waiting")
        pace(host)
        ApiUses.record(host)
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 30_000
            c.useCaches = false
            c.setRequestProperty("Accept-Encoding", "gzip")
            c.setRequestProperty("Accept", accept)
            userAgent?.let { c.setRequestProperty("User-Agent", it) }
            range?.let { c.setRequestProperty("Range", "bytes=${it.first}-${it.last}") }
            val code = c.responseCode
            if (code == 429) turnedAway(host, c)
            if (code !in 200..299) throw IOException("HTTP $code")
            // read to the end and closed, the connection goes back to be used again (not disconnected: that closes it)
            // ([limit]: a file that should be small refused past it, never read whole into memory; [wanted]: asked between
            // pieces, so a download the person cancels stops at once, the connection dropped)
            if (c.contentLengthLong > limit) throw IOException("more than $limit bytes")
            return (if (c.contentEncoding == "gzip") GZIPInputStream(c.inputStream) else c.inputStream).use { input ->
                if (limit == Int.MAX_VALUE) input.readBytes() else {
                    val out = java.io.ByteArrayOutputStream(); val piece = ByteArray(64 shl 10)
                    while (true) {
                        if (!wanted()) throw java.util.concurrent.CancellationException("not wanted any more")
                        val n = input.read(piece); if (n < 0) break; out.write(piece, 0, n); if (out.size() > limit) throw IOException("more than $limit bytes")
                    }
                    out.toByteArray()
                }
            }
        } catch (e: Exception) { c.disconnect(); throw e }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** Hosts kept under a per-minute limit: RainViewer allows 100 requests a minute per network (since 2026), kept to 90. */
    private val perMinute = mapOf("tilecache.rainviewer.com" to "rainviewer", "api.rainviewer.com" to "rainviewer")
    /** What the app allows itself of RainViewer's 100 a minute: a little under, so it's never over. */
    const val PER_MINUTE = 90
    private val sent = HashMap<String, ArrayDeque<Long>>()

    /** Waits, if [host] is one with a per-minute limit and it's been reached in the last minute, until it may be asked. */
    private fun pace(host: String) {
        val group = perMinute[host] ?: return
        while (true) {
            val wait = synchronized(sent) {
                val now = System.currentTimeMillis()
                val q = sent.getOrPut(group) { ArrayDeque() }
                while (q.isNotEmpty() && now - q.first() >= 60_000) q.removeFirst()
                if (q.size < PER_MINUTE) { q.addLast(now); 0L } else q.first() + 60_000 - now
            }
            if (wait <= 0) return
            Thread.sleep(wait.coerceAtMost(2_000))
        }
    }

    /**
     * Until when each host isn't asked (ms), after it answered "too many requests" (429): as long as it says (Retry-After),
     * else by what it said (Open-Meteo: an hour past its daily limit, 10 minutes past its hourly one), else a minute.
     */
    private val until = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun turnedAway(host: String, c: HttpURLConnection) {
        val reason = runCatching { c.errorStream?.use { it.readBytes().decodeToString() } }.getOrNull().orEmpty()
        until[host] = System.currentTimeMillis() + waitAfterRefusal(c.getHeaderField("Retry-After"), reason)
    }

    /** How long to leave a host alone after a 429 (ms): its Retry-After, else by its reason, else a minute; 10 s to 6 h. */
    fun waitAfterRefusal(retryAfter: String?, reason: String): Long = (retryAfter?.trim()?.toLongOrNull()?.times(1000) ?: when {
        "Daily" in reason -> 60 * 60_000L
        "Hourly" in reason -> 10 * 60_000L
        else -> 60_000L
    }).coerceIn(10_000L, 6 * 3_600_000L)

    /** Whether [host] is being left alone after saying "too many requests". */
    fun limited(host: String) = waitLeft(host) > 0

    /** How long until [host] may be asked again (ms; 0: now). */
    fun waitLeft(host: String) = ((until[host] ?: 0L) - System.currentTimeMillis()).coerceAtLeast(0)

    /** What to say when [host] couldn't be had: its limit reached, or plainly couldn't reach it, named [name]. */
    fun failure(host: String, name: String) = com.jlees.miweather.ui.common.str(if (limited(host)) com.jlees.miweather.R.string.x_limit_reached else com.jlees.miweather.R.string.couldnt_reach_x, name)
}

/**
 * Whether a place in [region], [country] ([cc]) is where [words] say (each the start of a word of its state, country or
 * country code: "ariz", "france", "us"; or a US state's two letters: "az").
 */
fun inPlace(region: String, country: String, cc: String, words: List<String>): Boolean {
    val state = if (cc.equals("US", true) || cc.equals("PR", true)) US_STATES.entries.firstOrNull { it.value.equals(region, true) }?.key else null
    val where = "$region $country $cc".lowercase().split(Regex("\\s+")) + listOfNotNull(state?.lowercase())
    return words.all { w -> where.any { it.startsWith(w.lowercase()) } }
}

/** [inPlace] for a [Place]. */
fun inPlace(p: Place, words: List<String>) = inPlace(p.region, p.country, p.countryCode, words)

/** The US states' (and DC's and Puerto Rico's) postal letters, as people type them after a city ("Phoenix, AZ"). */
val US_STATES = mapOf(
    "AL" to "Alabama", "AK" to "Alaska", "AZ" to "Arizona", "AR" to "Arkansas", "CA" to "California", "CO" to "Colorado",
    "CT" to "Connecticut", "DE" to "Delaware", "DC" to "District of Columbia", "FL" to "Florida", "GA" to "Georgia",
    "HI" to "Hawaii", "ID" to "Idaho", "IL" to "Illinois", "IN" to "Indiana", "IA" to "Iowa", "KS" to "Kansas",
    "KY" to "Kentucky", "LA" to "Louisiana", "ME" to "Maine", "MD" to "Maryland", "MA" to "Massachusetts",
    "MI" to "Michigan", "MN" to "Minnesota", "MS" to "Mississippi", "MO" to "Missouri", "MT" to "Montana",
    "NE" to "Nebraska", "NV" to "Nevada", "NH" to "New Hampshire", "NJ" to "New Jersey", "NM" to "New Mexico",
    "NY" to "New York", "NC" to "North Carolina", "ND" to "North Dakota", "OH" to "Ohio", "OK" to "Oklahoma",
    "OR" to "Oregon", "PA" to "Pennsylvania", "RI" to "Rhode Island", "SC" to "South Carolina", "SD" to "South Dakota",
    "TN" to "Tennessee", "TX" to "Texas", "UT" to "Utah", "VT" to "Vermont", "VA" to "Virginia", "WA" to "Washington",
    "WV" to "West Virginia", "WI" to "Wisconsin", "WY" to "Wyoming", "PR" to "Puerto Rico",
)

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

    /** What a forecast request weighs in Open-Meteo's counting: its variables (hourly, current and daily) over 17 days. */
    val FORECAST_WEIGHT = OpenMeteoUse.weight(HOURLY.split(',').size + CURRENT.split(',').size + DAILY.split(',').size, 17)
    /** Air quality's: its variables over 4 days. */
    val AIR_WEIGHT = OpenMeteoUse.weight(8 + POLLEN.size + 2, 4)

    /**
     * The forecast: Open-Meteo's best match (the sharpest model for the place), one model's worth (about 5 of its free
     * calls: several models in one request cost that again for each; Blend averages in other providers instead).
     */
    fun forecast(lat: Double, lon: Double): Forecast = if (Samples.on) Samples.forecast(lat, lon) else parseForecast(Http.get(
        "https://api.open-meteo.com/v1/forecast?latitude=${coord(lat)}&longitude=${coord(lon)}&current=$CURRENT&hourly=$HOURLY" +
            "&daily=$DAILY&timezone=auto&forecast_days=16&past_days=1&timeformat=unixtime",
    ).also { OpenMeteoUse.record(FORECAST_WEIGHT) }, System.currentTimeMillis())

    fun air(lat: Double, lon: Double): Air = if (Samples.on) Samples.air(lat, lon) else parseAir(Http.get(
        "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=${coord(lat)}&longitude=${coord(lon)}" +
            "&current=us_aqi,european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide,sulphur_dioxide,carbon_monoxide," +
            POLLEN.joinToString(",") { "${it.first}_pollen" } +
            "&hourly=us_aqi,european_aqi&timezone=auto&forecast_days=4&timeformat=unixtime",
    ).also { OpenMeteoUse.record(AIR_WEIGHT) }, System.currentTimeMillis())

    /**
     * Places named [q] (20 at most). Open-Meteo matches names only, so "Phoenix Arizona" or "Paris, France" finds
     * nothing as typed: then the name alone is asked for (one more request), kept to those in that state or country.
     * Debug installs with sample data: none (the map's own cities stand in, Basemap.search).
     */
    fun search(q: String): List<Place> {
        if (Samples.on) return emptyList()
        fun ask(name: String) = parseSearch(Http.get(
            "https://geocoding-api.open-meteo.com/v1/search?name=${Http.enc(name)}&count=20&language=${com.jlees.miweather.ui.common.Words.locale.language}&format=json",
        ).also { OpenMeteoUse.record(1f) })
        val found = ask(q)
        val words = q.split(Regex("[,\\s]+")).filter { it.isNotBlank() }
        if (found.isNotEmpty() || words.size < 2) return found
        // the name as typed, less its last word (or words, after a comma), then the rest where it is
        val cut = if (',' in q) q.substringBefore(',').trim().split(Regex("\\s+")).size else words.size - 1
        return ask(words.take(cut).joinToString(" ")).filter { inPlace(it, words.drop(cut)) }
    }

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
        return Forecast(now, offset, (o["timezone"] as? JsonPrimitive)?.content ?: "UTC", current, hours, days, sources = listOf(OPEN_METEO))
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
}

/**
 * The date of a daily value: Open-Meteo gives each day as its local midnight in unix seconds, but [offset] is today's
 * offset, an hour off on the far side of a daylight-saving change; reading it at 6am keeps it on the right date.
 */
fun dateOf(midnight: Long, offset: Int): LocalDate = java.time.Instant.ofEpochSecond(midnight + offset + 6 * 3600).atOffset(java.time.ZoneOffset.UTC).toLocalDate()

object Nws {
    /**
     * NWS refuses requests without a user agent naming the app (Android's default "Dalvik/…" gets 403 Forbidden), so
     * its requests say which app they're from, and nothing about the phone or the person.
     */
    const val USER_AGENT = "mi-weather (github.com/mi-app-hub/mi-weather)"

    /**
     * The NWS's hourly forecast for a point (US places), about a week, metric, and its address and the place's time zone:
     * the address from a points lookup the first time ([known] after), as NWS asks.
     */
    fun hourly(lat: Double, lon: Double, known: String?): Triple<String, String?, List<PointHour>> {
        if (Samples.on) return Samples.nwsHourly(lat, lon)
        var zone: String? = null
        val url = known ?: json.parseToJsonElement(Http.get("https://api.weather.gov/points/${coord(lat)},${coord(lon)}", "application/geo+json", USER_AGENT))
            .jsonObject.obj("properties").let { pr -> zone = pr.str("timeZone"); pr.str("forecastHourly") } ?: throw IOException("no hourly forecast")
        return Triple(url, zone, parseHourly(Http.get("$url?units=si", "application/geo+json", USER_AGENT)))
    }

    /** The NWS's hourly forecast (asked for in metric) as [PointHour]s. */
    fun parseHourly(text: String): List<PointHour> {
        val periods = (json.parseToJsonElement(text).jsonObject.obj("properties")["periods"] as? JsonArray).orEmpty()
        return periods.mapNotNull { e ->
            val p = e.jsonObject
            val t = p.str("startTime")?.let { runCatching { OffsetDateTime.parse(it).toEpochSecond() }.getOrNull() } ?: return@mapNotNull null
            val temp = p.num("temperature")?.let { if (p.str("temperatureUnit") == "F") (it - 32) / 1.8 else it } ?: return@mapNotNull null
            // "13 km/h", or "10 to 15 km/h": the most it says
            val wind = p.str("windSpeed")?.let { w -> Regex("\\d+(\\.\\d+)?").findAll(w).lastOrNull()?.value?.toDouble()?.let { if ("mph" in w) it * 1.609 else it } }
            PointHour(
                t, temp, pop = p.obj("probabilityOfPrecipitation").num("value")?.toInt(), code = p.str("icon")?.let { nwsCode(it) },
                isDay = (p["isDaytime"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(), wind = wind,
                windDir = p.str("windDirection")?.let { compassDegrees(it) }, humidity = p.obj("relativeHumidity").num("value")?.toInt(),
                dew = p.obj("dewpoint").num("value"),
            )
        }
    }

    /** Active alerts for a point (US places only: NWS answers 404 or 400 elsewhere). */
    fun alerts(lat: Double, lon: Double): Alerts = if (Samples.on) Samples.alerts(lat, lon) else Alerts(System.currentTimeMillis(), parseAlerts(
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

    /**
     * The warnings for the radar's map: those NWS draws an outline for (storm-based: tornado, severe thunderstorm, flash
     * flood and the like), the whole country's in one request (about 170 KB on a quiet day; no place sent). Warnings
     * for whole forecast zones (winter storms, wind, fog) come without an outline and aren't asked for.
     */
    fun mapWarnings(): List<MapWarning> = parseMapWarnings(Http.get(
        "https://api.weather.gov/alerts/active?status=actual&message_type=alert,update&event=" +
            MAP_EVENTS.joinToString(",") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") },
        "application/geo+json", USER_AGENT,
    ))

    /** The kinds of warning NWS gives an outline (a polygon drawn by the forecaster around the storm). */
    val MAP_EVENTS = listOf(
        "Tornado Warning", "Severe Thunderstorm Warning", "Flash Flood Warning", "Flood Warning", "Flood Advisory",
        "Snow Squall Warning", "Extreme Wind Warning", "Dust Storm Warning", "Special Marine Warning", "Special Weather Statement",
    )

    /** NWS's active alerts as [MapWarning]s: only those with an outline (a Polygon or MultiPolygon). */
    fun parseMapWarnings(text: String): List<MapWarning> {
        val features = (json.parseToJsonElement(text).jsonObject["features"] as? JsonArray) ?: return emptyList()
        fun ring(e: JsonElement): DoubleArray? = (e as? JsonArray)?.let { pts ->
            val out = DoubleArray(pts.size * 2)
            for ((k, pt) in pts.withIndex()) {
                val a = pt as? JsonArray ?: return null
                out[2 * k] = (a.getOrNull(0) as? JsonPrimitive)?.content?.toDoubleOrNull() ?: return null
                out[2 * k + 1] = (a.getOrNull(1) as? JsonPrimitive)?.content?.toDoubleOrNull() ?: return null
            }
            out.takeIf { pts.size >= 3 }
        }
        return features.mapNotNull { f ->
            val p = (f.jsonObject["properties"] as? JsonObject) ?: return@mapNotNull null
            if (p.str("status") != "Actual") return@mapNotNull null
            val g = f.jsonObject["geometry"] as? JsonObject ?: return@mapNotNull null
            val coords = g["coordinates"] as? JsonArray ?: return@mapNotNull null
            val rings = when (g.str("type")) {
                "Polygon" -> coords.mapNotNull(::ring)
                "MultiPolygon" -> coords.flatMap { poly -> (poly as? JsonArray).orEmpty().mapNotNull(::ring) }
                else -> emptyList()
            }
            if (rings.isEmpty()) return@mapNotNull null
            MapWarning(
                p.str("id") ?: return@mapNotNull null, p.str("event").orEmpty(), p.str("headline").orEmpty(), p.str("areaDesc").orEmpty(),
                p.str("description").orEmpty().unwrap(), p.str("instruction").orEmpty().unwrap(), p.time("ends") ?: p.time("expires"), rings,
            )
        }
    }

    private fun JsonObject.time(k: String) = str(k)?.let { runCatching { OffsetDateTime.parse(it).toEpochSecond() }.getOrNull() }

    /** NWS wraps its text at about 70 characters; joined back into paragraphs so it fits any screen. */
    private fun String.unwrap() = split(Regex("\n\\s*\n")).joinToString("\n\n") { it.replace(Regex("\\s*\n\\s*"), " ").trim() }.trim()
}

/**
 * The US radar, from the Iowa Environmental Mesonet (Iowa State University; free, keyless; public domain; no set limit, but a university's server, so only what's on screen is asked for: Settings › Radar › Source › NOAA, the default): NOAA's NEXRAD composite of the
 * lower 48 states every 5 minutes, and NOAA's HRRR model's forecast reflectivity with precipitation type, every 15
 * minutes to 18 hours from each hourly run. Timestamped tiles never change: the composite's are kept on the phone.
 */
object Iem {
    private const val TILES = "https://mesonet.agron.iastate.edu"
    /** Where the composite and the HRRR forecast reach (west, south, east, north, degrees). */
    const val WEST = -126.0; const val SOUTH = 23.0; const val EAST = -65.0; const val NORTH = 50.0

    /**
     * The NEXRAD composite at [time] (unix seconds, on a 5-minute step). The last half hour's from the service's short
     * cache (its long one can be a few minutes behind the newest, and answers 503 meanwhile); older ones from the long.
     */
    fun n0q(time: Long, z: Int, x: Int, y: Int, now: Long = System.currentTimeMillis() / 1000) =
        "$TILES/${if (now - time < 1800) "cache" else "c"}/tile.py/1.0.0/ridge::USCOMP-N0Q-${stamp(time)}/$z/$x/$y.png"

    /** The HRRR run made at [init] (unix seconds), [minute] minutes on (0 … 1080, in 15s), rain and snow told apart. */
    fun refp(init: Long, minute: Int, z: Int, x: Int, y: Int) =
        "$TILES/cache/tile.py/1.0.0/hrrr::REFP-F${"%04d".format(java.util.Locale.US, minute)}-${stamp(init)}/$z/$x/$y.png"

    /** The newest composite's time (unix seconds). */
    fun latest(): Long = parseLatest(Http.get("$TILES/json/tms.json"))

    /** The newest HRRR run's start (unix seconds). */
    fun hrrrRun(): Long = parseRun(Http.get("$TILES/data/gis/images/4326/hrrr/refd_1080.json"))

    fun parseLatest(text: String): Long {
        val s = json.parseToJsonElement(text).jsonObject.arr("services").map { it.jsonObject }
            .firstOrNull { (it["id"] as? JsonPrimitive)?.content == "ridge_uscomp_n0q" } ?: throw IOException("no composite")
        return java.time.Instant.parse((s["utc_valid"] as? JsonPrimitive)?.content ?: throw IOException("no time")).epochSecond
    }

    fun parseRun(text: String): Long =
        java.time.Instant.parse((json.parseToJsonElement(text).jsonObject["model_init_utc"] as? JsonPrimitive)?.content ?: throw IOException("no run")).epochSecond

    private fun stamp(t: Long) = java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmm").withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.ofEpochSecond(t))
}

/**
 * MET Norway's forecast (api.met.no, Norway's weather service; yr.no's): free, worldwide, about 9 days (hourly, then
 * six-hourly). Its terms: name the app and a contact in every request, and keep a forecast at least 3 hours outside the
 * Nordic countries before asking again (the caller keeps it: [MET_FRESH_MS]).
 */
object MetNo {
    const val USER_AGENT = "mi-weather github.com/mi-app-hub/mi-weather"

    fun forecast(lat: Double, lon: Double): List<PointHour> = if (Samples.on) Samples.met(lat, lon) else parse(Http.get(
        "https://api.met.no/weatherapi/locationforecast/2.0/complete?lat=${coord(lat)}&lon=${coord(lon)}", "application/json", USER_AGENT,
    ))

    /** Its answer as [PointHour]s: each step's instant values, and the next hour's (or, six-hourly, the next six's) weather. */
    fun parse(text: String): List<PointHour> {
        val series = (json.parseToJsonElement(text).jsonObject.obj("properties")["timeseries"] as? JsonArray).orEmpty()
        val out = ArrayList<PointHour>()
        for ((k, e) in series.withIndex()) {
            val o = e.jsonObject
            val t = o.str("time")?.let { runCatching { OffsetDateTime.parse(it).toEpochSecond() }.getOrNull() } ?: continue
            val d = o.obj("data"); val now = d.obj("instant").obj("details")
            val temp = now.num("air_temperature") ?: continue
            // the step to the next one: an hour while it's hourly, then six
            val next = (series.getOrNull(k + 1) as? JsonObject)?.str("time")?.let { runCatching { OffsetDateTime.parse(it).toEpochSecond() }.getOrNull() }
            val one = d.obj("next_1_hours"); val six = d.obj("next_6_hours")
            val span = if ((next != null && next - t >= 6 * 3600) || one.isEmpty()) 6 else 1
            val ahead = if (span == 1 && one.isNotEmpty()) one else six
            val symbol = ahead.obj("summary").str("symbol_code")
            val amount = ahead.obj("details").num("precipitation_amount")
            out += PointHour(
                t, temp, pop = ahead.obj("details").num("probability_of_precipitation")?.toInt(),
                precip = amount?.let { if (ahead === six) it / 6 else it }, code = symbol?.let { metCode(it) },
                isDay = symbol?.let { if (it.endsWith("_night")) false else if (it.endsWith("_day")) true else null },
                wind = now.num("wind_speed")?.let { it * 3.6 }, windDir = now.num("wind_from_direction")?.toInt(),
                gusts = now.num("wind_speed_of_gust")?.let { it * 3.6 }, humidity = now.num("relative_humidity")?.toInt(),
                dew = now.num("dew_point_temperature"), pressure = now.num("air_pressure_at_sea_level"),
                cloud = now.num("cloud_area_fraction")?.toInt(),
                // (no UV: MET's is a clear sky's, too high on a cloudy day, which set off the UV notice and cost Best Time)
                max6 = six.obj("details").num("air_temperature_max"), min6 = six.obj("details").num("air_temperature_min"), span = span,
            )
        }
        return out
    }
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
    /**
     * A frame's tile in Universal Blue (2), smoothed, with snow in its own colours ("1_1"): each pixel matches one colour
     * of RainViewer's rain or snow scale (Palette.kt), which the radar reads to draw rain and snow as layers of their own.
     * The scheme is asked for by name: the free pictures come only in Universal Blue now, and asking for another would
     * break the reading if that ever changed back.
     */
    fun tile(host: String, f: RadarFrame, z: Int, x: Int, y: Int, size: Int = 256) = "$host${f.path}/$size/$z/$x/$y/2/1_1.png"

    /**
     * Where RainViewer has radar ([size]-pixel tiles at zoom [z]): see-through where it does, black where it doesn't (the
     * radar's forecast stands in there). It changes only as radars are added, so it's kept on the phone.
     */
    fun coverage(z: Int, x: Int, y: Int, size: Int = 256) = "https://tilecache.rainviewer.com/v2/coverage/0/$size/$z/$x/$y/0/0_0.png"
}

// ---- small JSON helpers (lenient: a missing or null value is a default, never a crash)


// (an hourly or daily block of Open-Meteo's answer, read leniently: a missing or null value is a default)
private fun JsonObject.d(k: String, i: Int) = dn(k, i) ?: 0.0
private fun JsonObject.i(k: String, i: Int) = dn(k, i)?.toInt() ?: 0
private fun JsonObject.l(k: String, i: Int) = dn(k, i)?.toLong() ?: 0L

private fun JsonObject.obj(k: String) = (this[k] as? JsonObject) ?: JsonObject(emptyMap())
private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
private fun JsonObject.num(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull
private fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray) ?: emptyList()
private fun JsonObject.longs(k: String) = arr(k).map { (it as? JsonPrimitive)?.longOrNull ?: 0L }
private fun JsonObject.dn(k: String, i: Int) = (arr(k).getOrNull(i) as? JsonPrimitive)?.doubleOrNull
