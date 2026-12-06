// The detail pages behind the home page's parts, each complete in itself so nothing needs a website: hour by hour, one
// day, and each number (with a chart of what's coming and what it means). Air quality and alerts are in AirAlerts.kt.
package com.jlees.miweather.pages

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.jlees.miweather.Metric
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.home.*
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.*
import java.time.LocalDate
import kotlin.math.roundToInt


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
    // (UV picked, then the forecast became one with no UV: back to temperature, not a flat 0 with no tab lit)
    val showing = if (chart == HourChart.UV && !f.hasUv) HourChart.TEMP else chart
    val today = dateAt(now, f.zone)
    PageList {
        item(key = "tabs") {
            LazyRow(contentPadding = PaddingValues(horizontal = if (ui.tableLists) 20.dp else 0.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(HourChart.entries.filter { it != HourChart.UV || f.hasUv }) { c -> ChipButton(c.label, showing == c) { chart = c } }
            }
        }
        item(key = "chart") {
            val label = { t: Long -> hourLabel(t, f.zone, h24) }
            when (showing) {
                HourChart.TEMP -> Chart(hours.map { Pt(it.time, u.temp.of(it.temp)) }, { "${it.roundToInt()}°" }, label, now = now)
                HourChart.RAIN -> Chart(hours.map { Pt(it.time, it.pop.toDouble()) }, { "${it.roundToInt()}%" }, label, bars = true, floor = 0.0, ceiling = 100.0)
                HourChart.WIND -> Chart(hours.map { Pt(it.time, u.wind.of(it.wind)) }, { "${it.roundToInt()}" }, label, floor = 0.0, now = now, unit = u.wind.label)
                HourChart.UV -> Chart(hours.map { Pt(it.time, it.uv) }, { "${uvShown(it)}" }, label, floor = 0.0, now = now)
            }
        }
        var lastDay: LocalDate? = null
        hours.forEach { h ->
            val d = dateAt(h.time, f.zone)
            if (d != lastDay) { lastDay = d; item(key = "d:$d") { Heading(if (d == today) "Today" else longDay(d)) } }
            item(key = h.time) {
                Row(Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(hourLabel(h.time, f.zone, h24), 14f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.width(spWidth(52)), maxLines = 1)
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

/** One day: its summary, its hours charted, and every number for it. */
@Composable
fun DayPage(vm: WeatherViewModel, id: String, date: String) {
    val f = vm.store.forecasts[id] ?: return NoForecast(vm, id)
    // (a day the forecast no longer has, passed or beyond a shorter stand-in's reach: said, not a skeleton pulsing forever)
    val d = f.days.firstOrNull { it.date == date } ?: return PageList { item(key = "gone") { EmptyState("schedule", "Not in the Forecast") } }
    val ui = LocalUi.current
    val u = vm.units
    val h24 = h24()
    val local = LocalDate.parse(date)
    val hours = f.hours.filter { dateAt(it.time, f.zone) == local }
    val cond = condition(d.code)
    PageList {
        item(key = "top") {
            Row(Modifier.fillMaxWidth().listInset().padding(start = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Sym(cond.day, 56f, ui.cs.onSurface, Modifier.padding(end = 16.dp))
                Column {
                    Txt("${u.t(d.hi)} / ${u.t(d.lo)}", 34f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
                    Txt(cond.label, 16f, ui.cs.onSurfaceVariant, ui.semibold)
                }
            }
        }
        if (hours.size > 2) item(key = "chart") {
            Chart(hours.map { Pt(it.time, u.temp.of(it.temp)) }, { "${it.roundToInt()}°" }, { hourLabel(it, f.zone, h24) })
        }
        if (hours.isNotEmpty()) item(key = "strip") {
            LazyRow(contentPadding = PaddingValues(horizontal = if (ui.tableLists) 20.dp else 0.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(hours.filterIndexed { i, _ -> i % 2 == 0 }, key = { it.time }) { h ->
                    Column(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(ui.cs.surfaceContainerHighest).width(spWidth(60)).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
        if (f.hasUv) item(key = "uv") { InfoRow("UV peak", "${uvShown(d.uvMax)} · ${uvLevel(d.uvMax).label}", uvLevel(d.uvMax).advice) }
        // (the day's own noon: at the poles there's no sunset to go by, and every day showed today's moon)
        val m = moon(local.atTime(12, 0).atZone(f.zone).toEpochSecond())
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
    val sweep = rememberSweep()
    // the hour picked on the page's graph (dragged along, or touched): the graphic above shows it; let go, now again
    var picked by remember { mutableStateOf<Long?>(null) }
    val pick: (Long?) -> Unit = { picked = it }
    fun pickedHour() = picked?.let { t -> f.hours.firstOrNull { it.time == t } }
    fun pickedWhen() = picked?.let { momentLabel(it, now, f.zone, h24) + " · " }.orEmpty()
    PageList {
        when (metric) {
            Metric.FEELS -> {
                item {
                    val h = pickedHour()
                    val temp = h?.temp ?: c.temp; val feels = h?.feels ?: c.feels
                    Hero(u.t(feels), pickedWhen() + feelsNote(temp, feels, h?.wind ?: c.wind, h?.humidity ?: c.humidity, h?.isDay ?: c.isDay).replaceFirstChar { it.uppercase() }) {
                        // the two named either side of the bar (the user's ask, 2026-12-06), the colder on the left as the bar runs
                        @Composable fun End(value: Double, name: String, end: Boolean) = Column(horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
                            Txt(u.t(value), 20f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
                            Txt(name, 12f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
                        }
                        val ends = listOf(feels to "Feels like", temp to "Actual").sortedBy { it.first }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            End(ends[0].first, ends[0].second, end = false)
                            // (each glided graphic in its own scope: dragging along the chart redoes only it, each frame, not the page's top)
                            Box(Modifier.weight(1f).padding(horizontal = 16.dp).height(24.dp)) { OwnScope { FeelsBar(glided(temp), glided(feels), sweep, Modifier.fillMaxSize()) } }
                            End(ends[1].first, ends[1].second, end = true)
                        }
                    }
                }
                // (the card's look: the felt line bold, the thermometer's thin, the gap between in their temperature colours)
                item { Chart(hours.map { Pt(it.time, it.feels) }, { "${u.temp.of(it).roundToInt()}°" }, label, now = now, valueColor = { androidx.compose.ui.graphics.Color(tempArgb(it)) }, second = hours.map { Pt(it.time, it.temp) }, onPick = pick) }
                item { Explain("The bold line is how it feels, the thin one the thermometer, the gap between them coloured from cold to hot. “Feels like” is how warm or cold it seems on bare skin. Wind carries heat away, so a breezy day feels colder than the thermometer says; humid air stops sweat from cooling you, so a muggy day feels warmer. Sunshine adds warmth too.") }
                item { InfoRow("Today's range", "${u.t(today.feelsLo)} to ${u.t(today.feelsHi)}") }
            }
            Metric.WIND -> {
                val (bf, words) = beaufort(c.wind)
                item {
                    val h = pickedHour()
                    val wind = h?.wind ?: c.wind; val dir = h?.windDir ?: c.windDir
                    Hero(u.windSpeed(wind), pickedWhen() + "From the ${compass(dir)} (${dir}°)") { Weathervane(dir, wind, h?.gusts ?: c.gusts, true, sweep, Modifier.size(200.dp)) }
                }
                item { Chart(hours.map { Pt(it.time, u.wind.of(it.wind)) }, { "${it.roundToInt()}" }, label, floor = 0.0, now = now, unit = u.wind.label, onPick = pick) }
                item { InfoRow("Gusts", u.windSpeed(c.gusts), "Brief bursts stronger than the steady wind") }
                item { InfoRow("Beaufort scale", "Force $bf", words) }
                item { InfoRow("Today's strongest", u.windSpeed(today.windMax), "Gusts up to ${u.windSpeed(today.gustMax)}") }
                item { Explain("Wind is named for where it comes from: a north wind blows from the north. The arrow points the way it's blowing. Speeds are measured 10 meters up, so it's often a little calmer at street level and gustier between tall buildings.") }
            }
            Metric.HUMIDITY -> {
                // the page filled like the card's drop: water up to the humidity, the number in it
                item {
                    val h = pickedHour()
                    val humidity = h?.humidity ?: c.humidity; val dew = h?.dew ?: c.dew
                    WaterHeader(humidity.toDouble(), sweep) {
                        Txt("$humidity%", 44f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
                        // (the text colour itself: the quieter one was too faint on the water)
                        Txt(pickedWhen() + "Dew point ${u.t(dew)} · ${dewComfort(dew)}", 15f, ui.cs.onSurface, ui.semibold, maxLines = 2)
                    }
                }
                item { Chart(hours.map { Pt(it.time, it.humidity.toDouble()) }, { "${it.roundToInt()}%" }, label, floor = 0.0, ceiling = 100.0, now = now, onPick = pick) }
                item { Explain("Relative humidity is how close the air is to holding all the water it can at its temperature, so it rises at night as the air cools even when nothing else changes. The dew point says more about how it feels: the temperature at which dew would form. Below ${u.t(10.0)} the air feels dry; from ${u.t(19.0)} it feels humid; from ${u.t(22.0)}, oppressive; from ${u.t(24.0)}, miserable.") }
            }
            Metric.UV -> {
                // as the Air Quality page: the top washed in its band's colour, the hours as bars each in its band's
                // (a forecast without UV, the stand-in's: said so, not a "0 · Low" that isn't real)
                if (c.uv == null) { item { EmptyState("info", "No UV in This Forecast") }; return@PageList }
                item {
                    val uv = pickedHour()?.uv ?: c.uv
                    BandHero("${uvShown(uv)}", pickedWhen() + "${uvLevel(uv).label} · today's peak ${uvShown(today.uvMax)}", uvColor(uv)) { hole -> OwnScope { UvArc(glided(uv), sweep, Modifier.fillMaxWidth().height(120.dp), hole = hole) } }
                }
                // (never shorter than 3, so a night of nothing has an axis that reads)
                item { Chart(hours.take(24).map { Pt(it.time, it.uv) }, { "${uvShown(it)}" }, label, bars = true, floor = 0.0, ceiling = maxOf(3.0, hours.take(24).maxOfOrNull { it.uv } ?: 0.0), now = now, valueColor = { uvColor(it) }, onPick = pick) }
                item { InfoRow("Today's peak", "${uvShown(today.uvMax)} · ${uvLevel(today.uvMax).label}", uvLevel(today.uvMax).advice) }
                item { Heading("What the Numbers Mean") }
                listOf(1.0 to "0–2", 4.0 to "3–5", 7.0 to "6–7", 9.0 to "8–10", 11.0 to "11+").forEach { (v, r) ->
                    item { InfoRow("$r · ${uvLevel(v).label}", "", uvLevel(v).advice) }
                }
                item { Explain("The UV index measures the sun's burning ultraviolet light, highest around midday and in summer, and higher at altitude and near snow, sand or water. Clouds block less of it than you'd think.") }
            }
            Metric.PRECIP -> {
                item {
                    // the card's bars, the next 24 hours: how likely (pale) and how much (full); dragged along (or
                    // touched), the bar under the finger lit and its hour said above
                    val next = hours.take(24)
                    val h = pickedHour()
                    Hero(if (h != null) u.rainAmount(h.precip) else u.rainAmount(today.precip), if (h != null) pickedWhen() + "${h.pop}% chance" else "Expected today · ${today.pop}% chance") {
                        Column {
                            RainBars(next, sweep, Modifier.fillMaxWidth().height(110.dp).pickAlong(next.map { it.time }, pick)
                                .semantics { contentDescription = "Next 24 hours: " + next.mapIndexed { i, x -> "${if (i == 0) "Now" else label(x.time)}, ${x.pop}% chance" + if (x.precip >= 0.1) ", ${u.rainAmount(x.precip)}" else "" }.joinToString("; ") }, lit = next.indexOfFirst { it.time == picked }.takeIf { it >= 0 })
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                Txt("Now", 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 1)
                                next.lastOrNull()?.let { Txt(label(it.time), 12f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1) }
                            }
                        }
                    }
                }
                item { Heading("Next 7 Days") }
                item { WeekRainBars(f.days.drop(ti).take(7), LocalDate.parse(today.date), u, sweep) }
                item { Explain("The chance is how likely it is to rain or snow at least a little at some point in that hour or day; it isn't how long or how hard. The amount is the total expected, as melted water for snow (roughly 1 cm of snow for each mm of water).") }
            }
            Metric.PRESSURE -> {
                val t = pressureTrend(f.hours, now)
                // an old barometer: its words round it, the needle now and a faint one three hours before (the hour picked on
                // the graph: the needles then)
                val before = f.hours.lastOrNull { it.time <= now - 3 * 3600 }?.pressure
                item {
                    val h = pickedHour(); val at = h?.time ?: now
                    val hpa = h?.pressure ?: c.pressure; val was = f.hours.lastOrNull { it.time <= at - 3 * 3600 }?.pressure
                    Hero(u.press(hpa), pickedWhen() + pressureTrend(f.hours, at).label) { OwnScope { Barometer(glided(hpa), was?.let { glided(it) }, sweep, 260.dp) } }
                }
                item {
                    Chart(f.hours.filter { it.time >= now - 12 * 3600 && it.time <= now + 36 * 3600 }.map { Pt(it.time, it.pressure) },
                        { val v = u.pressure.of(it); if (u.pressure == com.jlees.miweather.data.PressureUnit.INHG) "%.2f".format(v) else "${v.roundToInt()}" },
                        label, now = now, unit = u.pressure.label, valueColor = { androidx.compose.ui.graphics.Color(com.jlees.miweather.radar.PRESSURE_RAMP.at(com.jlees.miweather.radar.pressureOnRamp(it))) }, onPick = pick)
                }
                item { Explain((if (before != null) "The faint needle is where it was three hours ago. " else "") + pressureMeaning(t) + " This is the pressure at sea level, so places at any height can be compared; average is about ${u.press(1013.0)}. Under ${u.press(1000.0)} is low (unsettled), over ${u.press(1025.0)} high (settled).") }
            }
            Metric.VISIBILITY -> {
                // a terrain going into the distance, the fog as thick as it's hard to see
                // (a forecast without it, the stand-in's: said so, not "0 m · Fog")
                if (c.visibility == null) { item { EmptyState("visibility", "No Visibility in This Forecast") }; return@PageList }
                item {
                    val v = pickedHour()?.visibility ?: c.visibility
                    FogTerrain(v, sweep) {
                        Txt(u.dist(v), 44f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
                        Txt(pickedWhen() + visibilityWord(v), 15f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 2)
                    }
                }
                item { Chart(hours.mapNotNull { h -> h.visibility?.let { Pt(h.time, u.distance.of(it)) } }, { if (it < 10) "%.1f".format(it) else "%.0f".format(it) }, label, floor = 0.0, now = now, unit = u.distance.label, onPick = pick) }
                item { Explain("How far you can see clearly. Fog, mist, haze, heavy rain and snow bring it down; under a kilometer is fog. Very clear air can reach well past 20 km.") }
            }
            Metric.BEST -> {
                // the panel's bars, large: dragged along (or touched), what that hour is good for, said above
                val next = hours.take(24)
                val windows = Outing.entries.associateWith { bestWindow(it, next, f.zone) }
                fun why(h: Hour) = listOf(
                    "feels ${u.t(h.feels)}",
                    if (h.pop <= 10) "dry" else "${h.pop}% chance of rain",
                    when { h.wind < 12 -> "light wind"; h.wind < 25 -> "breezy"; else -> "windy" },
                ).joinToString(", ")
                item {
                    val h = pickedHour()
                    val soonest = windows.entries.filter { it.value != null }.minByOrNull { it.value!!.start }
                    val (value, note) = when {
                        h != null -> {
                            val good = Outing.entries.filter { o -> goodFor(o, h, java.time.Instant.ofEpochSecond(h.time).atZone(f.zone).hour) }
                            momentLabel(h.time, now, f.zone, h24) to (if (good.isEmpty()) "Not a good hour to be out" else "Good for " + good.joinToString(" and ") { it.doing }) + " · " + why(h)
                        }
                        soonest != null -> spanLabel(soonest.value!!.start, soonest.value!!.end, now, f.zone, h24) to "Best for ${soonest.key.doing} · ${why(soonest.value!!.peak)}"
                        else -> "No good time" to "Nothing dry and comfortable in the next day"
                    }
                    Hero(value, note) {
                        Column(Modifier.pickAlong(next.map { it.time }, pick).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            val lit = next.indexOfFirst { it.time == picked }.takeIf { it >= 0 }
                            Outing.entries.forEach { o ->
                                Column {
                                    Txt(o.label, 13f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(bottom = 6.dp), maxLines = 1)
                                    OutingBar(o, next, f.zone, windows[o], sweep, Modifier.fillMaxWidth().height(18.dp), lit = lit)
                                }
                            }
                            Row(Modifier.fillMaxWidth()) {
                                Txt("Now", 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 1)
                                next.lastOrNull()?.let { Txt(label(it.time), 12f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1) }
                            }
                        }
                    }
                }
                Outing.entries.forEach { o ->
                    val w = windows[o]
                    item { InfoRow("Best for ${o.doing}", w?.let { spanLabel(it.start, it.end, now, f.zone, h24) } ?: "No good time", w?.let { why(it.peak).replaceFirstChar { c -> c.uppercase() } } ?: "No hour in the next day is dry and comfortable enough") }
                }
                item { Explain("Each hour of the next day is scored from its forecast. A walk is best dry, around ${u.t(18.0)}, without much wind or strong sun; a run is best cooler, around ${u.t(10.0)}, and not muggy; a ride minds the wind most. Walks and rides are by daylight, runs from ${timeOfDay(5 * 60, h24)} to ${timeOfDay(22 * 60, h24)}. The best stretch is the best hour and those either side nearly as good, up to three hours.") }
            }
            Metric.SUN -> {
                val days = f.days.drop(ti).take(7)
                item { SunScrub(f, ti, now, h24, sweep) }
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
                item { MoonScrub(now, f.zone, today0) }
                item { InfoRow("Next full moon", dayLabel(m.nextFull, today0)) }
                item { InfoRow("Next new moon", dayLabel(m.nextNew, today0)) }
                item { Explain("The moon goes from new to full and back every 29.5 days. Waxing means growing, waning shrinking. The phase is the same for everyone on Earth, worked out from the date, so it needs no connection.") }
            }
        }
    }
}

/**
 * The Sun page's top: the day's arc, large, its sun (or after dark the moon) at the moment scrubbed to with the slider
 * under it, from midnight to midnight: drag and watch it rise and set (the user's ask, 2026-12-05). Opens at now.
 */
@Composable
private fun SunScrub(f: Forecast, ti: Int, now: Long, h24: Boolean, sweep: () -> Float) {
    val today = f.days[ti]
    val start = LocalDate.parse(today.date).atStartOfDay(f.zone).toEpochSecond()
    // (midnight to midnight as the day really is: 23 or 25 hours when the clocks change, not always 86,400 seconds)
    val day = (LocalDate.parse(today.date).plusDays(1).atStartOfDay(f.zone).toEpochSecond() - start).toFloat()
    var at by remember { mutableLongStateOf(now) }
    val atNow = kotlin.math.abs(at - now) < 300
    val up = sunProgress(at, today.sunrise, today.sunset) != null
    Hero(clock(at, f.zone, h24) + if (atNow) " · Now" else "", (if (up) "The sun's up" else "The sun's down") +
        (if (today.sunrise > 0 && today.sunset > 0) " · sunrise ${clock(today.sunrise, f.zone, h24)}, sunset ${clock(today.sunset, f.zone, h24)}" else "")) {
        Column {
            SunArc(f, ti, at, h24, sweep, Modifier.fillMaxWidth().height(210.dp))
            Scrubber((at - start) / day, { v -> at = start + (v * day).toLong() }, "Midnight", "Midnight", (now - start) / day, state = clock(at, f.zone, h24))
        }
    }
}

/**
 * The Moon page's top: the moon, large, as it looks on the day scrubbed to with the slider under it, a fortnight either
 * way: drag and watch it wax and wane (the user's ask, 2026-12-05). Opens at now.
 */
@Composable
private fun MoonScrub(now: Long, zone: java.time.ZoneId, today: LocalDate) {
    val ui = LocalUi.current
    var days by remember { mutableFloatStateOf(0f) }
    val at = now + (days * 86_400).toLong()
    val m = moon(at)
    val day = dateAt(at, zone)
    Column(Modifier.fillMaxWidth().listInset().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MoonDisc(m.symbolTurn, 180.dp, dark = ui.cs.surfaceContainerHighest)
        Txt(m.name, 26f, ui.cs.onSurface, ui.extrabold, Modifier.padding(top = 16.dp))
        Txt("${m.illumination}% lit · ${m.age.roundToInt()} days old · " + (if (kotlin.math.abs(days) < 0.02f) "Now" else dayLabel(day, today)), 14f, ui.cs.onSurfaceVariant, ui.semibold)
        Scrubber((days + 15f) / 30f, { v -> days = v * 30f - 15f }, "2 weeks ago", "In 2 weeks", 0.5f, state = if (kotlin.math.abs(days) < 0.02f) "Now" else dayLabel(day, today))
    }
}

/**
 * A scrubber under a page's graphic: the whole width a slider ([value] 0 … 1), its ends' words under it, a mark at now
 * ([nowAt], 0 … 1) that the thumb catches on with a tick.
 */
@Composable
private fun Scrubber(value: Float, onChange: (Float) -> Unit, start: String, end: String, nowAt: Float, state: String) {
    val ui = LocalUi.current
    val haptics = LocalHaptics.current
    // (whether it's caught at now: the tick only as it's caught, where a value rounded off now ticked on every move)
    var held by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Box {
            androidx.compose.material3.Slider(
                value = value.coerceIn(0f, 1f),
                onValueChange = { v ->
                    // (caught at now, a tick as it does)
                    val near = kotlin.math.abs(v - nowAt) < 0.015f
                    if (near && !held) haptics?.tick()
                    held = near
                    onChange(if (near) nowAt else v)
                },
                // (TalkBack reads the moment, not a percentage)
                modifier = Modifier.fillMaxWidth().semantics { stateDescription = state },
            )
            val mark = ui.cs.onSurfaceVariant
            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                val inset = 2.dp.toPx() // (the thumb's half width, Material 3's 4 dp handle: where the track starts)
                val x = inset + (size.width - 2 * inset) * nowAt.coerceIn(0f, 1f)
                drawRoundRect(mark, androidx.compose.ui.geometry.Offset(x - 1.dp.toPx(), size.height - 6.dp.toPx()), androidx.compose.ui.geometry.Size(2.dp.toPx(), 6.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Txt(start, 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 1)
            Txt(end, 12f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
        }
    }
}

/**
 * The moon drawn as it looks: its lit part from [turn] (0 new … 0.5 full … 1 new again). The lit part is always the pale
 * one: the text colour in dark theme, and in light the inverse colours (a pale moon on a dark disc), so it never reads as
 * its own negative. [dark]: the unlit part in dark theme (a step off whatever it sits on).
 */
@Composable
fun MoonDisc(turn: Float, diameter: androidx.compose.ui.unit.Dp = 120.dp, dark: androidx.compose.ui.graphics.Color = LocalUi.current.cs.surfaceContainerHighest) {
    val ui = LocalUi.current
    val lit = if (ui.isDark) ui.cs.onSurface else ui.cs.inverseOnSurface
    @Suppress("NAME_SHADOWING") val dark = if (ui.isDark) dark else ui.cs.inverseSurface
    androidx.compose.foundation.Canvas(Modifier.size(diameter)) { drawMoon(center, size.minDimension / 2, turn, lit, dark) }
}

/** The moon at [c], radius [r], as it looks at [turn]: its [dark] disc with the [lit] part on it (the Moon card, the night's arc). */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMoon(c: androidx.compose.ui.geometry.Offset, r: Float, turn: Float, lit: androidx.compose.ui.graphics.Color, dark: androidx.compose.ui.graphics.Color) {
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
