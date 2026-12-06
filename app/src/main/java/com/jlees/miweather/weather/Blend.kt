// The forecast from more than one provider, gently: Open-Meteo's (the full detail, one model's worth of its free calls)
// averaged with MET Norway's everywhere and the US National Weather Service's in the US, hour by hour, where they
// overlap (the temperature, the chance of rain and the wind: the numbers where independent forecasts averaged beat any
// one of them most reliably); and, when Open-Meteo can't be had (its free limit is per network), the forecast made from
// the other two alone. Pure: the fetching is in Stores.kt, the reading in Sources.kt.
package com.jlees.miweather.weather

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** MET Norway's forecast is kept this long before it's asked for again (its terms, outside the Nordic countries). */
const val MET_FRESH_MS = 3 * 3_600_000L
/** The NWS's hourly forecast, likewise (it updates about hourly; asked no more than this). */
const val NWS_FRESH_MS = 60 * 60_000L
/** Another source's forecast older than this isn't averaged in or stood on. */
const val OTHERS_STALE_MS = 12 * 3_600_000L

/** The other sources' hours still worth using at [now] (ms): each source fetched within [OTHERS_STALE_MS], named. */
fun OtherForecasts.usable(now: Long): List<Pair<String, List<PointHour>>> = listOfNotNull(
    (MET_NORWAY to met).takeIf { met.isNotEmpty() && now - metAt < OTHERS_STALE_MS },
    (NWS_NAME to nws).takeIf { nws.isNotEmpty() && now - nwsAt < OTHERS_STALE_MS },
)

/**
 * [om] averaged with [others] hour by hour where they give the same hour: the temperature (what it feels like moving
 * with it), the chance of rain and the wind, each the middle of the sources'; the rest (the sky, amounts, UV…) stays
 * Open-Meteo's. Each day's high and low move as its warmest and coolest hours did, for days the others cover by the
 * hour; now moves as this hour did. Without others, [om] as it was.
 */
fun blendForecast(om: Forecast, others: List<Pair<String, List<PointHour>>>): Forecast {
    val used = others.filter { it.second.isNotEmpty() }
    val byTime = used.map { (_, hs) -> hs.filter { it.span == 1 }.associateBy { it.time } }
    var any = false
    val hours = om.hours.map { h ->
        val at = byTime.mapNotNull { it[h.time] }
        if (at.isEmpty()) h else {
            any = true
            val temp = median(listOf(h.temp) + at.map { it.temp })!!
            h.copy(
                temp = temp, feels = h.feels + (temp - h.temp),
                pop = median((listOf(h.pop) + at.mapNotNull { it.pop }).map { it.toDouble() })!!.roundToInt(),
                wind = median(listOf(h.wind) + at.mapNotNull { it.wind })!!,
            )
        }
    }
    if (!any) return om
    val zone = om.zone
    val days = om.days.map { d ->
        val idx = om.hours.indices.filter { Instant.ofEpochSecond(om.hours[it].time).atZone(zone).toLocalDate().toString() == d.date }
        // (only days the others cover by the hour, most of it: a few hours' highs aren't a day's)
        if (idx.count { hours[it] !== om.hours[it] } < 18) d else {
            val dHi = idx.maxOf { hours[it].temp } - idx.maxOf { om.hours[it].temp }
            val dLo = idx.minOf { hours[it].temp } - idx.minOf { om.hours[it].temp }
            val dPop = idx.maxOf { hours[it].pop } - idx.maxOf { om.hours[it].pop }
            d.copy(hi = d.hi + dHi, lo = d.lo + dLo, feelsHi = d.feelsHi + dHi, feelsLo = d.feelsLo + dLo, pop = (d.pop + dPop).coerceIn(0, 100))
        }
    }
    val c = om.current
    val k = om.hours.indexOfLast { it.time <= c.time }.takeIf { it >= 0 }
    val dNow = k?.let { hours[it].temp - om.hours[it].temp } ?: 0.0
    return om.copy(
        current = c.copy(temp = c.temp + dNow, feels = c.feels + dNow), hours = hours, days = days,
        sources = listOf(OPEN_METEO) + used.map { it.first },
    )
}

/**
 * The forecast made from [others] alone, when Open-Meteo can't be had: their hours from now on, the temperature, chance
 * of rain and wind the middle of theirs where they overlap, the rest the first's that says (MET Norway's, which says the
 * most); days gathered from the hours in [zone], the sun's times worked out for [lat], [lon]. Null with nothing to go on.
 */
fun forecastFrom(others: List<Pair<String, List<PointHour>>>, zone: ZoneId, lat: Double, lon: Double, now: Long, blended: Boolean): Forecast? {
    val used = others.filter { it.second.isNotEmpty() }
    if (used.isEmpty()) return null
    val nowS = now / 1000
    val times = used.flatMap { (_, hs) -> hs.map { it.time } }.filter { it >= nowS - 3600 }.distinct().sorted()
    val maps = used.map { (_, hs) -> hs.associateBy { it.time } }
    fun dateOf(t: Long) = Instant.ofEpochSecond(t).atZone(zone).toLocalDate()
    val sun = HashMap<LocalDate, Pair<Long, Long>?>()
    fun sunOn(d: LocalDate) = sun.getOrPut(d) { sunTimes(d, lat, lon) }
    fun dayAt(t: Long): Boolean {
        val s = sunOn(dateOf(t)) ?: return kotlin.math.abs(lat) < 66 || (dateOf(t).monthValue in 4..9) == (lat > 0)
        return t in s.first until s.second
    }
    val points = times.map { t -> t to maps.mapNotNull { it[t] } }.filter { it.second.isNotEmpty() }
    if (points.isEmpty()) return null
    val hours = points.map { (t, at) ->
        fun <T> first(f: (PointHour) -> T?): T? = at.firstNotNullOfOrNull(f)
        val temp = median(at.map { it.temp })!!
        val humidity = first { it.humidity } ?: 70
        val wind = median(at.mapNotNull { it.wind }) ?: 0.0
        Hour(
            t, temp, apparent(temp, humidity, wind), median(at.mapNotNull { it.pop?.toDouble() })?.roundToInt() ?: 0,
            first { it.precip } ?: 0.0, first { it.code } ?: 3, first { it.isDay } ?: dayAt(t), wind, first { it.windDir } ?: 0,
            first { it.gusts } ?: wind, humidity, first { it.dew } ?: dewPoint(temp, humidity), first { it.uv } ?: 0.0, null,
            first { it.pressure } ?: 0.0, first { it.cloud } ?: 0,
        ) to (first { it.span } ?: 1)
    }
    val days = hours.groupBy { dateOf(it.first.time) }.map { (date, hs) ->
        val hh = hs.map { it.first }
        fun spanOf(h: Hour) = hs.first { it.first === h }.second
        // (a step's six-hour max and min only when those six hours end within the day: MET gives them on its hourly steps
        // too, and the evening's took in tomorrow morning's low, found 2026-12-06)
        val sixes = points.filter { dateOf(it.first) == date && dateOf(it.first + 6 * 3600 - 1) == date }.flatMap { it.second }
        val hi = (hh.map { it.temp } + sixes.mapNotNull { it.max6 }).max(); val lo = (hh.map { it.temp } + sixes.mapNotNull { it.min6 }).min()
        val s = sunOn(date)
        val windiest = hh.maxBy { it.wind }
        Day(
            date.toString(), sky(hh.filter { it.isDay }.ifEmpty { hh }.map { it.code }, null) ?: 3, hi, lo,
            hh.maxOf { it.feels } + (hi - hh.maxOf { it.temp }), hh.minOf { it.feels } + (lo - hh.minOf { it.temp }),
            s?.first ?: 0, s?.second ?: 0, s?.let { (it.second - it.first).toDouble() } ?: 0.0, hh.maxOf { it.uv },
            hh.sumOf { it.precip * spanOf(it) }, hh.maxOf { it.pop }, hh.filter { it.precip >= 0.1 }.sumOf { spanOf(it) }.toDouble(),
            hh.filter { isSnow(it.code) }.sumOf { it.precip * spanOf(it) * 0.7 },
            windiest.wind, hh.maxOf { it.gusts }, windiest.windDir,
        )
    }
    val h0 = hours.first().first
    // (UV only when a source gave it, else none: the card read "0 · Low" at noon; pressure 0 when none did, the card left out)
    val uv0 = points.first().second.firstNotNullOfOrNull { it.uv }
    val current = Current(nowS, h0.temp, h0.feels, h0.humidity, h0.dew, h0.code, h0.isDay, h0.precip, h0.cloud, h0.pressure, h0.wind, h0.windDir, h0.gusts, null, uv0)
    val offset = zone.rules.getOffset(Instant.ofEpochMilli(now)).totalSeconds
    return Forecast(now, offset, zone.id, current, hours.map { it.first }, days, blended = blended, sources = used.map { it.first })
}

/** What [temp] (°C) feels like at [humidity] % and [windKmh] (Steadman's apparent temperature, as Open-Meteo gives it). */
fun apparent(temp: Double, humidity: Int, windKmh: Double): Double {
    val e = humidity / 100.0 * 6.105 * exp(17.27 * temp / (237.7 + temp))
    return temp + 0.33 * e - 0.70 * (windKmh / 3.6) - 4.0
}

/** The dew point (°C) of air at [temp] (°C) and [humidity] % (Magnus). */
fun dewPoint(temp: Double, humidity: Int): Double {
    val g = kotlin.math.ln(humidity.coerceIn(1, 100) / 100.0) + 17.62 * temp / (243.12 + temp)
    return 243.12 * g / (17.62 - g)
}

/**
 * Sunrise and sunset on [date] at [lat], [lon] (unix seconds; NOAA's simple solar equations, within a minute or two), or
 * null when the sun doesn't rise or set that day.
 */
fun sunTimes(date: LocalDate, lat: Double, lon: Double): Pair<Long, Long>? {
    val g = 2 * Math.PI / 365 * (date.dayOfYear - 1)
    val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
    val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
    val phi = Math.toRadians(lat)
    val x = cos(Math.toRadians(90.833)) / (cos(phi) * cos(decl)) - tan(phi) * tan(decl)
    if (x !in -1.0..1.0) return null
    val ha = Math.toDegrees(acos(x))
    // minutes from midnight UTC, the date taken as the place's (near enough: a few hours of longitude either way)
    val midnight = date.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
    return (midnight + ((720 - 4 * (lon + ha) - eq) * 60).toLong()) to (midnight + ((720 - 4 * (lon - ha) - eq) * 60).toLong())
}

/** MET Norway's weather symbol ("lightrainshowers_day") as the WMO code the app shows. */
fun metCode(symbol: String): Int {
    val s = symbol.substringBefore('_')
    return when {
        "thunder" in s -> 95
        s == "clearsky" -> 0
        s == "fair" -> 1
        s == "partlycloudy" -> 2
        s == "cloudy" -> 3
        s == "fog" -> 45
        s.startsWith("heavysleet") || s.startsWith("sleet") || s.startsWith("lightsleet") -> 67
        s == "heavysnowshowers" -> 86
        s == "lightsnowshowers" || s == "snowshowers" -> 85
        s == "heavysnow" -> 75
        s == "snow" -> 73
        s == "lightsnow" -> 71
        s == "heavyrainshowers" -> 82
        s == "rainshowers" -> 81
        s == "lightrainshowers" -> 80
        s == "heavyrain" -> 65
        s == "rain" -> 63
        s == "lightrain" -> 61
        else -> 3
    }
}

/** The NWS's icon address (".../icons/land/day/rain_showers,40?size=small") as the WMO code the app shows. */
fun nwsCode(icon: String): Int {
    val kind = icon.substringBefore('?').substringAfterLast('/').substringBefore(',')
    return when (kind) {
        "skc", "hot", "cold" -> 0
        "few" -> 1
        "sct" -> 2
        "bkn", "ovc", "wind_skc", "wind_few", "wind_sct", "wind_bkn", "wind_ovc", "smoke", "dust", "haze" -> if (kind.endsWith("bkn") || kind.endsWith("ovc")) 3 else 2
        "fog" -> 45
        "rain", "rain_showers_hi" -> 61
        "rain_showers" -> 80
        "tsra", "tsra_sct", "tsra_hi", "tornado", "hurricane", "tropical_storm" -> 95
        "snow", "blizzard" -> 73
        "rain_snow", "snow_sleet", "rain_sleet", "sleet", "fzra", "rain_fzra", "snow_fzra" -> 67
        else -> 3
    }
}

/** A compass point ("NW", "SSE") as degrees the wind comes from. */
fun compassDegrees(point: String): Int? {
    val points = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
    return points.indexOf(point.trim().uppercase()).takeIf { it >= 0 }?.let { (it * 22.5).roundToInt() }
}

/** The middle value (the mean of the two middle ones for an even count), or null with none. */
fun median(v: List<Double>): Double? {
    if (v.isEmpty()) return null
    val s = v.sorted(); val m = s.size / 2
    return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
}

/** The sky most agree on: [best] when it's among the most common, else the stormier (WMO codes rise with severity). */
fun sky(codes: List<Int>, best: Int?): Int? {
    if (codes.isEmpty()) return best
    val counts = codes.groupingBy { it }.eachCount(); val top = counts.values.max()
    return if (best != null && counts[best] == top) best else counts.filterValues { it == top }.keys.max()
}
