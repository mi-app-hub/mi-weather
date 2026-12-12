// Air quality and pollen, and alerts read in full: the pages behind the home page's air and alert parts, each complete
// in itself.
package com.jlees.miweather.pages

import com.jlees.miweather.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import com.jlees.miweather.Page
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.*
import kotlin.math.roundToInt


/** Air quality now and over the next days, every pollutant, and pollen where it's measured. */
@Composable
fun AirPage(vm: WeatherViewModel, id: String, atPollen: Boolean = false) {
    val p = vm.places[id] ?: return
    val a = vm.store.air[id]
    val h24 = h24()
    val offset = vm.store.forecasts[id]?.zone ?: java.time.ZoneId.systemDefault()
    if (a == null) return NoForecast(vm, id)
    val us = usesUsAqi(p.countryCode)
    val now = System.currentTimeMillis() / 1000
    val sweep = com.jlees.miweather.home.rememberSweep()
    val aqi = if (us) a.usAqi else a.euAqi
    val other = if (us) a.euAqi?.let { str(R.string.european_aqi_name) to str(R.string.x_x_aqi_level, it, euAqiLevel(it).label) } else a.usAqi?.let { str(R.string.us_aqi_name) to str(R.string.x_x_aqi_level, it, usAqiLevel(it).label) }
    val pollutants = listOf(
        Triple("pm25", str(R.string.fine_particles_pm2_5), a.pm25) to str(R.string.pm25_about),
        Triple("pm10", str(R.string.particles_pm10), a.pm10) to str(R.string.pm10_about),
        Triple("ozone", str(R.string.ozone_o), a.ozone) to str(R.string.ozone_about),
        Triple("no2", str(R.string.nitrogen_dioxide_no), a.no2) to str(R.string.no2_about),
        Triple("so2", str(R.string.sulfur_dioxide_so), a.so2) to str(R.string.so2_about),
        Triple("co", str(R.string.carbon_monoxide_co), a.co) to str(R.string.co_about),
    ).filter { it.first.third != null }
    // (opened from the Pollen card: at the pollen, the items before it counted as they're added below)
    val pollenAt = (if (aqi != null) 3 else 0) + (if (other != null) 1 else 0) + 1 + pollutants.size
    // the hour picked on the graph (dragged along, or touched): the top shows it; let go, now again
    var picked by remember { mutableStateOf<Long?>(null) }
    PageList(startAt = if (atPollen) pollenAt else 0) {
        if (aqi != null) {
            val lv = if (us) usAqiLevel(aqi) else euAqiLevel(aqi)
            // the card's bar, the panel washed in the band it's in
            item {
                val v = picked?.let { t -> a.hours.firstOrNull { it.time == t } }?.let { if (us) it.usAqi else it.euAqi } ?: aqi
                val vl = if (us) usAqiLevel(v) else euAqiLevel(v)
                val whenPicked = picked?.let { momentLabel(it, now, offset, h24) + " · " }.orEmpty()
                BandHero("$v", whenPicked + "${vl.label} · ${if (us) str(R.string.us_aqi_name) else str(R.string.european_aqi_name)}", com.jlees.miweather.home.aqiColor(v, us)) { hole ->
                    com.jlees.miweather.home.AqiBar(glided(v.toDouble()).roundToInt(), us, sweep, Modifier.fillMaxWidth().height(28.dp), hole = hole)
                }
            }
            item { Explain(lv.advice) }
            item {
                // the hours as bars, each in its band's colour
                val pts = a.hours.filter { it.time >= now - 3600 }.mapNotNull { h -> (if (us) h.usAqi else h.euAqi)?.let { Pt(h.time, it.toDouble()) } }
                Chart(pts, { "${it.roundToInt()}" }, { dayLabel(dateAt(it, offset), dateAt(now, offset)) + " " + hourLabel(it, offset, h24) }, bars = true, floor = 0.0, now = now,
                    valueColor = { com.jlees.miweather.home.aqiColor(it.roundToInt(), us) }, onPick = { picked = it })
            }
        }
        if (other != null) item { InfoRow(other.first, other.second) }
        item { Heading(str(R.string.pollutants)) }
        // each on the European index's bands for it (carbon monoxide has none: no bar)
        pollutants.forEach { (k, what) ->
            val (key, name, v) = k
            val step = pollutantStep(key, v!!)
            item {
                if (step == null) InfoRow(name, "${v.roundToInt()} µg/m³", what)
                else BarRow(name, "${v.roundToInt()} µg/m³", what, step + 1, 6, com.jlees.miweather.home.AQI_COLORS[step], sweep)
            }
        }
        item { Heading(str(R.string.pollen)) }
        if (a.pollen.isEmpty()) item { Explain(str(R.string.pollen_forecasts_are_made_only_for, p.name)) }
        else {
            // as the Pollen card has them: a bar each, strongest first, in how much they bother people
            a.pollen.map { (type, g) -> Triple(type, g, pollenLevel(type, g)) }.sortedByDescending { it.third.step }.forEach { (type, g, lv) ->
                item { BarRow(pollenName(type), lv.label, str(R.string.x_grains_m, g.roundToInt()) + if (lv.advice.isNotEmpty()) " · ${lv.advice}" else "", lv.step, 4, com.jlees.miweather.home.POLLEN_COLORS[lv.step.coerceIn(0, 4)], sweep) }
            }
        }
        item { Explain(str(R.string.from_the_copernicus_atmosphere_monitoring_service)) }
    }
}

/** The alerts in force for a place, worst first. */
@Composable
fun AlertsPage(vm: WeatherViewModel, id: String) {
    val p = vm.places[id] ?: return
    val ui = LocalUi.current
    val now = System.currentTimeMillis() / 1000
    val list = active(vm.store.alerts[id]?.list.orEmpty(), now)
    val offset = vm.store.forecasts[id]?.zone ?: java.time.ZoneId.systemDefault()
    val h24 = h24()
    PageList {
        if (!p.usAlerts) item { EmptyState("warning", str(R.string.alerts_are_for_us_places)) }
        else if (list.isEmpty()) item { EmptyState("check", str(R.string.no_alerts_in_force)) }
        items(list, key = { it.id }) { a ->
            Row(Modifier.fillMaxWidth().listRow().touchable { vm.open(Page.AlertPage(id, a.id)) }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                RowIconTile(color = severityColor(a.severity).copy(alpha = 0.2f)) { Sym(kindSymbol(alertKind(a.event, a.headline + " " + a.description)), 22f, severityColor(a.severity)) }
                Column(Modifier.weight(1f)) {
                    Txt(a.event, 16f, ui.cs.onSurface, ui.bold, maxLines = 2)
                    Txt(listOfNotNull(a.severity.takeIf { it.isNotBlank() && it != "Unknown" }?.let(::nwsWord), untilText(a, offset, h24)).joinToString(" · "), 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 2)
                }
                Sym("chevron_right", 22f, ui.cs.onSurfaceVariant)
            }
        }
        if (p.usAlerts) item { Explain(str(R.string.warnings_watches_and_advisories_from_the_2, p.name) + if (p.here) str(R.string.and_every_half_hour_in_the) else str(R.string.severe_weather_notifications_are_for_where)) }
    }
}

/** An alert's symbol, by what it's about. */
private fun kindSymbol(k: AlertKind) = when (k) {
    AlertKind.STORM -> "thunderstorm"; AlertKind.WIND, AlertKind.TORNADO, AlertKind.HURRICANE -> "air"; AlertKind.FLOOD -> "water_drop"
    AlertKind.SURF, AlertKind.MARINE -> "rainy"; AlertKind.HEAT -> "clear_day"; AlertKind.SNOW, AlertKind.BLIZZARD, AlertKind.AVALANCHE -> "snowing_heavy"
    AlertKind.ICE -> "weather_mix"; AlertKind.COLD -> "thermostat"; AlertKind.FOG, AlertKind.DUST, AlertKind.SMOKE, AlertKind.VOLCANO -> "foggy"
    AlertKind.FIRE, AlertKind.EARTHQUAKE, AlertKind.CIVIL, AlertKind.OTHER -> "warning"
}

/** A label on an alert's scene: white on a dark glass. */
@Composable
private fun SceneChip(text: String) = Txt(text, 12f, Color.White, LocalUi.current.bold,
    Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 10.dp, vertical = 4.dp), maxLines = 1)

@Composable
private fun severityColor(s: String) = LocalUi.current.cs.let { if (s == "Extreme" || s == "Severe") it.error else if (s == "Moderate") it.tertiary else it.primary }

private fun untilText(a: WeatherAlert, offset: java.time.ZoneId, h24: Boolean): String? {
    val end = a.ends ?: a.expires ?: return null
    val today = dateAt(System.currentTimeMillis() / 1000, offset)
    val day = dateAt(end, offset)
    // (today: just the time; another day: its name too; by the date, not by comparing words)
    return str(R.string.until_x, if (day == today) clock(end, offset, h24) else str(R.string.x_x_until, dayLabel(day, today), clock(end, offset, h24)))
}

/** One alert in full: everything NWS says, readable here. */
@Composable
fun AlertPage(vm: WeatherViewModel, id: String, alertId: String) {
    // (one that's ended, opened from its notification afterwards, isn't shown as if it were still in force)
    val a = vm.store.alerts[id]?.list?.firstOrNull { it.id == alertId }?.takeIf { active(listOf(it), System.currentTimeMillis() / 1000).isNotEmpty() }
    val ui = LocalUi.current
    val offset = vm.store.forecasts[id]?.zone ?: java.time.ZoneId.systemDefault()
    val h24 = h24()
    PageList {
        if (a == null) { item { EmptyState("check", str(R.string.this_alert_has_ended)) }; return@PageList }
        // dressed for what it warns of (the user's ask, 2026-12-06): its weather moving behind its name (AlertScene.kt)
        val kind = alertKind(a.event, a.headline + " " + a.description)
        item {
            // (at least 260 dp: at the largest text its words grew past it, and the chips were cut off at the top)
            Box(Modifier.fillMaxWidth().listInset().heightIn(min = 260.dp).clip(RoundedCornerShape(ui.radius.coerceAtMost(28).dp))) {
                AlertScene(kind, Modifier.matchParentSize())
                Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (a.severity.isNotBlank() && a.severity != "Unknown") SceneChip(nwsWord(a.severity))
                        if (a.urgency.isNotBlank() && a.urgency != "Unknown") SceneChip(nwsWord(a.urgency))
                    }
                    Txt(a.event, 30f, Color.White, ui.extrabold, Modifier.padding(top = 10.dp), maxLines = 2, lineHeight = 34f)
                    untilText(a, offset, h24)?.let { Txt(it, 15f, Color.White.copy(alpha = 0.85f), ui.semibold, Modifier.padding(top = 4.dp)) }
                }
            }
        }
        // what it's about first, in a line; then where, and what it says in full
        item { Heading(str(R.string.in_short)) }
        item { Txt(alertSummary(a.description, a.headline), 17f, ui.cs.onSurface, ui.semibold, Modifier.fillMaxWidth().listInset().padding(horizontal = 4.dp), lineHeight = 24f) }
        val today = dateAt(System.currentTimeMillis() / 1000, offset)
        fun at(t: Long) = "${dayLabel(dateAt(t, offset), today)} ${clock(t, offset, h24)}"
        a.onset?.let { item { InfoRow(str(R.string.starts), at(it)) } }
        (a.ends ?: a.expires)?.let { item { InfoRow(str(R.string.ends), at(it)) } }
        if (a.certainty.isNotBlank()) item { InfoRow(str(R.string.certainty), nwsWord(a.certainty)) }
        // (every area, in full, one each)
        val areas = alertAreas(a.area)
        if (areas.isNotEmpty()) {
            item { Heading(str(R.string.where)) }
            item {
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                FlowRow(Modifier.fillMaxWidth().listInset().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    areas.forEach { Badge(it, ui.cs.onSurfaceVariant, "location_on") }
                }
            }
        }
        if (a.description.isNotBlank()) { item { Heading(str(R.string.the_statement)) }; item { AlertText(a.description) } }
        if (a.instruction.isNotBlank()) { item { Heading(str(R.string.what_to_do)) }; item { AlertText(a.instruction) } }
        item { Explain(str(R.string.issued_by_x, a.sender.ifBlank { str(R.string.the_national_weather_service) })) }
    }
}

/** An NWS alert's "* WHAT...", "* WHERE..." paragraph: its heading and its text. */
private val ALERT_PART = Regex("^\\*\\s*([A-Z /]+)\\.\\.\\.(.*)$", RegexOption.DOT_MATCHES_ALL)

/** NWS's text, its "* WHAT..." parts as short headed paragraphs. */

@Composable
private fun AlertText(text: String) {
    val ui = LocalUi.current
    Column(Modifier.fillMaxWidth().listInset().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        text.split("\n\n").forEach { para ->
            val m = ALERT_PART.find(para.trim())
            if (m != null) Column {
                Txt(m.groupValues[1].lowercase().replaceFirstChar { it.uppercase() }, 13f, ui.cs.primary, ui.bold)
                Txt(m.groupValues[2].trim(), 15f, ui.cs.onSurface, ui.regular, lineHeight = 21f)
            } else Txt(para.trim(), 15f, ui.cs.onSurface, ui.regular, lineHeight = 21f)
        }
    }
}

