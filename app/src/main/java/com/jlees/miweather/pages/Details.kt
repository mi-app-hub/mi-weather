// The detail pages behind the home page's parts, each complete in itself so nothing needs a website: hour by hour, one
// day, and each number (with a chart of what's coming and what it means). Air quality, alerts and history are in
// AirAlertsHistory.kt.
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

/** The chart's tabs: what's charted over the next 48 hours. */
private enum class HourChart(val label: String) { TEMP("Temperature"), RAIN("Rain"), WIND("Wind"), UV("UV") }

/** The next 48 hours: a chart (temperature, rain, wind or UV) and every hour as a row. */
@Composable
fun HourlyPage(vm: WeatherViewModel, id: String) {
    val f = vm.store.forecasts[id] ?: return NoForecast(vm, id)
    val ui = LocalUi.current
    val u = vm.units
    val h24 = h24()
    val now = System.currentTimeMillis() / 1000
    val hours = upcoming(f, now).take(48)
    var chart by remember { mutableStateOf(HourChart.TEMP) }
    val today = dateAt(now, f.zone)
    PageList {
        item(key = "tabs") {
            LazyRow(contentPadding = PaddingValues(horizontal = if (ui.tableLists) 20.dp else 0.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(HourChart.entries) { c -> ChipButton(c.label, chart == c) { chart = c } }
            }
        }
        item(key = "chart") {
            val label = { t: Long -> hourLabel(t, f.zone, h24) }
            when (chart) {
                HourChart.TEMP -> Chart(hours.map { Pt(it.time, u.temp.of(it.temp)) }, { "${it.roundToInt()}°" }, label, now = now)
                HourChart.RAIN -> Chart(hours.map { Pt(it.time, it.pop.toDouble()) }, { "${it.roundToInt()}%" }, label, bars = true, floor = 0.0, ceiling = 100.0)
                HourChart.WIND -> Chart(hours.map { Pt(it.time, u.wind.of(it.wind)) }, { "${it.roundToInt()}" }, label, floor = 0.0, now = now)
                HourChart.UV -> Chart(hours.map { Pt(it.time, it.uv) }, { "${it.roundToInt()}" }, label, floor = 0.0, now = now)
            }
        }
        var lastDay: LocalDate? = null
        hours.forEach { h ->
            val d = dateAt(h.time, f.zone)
            if (d != lastDay) { lastDay = d; item(key = "d:$d") { Heading(if (d == today) "Today" else longDay(d)) } }
            item(key = h.time) {
                Row(Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(hourLabel(h.time, f.zone, h24), 14f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.width(52.dp), maxLines = 1)
                    Sym(condition(h.code).symbol(h.isDay), 24f, ui.cs.onSurface, Modifier.padding(end = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Txt("${u.t(h.temp)}  ${condition(h.code).label}", 15f, ui.cs.onSurface, ui.bold, maxLines = 1)
                        Txt(listOf("Feels ${u.t(h.feels)}", "${compass(h.windDir)} ${u.windSpeed(h.wind)}", "${h.humidity}%").joinToString(" · "), 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Txt("${h.pop}%", 14f, if (h.pop >= 30) ui.cs.tertiary else ui.cs.onSurfaceVariant, ui.bold)
                        if (h.precip > 0) Txt(u.rainAmount(h.precip), 11f, ui.cs.onSurfaceVariant, ui.regular)
                    }
                }
            }
        }
    }
}

/** One day: its summary, its hours charted, and every number for it, against the normal and the records for the date. */
@Composable
fun DayPage(vm: WeatherViewModel, id: String, date: String) {
    val f = vm.store.forecasts[id] ?: return NoForecast(vm, id)
    val d = f.days.firstOrNull { it.date == date } ?: return NoForecast(vm, id)
    val ui = LocalUi.current
    val u = vm.units
    val h24 = h24()
    val local = LocalDate.parse(date)
    val hours = f.hours.filter { dateAt(it.time, f.zone) == local }
    val cl = vm.store.climate[id]?.get(md(local))
    val cond = condition(d.code)
    PageList {
        item(key = "top") {
            Row(Modifier.fillMaxWidth().listInset().padding(start = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Sym(cond.day, 56f, ui.cs.onSurface, Modifier.padding(end = 16.dp))
                Column {
                    Txt("${u.t(d.hi)} / ${u.t(d.lo)}", 34f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
                    Txt(cond.label, 16f, ui.cs.onSurfaceVariant, ui.semibold)
                    vsNormal(d.hi, cl, u)?.let { Txt("High $it", 13f, ui.cs.primary, ui.bold) }
                }
            }
        }
        if (hours.size > 2) item(key = "chart") {
            Chart(hours.map { Pt(it.time, u.temp.of(it.temp)) }, { "${it.roundToInt()}°" }, { hourLabel(it, f.zone, h24) })
        }
        if (hours.isNotEmpty()) item(key = "strip") {
            LazyRow(contentPadding = PaddingValues(horizontal = if (ui.tableLists) 20.dp else 0.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(hours.filterIndexed { i, _ -> i % 2 == 0 }, key = { it.time }) { h ->
                    Column(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(ui.cs.surfaceContainerHighest).width(60.dp).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Txt(hourLabel(h.time, f.zone, h24), 12f, ui.cs.onSurfaceVariant, ui.semibold)
                        Sym(condition(h.code).symbol(h.isDay), 22f, ui.cs.onSurface, Modifier.padding(vertical = 6.dp), label = condition(h.code).label)
                        Txt(u.t(h.temp), 15f, ui.cs.onSurface, ui.bold)
                        Txt(if (h.pop >= 10) "${h.pop}%" else " ", 11f, ui.cs.tertiary, ui.bold)
                    }
                }
            }
        }
        item(key = "h1") { Heading("Temperature", "thermostat") }
        item(key = "hi") { InfoRow("High", u.t(d.hi), "Feels like ${u.t(d.feelsHi)}") }
        item(key = "lo") { InfoRow("Low", u.t(d.lo), "Feels like ${u.t(d.feelsLo)}") }
        if (cl != null) {
            item(key = "norm") { InfoRow("Normal", "${u.t(cl.normHi)} / ${u.t(cl.normLo)}", "1991–2020 average for the date") }
            item(key = "rec") { InfoRow("Records", "${u.t(cl.recHi)} (${cl.recHiYear}) / ${u.t(cl.recLo)} (${cl.recLoYear})", "Since ${vm.store.climate[id]?.firstYear}") }
        }
        item(key = "h2") { Heading("Rain & Snow", "water_drop") }
        item(key = "pop") { InfoRow("Chance", "${d.pop}%", "Of at least a little, at some point in the day") }
        item(key = "amt") { InfoRow("Amount", u.rainAmount(d.precip), if (d.precipHours > 0) "Over about ${d.precipHours.roundToInt()} hours" else null) }
        if (d.snow > 0) item(key = "snow") { InfoRow("Snow", u.snowAmount(d.snow)) }
        item(key = "h3") { Heading("Wind", "air") }
        item(key = "wind") { InfoRow("Strongest", u.windSpeed(d.windMax), "Mostly from the ${compass(d.windDir)}") }
        item(key = "gust") { InfoRow("Gusts", "Up to ${u.windSpeed(d.gustMax)}", beaufort(d.gustMax).second) }
        item(key = "h4") { Heading("Sun", "clear_day") }
        if (d.sunrise > 0) item(key = "rise") { InfoRow("Sunrise", clock(d.sunrise, f.zone, h24)) }
        if (d.sunset > 0) item(key = "set") { InfoRow("Sunset", clock(d.sunset, f.zone, h24)) }
        item(key = "day") { InfoRow("Daylight", duration(d.daylight)) }
        item(key = "uv") { InfoRow("UV peak", "${d.uvMax.roundToInt()} · ${uvLevel(d.uvMax).label}", uvLevel(d.uvMax).advice) }
        val m = moon(d.sunset.takeIf { it > 0 } ?: (System.currentTimeMillis() / 1000))
        item(key = "moon") { InfoRow("Moon", m.name, "${m.illumination}% lit") }
    }
}

/** One number explained: what it is now, a chart of the next two days, and what it means. */
@Composable
fun DetailPage(vm: WeatherViewModel, id: String, metric: Metric) {
    val f = vm.store.forecasts[id] ?: return NoForecast(vm, id)
    val ui = LocalUi.current
    val u = vm.units
    val h24 = h24()
    val now = System.currentTimeMillis() / 1000
    val c = f.current
    val hours = upcoming(f, now).take(48)
    val ti = todayIndex(f, now)
    val today = f.days[ti]
    val label = { t: Long -> hourLabel(t, f.zone, h24) }
    PageList {
        when (metric) {
            Metric.FEELS -> {
                item { Big(u.t(c.feels), "Actual ${u.t(c.temp)}") }
                item { Chart(hours.map { Pt(it.time, u.temp.of(it.feels)) }, { "${it.roundToInt()}°" }, label, now = now) }
                item { Explain("“Feels like” is how warm or cold it seems on bare skin. Wind carries heat away, so a breezy day feels colder than the thermometer says; humid air stops sweat from cooling you, so a muggy day feels warmer. Sunshine adds warmth too.") }
                item { InfoRow("Today's range", "${u.t(today.feelsLo)} to ${u.t(today.feelsHi)}") }
            }
            Metric.WIND -> {
                val (bf, words) = beaufort(c.wind)
                item { Big(u.windSpeed(c.wind), "From the ${compass(c.windDir)} (${c.windDir}°)") { WindArrow(c.windDir) } }
                item { Chart(hours.map { Pt(it.time, u.wind.of(it.wind)) }, { "${it.roundToInt()}" }, label, floor = 0.0, now = now) }
                item { InfoRow("Gusts", u.windSpeed(c.gusts), "Brief bursts stronger than the steady wind") }
                item { InfoRow("Beaufort scale", "Force $bf", words) }
                item { InfoRow("Today's strongest", u.windSpeed(today.windMax), "Gusts up to ${u.windSpeed(today.gustMax)}") }
                item { Explain("Wind is named for where it comes from: a north wind blows from the north. The arrow points the way it's blowing. Speeds are measured 10 metres up, so it's often a little calmer at street level and gustier between tall buildings.") }
            }
            Metric.HUMIDITY -> {
                item { Big("${c.humidity}%", "Dew point ${u.t(c.dew)} · ${dewComfort(c.dew)}") }
                item { Chart(hours.map { Pt(it.time, it.humidity.toDouble()) }, { "${it.roundToInt()}%" }, label, floor = 0.0, ceiling = 100.0, now = now) }
                item { Explain("Relative humidity is how close the air is to holding all the water it can at its temperature, so it rises at night as the air cools even when nothing else changes. The dew point says more about how it feels: the temperature at which dew would form. Below ${u.t(10.0)} the air feels dry; above ${u.t(19.0)} it feels humid; above ${u.t(24.0)}, oppressive.") }
            }
            Metric.UV -> {
                val uv = c.uv ?: 0.0
                val lv = uvLevel(uv)
                item { Big("${uv.roundToInt()}", lv.label) }
                item { Chart(hours.take(24).map { Pt(it.time, it.uv) }, { "${it.roundToInt()}" }, label, floor = 0.0, now = now) }
                item { InfoRow("Today's peak", "${today.uvMax.roundToInt()} · ${uvLevel(today.uvMax).label}", uvLevel(today.uvMax).advice) }
                item { Heading("What the Numbers Mean") }
                listOf(1.0 to "0–2", 4.0 to "3–5", 7.0 to "6–7", 9.0 to "8–10", 11.0 to "11+").forEach { (v, r) ->
                    item { InfoRow("$r · ${uvLevel(v).label}", "", uvLevel(v).advice) }
                }
                item { Explain("The UV index measures the sun's burning ultraviolet light, highest around midday and in summer, and higher at altitude and near snow, sand or water. Clouds block less of it than you'd think.") }
            }
            Metric.PRECIP -> {
                item { Big(u.rainAmount(today.precip), "Expected today · ${today.pop}% chance") }
                item { Chart(hours.map { Pt(it.time, it.pop.toDouble()) }, { "${it.roundToInt()}%" }, label, bars = true, floor = 0.0, ceiling = 100.0) }
                item { Heading("Next 7 Days") }
                f.days.drop(ti).take(7).forEach { d ->
                    item { InfoRow(dayLabel(LocalDate.parse(d.date), LocalDate.parse(today.date)), u.rainAmount(d.precip), "${d.pop}% chance" + (if (d.snow > 0) " · ${u.snowAmount(d.snow)} snow" else "")) }
                }
                item { Explain("The chance is how likely it is to rain or snow at least a little at some point in that hour or day; it isn't how long or how hard. The amount is the total expected, as melted water for snow (roughly 1 cm of snow for each mm of water).") }
            }
            Metric.PRESSURE -> {
                val t = pressureTrend(f.hours, now)
                item { Big(u.press(c.pressure), t.label) }
                item { Chart(f.hours.filter { it.time >= now - 12 * 3600 && it.time <= now + 36 * 3600 }.map { Pt(it.time, u.pressure.of(it.pressure)) }, { if (u.pressure == com.jlees.miweather.data.PressureUnit.INHG) "%.2f".format(it) else "${it.roundToInt()}" }, label, now = now) }
                item { Explain(pressureMeaning(t) + " This is the pressure at sea level, so places at any height can be compared; average is about ${u.press(1013.0)}. Under ${u.press(1000.0)} is low (unsettled), over ${u.press(1025.0)} high (settled).") }
            }
            Metric.VISIBILITY -> {
                val v = c.visibility ?: 0.0
                item { Big(u.dist(v), visibilityWord(v)) }
                item { Chart(hours.mapNotNull { h -> h.visibility?.let { Pt(h.time, u.distance.of(it)) } }, { "%.0f".format(it) }, label, floor = 0.0, now = now) }
                item { Explain("How far you can see clearly. Fog, mist, haze, heavy rain and snow bring it down; under a kilometre is fog. Very clear air can reach well past 20 km.") }
            }
            Metric.SUN -> {
                val days = f.days.drop(ti).take(7)
                item { Big(if (today.sunrise > 0) clock(today.sunrise, f.zone, h24) else "—", if (today.sunset > 0) "Sunrise · sunset ${clock(today.sunset, f.zone, h24)}" else "No sunrise or sunset today") }
                item { InfoRow("Daylight today", duration(today.daylight)) }
                f.days.getOrNull(ti - 1)?.let { y ->
                    val diff = ((today.daylight - y.daylight) / 60).roundToInt()
                    item { InfoRow("Compared with yesterday", if (diff == 0) "About the same" else "${kotlin.math.abs(diff)} min ${if (diff > 0) "longer" else "shorter"}") }
                }
                item { Heading("This Week") }
                days.forEach { d -> item { InfoRow(dayLabel(LocalDate.parse(d.date), LocalDate.parse(today.date)), "${if (d.sunrise > 0) clock(d.sunrise, f.zone, h24) else "—"} – ${if (d.sunset > 0) clock(d.sunset, f.zone, h24) else "—"}", duration(d.daylight)) } }
            }
            Metric.MOON -> {
                val m = moon(now)
                val today0 = LocalDate.parse(today.date)
                item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        MoonDisc(m.symbolTurn)
                        Txt(m.name, 26f, ui.cs.onSurface, ui.extrabold, Modifier.padding(top = 12.dp))
                        Txt("${m.illumination}% lit · ${m.age.roundToInt()} days old", 14f, ui.cs.onSurfaceVariant, ui.semibold)
                    }
                }
                item { InfoRow("Next full moon", dayLabel(m.nextFull, today0)) }
                item { InfoRow("Next new moon", dayLabel(m.nextNew, today0)) }
                item { Explain("The moon goes from new to full and back every 29.5 days. Waxing means growing, waning shrinking. The phase is the same for everyone on Earth, worked out from the date, so it needs no connection.") }
            }
        }
    }
}

/** The moon drawn as it looks: its lit part from [turn] (0 new … 0.5 full … 1 new again). */
@Composable
private fun MoonDisc(turn: Float) {
    val ui = LocalUi.current
    val lit = ui.cs.onSurface; val dark = ui.cs.surfaceContainerHighest
    androidx.compose.foundation.Canvas(Modifier.size(120.dp)) {
        val r = size.minDimension / 2; val c = center
        drawCircle(dark, r, c)
        // the lit part: a half disc on the lit side plus (or minus) an ellipse for the terminator
        val waxing = turn < 0.5f
        val k = kotlin.math.cos(2 * Math.PI * turn).toFloat() // 1 new, -1 full: how wide the terminator's ellipse is
        val path = androidx.compose.ui.graphics.Path().apply {
            val rect = androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r)
            arcTo(rect, -90f, if (waxing) 180f else -180f, false)
            val ex = r * kotlin.math.abs(k)
            val ell = androidx.compose.ui.geometry.Rect(c.x - ex, c.y - r, c.x + ex, c.y + r)
            // back up from the bottom along the terminator: through the ellipse's right side (counter-clockwise) or left
            arcTo(ell, 90f, if (terminatorSide(turn) > 0) -180f else 180f, false)
            close()
        }
        drawPath(path, lit)
    }
}
