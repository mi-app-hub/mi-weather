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

/** "3:45 PM" / "15:45". */
fun clock(sec: Long, zone: ZoneId, h24: Boolean): String =
    at(sec, zone).format(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", Locale.getDefault()))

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
