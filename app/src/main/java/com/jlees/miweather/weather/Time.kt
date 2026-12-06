// Times and dates as mi. writes them, at the place's own clock (a forecast for Tokyo shows Tokyo's hours, and an hour
// after a daylight-saving change inside the forecast is labelled by the clock that day keeps): "3 PM" or
// "15:00" by the phone's 12/24-hour setting, "Today", "Tomorrow", the weekday within a week, else "Dec 3". Pure (the
// 12/24-hour choice is passed in), tested in RulesTest.
package com.jlees.miweather.weather

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private fun at(sec: Long, zone: ZoneId) = Instant.ofEpochSecond(sec).atZone(zone)

private fun clockPattern(h24: Boolean) = DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", Locale.getDefault())

/** "3:45 PM" / "15:45". */
fun clock(sec: Long, zone: ZoneId, h24: Boolean): String = at(sec, zone).format(clockPattern(h24))

/**
 * A time of day [minutes] past midnight, as [clock] writes it: "2:30 AM" every day (made into a moment today, it read
 * "3:30 AM" on the day the clocks went forward over it).
 */
fun timeOfDay(minutes: Int, h24: Boolean): String = java.time.LocalTime.of(minutes / 60 % 24, minutes % 60).format(clockPattern(h24))

/** A moment: "3:45 PM" today, else with its day ("Tomorrow, 3:45 PM", "Dec 2, 3:45 PM"): when it was updated, the hour picked on a graph. */
fun momentLabel(sec: Long, nowSec: Long, zone: ZoneId, h24: Boolean): String {
    val date = dateAt(sec, zone); val today = dateAt(nowSec, zone)
    return if (date == today) clock(sec, zone, h24) else "${dayLabel(date, today)}, ${clock(sec, zone, h24)}"
}

/**
 * A stretch of time, [start] to [end] (unix seconds), short: "4–7 PM", "11 AM–2 PM", "16–19"; with its day when it isn't
 * today ([nowSec]): "Tomorrow 7–9 AM".
 */
fun spanLabel(start: Long, end: Long, nowSec: Long, zone: ZoneId, h24: Boolean): String {
    val a = at(start, zone); val b = at(end, zone)
    val hours = if (h24) "${a.format(DateTimeFormatter.ofPattern("HH", Locale.getDefault()))}–${b.format(DateTimeFormatter.ofPattern("HH", Locale.getDefault()))}"
    else {
        val sameHalf = (a.hour < 12) == (b.hour < 12) && b.hour != 0
        if (sameHalf) "${a.format(DateTimeFormatter.ofPattern("h", Locale.getDefault()))}–${b.format(DateTimeFormatter.ofPattern("h a", Locale.getDefault()))}"
        else "${a.format(DateTimeFormatter.ofPattern("h a", Locale.getDefault()))}–${b.format(DateTimeFormatter.ofPattern("h a", Locale.getDefault()))}"
    }
    val today = dateAt(nowSec, zone)
    return if (a.toLocalDate() == today) hours else "${dayLabel(a.toLocalDate(), today)} $hours"
}

/** An hour's label in a strip: "3 PM" / "15". */
fun hourLabel(sec: Long, zone: ZoneId, h24: Boolean): String =
    at(sec, zone).format(DateTimeFormatter.ofPattern(if (h24) "HH" else "h a", Locale.getDefault()))

/** The date at the place for [sec]. */
fun dateAt(sec: Long, zone: ZoneId): LocalDate = at(sec, zone).toLocalDate()

/** "Today", "Tomorrow", "Yesterday", the weekday within a week ("Fri"), else "Dec 3" ("Dec 3, 2027" in another year). */
fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    today.minusDays(1) -> "Yesterday"
    else -> if (date.isAfter(today) && date.isBefore(today.plusDays(7))) date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
    else date.format(DateTimeFormatter.ofPattern(if (date.year == today.year) "MMM d" else "MMM d, yyyy", Locale.getDefault()))
}

/** "Friday, November 27": a day's page heading. */
fun longDay(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault()))

/** "10 h 32 min" of daylight. */
fun duration(seconds: Double): String {
    val m = (seconds / 60).toLong()
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}
