// Air quality and pollen, alerts read in full, and a place's history and records: the pages behind the home page's air,
// alert and history parts, each complete in itself.
package com.jlees.miweather.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jlees.miweather.Metric
import com.jlees.miweather.Page
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.home.WindArrow
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.*
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
private fun h24() = android.text.format.DateFormat.is24HourFormat(LocalContext.current)

/** Air quality now and over the next days, every pollutant, and pollen where it's measured. */
@Composable
fun AirPage(vm: WeatherViewModel, id: String) {
    val p = vm.places[id] ?: return
    val a = vm.store.air[id]
    val ui = LocalUi.current
    val h24 = h24()
    val offset = vm.store.forecasts[id]?.zone ?: java.time.ZoneId.systemDefault()
    if (a == null) return NoForecast(vm, id)
    val us = usesUsAqi(p.countryCode)
    val now = System.currentTimeMillis() / 1000
    PageList {
        val aqi = if (us) a.usAqi else a.euAqi
        if (aqi != null) {
            val lv = if (us) usAqiLevel(aqi) else euAqiLevel(aqi)
            item { Big("$aqi", "${lv.label} · ${if (us) "US AQI" else "European AQI"}") }
            item { Explain(lv.advice) }
            item {
                val pts = a.hours.filter { it.time >= now - 3600 }.mapNotNull { h -> (if (us) h.usAqi else h.euAqi)?.let { Pt(h.time, it.toDouble()) } }
                Chart(pts, { "${it.roundToInt()}" }, { dayLabel(dateAt(it, offset), dateAt(now, offset)) + " " + hourLabel(it, offset, h24) }, floor = 0.0, now = now)
            }
        }
        val other = if (us) a.euAqi?.let { "European AQI" to "$it · ${euAqiLevel(it).label}" } else a.usAqi?.let { "US AQI" to "$it · ${usAqiLevel(it).label}" }
        if (other != null) item { InfoRow(other.first, other.second) }
        item { Heading("Pollutants") }
        listOf(
            Triple("Fine particles (PM2.5)", a.pm25, "Smoke, exhaust and dust small enough to reach deep into the lungs"),
            Triple("Particles (PM10)", a.pm10, "Dust, pollen and mould from roads, building and farming"),
            Triple("Ozone (O₃)", a.ozone, "Forms in sunlight from traffic and industry fumes; highest on hot afternoons"),
            Triple("Nitrogen dioxide (NO₂)", a.no2, "Mostly from traffic; highest near busy roads"),
            Triple("Sulphur dioxide (SO₂)", a.so2, "From burning coal and oil"),
            Triple("Carbon monoxide (CO)", a.co, "From incomplete burning, mostly vehicles"),
        ).forEach { (name, v, what) -> if (v != null) item { InfoRow(name, "${v.roundToInt()} µg/m³", what) } }
        item { Heading("Pollen") }
        if (a.pollen.isEmpty()) item { Explain("Pollen forecasts are only made for Europe, so there's none for ${p.name}.") }
        else {
            a.pollen.forEach { (type, g) -> val lv = pollenLevel(type, g); item { InfoRow(type, lv.label, "${g.roundToInt()} grains/m³" + if (lv.advice.isNotEmpty()) " · ${lv.advice}" else "") } }
        }
        item { Explain("From the Copernicus Atmosphere Monitoring Service's model, via Open-Meteo: a forecast for the area, not a sensor on your street.") }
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
        if (p.usAlerts) item { Explain("Warnings, watches and advisories from the US National Weather Service for ${p.name}, checked every few minutes while the app is open.") }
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
    val a = vm.store.alerts[id]?.list?.firstOrNull { it.id == alertId }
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
        if (a.area.isNotBlank()) item { InfoRow("Areas", a.area) }
        if (a.description.isNotBlank()) { item { Heading("What's Happening") }; item { AlertText(a.description) } }
        if (a.instruction.isNotBlank()) { item { Heading("What to Do") }; item { AlertText(a.instruction) } }
        item { Explain("Issued by ${a.sender.ifBlank { "the National Weather Service" }}.") }
    }
}

/** NWS's text, its "* WHAT..." parts as short headed paragraphs. */
@Composable
private fun AlertText(text: String) {
    val ui = LocalUi.current
    Column(Modifier.fillMaxWidth().listInset().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        text.split("\n\n").forEach { para ->
            val m = Regex("^\\*\\s*([A-Z /]+)\\.\\.\\.(.*)$", RegexOption.DOT_MATCHES_ALL).find(para.trim())
            if (m != null) Column {
                Txt(m.groupValues[1].lowercase().replaceFirstChar { it.uppercase() }, 13f, ui.cs.primary, ui.bold)
                Txt(m.groupValues[2].trim(), 15f, ui.cs.onSurface, ui.regular, lineHeight = 21f)
            } else Txt(para.trim(), 15f, ui.cs.onSurface, ui.regular, lineHeight = 21f)
        }
    }
}

/** How the coming week compares with what's normal for the dates, and the records. */
@Composable
fun HistoryPage(vm: WeatherViewModel, id: String) {
    val f = vm.store.forecasts[id]
    val cl = vm.store.climate[id]
    val ui = LocalUi.current
    val u = vm.units
    if (f == null) return NoForecast(vm, id)
    val now = System.currentTimeMillis() / 1000
    val ti = todayIndex(f, now)
    val today = LocalDate.parse(f.days[ti].date)
    PageList {
        if (cl == null) { item { SkeletonRows(4) }; item { Explain("The history for this place is on its way: 85 years of daily weather, fetched once.") }; return@PageList }
        val c = cl[md(today)]
        if (c != null) {
            item { Heading("Today, ${longDay(today)}") }
            item { InfoRow("Forecast", "${u.t(f.days[ti].hi)} / ${u.t(f.days[ti].lo)}", vsNormal(f.days[ti].hi, c, u)?.let { "High $it" }) }
            item { InfoRow("Normal", "${u.t(c.normHi)} / ${u.t(c.normLo)}", "Average rain ${u.rainAmount(c.normPrecip)}") }
            item { InfoRow("Record high", u.t(c.recHi), "${c.recHiYear}") }
            item { InfoRow("Record low", u.t(c.recLo), "${c.recLoYear}") }
        }
        item { Heading("The Week Ahead vs Normal") }
        f.days.drop(ti).take(7).forEach { d ->
            val date = LocalDate.parse(d.date)
            val n = cl[md(date)]
            item { InfoRow(dayLabel(date, today), "${u.t(d.hi)} / ${u.t(d.lo)}", n?.let { "Normal ${u.t(it.normHi)} / ${u.t(it.normLo)} · ${vsNormal(d.hi, it, u)}" }) }
        }
        item { Heading("Normals Through the Year") }
        item {
            val year = (0 until 365 step 7).map { today.withDayOfYear(1).plusDays(it.toLong()) }
            val pts = year.mapNotNull { d -> cl[md(d)]?.let { Pt(d.atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond(), u.temp.of(it.normHi)) } }
            Chart(pts, { "${it.roundToInt()}°" }, { java.time.Instant.ofEpochSecond(it).atOffset(java.time.ZoneOffset.UTC).month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) },
                now = today.atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond())
        }
        item { Explain("Normals are the 1991–2020 averages for each date. Records cover ${cl.firstYear}–${cl.lastYear}. Both come from ERA5, a reconstruction of past weather on a grid about 25 km across (via Open-Meteo's archive), so they describe the area rather than one weather station, and can differ a little from a station's official records.") }
    }
}
