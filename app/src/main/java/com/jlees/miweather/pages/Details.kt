// The detail pages behind the home page's parts, each complete in itself so nothing needs a website: hour by hour, one
// day, and each number (with a chart of what's coming and what it means). Air quality and alerts are in AirAlerts.kt.
package com.jlees.miweather.pages

import com.jlees.miweather.R

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.jlees.miweather.Metric
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.home.*
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.*
import java.time.LocalDate
import kotlin.math.roundToInt


/** The chart's tabs: what's charted over the next 48 hours. */
private enum class HourChart(@androidx.annotation.StringRes private val labelId: Int) { TEMP(R.string.temperature), RAIN(R.string.rain), WIND(R.string.wind), UV(R.string.uv); val label: String get() = str(labelId) }

/** The next 48 hours: a chart (temperature, rain, wind or UV) and every hour as a row; [at]: the hour tapped, opened at. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HourlyPage(vm: WeatherViewModel, id: String, at: Long? = null) {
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
    // (the hours' column as wide as its widest label at this Font Size: "12 PM" was cut at large text)
    val hourColumn = textWidth(hours.map { hourLabel(it.time, f.zone, h24) }, 14f, ui.semibold, atLeast = spWidth(52))
    // the hour tapped on the home page: the list opens at its row, its day's heading over it (at the heading itself when
    // it's the day's first; else a heading's height above the row, where the held heading sits); the first hour, at the
    // top as ever
    // (items: the line, the tabs and the chart, then each day's heading and hours)
    var startAt = 0; var underHeading = false
    if (at != null && hours.size > 1 && at > hours[0].time) {
        var i = 3; var day: LocalDate? = null
        for (h in hours) {
            val d = dateAt(h.time, f.zone)
            val heading = d != day
            if (heading) { day = d; i++ }
            if (h.time >= at) { startAt = if (heading) i - 1 else i; underHeading = !heading; break }
            i++
        }
    }
    // (a heading's height: its 30 dp of padding and a line of its 15 sp words, and the gap under it)
    PageList(startAt, startBack = if (underHeading) 30.dp + spWidth(21) + listGap().dp else 0.dp) {
        item(key = "updated") { UpdatedLine(Modifier.listInset().padding(start = 4.dp), f.fetchedAt) }
        item(key = "tabs") {
            LazyRow(contentPadding = PaddingValues(horizontal = if (ui.tableLists) 20.dp else 0.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(HourChart.entries.filter { it != HourChart.UV || f.hasUv }) { c -> ChipButton(c.label, showing == c) { chart = c } }
            }
        }
        item(key = "chart") {
            val label = { t: Long -> hourLabel(t, f.zone, h24) }
            when (showing) {
                HourChart.TEMP -> Chart(hours.map { Pt(it.time, u.temp.of(it.temp)) }, { "${it.roundToInt()}°" }, label, now = now, zone = f.zone)
                HourChart.RAIN -> Chart(hours.map { Pt(it.time, it.pop.toDouble()) }, { "${it.roundToInt()}%" }, label, bars = true, floor = 0.0, ceiling = 100.0, now = now, zone = f.zone)
                HourChart.WIND -> Chart(hours.map { Pt(it.time, u.wind.of(it.wind)) }, { "${it.roundToInt()}" }, label, floor = 0.0, now = now, unit = u.wind.label, zone = f.zone)
                HourChart.UV -> Chart(hours.map { Pt(it.time, it.uv) }, { "${uvShown(it)}" }, label, floor = 0.0, now = now, zone = f.zone)
            }
        }
        var lastDay: LocalDate? = null
        hours.forEach { h ->
            val d = dateAt(h.time, f.zone)
            // (each day's heading held at the top while its hours scroll under it: which day an hour is always shows,
            // opened at an hour too)
            if (d != lastDay) { lastDay = d; stickyHeader(key = "d:$d") { Box(Modifier.fillMaxWidth().background(ui.cs.surfaceContainerLow)) { Heading(if (d == today) str(R.string.today) else longDay(d)) } } }
            item(key = h.time) {
                Row(Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(hourLabel(h.time, f.zone, h24), 14f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.width(hourColumn), maxLines = 1)
                    Sym(condition(h.code).symbol(h.isDay), 24f, ui.cs.onSurface, Modifier.padding(end = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Txt("${u.t(h.temp)}  ${condition(h.code).label}", 15f, ui.cs.onSurface, ui.bold, maxLines = 1)
                        Txt(listOf(str(R.string.feels_x, u.t(h.feels)), str(R.string.wind_x_x, compass(h.windDir), u.windSpeed(h.wind)), str(R.string.humidity_x, h.humidity)).joinToString(" · "), 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 2) // (two lines at large text: humidity, now labelled, was cut off the end)
                    }
                    // (the chance beside a drop, so it isn't read as a second humidity; TalkBack says what it is)
                    Column(Modifier.clearAndSetSemantics { contentDescription = listOfNotNull(str(R.string.x_chance_of_rain, h.pop), if (h.precip > 0) u.rainAmount(h.precip) else null).joinToString(str(R.string.list_separator)) }, horizontalAlignment = Alignment.End) {
                        val chance = if (h.pop >= 30) ui.cs.tertiary else ui.cs.onSurfaceVariant
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Sym("water_drop", 13f, chance, Modifier.padding(end = 2.dp))
                            Txt("${h.pop}%", 14f, chance, ui.bold)
                        }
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
    val d = f.days.firstOrNull { it.date == date } ?: return PageList { item(key = "gone") { EmptyState("schedule", str(R.string.not_in_the_forecast)) } }
    val ui = LocalUi.current
    val u = vm.units
    val h24 = h24()
    val local = LocalDate.parse(date)
    val hours = f.hours.filter { dateAt(it.time, f.zone) == local }
    val cond = condition(d.code)
    val di = f.days.indexOf(d)
    PageList {
        item(key = "top") {
            Row(Modifier.fillMaxWidth().listInset().padding(start = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Sym(cond.day, 56f, ui.cs.onSurface, Modifier.padding(end = 16.dp))
                Column(Modifier.weight(1f)) {
                    Txt("${u.t(d.hi)} / ${u.t(d.lo)}", 34f, ui.cs.onSurface, ui.extrabold, maxLines = 1, minSize = 24f)
                    Txt(cond.label, 16f, ui.cs.onSurfaceVariant, ui.semibold)
                    UpdatedLine(at = f.fetchedAt)
                }
                // the day before and after, in place of this one (Back still goes to where it was opened from)
                @Composable fun Step(to: Day?, label: String, back: Boolean) = androidx.compose.material3.IconButton(onClick = { to?.let { vm.replacePage(com.jlees.miweather.Page.DayPage(id, it.date)) } }, enabled = to != null) {
                    Sym("chevron_right", 24f, if (to != null) ui.cs.onSurfaceVariant else ui.cs.onSurfaceVariant.copy(alpha = 0.38f), if (back) Modifier.graphicsLayer { scaleX = -1f } else Modifier, label = label)
                }
                Step(f.days.getOrNull(di - 1), str(R.string.previous_day), back = true)
                Step(f.days.getOrNull(di + 1), str(R.string.next_day), back = false)
            }
        }
        if (hours.size > 2) item(key = "chart") {
            Chart(hours.map { Pt(it.time, u.temp.of(it.temp)) }, { "${it.roundToInt()}°" }, { hourLabel(it, f.zone, h24) }, now = System.currentTimeMillis() / 1000)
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
        item(key = "h1") { Heading(str(R.string.temperature), "thermostat") }
        item(key = "hi") { InfoRow(str(R.string.high), u.t(d.hi), str(R.string.feels_like_x, u.t(d.feelsHi))) }
        item(key = "lo") { InfoRow(str(R.string.low), u.t(d.lo), str(R.string.feels_like_x, u.t(d.feelsLo))) }
        item(key = "h2") { Heading(str(R.string.rain_snow), "water_drop") }
        item(key = "pop") { InfoRow(str(R.string.chance), "${d.pop}%", str(R.string.of_at_least_a_little_at)) }
        item(key = "amt") { InfoRow(str(R.string.amount), u.rainAmount(d.precip), if (d.precipHours > 0) plural(R.plurals.over_about_hours, d.precipHours.roundToInt()) else null) }
        if (d.snow > 0) item(key = "snow") { InfoRow(str(R.string.snow), u.snowAmount(d.snow)) }
        item(key = "h3") { Heading(str(R.string.wind), "air") }
        item(key = "wind") { InfoRow(str(R.string.strongest), u.windSpeed(d.windMax), str(R.string.mostly_from_the_x, compass(d.windDir))) }
        item(key = "gust") { InfoRow(str(R.string.gusts), str(R.string.up_to_x, u.windSpeed(d.gustMax)), beaufort(d.gustMax).second) }
        item(key = "h4") { Heading(str(R.string.sun), "clear_day") }
        if (d.sunrise > 0) item(key = "rise") { InfoRow(str(R.string.sunrise), clock(d.sunrise, f.zone, h24)) }
        if (d.sunset > 0) item(key = "set") { InfoRow(str(R.string.sunset), clock(d.sunset, f.zone, h24)) }
        item(key = "day") { InfoRow(str(R.string.daylight), duration(d.daylight)) }
        if (f.hasUv) item(key = "uv") { InfoRow(str(R.string.uv_peak), "${uvShown(d.uvMax)} · ${uvLevel(d.uvMax).label}", uvLevel(d.uvMax).advice) }
        // (the day's own noon: at the poles there's no sunset to go by, and every day showed today's moon)
        val m = moon(local.atTime(12, 0).atZone(f.zone).toEpochSecond())
        item(key = "moon") { InfoRow(str(R.string.moon), m.name, str(R.string.x_lit, m.illumination)) }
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
    // (each top says how old the forecast is: a saved one was read as current)
    CompositionLocalProvider(LocalUpdated provides f.fetchedAt) { PageList {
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
                        val ends = listOf(feels to str(R.string.feels_like_series), temp to str(R.string.actual)).sortedBy { it.first }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            End(ends[0].first, ends[0].second, end = false)
                            // (each glided graphic in its own scope: dragging along the chart redoes only it, each frame, not the page's top)
                            Box(Modifier.weight(1f).padding(horizontal = 16.dp).height(24.dp)) { OwnScope { FeelsBar(glided(temp), glided(feels), sweep, Modifier.fillMaxSize()) } }
                            End(ends[1].first, ends[1].second, end = true)
                        }
                    }
                }
                // (the card's look: the felt line bold, the thermometer's thin, the gap between in their temperature colours)
                item { Chart(hours.map { Pt(it.time, it.feels) }, { "${u.temp.of(it).roundToInt()}°" }, label, now = now, valueColor = { androidx.compose.ui.graphics.Color(tempArgb(it)) }, second = hours.map { Pt(it.time, it.temp) }, onPick = pick, zone = f.zone) }
                item { Explain(str(R.string.the_bold_line_is_how_it)) }
                item { InfoRow(str(R.string.today_s_range), str(R.string.x_to_x, u.t(today.feelsLo), u.t(today.feelsHi))) }
            }
            Metric.WIND -> {
                val (bf, words) = beaufort(c.wind)
                item {
                    val h = pickedHour()
                    val wind = h?.wind ?: c.wind; val dir = h?.windDir ?: c.windDir
                    Hero(u.windSpeed(wind), pickedWhen() + str(R.string.from_the_x_x, compass(dir), dir)) { Weathervane(dir, wind, h?.gusts ?: c.gusts, true, sweep, Modifier.size(200.dp)) }
                }
                item { Chart(hours.map { Pt(it.time, u.wind.of(it.wind)) }, { "${it.roundToInt()}" }, label, floor = 0.0, now = now, unit = u.wind.label, onPick = pick, zone = f.zone) }
                item { InfoRow(str(R.string.gusts), u.windSpeed(c.gusts), str(R.string.brief_bursts_stronger_than_the_steady)) }
                item { InfoRow(str(R.string.beaufort_scale), str(R.string.force_x, bf), words) }
                item { InfoRow(str(R.string.today_s_strongest), u.windSpeed(today.windMax), str(R.string.gusts_up_to_x, u.windSpeed(today.gustMax))) }
                item { Explain(str(R.string.wind_is_named_for_where_it)) }
            }
            Metric.HUMIDITY -> {
                // the page filled like the card's drop: water up to the humidity, the number in it
                item {
                    val h = pickedHour()
                    val humidity = h?.humidity ?: c.humidity; val dew = h?.dew ?: c.dew
                    WaterHeader(humidity.toDouble(), sweep) {
                        Txt("$humidity%", 44f, ui.cs.onSurface, ui.extrabold, maxLines = 1, minSize = 28f)
                        // (the text colour itself: the quieter one was too faint on the water)
                        Txt(pickedWhen() + str(R.string.dew_point_x_x, u.t(dew), dewComfort(dew)), 15f, ui.cs.onSurface, ui.semibold, maxLines = 4)
                        UpdatedLine()
                    }
                }
                item { Chart(hours.map { Pt(it.time, it.humidity.toDouble()) }, { "${it.roundToInt()}%" }, label, floor = 0.0, ceiling = 100.0, now = now, onPick = pick, zone = f.zone) }
                item { Explain(str(R.string.relative_humidity_is_how_close_the, u.t(10.0), u.t(19.0), u.t(22.0), u.t(24.0))) }
            }
            Metric.UV -> {
                // as the Air Quality page: the top washed in its band's colour, the hours as bars each in its band's
                // (a forecast without UV, the stand-in's: said so, not a "0 · Low" that isn't real)
                if (c.uv == null) { item { EmptyState("info", str(R.string.no_uv_in_this_forecast)) }; return@PageList }
                item {
                    val uv = pickedHour()?.uv ?: c.uv
                    BandHero("${uvShown(uv)}", pickedWhen() + str(R.string.x_today_s_peak_x, uvLevel(uv).label, uvShown(today.uvMax)), uvColor(uv)) { hole -> OwnScope { UvArc(glided(uv), sweep, Modifier.fillMaxWidth().height(120.dp), hole = hole) } }
                }
                // (never shorter than 3, so a night of nothing has an axis that reads)
                item { Chart(hours.take(24).map { Pt(it.time, it.uv) }, { "${uvShown(it)}" }, label, bars = true, floor = 0.0, ceiling = maxOf(3.0, hours.take(24).maxOfOrNull { it.uv } ?: 0.0), now = now, valueColor = { uvColor(it) }, onPick = pick, zone = f.zone) }
                item { InfoRow(str(R.string.today_s_peak), "${uvShown(today.uvMax)} · ${uvLevel(today.uvMax).label}", uvLevel(today.uvMax).advice) }
                item { Heading(str(R.string.what_the_numbers_mean)) }
                listOf(1.0 to "0–2", 4.0 to "3–5", 7.0 to "6–7", 9.0 to "8–10", 11.0 to "11+").forEach { (v, r) ->
                    item { InfoRow("$r · ${uvLevel(v).label}", "", uvLevel(v).advice) }
                }
                item { Explain(str(R.string.the_uv_index_measures_the_sun)) }
            }
            Metric.PRECIP -> {
                item {
                    // the card's bars, the next 24 hours: how likely (pale) and how much (full); dragged along (or
                    // touched), the bar under the finger lit and its hour said above
                    val next = hours.take(24)
                    val h = pickedHour()
                    Hero(if (h != null) u.rainAmount(h.precip) else u.rainAmount(today.precip), if (h != null) pickedWhen() + str(R.string.x_chance, h.pop) else str(R.string.expected_today_x_chance, today.pop)) {
                        Column {
                            RainBars(next, sweep, Modifier.fillMaxWidth().height(110.dp).pickAlong(next.map { it.time }, pick)
                                .semantics { contentDescription = str(R.string.next_24_hours_2) + next.mapIndexed { i, x -> str(R.string.x_x_chance_hour, if (i == 0) str(R.string.now) else label(x.time), x.pop) + if (x.precip >= 0.1) ", ${u.rainAmount(x.precip)}" else "" }.joinToString("; ") }, lit = next.indexOfFirst { it.time == picked }.takeIf { it >= 0 })
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                Txt(str(R.string.now), 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 1)
                                next.lastOrNull()?.let { Txt(label(it.time), 12f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1) }
                            }
                        }
                    }
                }
                item { Heading(str(R.string.next_7_days)) }
                item { WeekRainBars(f.days.drop(ti).take(7), LocalDate.parse(today.date), u, sweep) }
                item { Explain(str(R.string.the_chance_is_how_likely_it)) }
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
                        label, now = now, unit = u.pressure.label, valueColor = { androidx.compose.ui.graphics.Color(com.jlees.miweather.radar.PRESSURE_RAMP.at(com.jlees.miweather.radar.pressureOnRamp(it))) }, onPick = pick, zone = f.zone)
                }
                item { Explain((if (before != null) str(R.string.the_faint_needle_is_where_it) else "") + pressureMeaning(t) + str(R.string.this_is_the_pressure_at_sea, u.press(1013.0), u.press(1000.0), u.press(1025.0))) }
            }
            Metric.VISIBILITY -> {
                // a terrain going into the distance, the fog as thick as it's hard to see
                // (a forecast without it, the stand-in's: said so, not "0 m · Fog")
                if (c.visibility == null) { item { EmptyState("visibility", str(R.string.no_visibility_in_this_forecast)) }; return@PageList }
                item {
                    val v = pickedHour()?.visibility ?: c.visibility
                    FogTerrain(v, sweep) {
                        Txt(u.dist(v), 44f, ui.cs.onSurface, ui.extrabold, maxLines = 1, minSize = 28f)
                        Txt(pickedWhen() + visibilityWord(v), 15f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 4)
                        UpdatedLine()
                    }
                }
                item { Chart(hours.mapNotNull { h -> h.visibility?.let { Pt(h.time, u.distance.of(it)) } }, { if (it < 10) "%.1f".format(it) else "%.0f".format(it) }, label, floor = 0.0, now = now, unit = u.distance.label, onPick = pick, zone = f.zone) }
                item { Explain(str(R.string.how_far_you_can_see_clearly)) }
            }
            Metric.BEST -> {
                // the panel's bars, large: dragged along (or touched), what that hour is good for, said above
                val next = hours.take(24)
                val windows = Outing.entries.associateWith { bestWindow(it, next, f.zone) }
                fun why(h: Hour) = listOf(
                    str(R.string.feels_x_2, u.t(h.feels)),
                    if (h.pop <= 10) str(R.string.dry_lower) else str(R.string.x_chance_of_rain, h.pop),
                    when { h.wind < 12 -> str(R.string.light_wind); h.wind < 25 -> str(R.string.breezy); else -> str(R.string.windy) },
                ).joinToString(str(R.string.list_separator))
                item {
                    val h = pickedHour()
                    val soonest = windows.entries.filter { it.value != null }.minByOrNull { it.value!!.start }
                    val (value, note) = when {
                        h != null -> {
                            val good = Outing.entries.filter { o -> goodFor(o, h, java.time.Instant.ofEpochSecond(h.time).atZone(f.zone).hour) }
                            momentLabel(h.time, now, f.zone, h24) to (if (good.isEmpty()) str(R.string.not_a_good_hour_to_be) else str(R.string.good_for) + good.joinToString(str(R.string.and)) { it.doing }) + "\n" + why(h).replaceFirstChar { it.uppercase() }
                        }
                        soonest != null -> spanLabel(soonest.value!!.start, soonest.value!!.end, now, f.zone, h24) to str(R.string.best_for_x, soonest.key.doing) + "\n" + why(soonest.value!!.peak).replaceFirstChar { it.uppercase() }
                        else -> str(R.string.no_good_time) to str(R.string.nothing_dry_and_comfortable)
                    }
                    Hero(value, note) {
                        Column(Modifier.pickAlong(next.map { it.time }, pick).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            val lit = next.indexOfFirst { it.time == picked }.takeIf { it >= 0 }
                            Outing.entries.forEach { o ->
                                Column {
                                    Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Sym(o.symbol, 18f, ui.cs.onSurfaceVariant)
                                        Txt(o.label, 13f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(start = 6.dp), maxLines = 1)
                                    }
                                    OutingBar(o, next, f.zone, windows[o], sweep, Modifier.fillMaxWidth().height(18.dp), lit = lit)
                                }
                            }
                            Row(Modifier.fillMaxWidth()) {
                                Txt(str(R.string.now), 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 1)
                                next.lastOrNull()?.let { Txt(label(it.time), 12f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1) }
                            }
                        }
                    }
                }
                Outing.entries.forEach { o ->
                    val w = windows[o]
                    item { InfoRow(str(R.string.best_for_x, o.doing), w?.let { spanLabel(it.start, it.end, now, f.zone, h24) } ?: str(R.string.no_good_time), w?.let { why(it.peak).replaceFirstChar { c -> c.uppercase() } } ?: str(R.string.no_hour_in_the_next_day)) }
                }
                item { Explain(str(R.string.each_hour_of_the_next_day, u.t(18.0), u.t(10.0), timeOfDay(5 * 60, h24), timeOfDay(22 * 60, h24))) }
            }
            Metric.SUN -> {
                val days = f.days.drop(ti).take(7)
                item { SunScrub(f, ti, now, h24, sweep) }
                item { InfoRow(str(R.string.daylight_today), duration(today.daylight)) }
                f.days.getOrNull(ti - 1)?.let { y ->
                    val diff = ((today.daylight - y.daylight) / 60).roundToInt()
                    item { InfoRow(str(R.string.compared_with_yesterday), if (diff == 0) str(R.string.about_the_same) else str(if (diff > 0) R.string.x_min_longer else R.string.x_min_shorter, kotlin.math.abs(diff))) }
                }
                item { Heading(str(R.string.this_week)) }
                days.forEach { d -> item { InfoRow(dayLabel(LocalDate.parse(d.date), LocalDate.parse(today.date)), "${if (d.sunrise > 0) clock(d.sunrise, f.zone, h24) else "—"} – ${if (d.sunset > 0) clock(d.sunset, f.zone, h24) else "—"}", duration(d.daylight)) } }
            }
            Metric.MOON -> {
                val m = moon(now)
                val today0 = LocalDate.parse(today.date)
                item { MoonScrub(now, f.zone, today0) }
                item { InfoRow(str(R.string.next_full_moon), dayLabel(m.nextFull, today0)) }
                item { InfoRow(str(R.string.next_new_moon), dayLabel(m.nextNew, today0)) }
                item { Explain(str(R.string.the_moon_goes_from_new_to)) }
            }
        }
    } }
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
    Hero(clock(at, f.zone, h24) + if (atNow) str(R.string.now_2) else "", (if (up) str(R.string.the_sun_s_up) else str(R.string.the_sun_s_down)) +
        (if (today.sunrise > 0 && today.sunset > 0) str(R.string.sunrise_x_sunset_x, clock(today.sunrise, f.zone, h24), clock(today.sunset, f.zone, h24)) else "")) {
        Column {
            SunArc(f, ti, at, h24, sweep, Modifier.fillMaxWidth().height(210.dp))
            Scrubber((at - start) / day, { v -> at = start + (v * day).toLong() }, str(R.string.midnight), str(R.string.midnight), (now - start) / day, state = clock(at, f.zone, h24))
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
        Txt(plural(R.plurals.lit_days_old, m.age.roundToInt(), m.illumination) + (if (kotlin.math.abs(days) < 0.02f) str(R.string.now) else dayLabel(day, today)), 14f, ui.cs.onSurfaceVariant, ui.semibold)
        Scrubber((days + 15f) / 30f, { v -> days = v * 30f - 15f }, str(R.string.t_2_weeks_ago), str(R.string.in_2_weeks), 0.5f, state = if (kotlin.math.abs(days) < 0.02f) str(R.string.now) else dayLabel(day, today))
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
