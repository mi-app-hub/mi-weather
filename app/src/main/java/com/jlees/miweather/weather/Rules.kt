// The decisions behind what mi. Weather shows, as pure functions (no Android, no state), each one unit-tested in
// RulesTest: what a weather code means and how it's drawn, unit conversion and formatting, what a number means (UV,
// air quality, wind, humidity, pollen), the moon, the line that sums up what's coming, the sky's colour, and when to
// fetch again. The explanations here are what make the app self-contained: every number comes with what it means.
package com.jlees.miweather.weather

import com.jlees.miweather.data.DistanceUnit
import com.jlees.miweather.data.PressureUnit
import com.jlees.miweather.data.RainUnit
import com.jlees.miweather.data.TempUnit
import com.jlees.miweather.data.WindUnit
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

// ---- conditions (WMO weather codes, as Open-Meteo sends them)

enum class Sky { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, HEAVY_RAIN, FREEZING, SNOW, HEAVY_SNOW, STORM }

data class Condition(val label: String, val sky: Sky, val day: String, val night: String) {
    fun symbol(isDay: Boolean) = if (isDay) day else night
}

fun condition(code: Int): Condition = when (code) {
    0 -> Condition("Clear", Sky.CLEAR, "clear_day", "clear_night")
    1 -> Condition("Mostly Clear", Sky.CLEAR, "clear_day", "clear_night")
    2 -> Condition("Partly Cloudy", Sky.PARTLY, "partly_cloudy_day", "partly_cloudy_night")
    3 -> Condition("Cloudy", Sky.CLOUDY, "cloud", "cloud")
    45 -> Condition("Fog", Sky.FOG, "foggy", "foggy")
    48 -> Condition("Freezing Fog", Sky.FOG, "foggy", "foggy")
    51 -> Condition("Light Drizzle", Sky.DRIZZLE, "rainy_light", "rainy_light")
    53 -> Condition("Drizzle", Sky.DRIZZLE, "rainy_light", "rainy_light")
    55 -> Condition("Heavy Drizzle", Sky.DRIZZLE, "rainy", "rainy")
    56, 57 -> Condition("Freezing Drizzle", Sky.FREEZING, "weather_mix", "weather_mix")
    61 -> Condition("Light Rain", Sky.RAIN, "rainy_light", "rainy_light")
    63 -> Condition("Rain", Sky.RAIN, "rainy", "rainy")
    65 -> Condition("Heavy Rain", Sky.HEAVY_RAIN, "rainy_heavy", "rainy_heavy")
    66, 67 -> Condition("Freezing Rain", Sky.FREEZING, "weather_mix", "weather_mix")
    71 -> Condition("Light Snow", Sky.SNOW, "weather_snowy", "weather_snowy")
    73 -> Condition("Snow", Sky.SNOW, "snowing", "snowing")
    75 -> Condition("Heavy Snow", Sky.HEAVY_SNOW, "snowing_heavy", "snowing_heavy")
    77 -> Condition("Snow Grains", Sky.SNOW, "weather_snowy", "weather_snowy")
    80 -> Condition("Light Showers", Sky.RAIN, "rainy_light", "rainy_light")
    81 -> Condition("Showers", Sky.RAIN, "rainy", "rainy")
    82 -> Condition("Heavy Showers", Sky.HEAVY_RAIN, "rainy_heavy", "rainy_heavy")
    85 -> Condition("Snow Showers", Sky.SNOW, "weather_snowy", "weather_snowy")
    86 -> Condition("Heavy Snow Showers", Sky.HEAVY_SNOW, "snowing_heavy", "snowing_heavy")
    95 -> Condition("Thunderstorm", Sky.STORM, "thunderstorm", "thunderstorm")
    96, 99 -> Condition("Thunderstorm with Hail", Sky.STORM, "weather_hail", "weather_hail")
    else -> Condition("Unknown", Sky.CLOUDY, "cloud", "cloud")
}

/** Whether a code means something falls from the sky, and what to call it in a sentence. */
fun precipWord(code: Int): String? = when (condition(code).sky) {
    Sky.SNOW, Sky.HEAVY_SNOW -> "Snow"
    Sky.FREEZING -> "Freezing rain"
    Sky.STORM -> "Storms"
    Sky.DRIZZLE -> "Drizzle"
    Sky.RAIN, Sky.HEAVY_RAIN -> "Rain"
    else -> null
}

/**
 * The colour of the sky: the soft band at the top of the home page and the status bar over it (ARGB). Night is a deep
 * blue whatever the clouds; by day it greys as the weather gets worse.
 */
fun skyColor(code: Int, isDay: Boolean): Long {
    val sky = condition(code).sky
    if (!isDay) return if (sky == Sky.CLEAR || sky == Sky.PARTLY) 0xFF1B2445 else 0xFF262B3A
    return when (sky) {
        Sky.CLEAR -> 0xFF4A9BE8
        Sky.PARTLY -> 0xFF6FA6D6
        Sky.CLOUDY, Sky.FOG -> 0xFF8E9AAB
        Sky.DRIZZLE, Sky.RAIN, Sky.FREEZING -> 0xFF62758A
        Sky.HEAVY_RAIN, Sky.STORM -> 0xFF4C5468
        Sky.SNOW, Sky.HEAVY_SNOW -> 0xFFB4C3D6
    }
}

// ---- units: everything is stored metric, converted only to show

fun TempUnit.of(c: Double) = if (this == TempUnit.F) c * 9 / 5 + 32 else c
fun WindUnit.of(kmh: Double) = when (this) { WindUnit.KMH -> kmh; WindUnit.MPH -> kmh / 1.609344; WindUnit.MS -> kmh / 3.6; WindUnit.KN -> kmh / 1.852 }
fun RainUnit.of(mm: Double) = if (this == RainUnit.IN) mm / 25.4 else mm
fun PressureUnit.of(hpa: Double) = when (this) { PressureUnit.HPA -> hpa; PressureUnit.INHG -> hpa * 0.0295300; PressureUnit.MMHG -> hpa * 0.750062 }
fun DistanceUnit.of(m: Double) = if (this == DistanceUnit.MI) m / 1609.344 else m / 1000

/** The units to show in: each as chosen in Settings, or (Auto) the phone's region's. */
fun com.jlees.miweather.data.Settings.units() =
    Units.resolve(java.util.Locale.getDefault().country, tempUnit, windUnit, rainUnit, pressureUnit, distanceUnit)

/** The resolved units: each chosen in Settings, or (Auto) the phone's region's. */
data class Units(val temp: TempUnit, val wind: WindUnit, val rain: RainUnit, val pressure: PressureUnit, val distance: DistanceUnit) {
    /** "72°" (the unit's letter is left out: the page says it once). */
    fun t(c: Double) = "${temp.of(c).roundToInt()}°"
    /** A temperature difference: "4°" (no +32 for Fahrenheit). */
    fun tDelta(c: Double) = "${abs(if (temp == TempUnit.F) c * 9 / 5 else c).roundToInt()}°"
    fun windSpeed(kmh: Double) = "${wind.of(kmh).roundToInt()} ${wind.label}"
    fun rainAmount(mm: Double): String {
        val v = rain.of(mm)
        return if (rain == RainUnit.IN) (if (v > 0 && v < 0.01) "<0.01 in" else "%.2f in".format(v)) else (if (v > 0 && v < 0.1) "<0.1 mm" else "%.1f mm".format(v))
    }
    fun snowAmount(cm: Double) = if (rain == RainUnit.IN) "%.1f in".format(cm / 2.54) else "%.1f cm".format(cm)
    fun press(hpa: Double) = when (pressure) {
        PressureUnit.HPA -> "${hpa.roundToInt()} hPa"
        PressureUnit.INHG -> "%.2f inHg".format(pressure.of(hpa))
        PressureUnit.MMHG -> "${pressure.of(hpa).roundToInt()} mmHg"
    }
    fun dist(m: Double): String {
        val v = distance.of(m)
        return if (v >= 10) "${v.roundToInt()} ${distance.label}" else "%.1f %s".format(v, distance.label)
    }

    companion object {
        /** The countries that measure in Fahrenheit, miles and inches. */
        private val IMPERIAL = setOf("US", "LR", "MM", "PR", "GU", "VI", "AS", "MP", "BS", "BZ", "KY", "PW", "FM", "MH")
        fun resolve(country: String, temp: TempUnit?, wind: WindUnit?, rain: RainUnit?, pressure: PressureUnit?, distance: DistanceUnit?): Units {
            val imp = country.uppercase() in IMPERIAL
            return Units(
                temp ?: if (imp) TempUnit.F else TempUnit.C,
                wind ?: if (imp || country.uppercase() == "GB") WindUnit.MPH else WindUnit.KMH,
                rain ?: if (imp) RainUnit.IN else RainUnit.MM,
                pressure ?: if (imp) PressureUnit.INHG else PressureUnit.HPA,
                distance ?: if (imp || country.uppercase() == "GB") DistanceUnit.MI else DistanceUnit.KM,
            )
        }
    }
}

// ---- what a number means

data class Level(val label: String, val advice: String, val step: Int)

/** UV index, in WHO's categories. */
fun uvLevel(uv: Double): Level = when {
    uv < 3 -> Level("Low", "No protection needed for most people.", 0)
    uv < 6 -> Level("Moderate", "Wear sunscreen and a hat if you're out for long around midday.", 1)
    uv < 8 -> Level("High", "Cover up, wear SPF 30+ and seek shade from late morning to mid afternoon.", 2)
    uv < 11 -> Level("Very High", "Unprotected skin burns quickly. Avoid the midday sun.", 3)
    else -> Level("Extreme", "Skin can burn in minutes. Stay inside or in shade around midday.", 4)
}

/** The US EPA's Air Quality Index. */
fun usAqiLevel(aqi: Int): Level = when {
    aqi <= 50 -> Level("Good", "Air quality is satisfactory and poses little or no risk.", 0)
    aqi <= 100 -> Level("Moderate", "Fine for most. People unusually sensitive to air pollution may want to take it easy outside.", 1)
    aqi <= 150 -> Level("Unhealthy for Sensitive Groups", "Children, older adults and people with heart or lung conditions should cut back on long or hard exercise outside.", 2)
    aqi <= 200 -> Level("Unhealthy", "Everyone may begin to feel effects. Sensitive groups should avoid long time outside.", 3)
    aqi <= 300 -> Level("Very Unhealthy", "A health alert: everyone should limit time outside.", 4)
    else -> Level("Hazardous", "Health warnings of emergency conditions. Stay inside with windows closed.", 5)
}

/** The European Environment Agency's Air Quality Index. */
fun euAqiLevel(aqi: Int): Level = when {
    aqi <= 20 -> Level("Good", "Enjoy your usual outdoor activities.", 0)
    aqi <= 40 -> Level("Fair", "Enjoy your usual outdoor activities.", 1)
    aqi <= 60 -> Level("Moderate", "Consider cutting back on hard outdoor activity if you have symptoms.", 2)
    aqi <= 80 -> Level("Poor", "Consider cutting back on outdoor activity, especially if you're sensitive.", 3)
    aqi <= 100 -> Level("Very Poor", "Cut back on outdoor activity. Sensitive groups should avoid it.", 4)
    else -> Level("Extremely Poor", "Avoid outdoor activity.", 5)
}

/** Which index a place uses: the EPA's in the US and its territories, the EEA's elsewhere. */
fun usesUsAqi(country: String) = country.uppercase() in setOf("US", "PR", "GU", "VI", "AS", "MP")

/** Pollen counts (grains/m³) by the US National Allergy Bureau's thresholds for trees, grass and weeds. */
fun pollenLevel(type: String, grains: Double): Level {
    val (low, moderate, high) = when (type) {
        "Grass" -> Triple(5.0, 20.0, 200.0)
        "Mugwort", "Ragweed" -> Triple(10.0, 50.0, 500.0)
        else -> Triple(15.0, 90.0, 1500.0) // trees: alder, birch, olive
    }
    return when {
        grains < 1 -> Level("None", "", 0)
        grains < low -> Level("Low", "Only the most sensitive notice it.", 1)
        grains < moderate -> Level("Moderate", "Many people with this allergy have symptoms.", 2)
        grains < high -> Level("High", "Most people with this allergy have symptoms.", 3)
        else -> Level("Very High", "Almost everyone with this allergy has symptoms, some severe.", 4)
    }
}

/** Beaufort scale from km/h: its number and what it looks like. */
fun beaufort(kmh: Double): Pair<Int, String> {
    val limits = listOf(1.0, 6.0, 12.0, 20.0, 29.0, 39.0, 50.0, 62.0, 75.0, 89.0, 103.0, 118.0)
    val words = listOf(
        "Calm: smoke rises straight up", "Light air: smoke drifts", "Light breeze: leaves rustle, you feel it on your face",
        "Gentle breeze: leaves and small twigs move", "Moderate breeze: dust and loose paper lift", "Fresh breeze: small trees sway",
        "Strong breeze: large branches move, umbrellas are hard to use", "Near gale: whole trees move, walking is an effort",
        "Gale: twigs break off trees", "Strong gale: slight damage to buildings", "Storm: trees uprooted", "Violent storm: widespread damage",
        "Hurricane force: devastation",
    )
    val n = limits.indexOfFirst { kmh < it }.let { if (it < 0) 12 else it }
    return n to words[n]
}

/** The 16 points of the compass, for where the wind comes from. */
fun compass(deg: Int): String = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")[((deg % 360 + 360) % 360 * 16 + 180) / 360 % 16]

/** How the air feels by its dew point (°C): what humidity alone doesn't tell you. */
fun dewComfort(dewC: Double): String = when {
    dewC < 10 -> "Dry"
    dewC < 16 -> "Comfortable"
    dewC < 19 -> "A little sticky"
    dewC < 22 -> "Humid"
    dewC < 24 -> "Oppressive"
    else -> "Miserable"
}

fun visibilityWord(m: Double): String = when {
    m < 1000 -> "Fog: under a kilometre"
    m < 4000 -> "Poor"
    m < 10000 -> "Moderate"
    m < 20000 -> "Good"
    else -> "Very clear"
}

enum class Trend(val label: String, val symbol: String) { RISING("Rising", "trending_up"), FALLING("Falling", "trending_down"), STEADY("Steady", "trending_flat") }

/** Pressure over the last three hours: falling usually brings worse weather, rising better. */
fun pressureTrend(hours: List<Hour>, now: Long): Trend {
    val cur = hours.lastOrNull { it.time <= now } ?: return Trend.STEADY
    val before = hours.lastOrNull { it.time <= now - 3 * 3600 } ?: return Trend.STEADY
    val d = cur.pressure - before.pressure
    return if (d > 1) Trend.RISING else if (d < -1) Trend.FALLING else Trend.STEADY
}

fun pressureMeaning(t: Trend) = when (t) {
    Trend.RISING -> "Rising pressure usually means clearing, settled weather."
    Trend.FALLING -> "Falling pressure often comes before cloud, wind and rain."
    Trend.STEADY -> "Steady pressure: little change on the way."
}

// ---- the moon (no source needed: worked out from the date)

data class Moon(val name: String, val illumination: Int, val symbolTurn: Float, val age: Double, val nextFull: LocalDate, val nextNew: LocalDate)

private const val SYNODIC = 29.530588853
/** A known new moon: 6 Jan 2000, 18:14 UTC. */
private const val NEW_MOON_EPOCH = 947182440L

fun moon(epochSeconds: Long): Moon {
    val age = (((epochSeconds - NEW_MOON_EPOCH) / 86400.0) % SYNODIC + SYNODIC) % SYNODIC
    val illum = ((1 - cos(2 * Math.PI * age / SYNODIC)) / 2 * 100).roundToInt()
    val name = when {
        age < 1.85 -> "New Moon"; age < 5.54 -> "Waxing Crescent"; age < 9.23 -> "First Quarter"; age < 12.92 -> "Waxing Gibbous"
        age < 16.61 -> "Full Moon"; age < 20.3 -> "Waning Gibbous"; age < 23.99 -> "Last Quarter"; age < 27.68 -> "Waning Crescent"
        else -> "New Moon"
    }
    fun inDays(d: Double) = Instant.ofEpochSecond(epochSeconds + (d * 86400).toLong()).atOffset(ZoneOffset.UTC).toLocalDate()
    val toFull = (SYNODIC / 2 - age + SYNODIC) % SYNODIC
    val toNew = SYNODIC - age
    return Moon(name, illum, (age / SYNODIC).toFloat(), age, inDays(toFull), inDays(toNew))
}

/**
 * Which side of the disc the moon's terminator (the edge between lit and dark) curves through: +1 right, -1 left.
 * [turn] is 0 new … 0.5 full … 1 new again. Waxing, the right side is lit; waning, the left. A crescent's inner edge
 * curves on its lit side (only a sliver shows); a gibbous moon's on its dark side (more than half shows).
 */
fun terminatorSide(turn: Float): Int {
    val litRight = turn < 0.5f
    val crescent = turn < 0.25f || turn > 0.75f
    return if (litRight == crescent) 1 else -1
}

// ---- what's coming, in a sentence

/**
 * One line for the home page: the next rain or snow worth knowing about in the coming 24 hours ("Rain likely from
 * 3 PM"), else what tomorrow looks like against today. [clock] formats an hour's start for the phone's 12/24h setting.
 */
fun outlook(f: Forecast, now: Long, u: Units, clock: (Long) -> String): String {
    // the next 24 hours run into tomorrow: an hour that's tomorrow says so ("from 11 AM tomorrow", not "from 11 AM")
    val today = dateAt(now, f.zone)
    fun at(t: Long) = clock(t) + if (dateAt(t, f.zone) != today) " tomorrow" else ""
    val next = f.hours.filter { it.time + 3600 > now }.take(24)
    val wet = next.firstOrNull { it.pop >= 50 && precipWord(it.code) != null } ?: next.firstOrNull { it.pop >= 60 }
    if (wet != null) {
        val word = precipWord(wet.code) ?: "Rain"
        val stop = next.dropWhile { it !== wet }.firstOrNull { it.pop < 30 }
        return when {
            wet.time <= now -> if (stop != null) "$word, easing by ${at(stop.time)}" else "$word for the next several hours"
            else -> "$word likely from ${at(wet.time)}"
        }
    }
    val maybe = next.firstOrNull { it.pop >= 30 }
    if (maybe != null) return "Chance of ${(precipWord(maybe.code) ?: "rain").lowercase()} around ${at(maybe.time)}"
    val ti = todayIndex(f, now)
    val t = f.days.getOrNull(ti); val tm = f.days.getOrNull(ti + 1)
    if (t != null && tm != null) {
        val d = tm.hi - t.hi
        if (abs(d) >= 3) return "Tomorrow ${if (d > 0) "warmer" else "cooler"}, ${u.tDelta(d)} ${if (d > 0) "up" else "down"}"
    }
    return "Dry for the next 24 hours"
}

/** Today vs yesterday's high: "4° warmer than yesterday", or null when within a degree. */
fun vsYesterday(f: Forecast, now: Long, u: Units): String? {
    val i = todayIndex(f, now)
    if (i < 1) return null
    val d = f.days[i].hi - f.days[i - 1].hi
    if (abs(d) < 1) return null
    return "${u.tDelta(d)} ${if (d > 0) "warmer" else "cooler"} than yesterday"
}

/** A high against the 1991–2020 normal for the date, as a phrase to follow "High": "3° above normal", "near normal". */
fun vsNormal(hi: Double, normal: ClimateDay?, u: Units): String? {
    normal ?: return null
    val d = hi - normal.normHi
    if (abs(d) < 1) return "near normal"
    return "${u.tDelta(d)} ${if (d > 0) "above" else "below"} normal"
}

/** Which of [Forecast.days] is today at the place (they start yesterday), or null when the forecast no longer has it. */
fun todayOrNull(f: Forecast, now: Long): Int? = f.days.indexOfFirst { it.date == dateAt(now, f.zone).toString() }.takeIf { it >= 0 }

/** [todayOrNull] for what's on screen, where an old forecast still shows (labelled stale): its first day ahead. */
fun todayIndex(f: Forecast, now: Long): Int = todayOrNull(f, now) ?: minOf(1, f.days.size - 1)

/** The alerts already announced with [key] added (newest 300 kept), or null when it was announced before. */
fun markSent(sent: List<String>, key: String): List<String>? = if (key in sent) null else (sent + key).takeLast(300)

/** The hours from now on (the current hour first). */
fun upcoming(f: Forecast, now: Long): List<Hour> = f.hours.filter { it.time + 3600 > now }

// ---- fetching

/** How long a forecast is good for before it's fetched again while you look at it. */
const val FORECAST_FRESH_MS = 15 * 60_000L
/** Past this it's greyed and says how old it is (the hours have moved on too far to trust). */
const val FORECAST_STALE_MS = 6 * 3_600_000L

/** After [failures] fetches in a row failed, wait this long before the next try: 5s, 10s… up to 5 minutes. */
fun backoffMs(failures: Int): Long = if (failures <= 0) 0 else minOf(5_000L shl minOf(failures - 1, 6), 300_000L)

/** Air quality changes slowly; alerts can come any time; climate is a year's worth. */
const val AIR_FRESH_MS = 60 * 60_000L
const val ALERTS_FRESH_MS = 10 * 60_000L
const val CLIMATE_FRESH_MS = 365 * 24 * 3_600_000L

fun severityRank(s: String) = when (s) { "Extreme" -> 0; "Severe" -> 1; "Moderate" -> 2; "Minor" -> 3; else -> 4 }

/** Alerts still in force at [now] (an alert past its end, or its expiry when it has none, is let go). */
fun active(alerts: List<WeatherAlert>, now: Long) = alerts.filter { (it.ends ?: it.expires ?: Long.MAX_VALUE) > now }

/** "Updated 5 min ago" / "Updated 2 hr ago". */
fun updatedAgo(at: Long, now: Long): String {
    val m = ((now - at) / 60_000).coerceAtLeast(0)
    return when {
        m < 1 -> "Updated just now"
        m < 60 -> "Updated $m min ago"
        m < 48 * 60 -> "Updated ${m / 60} hr ago"
        else -> "Updated ${m / 1440} days ago"
    }
}
