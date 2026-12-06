// Air quality and pollen, and alerts read in full: the pages behind the home page's air and alert parts, each complete
// in itself.
package com.jlees.miweather.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    val other = if (us) a.euAqi?.let { "European AQI" to "$it · ${euAqiLevel(it).label}" } else a.usAqi?.let { "US AQI" to "$it · ${usAqiLevel(it).label}" }
    val pollutants = listOf(
        Triple("pm25", "Fine particles (PM2.5)", a.pm25) to "Smoke, exhaust and dust small enough to reach deep into the lungs",
        Triple("pm10", "Particles (PM10)", a.pm10) to "Dust, pollen and mold from roads, building and farming",
        Triple("ozone", "Ozone (O₃)", a.ozone) to "Forms in sunlight from traffic and industry fumes; highest on hot afternoons",
        Triple("no2", "Nitrogen dioxide (NO₂)", a.no2) to "Mostly from traffic; highest near busy roads",
        Triple("so2", "Sulfur dioxide (SO₂)", a.so2) to "From burning coal and oil",
        Triple("co", "Carbon monoxide (CO)", a.co) to "From incomplete burning, mostly vehicles",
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
                BandHero("$v", whenPicked + "${vl.label} · ${if (us) "US AQI" else "European AQI"}", com.jlees.miweather.home.aqiColor(v, us)) { hole ->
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
        item { Heading("Pollutants") }
        // each on the European index's bands for it (carbon monoxide has none: no bar)
        pollutants.forEach { (k, what) ->
            val (key, name, v) = k
            val step = pollutantStep(key, v!!)
            item {
                if (step == null) InfoRow(name, "${v.roundToInt()} µg/m³", what)
                else BarRow(name, "${v.roundToInt()} µg/m³", what, step + 1, 6, com.jlees.miweather.home.AQI_COLORS[step], sweep)
            }
        }
        item { Heading("Pollen") }
        if (a.pollen.isEmpty()) item { Explain("Pollen forecasts are made only for Europe, in pollen season, so there's none for ${p.name} now.") }
        else {
            // as the Pollen card has them: a bar each, strongest first, in how much they bother people
            a.pollen.map { (type, g) -> Triple(type, g, pollenLevel(type, g)) }.sortedByDescending { it.third.step }.forEach { (type, g, lv) ->
                item { BarRow(type, lv.label, "${g.roundToInt()} grains/m³" + if (lv.advice.isNotEmpty()) " · ${lv.advice}" else "", lv.step, 4, com.jlees.miweather.home.POLLEN_COLORS[lv.step.coerceIn(0, 4)], sweep) }
            }
        }
        item { Explain("From the Copernicus Atmosphere Monitoring Service's model, via Open-Meteo: a forecast for the area, not a sensor on your street. Each pollutant's bar is on the European index's bands for it.") }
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
        if (!p.usAlerts) item { EmptyState("warning", "Alerts Are for US Places") }
        else if (list.isEmpty()) item { EmptyState("check", "No Alerts in Force") }
        items(list, key = { it.id }) { a ->
            Row(Modifier.fillMaxWidth().listRow().touchable { vm.open(Page.AlertPage(id, a.id)) }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                RowIconTile(color = severityColor(a.severity).copy(alpha = 0.2f)) { Sym("warning", 22f, severityColor(a.severity)) }
                Column(Modifier.weight(1f)) {
                    Txt(a.event, 16f, ui.cs.onSurface, ui.bold, maxLines = 2)
                    Txt(listOfNotNull(a.severity.takeIf { it.isNotBlank() && it != "Unknown" }, untilText(a, offset, h24)).joinToString(" · "), 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 2)
                }
                Sym("chevron_right", 22f, ui.cs.onSurfaceVariant)
            }
        }
        if (p.usAlerts) item { Explain("Warnings, watches and advisories from the US National Weather Service for ${p.name}, checked each time you open the app" + if (p.here) ", and every half hour in the background with Settings › Notifications › Severe Weather on." else ". Severe Weather notifications are for where you are (My Location).") }
    }
}

@Composable
private fun severityColor(s: String) = LocalUi.current.cs.let { if (s == "Extreme" || s == "Severe") it.error else if (s == "Moderate") it.tertiary else it.primary }

private fun untilText(a: WeatherAlert, offset: java.time.ZoneId, h24: Boolean): String? {
    val end = a.ends ?: a.expires ?: return null
    val today = dateAt(System.currentTimeMillis() / 1000, offset)
    return "Until ${dayLabel(dateAt(end, offset), today).let { if (it == "Today") "" else "$it " }}${clock(end, offset, h24)}"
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
        if (a == null) { item { EmptyState("check", "This Alert Has Ended") }; return@PageList }
        item {
            Column(Modifier.listInset().padding(start = 4.dp, top = 8.dp, bottom = 8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (a.severity.isNotBlank()) Badge(a.severity, severityColor(a.severity), "warning")
                    if (a.urgency.isNotBlank() && a.urgency != "Unknown") Badge(a.urgency, ui.cs.onSurfaceVariant)
                }
                if (a.headline.isNotBlank()) Txt(a.headline, 16f, ui.cs.onSurface, ui.bold, Modifier.padding(top = 12.dp), lineHeight = 22f)
            }
        }
        val today = dateAt(System.currentTimeMillis() / 1000, offset)
        fun at(t: Long) = "${dayLabel(dateAt(t, offset), today)} ${clock(t, offset, h24)}"
        a.onset?.let { item { InfoRow("Starts", at(it)) } }
        (a.ends ?: a.expires)?.let { item { InfoRow("Ends", at(it)) } }
        if (a.certainty.isNotBlank()) item { InfoRow("Certainty", a.certainty) }
        // (every area, in full: a long list of counties ended in "…" in a row)
        if (a.area.isNotBlank()) { item { Heading("Areas") }; item { AlertText(a.area) } }
        if (a.description.isNotBlank()) { item { Heading("What's Happening") }; item { AlertText(a.description) } }
        if (a.instruction.isNotBlank()) { item { Heading("What to Do") }; item { AlertText(a.instruction) } }
        item { Explain("Issued by ${a.sender.ifBlank { "the National Weather Service" }}.") }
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

