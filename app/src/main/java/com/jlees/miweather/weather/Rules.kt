// The decisions behind what mi. Weather shows, as pure functions (no Android, no state), each one unit-tested in
// RulesTest: what a weather code means and how it's drawn, unit conversion and formatting, what a number means (UV,
// air quality, wind, humidity, pollen), the moon, the line that sums up what's coming, the sky's colour, and when to
// fetch again. The explanations here are what make the app self-contained: every number comes with what it means.
package com.jlees.miweather.weather

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.lower
import com.jlees.miweather.ui.common.lowerNoun
import com.jlees.miweather.ui.common.str
import com.jlees.miweather.ui.common.plural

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
    0 -> Condition(str(R.string.clear_2), Sky.CLEAR, "clear_day", "clear_night")
    1 -> Condition(str(R.string.mostly_clear), Sky.CLEAR, "clear_day", "clear_night")
    2 -> Condition(str(R.string.partly_cloudy_2), Sky.PARTLY, "partly_cloudy_day", "partly_cloudy_night")
    3 -> Condition(str(R.string.cloudy), Sky.CLOUDY, "cloud", "cloud")
    45 -> Condition(str(R.string.fog), Sky.FOG, "foggy", "foggy")
    48 -> Condition(str(R.string.freezing_fog), Sky.FOG, "foggy", "foggy")
    51 -> Condition(str(R.string.light_drizzle), Sky.DRIZZLE, "rainy_light", "rainy_light")
    53 -> Condition(str(R.string.drizzle), Sky.DRIZZLE, "rainy_light", "rainy_light")
    55 -> Condition(str(R.string.heavy_drizzle), Sky.DRIZZLE, "rainy", "rainy")
    56, 57 -> Condition(str(R.string.freezing_drizzle), Sky.FREEZING, "weather_mix", "weather_mix")
    61 -> Condition(str(R.string.light_rain_2), Sky.RAIN, "rainy_light", "rainy_light")
    63 -> Condition(str(R.string.rain_2), Sky.RAIN, "rainy", "rainy")
    65 -> Condition(str(R.string.heavy_rain), Sky.HEAVY_RAIN, "rainy_heavy", "rainy_heavy")
    66, 67 -> Condition(str(R.string.freezing_rain), Sky.FREEZING, "weather_mix", "weather_mix")
    71 -> Condition(str(R.string.light_snow), Sky.SNOW, "weather_snowy", "weather_snowy")
    73 -> Condition(str(R.string.snow_2), Sky.SNOW, "snowing", "snowing")
    75 -> Condition(str(R.string.heavy_snow), Sky.HEAVY_SNOW, "snowing_heavy", "snowing_heavy")
    77 -> Condition(str(R.string.snow_grains), Sky.SNOW, "weather_snowy", "weather_snowy")
    80 -> Condition(str(R.string.light_showers), Sky.RAIN, "rainy_light", "rainy_light")
    81 -> Condition(str(R.string.showers), Sky.RAIN, "rainy", "rainy")
    82 -> Condition(str(R.string.heavy_showers), Sky.HEAVY_RAIN, "rainy_heavy", "rainy_heavy")
    85 -> Condition(str(R.string.snow_showers), Sky.SNOW, "weather_snowy", "weather_snowy")
    86 -> Condition(str(R.string.heavy_snow_showers), Sky.HEAVY_SNOW, "snowing_heavy", "snowing_heavy")
    95 -> Condition(str(R.string.thunderstorm), Sky.STORM, "thunderstorm", "thunderstorm")
    96, 99 -> Condition(str(R.string.thunderstorm_with_hail), Sky.STORM, "weather_hail", "weather_hail")
    else -> Condition(str(R.string.unknown), Sky.CLOUDY, "cloud", "cloud")
}

/** Whether a code means something falls from the sky, and what to call it in a sentence. */
fun precipWord(code: Int): String? = when (condition(code).sky) {
    Sky.SNOW, Sky.HEAVY_SNOW -> str(R.string.snow_2)
    Sky.FREEZING -> str(R.string.freezing_rain_2)
    Sky.STORM -> str(R.string.storms)
    Sky.DRIZZLE -> str(R.string.drizzle)
    Sky.RAIN, Sky.HEAVY_RAIN -> str(R.string.rain_2)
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
        // (the "under" written as the numbers beside it are, in the phone's locale: "<0.1 mm" sat by "0,4 mm")
        return if (rain == RainUnit.IN) (if (v > 0 && v < 0.01) str(R.string.t_2f_in_2, 0.01) else str(R.string.t_2f_in, v)) else (if (v > 0 && v < 0.1) str(R.string.t_1f_mm_2, 0.1) else str(R.string.t_1f_mm, v))
    }
    // (as rainAmount: a dusting under what one decimal shows is "<0.1", not "0.0 in")
    fun snowAmount(cm: Double): String {
        val v = if (rain == RainUnit.IN) cm / 2.54 else cm
        val unit = if (rain == RainUnit.IN) "in" else "cm"
        val l = com.jlees.miweather.ui.common.Words.locale
        return if (snowTrace(cm)) "<" + String.format(l, "%.1f", 0.1) + " $unit" else String.format(l, "%.1f", v) + " $unit"
    }
    /** Whether [mm] of rain is under what [rainAmount] can show (it writes "<0.01 in" / "<0.1 mm"): a trace. Decided on the value, never by reading the words back. */
    fun rainTrace(mm: Double) = rain.of(mm).let { v -> v > 0 && v < (if (rain == RainUnit.IN) 0.01 else 0.1) }
    /** Whether [cm] of snow is under what [snowAmount] can show (a dusting). */
    fun snowTrace(cm: Double) = (if (rain == RainUnit.IN) cm / 2.54 else cm).let { v -> v > 0 && v < 0.1 }
    /** The pressure as its number alone, as [press] writes it but without the unit (the radar's map labels its highs and lows so). */
    fun pressNumber(hpa: Double): String = when (pressure) {
        PressureUnit.INHG -> String.format(com.jlees.miweather.ui.common.Words.locale, "%.2f", pressure.of(hpa))
        else -> pressure.of(hpa).roundToInt().toString()
    }
    fun press(hpa: Double) = when (pressure) {
        PressureUnit.HPA -> str(R.string.x_hpa, hpa.roundToInt())
        PressureUnit.INHG -> str(R.string.t_2f_inhg, pressure.of(hpa))
        PressureUnit.MMHG -> str(R.string.x_mmhg, pressure.of(hpa).roundToInt())
    }
    fun dist(m: Double): String {
        val v = distance.of(m)
        return if (v >= 10) "${v.roundToInt()} ${distance.label}" else String.format(com.jlees.miweather.ui.common.Words.locale, "%.1f %s", v, distance.label)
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

/** The UV index as it's shown, and graded ([uvLevel]): a half rounded up (2.5 is 3); nothing known, 0. */
fun uvShown(uv: Double): Int = if (uv.isNaN()) 0 else uv.roundToInt()

/**
 * UV index, in WHO's categories, graded by the index as it's shown ([uvShown]): 2.6 shown as 3 is Moderate; unrounded,
 * it read "3 · Low", and rounded a half to even, 2.5 read "3 · Low" too (found 2026-12-05).
 */
fun uvLevel(uv: Double): Level = when (uvShown(uv)) {
    in Int.MIN_VALUE..2 -> Level(str(R.string.low_3), str(R.string.no_protection_needed_for_most_people), 0)
    in 3..5 -> Level(str(R.string.moderate), str(R.string.wear_sunscreen_and_a_hat_if), 1)
    in 6..7 -> Level(str(R.string.high_2), str(R.string.cover_up_wear_spf_30_and), 2)
    in 8..10 -> Level(str(R.string.very_high), str(R.string.unprotected_skin_burns_quickly_avoid_the), 3)
    else -> Level(str(R.string.extreme), str(R.string.skin_can_burn_in_minutes_stay), 4)
}

/**
 * Where each UV grade starts and ends along the UV dial (0 … 12.5), on the index as it's graded ([uvShown]: 3 starts at
 * 2.5), so the marker sits in the band its grade names (at 0, 3, 6, 8, 11, 2.6 read "3 Moderate" in the green).
 */
val UV_EDGES = listOf(0.0, 2.5, 5.5, 7.5, 10.5, 12.5)

/** The US EPA's Air Quality Index. */
fun usAqiLevel(aqi: Int): Level = when {
    aqi <= 50 -> Level(str(R.string.good), str(R.string.air_quality_is_satisfactory_and_poses), 0)
    aqi <= 100 -> Level(str(R.string.moderate), str(R.string.fine_for_most_people_unusually_sensitive), 1)
    aqi <= 150 -> Level(str(R.string.unhealthy_for_sensitive_groups), str(R.string.children_older_adults_and_people_with), 2)
    aqi <= 200 -> Level(str(R.string.unhealthy), str(R.string.everyone_may_begin_to_feel_effects), 3)
    aqi <= 300 -> Level(str(R.string.very_unhealthy), str(R.string.a_health_alert_everyone_should_limit), 4)
    else -> Level(str(R.string.hazardous), str(R.string.health_warnings_of_emergency_conditions_stay), 5)
}

/** The European Environment Agency's Air Quality Index. */
fun euAqiLevel(aqi: Int): Level = when {
    aqi <= 20 -> Level(str(R.string.good), str(R.string.enjoy_your_usual_outdoor_activities), 0)
    aqi <= 40 -> Level(str(R.string.fair), str(R.string.enjoy_your_usual_outdoor_activities), 1)
    aqi <= 60 -> Level(str(R.string.moderate), str(R.string.consider_cutting_back_on_hard_outdoor), 2)
    aqi <= 80 -> Level(str(R.string.poor), str(R.string.consider_cutting_back_on_outdoor_activity), 3)
    aqi <= 100 -> Level(str(R.string.very_poor), str(R.string.cut_back_on_outdoor_activity_sensitive), 4)
    else -> Level(str(R.string.extremely_poor), str(R.string.avoid_outdoor_activity), 5)
}

/** Which index a place uses: the EPA's in the US and its territories, the EEA's elsewhere. */
fun usesUsAqi(country: String) = country.uppercase() in US_AND_TERRITORIES

/** The US and its territories (the NWS's alerts, the US AQI): one list, where it was written twice. */
val US_AND_TERRITORIES = setOf("US", "PR", "GU", "VI", "AS", "MP")

/** Pollen counts (grains/m³) by the US National Allergy Bureau's thresholds for trees, grass and weeds. */
fun pollenLevel(type: String, grains: Double): Level {
    val (low, moderate, high) = when (type) {
        "Grass" -> Triple(5.0, 20.0, 200.0)
        "Mugwort", "Ragweed" -> Triple(10.0, 50.0, 500.0) // (air.json's keys, in English whatever the language)
        else -> Triple(15.0, 90.0, 1500.0) // trees: alder, birch, olive
    }
    return when {
        grains < 1 -> Level(str(R.string.none), "", 0)
        grains < low -> Level(str(R.string.low_3), str(R.string.only_the_most_sensitive_notice_it), 1)
        grains < moderate -> Level(str(R.string.moderate), str(R.string.many_people_with_this_allergy_have), 2)
        grains < high -> Level(str(R.string.high_2), str(R.string.most_people_with_this_allergy_have), 3)
        else -> Level(str(R.string.very_high), str(R.string.almost_everyone_with_this_allergy_has), 4)
    }
}

/** Beaufort scale from km/h: its number and what it looks like. */
fun beaufort(kmh: Double): Pair<Int, String> {
    val limits = listOf(1.0, 6.0, 12.0, 20.0, 29.0, 39.0, 50.0, 62.0, 75.0, 89.0, 103.0, 118.0)
    val words = listOf(
        str(R.string.calm_smoke_rises_straight_up), str(R.string.light_air_smoke_drifts), str(R.string.light_breeze_leaves_rustle_you_feel),
        str(R.string.gentle_breeze_leaves_and_small_twigs), str(R.string.moderate_breeze_dust_and_loose_paper), str(R.string.fresh_breeze_small_trees_sway),
        str(R.string.strong_breeze_large_branches_move_umbrellas), str(R.string.near_gale_whole_trees_move_walking),
        str(R.string.gale_twigs_break_off_trees), str(R.string.strong_gale_slight_damage_to_buildings), str(R.string.storm_trees_uprooted), str(R.string.violent_storm_widespread_damage),
        str(R.string.hurricane_force_devastation),
    )
    val n = limits.indexOfFirst { kmh < it }.let { if (it < 0) 12 else it }
    return n to words[n]
}

/** The 16 points of the compass, for where the wind comes from. */
/** Where the wind comes from, as one of 16 points in the app's language ("NNE"; "NNO" in German, "北北東" in Japanese). */
fun compass(deg: Int): String = str(COMPASS[((deg % 360 + 360) % 360 * 16 + 180) / 360 % 16])
private val COMPASS = intArrayOf(R.string.compass_n, R.string.compass_nne, R.string.compass_ne, R.string.compass_ene, R.string.compass_e, R.string.compass_ese, R.string.compass_se, R.string.compass_sse,
    R.string.compass_s, R.string.compass_ssw, R.string.compass_sw, R.string.compass_wsw, R.string.compass_w, R.string.compass_wnw, R.string.compass_nw, R.string.compass_nnw)

/** How the air feels by its dew point (°C): what humidity alone doesn't tell you. */
fun dewComfort(dewC: Double): String = when {
    dewC < 10 -> str(R.string.dry)
    dewC < 16 -> str(R.string.comfortable)
    dewC < 19 -> str(R.string.a_little_sticky)
    dewC < 22 -> str(R.string.humid)
    dewC < 24 -> str(R.string.oppressive)
    else -> str(R.string.miserable)
}

fun visibilityWord(m: Double): String = when {
    m < 1000 -> str(R.string.fog)
    m < 4000 -> str(R.string.poor)
    m < 10000 -> str(R.string.moderate)
    m < 20000 -> str(R.string.good)
    else -> str(R.string.very_clear)
}

enum class Trend(@androidx.annotation.StringRes private val labelId: Int, val symbol: String) { RISING(R.string.rising, "trending_up"), FALLING(R.string.falling, "trending_down"), STEADY(R.string.steady, "trending_flat"); val label: String get() = str(labelId) }

/** Pressure over the last three hours: falling usually brings worse weather, rising better. */
fun pressureTrend(hours: List<Hour>, now: Long): Trend {
    val cur = hours.lastOrNull { it.time <= now } ?: return Trend.STEADY
    val before = hours.lastOrNull { it.time <= now - 3 * 3600 } ?: return Trend.STEADY
    val d = cur.pressure - before.pressure
    return if (d > 1) Trend.RISING else if (d < -1) Trend.FALLING else Trend.STEADY
}

fun pressureMeaning(t: Trend) = when (t) {
    Trend.RISING -> str(R.string.rising_pressure_usually_means_clearing_settled)
    Trend.FALLING -> str(R.string.falling_pressure_often_comes_before_cloud)
    Trend.STEADY -> str(R.string.steady_pressure_little_change_on_the)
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
        age < 1.85 -> str(R.string.new_moon); age < 5.54 -> str(R.string.waxing_crescent); age < 9.23 -> str(R.string.first_quarter); age < 12.92 -> str(R.string.waxing_gibbous)
        age < 16.61 -> str(R.string.full_moon_2); age < 20.3 -> str(R.string.waning_gibbous); age < 23.99 -> str(R.string.last_quarter); age < 27.68 -> str(R.string.waning_crescent)
        else -> str(R.string.new_moon)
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
    fun at(t: Long) = clock(t) + if (dateAt(t, f.zone) != today) str(R.string.tomorrow) else ""
    val next = f.hours.filter { it.time + 3600 > now }.take(24)
    // (the rain block's own rule, [rainSpell], so the line and the block never disagree: "Dry for the next 24 hours" sat
    // over "Rain until about 4:00 PM" while it drizzled, found 2026-12-06)
    rainSpell(f, now, within = 23)?.let { s ->
        val word = precipWord(s.firstHour.code) ?: if (s.snow) str(R.string.snow_2) else str(R.string.rain_2)
        val easing = s.ends?.let { str(R.string.easing_by_x, at(it)) } ?: str(R.string.for_the_next_several_hours)
        return when {
            s.falling -> word + easing
            s.chance < 50 -> str(R.string.chance_of_x_around_x, lowerNoun(word), at(maxOf(s.starts, now))) // (a small chance isn't "likely")
            s.starts <= now -> str(R.string.x_likely_now_x, word, easing)
            else -> str(R.string.x_likely_from_x, word, at(s.starts))
        }
    }
    val maybe = next.firstOrNull { it.pop >= 30 }
    if (maybe != null) return str(R.string.chance_of_x_around_x, lowerNoun(precipWord(maybe.code) ?: str(R.string.rain)), at(maybe.time))
    val ti = todayIndex(f, now)
    val t = f.days.getOrNull(ti); val tm = f.days.getOrNull(ti + 1)
    if (t != null && tm != null) {
        val d = tm.hi - t.hi
        if (abs(d) >= 3) return str(if (d > 0) R.string.tomorrow_warmer_x else R.string.tomorrow_cooler_x, u.tDelta(d))
    }
    return str(R.string.dry_for_the_next_24_hours)
}

/** Today vs yesterday's high: "4° warmer than yesterday", or null when within a degree. */
fun vsYesterday(f: Forecast, now: Long, u: Units): String? {
    val i = todayIndex(f, now)
    if (i < 1) return null
    val d = f.days[i].hi - f.days[i - 1].hi
    if (abs(d) < 1) return null
    return str(if (d > 0) R.string.x_warmer_than_yesterday else R.string.x_cooler_than_yesterday, u.tDelta(d))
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

/**
 * How long a forecast is good for: it's fetched again only after this, when the app's opened (or a place is shown) and
 * when pulled to refresh, never on a timer. Open-Meteo's free limit is per network (10,000 calls a day, a forecast about
 * 5.5), so this keeps several places and frequent use well inside it.
 */
const val FORECAST_FRESH_MS = 15 * 60_000L

/**
 * Whose forecast [f] is, for the line under it: "Weather data by Open-Meteo.com", or with Blend "A blend of Open-Meteo,
 * MET Norway and the National Weather Service" (MET Norway's data is CC BY 4.0, credited wherever it's shown).
 */
fun forecastCredit(f: Forecast): String {
    val names = f.sources.ifEmpty { listOf(OPEN_METEO) }.map { if (it == NWS_NAME) str(R.string.the_x, it) else it }
    return when (names.size) {
        1 -> if (names[0] == OPEN_METEO) str(R.string.weather_data_by_open_meteo_com) else str(R.string.weather_data_by_x, names[0])
        else -> str(R.string.a_blend_of) + names.dropLast(1).joinToString(str(R.string.list_separator)) + str(R.string.and_3) + names.last()
    }
}

/** How long until a forecast fetched at [fetchedAt] can be fetched again (ms; 0: now). Nothing fetched yet: now. */
fun refreshWaitMs(fetchedAt: Long?, now: Long): Long = if (fetchedAt == null) 0 else (FORECAST_FRESH_MS - (now - fetchedAt)).coerceAtLeast(0)
/** The soonest any of these forecasts ([fetched]: when each was fetched) can be refreshed (ms), or null with none. */
fun soonestRefreshMs(fetched: List<Long?>, now: Long): Long? = fetched.minOfOrNull { refreshWaitMs(it, now) }
/** Past this it's greyed and says how old it is (the hours have moved on too far to trust). */
const val FORECAST_STALE_MS = 6 * 3_600_000L

/** After [failures] fetches in a row failed, wait this long before the next try: 5s, 10s… up to 5 minutes. */
fun backoffMs(failures: Int): Long = if (failures <= 0) 0 else minOf(5_000L shl minOf(failures - 1, 6), 300_000L)

/** Air quality changes slowly (its model runs twice a day; the hours ahead come with it); alerts can come any time. */
const val AIR_FRESH_MS = 3 * 60 * 60_000L
const val ALERTS_FRESH_MS = 10 * 60_000L

fun severityRank(s: String) = when (s) { "Extreme" -> 0; "Severe" -> 1; "Moderate" -> 2; "Minor" -> 3; else -> 4 }

/**
 * Which alerts are worth a notification: warnings and watches (Extreme, Severe, Moderate). Minor advisories and ones
 * of unknown severity show in the app but don't buzz the phone.
 */
fun notifiable(a: WeatherAlert) = a.severity in setOf("Extreme", "Severe", "Moderate") // (NWS's own words, its data: never translated, or no warning sends a notification in another language)

/** Alerts still in force at [now] (an alert past its end, or its expiry when it has none, is let go). */
fun active(alerts: List<WeatherAlert>, now: Long) = alerts.filter { (it.ends ?: it.expires ?: Long.MAX_VALUE) > now }

/** "Updated 5 min ago" / "Updated 2 hr ago". */
fun updatedAgo(at: Long, now: Long): String {
    val m = ((now - at) / 60_000).coerceAtLeast(0)
    return when {
        m < 1 -> str(R.string.updated_just_now_2)
        m < 60 -> str(R.string.updated_x_min_ago, m)
        m < 48 * 60 -> str(R.string.updated_x_hr_ago, m / 60)
        else -> plural(R.plurals.updated_days_ago, (m / 1440).toInt())
    }
}

// ---- the home page's cards: where each graphic's marker sits (0..1), so the drawings stay plain

/** How far through its daylight the sun is now (0 at sunrise, 1 at sunset), or null at night or with no sunrise/sunset. */
fun sunProgress(now: Long, sunrise: Long, sunset: Long): Float? =
    if (sunrise <= 0 || sunset <= sunrise || now < sunrise || now > sunset) null else (now - sunrise).toFloat() / (sunset - sunrise)

/** How many of five horizon lines a visibility (m) lights: one in fog, five when it's very clear. */
fun visibilitySteps(m: Double): Int = when { m < 1000 -> 1; m < 4000 -> 2; m < 10000 -> 3; m < 20000 -> 4; else -> 5 }

/** Where a pressure (hPa) sits on the dial, from a deep low (970) to a strong high (1050). */
fun pressureFraction(hpa: Double): Float = ((hpa - 970) / 80).toFloat().coerceIn(0f, 1f)

/**
 * Where an air quality index sits on its six-band scale (each band an equal sixth, as the scale is drawn), the EPA's
 * bands in the US (0–50, …, 301–500) and the EEA's elsewhere (0–20, …, 100+).
 */
fun aqiFraction(aqi: Int, us: Boolean): Float {
    val edges = if (us) listOf(0, 50, 100, 150, 200, 300, 500) else listOf(0, 20, 40, 60, 80, 100, 150)
    val a = aqi.coerceIn(0, edges.last())
    val band = (0 until 6).firstOrNull { a <= edges[it + 1] } ?: 5
    return ((band + (a - edges[band]).toFloat() / (edges[band + 1] - edges[band])) / 6).coerceIn(0f, 1f)
}

/**
 * The cards in rows: a full-width card alone, half-width ones two across. A half card left without a partner (its next is
 * a full card) waits for the next half, so the page never shows a hole; one left over at the end sits alone.
 */
fun cardRows(full: List<Boolean>): List<List<Int>> {
    val rows = mutableListOf<List<Int>>()
    var waiting: Int? = null
    full.forEachIndexed { i, f ->
        when {
            f -> rows += listOf(i)
            waiting == null -> waiting = i
            else -> { rows += listOf(waiting, i); waiting = null }
        }
    }
    waiting?.let { rows += listOf(it) }
    return rows
}

/**
 * Why it feels as it does (the Feels Like card's line), from the temperature, the felt one (°C), wind (km/h), humidity,
 * and whether it's day ([isDay]: after dark the sun isn't the reason, the humidity is).
 */
fun feelsNote(temp: Double, feels: Double, wind: Double, humidity: Int, isDay: Boolean = true): String {
    val d = feels - temp
    return when {
        kotlin.math.abs(d) < 1.5 -> str(R.string.about_the_same_2)
        d < 0 -> if (wind > 15) str(R.string.wind_makes_it_colder) else str(R.string.feels_colder)
        else -> if (humidity > 60 || !isDay) str(R.string.humidity_makes_it_warmer) else str(R.string.sun_makes_it_warmer)
    }
}

/**
 * The Precipitation card's line about the coming [hours]: when rain is likeliest (30% or more), else how long it stays
 * dry. Null with no hours (a saved forecast that has run out of them knows nothing, so it says nothing rather than "dry").
 */
fun rainNote(hours: List<Hour>, clockOf: (Long) -> String): String? {
    if (hours.isEmpty()) return null
    val wettest = hours.filter { it.pop >= 30 }.maxByOrNull { it.pop }
    return when {
        wettest != null -> str(R.string.most_likely_around_x_x, clockOf(wettest.time), wettest.pop)
        else -> plural(R.plurals.dry_next_hours, hours.size)
    }
}

/**
 * Whether what was fetched for [asked] still belongs to the place as it is [now]: not when it's been removed (null), nor
 * when it moved meanwhile (My Location's new fix), so a fetch for where you were never lands on where you are.
 */
fun stillFor(asked: Place, now: Place?): Boolean = now != null && now.lat == asked.lat && now.lon == asked.lon

/**
 * The place every notification is about: My Location, never another place standing in for it (the user's rule,
 * 2026-12-05: notifications follow where you are). None saved: no notifications but the app's own.
 */
fun notifyPlace(ps: List<Place>): Place? = ps.firstOrNull { it.here }

/**
 * How often the background check runs (ms), or null when nothing needs it: every 30 minutes for Severe Weather (My
 * Location in the US) and Rain Soon, hourly for a widget ([widgets]: one placed, Background Updates on) or the other
 * notices. The Daily Forecast needs none: its alarm takes its own fix and fetch.
 */
fun checkEvery(s: com.jlees.miweather.data.Settings, places: List<Place>, widgets: Boolean): Long? {
    val here = notifyPlace(places)
    val soon = (s.severeAlerts && here?.usAlerts == true) || (s.rainSoon && here != null)
    val notices = here != null && (s.currentConditions || s.airNotice || s.uvNotice || s.pollenNotice)
    return when { soon -> 30 * 60_000L; widgets || notices -> 60 * 60_000L; else -> null }
}

/**
 * My Location at [lat], [lon]: as the geocoder named it ([named]), or, when it couldn't (offline, busy), keeping the name
 * and country it had ([was]) with the new spot, so a failed lookup never takes its country away (and Severe Weather, the
 * NWS's forecast and the US air scale with it); a border crossed is put right by the next fix that's named. The very
 * first, unnamed: "My Location", no country.
 */
fun hereNamed(named: Place?, was: Place?, lat: Double, lon: Double): Place =
    named ?: was?.copy(lat = lat, lon = lon) ?: Place("here", str(R.string.my_location_2), lat = lat, lon = lon, here = true)

/**
 * Whether My Location's new fix [b] is a move from [a]: about 2 km or more either way. Coarse fixes, rounded to 0.01°,
 * wobble across a grid line; each wobble used to delete the saved forecast and fetch again (found 2026-12-05).
 */
fun movedFar(a: Place, b: Place): Boolean = kotlin.math.abs(a.lat - b.lat) >= 0.019 || kotlin.math.abs(a.lon - b.lon) >= 0.019

/**
 * My Location [had] after a fix [p] that isn't a move ([movedFar]): its spot kept (so what was fetched for it stays), the
 * fix's time and naming taken, country code with the country (an unnamed first fix, put right by a named one, had kept
 * "" and left Severe Weather off: found 2026-12-05).
 */
fun wobbled(had: Place, p: Place): Place =
    had.copy(fixedAt = p.fixedAt, name = p.name, region = p.region, country = p.country, countryCode = p.countryCode)

/** Places with My Location first, the rest in their order: it's pinned to the top (so the widget follows you). */
fun hereFirst(ps: List<Place>): List<Place> = ps.sortedBy { !it.here }

/** The cards under the 16 days, in their first order (Sun and Precipitation run full width). */
val CARD_KEYS = listOf("radar", "best", "feels", "wind", "precip", "humidity", "uv", "sun", "pressure", "moon", "visibility", "air", "pollen")
val FULL_CARDS = setOf("radar", "best", "precip", "sun")

/** Each card's name and symbol, as Settings › Home Page › Panels lists them. */
// (string ids: looked up when shown, in the app's language then)
val CARD_NAMES = mapOf(
    "radar" to (R.string.radar to "radar"), "feels" to (R.string.feels_like to "thermostat"), "wind" to (R.string.wind to "air"),
    "precip" to (R.string.precipitation to "water_drop"), "humidity" to (R.string.humidity to "humidity_percentage"), "uv" to (R.string.uv_index to "clear_day"),
    "sun" to (R.string.sunrise_sunset to "wb_twilight"), "pressure" to (R.string.pressure to "compress"), "moon" to (R.string.moon to "dark_mode"),
    "visibility" to (R.string.visibility to "visibility"), "air" to (R.string.air_quality to "masks"), "pollen" to (R.string.pollen to "local_florist"),
    "best" to (R.string.best_time to "schedule"),
)

// ---- Best Time (the user's ask, 2026-12-06): when in the next day to walk, run or bike, from the hourly forecast alone

/** What Best Time finds a time for, and when it may be done: walking and biking by daylight, running from 5 AM to 10 PM. */
enum class Outing(@androidx.annotation.StringRes private val labelId: Int, @androidx.annotation.StringRes private val doingId: Int, val symbol: String) {
    WALK(R.string.walk, R.string.a_walk, "directions_walk"), RUN(R.string.run, R.string.a_run, "directions_run"), BIKE(R.string.bike, R.string.a_ride, "directions_bike");
    val label: String get() = str(labelId); val doing: String get() = str(doingId)
}

/** The score an hour needs to be good for an outing: one line for the page's words, the bars and [bestWindow] alike. */
const val GOOD_OUTING = 40

/** Whether [h] is good for [o] ([GOOD_OUTING]; [local] the hour of day at the place). */
fun goodFor(o: Outing, h: Hour, local: Int): Boolean = (outingScore(o, h, local) ?: -1) >= GOOD_OUTING

/**
 * How good hour [h] is for [o], 0 … 100, or null when it's no good at all (rain likely or falling, a storm, too cold or
 * hot, too windy, too dark to see far for a ride). Each takes off for what it minds: a walk the heat and cold away from
 * about 18°C feels like, the wind, strong sun; a run is best cooler (about 10°C) and minds muggy air; a ride minds the
 * wind most. [local] is the hour of day where the place is (0 … 23).
 */
fun outingScore(o: Outing, h: Hour, local: Int): Int? {
    val storm = h.code in 95..99
    if (storm || h.pop > (if (o == Outing.BIKE) 20 else 30) || h.precip >= (if (o == Outing.BIKE) 0.1 else 0.2)) return null
    when (o) {
        Outing.WALK, Outing.BIKE -> if (!h.isDay) return null
        Outing.RUN -> if (local < 5 || local >= 22) return null
    }
    val (ideal, lo, hi) = when (o) { Outing.WALK -> Triple(18.0, -5.0, 32.0); Outing.RUN -> Triple(10.0, -10.0, 28.0); Outing.BIKE -> Triple(18.0, 0.0, 32.0) }
    if (h.feels < lo || h.feels > hi) return null
    if (o == Outing.BIKE && (h.wind > 30 || h.gusts > 45 || (h.visibility ?: 10_000.0) < 2000)) return null
    if (h.gusts > 55) return null
    var s = 100.0
    s -= (kotlin.math.abs(h.feels - ideal) - 4).coerceAtLeast(0.0) * 3.5 // a few degrees either way cost nothing
    s -= h.pop * 0.8
    s -= (h.wind - if (o == Outing.BIKE) 10 else 15).coerceAtLeast(0.0) * (if (o == Outing.BIKE) 2.5 else 1.5)
    s -= (h.uv - if (o == Outing.RUN) 5 else 6).coerceAtLeast(0.0) * 6
    if (o == Outing.RUN) s -= (h.dew - 16).coerceAtLeast(0.0) * 4
    return s.roundToInt().coerceIn(0, 100)
}

/** The best stretch for an outing: from [start] to [end] (unix seconds, the end the hour after the last), its best hour [peak]. */
data class BestWindow(val start: Long, val end: Long, val peak: Hour)

/**
 * The best stretch of the [hours] ahead (the next day's) for [o], in [zone]: its best hour, widened to the hours either
 * side as good or nearly (within 15), three hours at most; null when no hour is any good (or none scores 40).
 */
fun bestWindow(o: Outing, hours: List<Hour>, zone: java.time.ZoneId): BestWindow? {
    fun local(h: Hour) = java.time.Instant.ofEpochSecond(h.time).atZone(zone).hour
    val scores = hours.map { outingScore(o, it, local(it)) }
    val best = scores.withIndex().filter { it.value != null && it.value!! >= GOOD_OUTING }.maxByOrNull { it.value!! } ?: return null
    var a = best.index; var b = best.index
    fun good(i: Int) = scores.getOrNull(i)?.let { it >= best.value!! - 15 } == true
    while (b - a < 2) {
        val left = good(a - 1); val right = good(b + 1)
        if (!left && !right) break
        // (toward whichever side is better, so the stretch sits round the best of it)
        if (right && (!left || scores[b + 1]!! >= scores[a - 1]!!)) b++ else a--
    }
    return BestWindow(hours[a].time, hours[b].time + 3600, hours[best.index])
}

/**
 * When [w] is, said as a part of the day rather than its hours, for the card (the page gives the hours): "Now" once
 * it's started, else "This afternoon", "Tomorrow morning" … by the hour it starts at the place ([zone]): morning 5 to
 * noon, afternoon to 5 PM, evening to 9 PM, then night. The next day's hours only reach tomorrow.
 */
fun partOfDayLabel(w: BestWindow, now: Long, zone: java.time.ZoneId): String {
    if (w.start <= now) return str(R.string.now)
    val at = java.time.Instant.ofEpochSecond(w.start).atZone(zone)
    val today = at.toLocalDate() == java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
    return str(when (at.hour) {
        in 5..11 -> if (today) R.string.this_morning else R.string.tomorrow_morning
        in 12..16 -> if (today) R.string.this_afternoon else R.string.tomorrow_afternoon
        in 17..20 -> if (today) R.string.this_evening else R.string.tomorrow_evening
        else -> if (today) R.string.tonight else R.string.tomorrow_night
    })
}

/** The cards that show: in [order], those the place has data for ([have]) and not switched off ([hidden]). */
fun shownCards(order: List<String>, have: Set<String>, hidden: Set<String>): List<String> = order.filter { it in have && it !in hidden }

/** The cards in the order you dragged them into ([saved]); any card that order doesn't know yet (a new one) comes after. */
fun orderCards(saved: List<String>): List<String> {
    val known = saved.filter { it in CARD_KEYS }.distinct()
    return known + CARD_KEYS.filter { it !in known }
}

/** [order] with [key] moved into [to]'s place (the cards between shift along by one). */
fun moveCard(order: List<String>, key: String, to: String): List<String> {
    val from = order.indexOf(key); val at = order.indexOf(to)
    if (from < 0 || at < 0 || from == at) return order
    return order.toMutableList().apply { removeAt(from); add(at, key) }
}

/**
 * A temperature (°C) on the usual cold-to-hot colours (ARGB): indigo, blue, teal, green, yellow, orange, red, blended
 * between, for the cards (the radar's temperature map has the same colours in its Classic pack).
 */
fun tempArgb(c: Double): Long {
    val stops = listOf(-15.0 to 0xFF5C6BC0, 0.0 to 0xFF42A5F5, 10.0 to 0xFF26C6DA, 18.0 to 0xFF9CCC65, 24.0 to 0xFFFFCA28, 30.0 to 0xFFFF7043, 38.0 to 0xFFE53935)
    val i = stops.indexOfFirst { c < it.first }
    if (i == 0) return stops.first().second
    if (i < 0) return stops.last().second
    val (a, ca) = stops[i - 1]; val (b, cb) = stops[i]
    return mixArgb(ca.toInt(), cb.toInt(), ((c - a) / (b - a)).toFloat()).toLong() and 0xFFFFFFFFL
}

/** [a] and [b] (ARGB, their alpha left out) blended [t] of the way (0 … 1), opaque: the cards' and the radar's ramps. */
fun mixArgb(a: Int, b: Int, t: Float): Int {
    fun ch(s: Int) = ((a shr s) and 0xFF).let { from -> (from + (((b shr s) and 0xFF) - from) * t.coerceIn(0f, 1f)).roundToInt() }
    return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}

/**
 * The night [now] is in, as (sunset, sunrise) in unix seconds: since the sunset before (yesterday's, before today's
 * sunrise) until the next sunrise. Null by day, or where the sun doesn't set or rise (polar day and night).
 */
fun nightSpan(now: Long, days: List<Day>, ti: Int): Pair<Long, Long>? {
    val today = days.getOrNull(ti) ?: return null
    val span = when {
        today.sunrise > 0 && now < today.sunrise -> days.getOrNull(ti - 1)?.sunset to today.sunrise
        today.sunset > 0 && now > today.sunset -> today.sunset to days.getOrNull(ti + 1)?.sunrise
        else -> return null
    }
    val (a, b) = span
    return if (a != null && b != null && a > 0 && b > a) a to b else null
}


// ---- The notifications beyond alerts and the Daily Forecast (live/Background.kt): when each is due, decided here

/** Whether an hour is wet enough to tell anyone about: at least 0.2 mm, or a 60% chance. */
private fun wet(h: Hour) = h.precip >= 0.2 || h.pop >= 60

/**
 * Rain Soon: the first hour of rain (or snow) starting within the next 90 minutes of [now] (unix seconds), while the
 * hour now is dry; null when it's raining already, or nothing's coming that soon.
 */
fun rainSoon(f: Forecast, now: Long): Hour? {
    val cur = f.hours.lastOrNull { it.time <= now } ?: return null
    // (raining now as the rain block has it: what's measured, or the hour bringing some; a likely but dry hour isn't, and
    // made Rain Soon wait for the rain to have started)
    if (cur.precip >= 0.2 || (f.current.precip > 0 && now - f.current.time < 3600)) return null
    return f.hours.firstOrNull { it.time > now && it.time <= now + 90 * 60 && wet(it) }
}

/**
 * Whether the radar's worth asking when rain arrives (radar/Arrival.kt): only when the place's own forecast already
 * expects rain or snow within three hours of [now] (a 30% chance, or a little falling), or it's falling now; so a dry
 * day asks the radar nothing.
 */
fun radarWorthAsking(f: Forecast, now: Long): Boolean =
    (f.current.precip > 0 && now - f.current.time < 3600) || f.hours.any { it.time >= now - 3600 && it.time <= now + 3 * 3600 && (it.pop >= 30 || it.precip >= 0.1) }

/**
 * Whether the radar shows [f]'s place snow rather than rain (a source that tells them apart): snowing now, or the next
 * hour likely to bring something brings snow. One rule for the Radar card, the radar's first layer and Rain Arrival, so
 * they agree and share one set.
 */
fun radarSnow(f: Forecast): Boolean = when {
    isSnow(f.current.code) -> true
    // (rain falling now: rain, whatever the next hour brings; the card and radar opened on Snow, hiding it)
    f.current.precip > 0 || f.current.code in 51..67 || f.current.code in 80..82 || f.current.code in 95..99 -> false
    else -> f.hours.firstOrNull { it.time > f.current.time && it.pop >= 30 }?.let { isSnow(it.code) } == true
}

/** Whether [this] forecast has UV at all (the stand-in made from MET Norway and the NWS has none: its hours' 0 isn't real). */
val Forecast.hasUv get() = current.uv != null

/**
 * Whether a rain starting at [starts] at place [id] was told already ([sent]: the notices' keys, "rain:<id>:<start>"): one
 * starting within 90 minutes of it was. The radar's timing moves between checks, and the forecast's hour differs from it,
 * so a key by the hour told one rain twice.
 */
fun rainToldNear(sent: List<String>, id: String, starts: Long): Boolean = sent.any { k ->
    k.startsWith("rain:$id:") && k.substringAfterLast(':').toLongOrNull()?.let { kotlin.math.abs(it - starts) < 90 * 60 } == true
}

/** Whether [h] brings snow rather than rain (its weather code is a snowy one). */
fun snowy(h: Hour) = isSnow(h.code)

// ---- the rain block above the next 24 hours (home/RainBlock.kt; the user's ask, 2026-12-06)

/**
 * A spell of rain or snow at the place, from the forecast's hours: [falling] now or not; [starts] when it begins (unix
 * seconds; now when it's falling); [ends] when it stops (the first dry hour; null: not within the next day); [total] mm
 * over it; [peak] its wettest hour; [chance] its likeliest hour's chance; [snow] mostly snow.
 */
data class RainSpell(val falling: Boolean, val starts: Long, val ends: Long?, val total: Double, val peak: Hour, val chance: Int, val snow: Boolean, val firstHour: Hour)

/** The rain or snow falling at [now], or the next spell starting within [within] hours; null when it's dry that long. */
fun rainSpell(f: Forecast, now: Long, within: Int = 12): RainSpell? {
    val hours = upcoming(f, now).take(25) // (the current hour first)
    if (hours.isEmpty()) return null
    // (falling: rain measured now, or the hour now bringing some; a likely but dry hour is a spell starting now, with its chance)
    val falling = (f.current.precip > 0 && now - f.current.time < 3600) || hours[0].precip >= 0.2
    val a = if (falling) 0 else hours.indexOfFirst(::wet).takeIf { it in 0..within } ?: return null
    var b = a
    while (b + 1 < hours.size && wet(hours[b + 1])) b++
    val spell = hours.subList(a, b + 1)
    // (the hours running out before a day is up isn't "a day or more": it lasts at least to the last one known)
    val ends = hours.getOrNull(b + 1)?.time ?: if (hours[b].time + 3600 >= now + 24 * 3600) null else hours[b].time + 3600
    return RainSpell(falling, if (falling) now else hours[a].time, ends, spell.sumOf { it.precip },
        spell.maxBy { it.precip }, spell.maxOf { it.pop }, spell.count { isSnow(it.code) } * 2 > spell.size, spell.first())
}

/** How hard rain or snow falls at [mm] an hour, in everyday words (the usual limits: 2.5 and 7.6 mm an hour). */
fun rainIntensity(mm: Double, snow: Boolean = false): String =
    if (snow) when { mm < 1.0 -> str(R.string.rain_light); mm < 2.5 -> str(R.string.rain_moderate); else -> str(R.string.rain_heavy) } // (snow by its water: 2 mm an hour is heavy snow)
    else when { mm < 2.5 -> str(R.string.rain_light); mm < 7.6 -> str(R.string.rain_moderate); else -> str(R.string.rain_heavy) } // (rain's and snow's own words: a language agrees them with "rain", not with UV or air)

/**
 * The rain block's two lines: when it starts or stops, then how hard, how much and how likely. The radar's own timing
 * ([arrival], radar/Arrival.kt's words as [arrivalSaid]) comes first when it has some; else the forecast's [spell]. Null:
 * nothing to say.
 */
fun rainBlockLines(spell: RainSpell?, arrivalSaid: String?, snowByRadar: Boolean, now: Long, u: Units, clockOf: (Long) -> String): Pair<String, String>? {
    val what = if (spell?.snow ?: snowByRadar) str(R.string.snow_2) else str(R.string.rain_2)
    val head = arrivalSaid ?: when {
        spell == null -> return null
        spell.falling -> spell.ends?.let { str(R.string.x_until_about_x, what, clockOf(it)) } ?: str(R.string.x_for_the_next_day_or, what)
        else -> str(R.string.x_from_around_x, what, clockOf(spell.starts)) + (spell.ends?.let { str(R.string.until_about_x, clockOf(it)) } ?: str(R.string.for_a_day_or_more))
    }
    val detail = spell?.let { s ->
        // (under what the units can show: "just a trace", not "about <0.01 in in all")
        val amount = if (s.snow) (if (u.snowTrace(s.total * 0.7)) str(R.string.just_a_trace) else str(R.string.about_x_of_snow_in_all, u.snowAmount(s.total * 0.7)))
            else if (s.total < 0.1 || u.rainTrace(s.total)) str(R.string.just_a_trace) else str(R.string.about_x_in_all, u.rainAmount(s.total))
        // (falling: how hard now, and later if it gets harder; no chance to give, it's here. Coming: how likely, and how hard)
        if (s.falling) {
            val nowWord = rainIntensity(s.firstHour.precip, s.snow) // (a spell falling now starts with the hour now)
            val later = s.peak.takeIf { it.time > now && rainIntensity(it.precip, s.snow) != nowWord }?.let { str(R.string.x_around_x, lower(rainIntensity(it.precip, s.snow)), clockOf(it.time)) }.orEmpty()
            str(R.string.x_now_x_x, nowWord, later, amount)
        } else str(R.string.x_chance_x_at_its_heaviest, s.chance, lower(rainIntensity(s.peak.precip, s.snow)), clockOf(s.peak.time), amount)
    } ?: str(R.string.seen_on_the_radar_the_forecast)
    return head to detail
}

// ---- an alert's page (pages/AlertScene.kt; the user's ask, 2026-12-06)

/** What an alert is about, for the scene behind its page: by its name, and a statement's by what it talks about. */
enum class AlertKind { TORNADO, HURRICANE, STORM, WIND, FLOOD, SURF, HEAT, SNOW, BLIZZARD, AVALANCHE, ICE, COLD, FOG, FIRE, SMOKE, DUST, VOLCANO, EARTHQUAKE, MARINE, CIVIL, OTHER }

/**
 * The scene for an alert named [event] whose text is [text]: every kind NWS issues has one (weather, sea, fire, quakes
 * and ash, and civil emergencies); a statement or an outlook by what it talks about; anything else, a plain one.
 */
fun alertKind(event: String, text: String): AlertKind {
    val e = event.lowercase(); val t = text.lowercase()
    fun String.has(vararg w: String) = w.any { it in this } // (NWS's own names: "Ashfall" has "ash")
    // (a statement's text by whole words, with their endings: "gusts" and "gusty", not "August", "policy" or "surface")
    fun String.says(vararg w: String) = w.any { Regex("\\b" + Regex.escape(it) + "(s|es|y|ed|ing)?\\b").containsMatchIn(this) }
    return when {
        e.has("tornado") -> AlertKind.TORNADO
        e.has("hurricane", "typhoon", "tropical storm", "tropical depression") && !e.has("hurricane force") -> AlertKind.HURRICANE
        e.has("thunderstorm") -> AlertKind.STORM
        e.has("tsunami", "rip current", "high surf", "beach hazard", "sneaker wave") -> AlertKind.SURF
        e.has("flood", "hydrologic", "storm surge") -> AlertKind.FLOOD
        e.has("heat") -> AlertKind.HEAT
        e.has("blizzard", "snow squall") -> AlertKind.BLIZZARD
        e.has("avalanche") -> AlertKind.AVALANCHE
        e.has("winter", "snow", "lake effect") -> AlertKind.SNOW
        e.has("freezing fog") -> AlertKind.FOG
        e.has("ice storm", "freezing") -> AlertKind.ICE
        e.has("wind chill", "cold", "freeze", "frost") -> AlertKind.COLD
        e.has("fog") -> AlertKind.FOG
        e.has("red flag", "fire") -> AlertKind.FIRE
        e.has("smoke", "air quality", "air stagnation") -> AlertKind.SMOKE
        e.has("ash", "volcan") -> AlertKind.VOLCANO
        e.has("dust") -> AlertKind.DUST
        e.has("earthquake") -> AlertKind.EARTHQUAKE
        e.has("gale", "hurricane force", "storm warning", "hazardous seas", "small craft", "marine", "low water", "seas") -> AlertKind.MARINE
        e.has("wind") -> AlertKind.WIND
        e.has("civil", "emergency", "evacuation", "shelter", "abduction", "blue alert", "law enforcement", "hazardous materials",
            "nuclear", "radiological", "911", "danger") -> AlertKind.CIVIL
        // statements, outlooks and the rest: by what they talk about
        t.says("tornado", "funnel cloud") -> AlertKind.TORNADO
        t.says("hurricane", "tropical storm") -> AlertKind.HURRICANE
        t.says("thunderstorm", "lightning") -> AlertKind.STORM
        t.says("flood") -> AlertKind.FLOOD
        t.says("blizzard", "whiteout") -> AlertKind.BLIZZARD
        t.says("snow") -> AlertKind.SNOW
        t.says("freezing rain", "black ice", "icy") -> AlertKind.ICE
        t.says("wind chill", "frost", "freeze") -> AlertKind.COLD
        t.says("gust", "wind") -> AlertKind.WIND
        t.says("heat") -> AlertKind.HEAT
        t.says("fog") -> AlertKind.FOG
        t.says("fire") -> AlertKind.FIRE
        t.says("smoke") -> AlertKind.SMOKE
        t.says("dust") -> AlertKind.DUST
        t.says("rip current", "surf") -> AlertKind.SURF
        else -> AlertKind.OTHER
    }
}

/**
 * The line an alert's page starts with: its "* WHAT..." part when it has one (warnings, watches, advisories), else its
 * first sentence (statements), on one line, at most about 240 characters.
 */
fun alertSummary(description: String, headline: String): String {
    val parts = description.split("\n\n").map { it.trim() }
    val what = parts.firstOrNull { it.startsWith("* WHAT") }?.substringAfter("...")
    // (storm-based warnings, tornado and severe thunderstorm, have no WHAT: their "* At 558 PM EST, a severe thunderstorm
    // capable of producing a tornado was located…" says it, else their "HAZARD...")
    val at = parts.firstOrNull { it.startsWith("* At ") }?.removePrefix("* ")?.let { p -> firstSentence(p) }
    val hazard = parts.firstOrNull { it.startsWith("HAZARD...") }?.substringAfter("...")
    // (a statement's first sentence: not its "...HEADLINE..." line, which repeats the name, nor a product code ("TORFFC")
    // or the "…has issued a" lead-in)
    val first = what ?: at ?: hazard ?: parts.firstOrNull { p ->
        p.isNotBlank() && !p.startsWith("*") && !p.startsWith("...") && p != p.uppercase() && !p.trimEnd().endsWith("issued a")
    }?.let { p -> firstSentence(p) }
    val line = (first ?: headline).replace(Regex("\\s+"), " ").trim()
    return if (line.length <= 240) line else line.take(237).substringBeforeLast(' ') + "…"
}

/** [p]'s first sentence, ending in a full stop: not cut at "St. Louis", "U.S. Highway 50" or "6 p.m. Thursday". */
private fun firstSentence(p: String): String =
    p.split(Regex("(?<!\\b(?:St|Ft|Mt|Pt|Mr|Dr|[A-Z]|U\\.S|a\\.m|p\\.m))\\.\\s+(?=[A-Z])")).first().trim().let { if (it.endsWith(".")) it else "$it." }

/** An alert's areas ("Sedgwick; Butler; Harvey"), one each, as NWS lists them. */
fun alertAreas(area: String): List<String> = area.split(';').map { it.trim() }.filter { it.isNotEmpty() }

/** Whether a WMO weather code is snow (snow fall, grains, showers). */
fun isSnow(code: Int) = code in 71..77 || code == 85 || code == 86

// ---- the big temperature dressed for the weather (home/HeroEffects.kt; Look & Feel › Temperature Effects)

/**
 * What the big temperature wears: [drips] running down it (0 none; [small] for drizzle), [snow] piled on its tops,
 * [icicles] hanging off it, [icy] a cold glaze over it, [mist] (fog: its base lost in it), a storm's [flash], [sunny] light,
 * a clear [night]'s cool light, and a [warm] tint with heat shimmering off it (no sweat: the user's call, 2026-12-06). Its type is never changed (the user's rule,
 * 2026-12-06).
 */
data class TempLook(
    val drips: Int = 0, val small: Boolean = false, val snow: Boolean = false, val icicles: Boolean = false, val icy: Boolean = false,
    val mist: Boolean = false, val flash: Boolean = false, val sunny: Boolean = false, val warm: Boolean = false,
    val night: Boolean = false,
) {
    val any get() = this != TempLook()
}

/**
 * The look for weather [code] (WMO), feeling like [feels] (°C), by day or night ([isDay]): rain and drizzle run off it,
 * a storm flashes too, snow settles on it, freezing rain glazes it with icicles, fog drifts across it, a clear day
 * is sunlit; more drops the harder it falls (the user's ask, 2026-12-06); and only at the real extremes (the user's choice): icicles and a glaze below -7°C (20°F), warmth from 35°C
 * (95°F).
 */
fun tempLook(code: Int, feels: Double, isDay: Boolean, visibility: Double? = null): TempLook {
    var l = when (code) {
        51, 53, 55 -> TempLook(drips = 3, small = true)
        56, 57 -> TempLook(drips = 2, small = true, icicles = true, icy = true)
        61, 80 -> TempLook(drips = 4)
        63, 81 -> TempLook(drips = 6)
        65, 82 -> TempLook(drips = 9)
        66, 67 -> TempLook(drips = 3, icicles = true, icy = true)
        71, 73, 75, 77, 85, 86 -> TempLook(snow = true)
        95, 96, 99 -> TempLook(drips = 7, flash = true)
        45, 48 -> TempLook(mist = true)
        0, 1 -> if (isDay) TempLook(sunny = true) else TempLook(night = true)
        else -> TempLook()
    }
    // (fog by how far you can see too, as the sky's [foggy]: only where nothing else dresses it)
    if (!l.any && foggy(code, visibility)) l = TempLook(mist = true)
    if (feels <= -7) l = l.copy(icicles = true, icy = true)
    if (feels >= 35) l = l.copy(warm = true, sunny = false)
    return l
}

/** Whether it's foggy: a fog code, or under a kilometre to see (what fog is). One rule for the sky and the number. */
fun foggy(code: Int, visibility: Double?): Boolean = code == 45 || code == 48 || (visibility ?: 20_000.0) < 1000

/**
 * What the living sky shows for [c] (home/LivingSky.kt): how hard it [rain]s and [snow]s (0 … 1), [fog], [stars] (a clear
 * night), the [sun]'s light (a clear or partly cloudy day, nothing falling), a [storm]'s flash, and [clouds] (0 … 1).
 */
data class SkyLook(val rain: Float, val snow: Float, val fog: Boolean, val stars: Boolean, val sun: Boolean, val storm: Boolean, val clouds: Float) {
    /** How many clouds drift along the top (none under 10%). */
    val cloudCount get() = (clouds * 5 + 0.5f).toInt()
    /** Whether anything in it moves ([sun]: only with the sun up), so its clock runs only then (an empty sky drew 30 times a second). */
    fun moves(sunUp: Boolean) = rain > 0f || snow > 0f || fog || stars || storm || cloudCount > 0 || (sun && sunUp)
}

fun skyLook(c: Current): SkyLook {
    val rain = when (c.code) { 51, 53, 55, 56, 57 -> 0.25f; 61, 80, 66 -> 0.5f; 63, 81 -> 0.75f; 65, 82, 67, in 95..99 -> 1f; else -> 0f }
    val snow = if (isSnow(c.code)) (if (c.code == 75 || c.code == 86) 1f else 0.55f) else 0f
    val fog = foggy(c.code, c.visibility)
    return SkyLook(
        rain, snow, fog,
        stars = !c.isDay && c.cloud < 60 && rain == 0f && snow == 0f && !fog,
        sun = c.isDay && c.cloud < 80 && rain == 0f && snow == 0f && !fog,
        storm = c.code in 95..99,
        clouds = (c.cloud / 100f).coerceIn(0f, 1f),
    )
}

// ---- the panel pages' scenes (pages/Scenes.kt)

/**
 * Where a pollutant (µg/m³) sits on the European Air Quality Index's six bands (0 good … 5 extremely poor), by the
 * EEA's limits as Open-Meteo works the index out; null for one the index leaves out (carbon monoxide).
 */
fun pollutantStep(pollutant: String, ugm3: Double): Int? {
    val limits = when (pollutant) {
        "pm25" -> listOf(10.0, 20.0, 25.0, 50.0, 75.0)
        "pm10" -> listOf(20.0, 40.0, 50.0, 100.0, 150.0)
        "no2" -> listOf(40.0, 90.0, 120.0, 230.0, 340.0)
        "ozone" -> listOf(50.0, 100.0, 130.0, 240.0, 380.0)
        "so2" -> listOf(100.0, 200.0, 350.0, 500.0, 750.0)
        else -> return null
    }
    // (graded on the value as it's shown, whole µg/m³: 10.4 reads "10", the top of Good, and sat in Fair)
    val shown = ugm3.roundToInt()
    return limits.indexOfFirst { shown <= it }.let { if (it < 0) 5 else it }
}

/** Whether [now] is the morning or midday at the place ([zone]): 6 AM to 3 PM, when a notice about the day is useful. */
fun morningAt(now: Long, zone: java.time.ZoneId): Boolean = java.time.Instant.ofEpochSecond(now).atZone(zone).hour in 6 until 15

/** UV notice: today's peak is Very High (8) or more. */
fun uvNoticeDue(day: Day): Boolean = uvLevel(day.uvMax).step >= 3

/** The worst air quality index still to come today at the place (from [now] to midnight, [zone]); null without one. */
fun worstAqiToday(a: Air, us: Boolean, now: Long, zone: java.time.ZoneId): Int? {
    val today = dateAt(now, zone)
    val ahead = a.hours.filter { it.time >= now - 3600 && dateAt(it.time, zone) == today }.mapNotNull { if (us) it.usAqi else it.euAqi }
    return (ahead + listOfNotNull(if (us) a.usAqi else a.euAqi)).maxOrNull()
}

/** Air notice: [aqi] is Unhealthy (US) or Poor (Europe) or worse. */
fun airNoticeDue(aqi: Int, us: Boolean): Boolean = (if (us) usAqiLevel(aqi) else euAqiLevel(aqi)).step >= 3

/** The pollens high (or worse) now, strongest first (by level, then grains), with their levels. */
fun highPollen(a: Air): List<Pair<String, Level>> =
    a.pollen.entries.map { (type, grains) -> Triple(type, pollenLevel(type, grains), grains) }.filter { it.second.step >= 3 }
        .sortedWith(compareByDescending<Triple<String, Level, Double>> { it.second.step }.thenByDescending { it.third }).map { it.first to it.second }

/**
 * A pollen's name as shown, in the app's language. Its type stays in English where it's data (Air.pollen's keys, a saved
 * format, and what [pollenLevel] matches on); only what's shown is translated.
 */
fun pollenName(type: String): String = when (type) {
    "Alder" -> str(R.string.alder)
    "Birch" -> str(R.string.birch)
    "Olive" -> str(R.string.olive)
    "Grass" -> str(R.string.grass)
    "Mugwort" -> str(R.string.mugwort)
    "Ragweed" -> str(R.string.ragweed)
    else -> type
}

/** NWS's severity, urgency and certainty words as shown, in the app's language (the feed's own stay as sent: matched on). */
fun nwsWord(word: String): String = when (word) {
    "Extreme" -> str(R.string.nws_extreme)
    "Severe" -> str(R.string.nws_severe)
    "Moderate" -> str(R.string.nws_moderate)
    "Minor" -> str(R.string.nws_minor)
    "Immediate" -> str(R.string.nws_immediate)
    "Expected" -> str(R.string.nws_expected)
    "Future" -> str(R.string.nws_future)
    "Past" -> str(R.string.nws_past)
    "Observed" -> str(R.string.nws_observed)
    "Likely" -> str(R.string.nws_likely)
    "Possible" -> str(R.string.nws_possible)
    "Unlikely" -> str(R.string.nws_unlikely)
    "Unknown" -> str(R.string.nws_unknown)
    else -> word
}
