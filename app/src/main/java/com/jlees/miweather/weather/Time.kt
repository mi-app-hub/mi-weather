// Times and dates as mi. writes them, at the place's own clock (a forecast for Tokyo shows Tokyo's hours, and an hour
// after a daylight-saving change inside the forecast is labelled by the clock that day keeps): "3 PM" or
// "15:00" by the phone's 12/24-hour setting, "Today", "Tomorrow", the weekday within a week, else "Dec 3". Pure (the
// 12/24-hour choice is passed in), tested in RulesTest.
package com.jlees.miweather.weather

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.Words
import com.jlees.miweather.ui.common.str

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

private fun at(sec: Long, zone: ZoneId) = Instant.ofEpochSecond(sec).atZone(zone)

private fun clockText(t: java.time.temporal.TemporalAccessor, h24: Boolean) =
    if (h24) DateTimeFormatter.ofPattern("HH:mm", Words.locale).format(t) else formatted(R.string.h_mm_a, t)

/**
 * [t] written with the date pattern [id] in the app's language: a language pack's, or English's when the pack's won't
 * parse or won't write [t] (a time zone asked of a date, say). A pack is downloaded: a pattern it gets wrong must never
 * crash every screen, widget and background check that shows a time.
 */
private fun formatted(@androidx.annotation.StringRes id: Int, t: java.time.temporal.TemporalAccessor): String =
    runCatching { DateTimeFormatter.ofPattern(str(id), Words.locale).format(t) }
        .getOrElse { DateTimeFormatter.ofPattern(Words.res().getString(id), Words.locale).format(t) }

/** "3:45 PM" / "15:45". */
fun clock(sec: Long, zone: ZoneId, h24: Boolean): String = clockText(at(sec, zone), h24)

/**
 * A time of day [minutes] past midnight, as [clock] writes it: "2:30 AM" every day (made into a moment today, it read
 * "3:30 AM" on the day the clocks went forward over it).
 */
fun timeOfDay(minutes: Int, h24: Boolean): String = clockText(java.time.LocalTime.of(minutes / 60 % 24, minutes % 60), h24)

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
    val hours = if (h24) "${a.format(DateTimeFormatter.ofPattern("HH", Words.locale))}–${b.format(DateTimeFormatter.ofPattern("HH", Words.locale))}"
    else {
        val sameHalf = (a.hour < 12) == (b.hour < 12) && b.hour != 0
        if (sameHalf) "${a.format(DateTimeFormatter.ofPattern("h", Words.locale))}–${b.format(DateTimeFormatter.ofPattern("h a", Words.locale))}"
        else "${a.format(DateTimeFormatter.ofPattern("h a", Words.locale))}–${b.format(DateTimeFormatter.ofPattern("h a", Words.locale))}"
    }
    val today = dateAt(nowSec, zone)
    return if (a.toLocalDate() == today) hours else "${dayLabel(a.toLocalDate(), today)} $hours"
}

/** An hour's label in a strip: "3 PM" / "15". */
fun hourLabel(sec: Long, zone: ZoneId, h24: Boolean): String =
    at(sec, zone).format(DateTimeFormatter.ofPattern(if (h24) "HH" else "h a", Words.locale))

/** The date at the place for [sec]. */
fun dateAt(sec: Long, zone: ZoneId): LocalDate = at(sec, zone).toLocalDate()

/** "Today", "Tomorrow", "Yesterday", the weekday within a week ("Fri"), else "Dec 3" ("Dec 3, 2027" in another year). */
fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> str(R.string.today_2)
    today.plusDays(1) -> str(R.string.tomorrow_2)
    today.minusDays(1) -> str(R.string.yesterday)
    else -> if (date.isAfter(today) && date.isBefore(today.plusDays(7))) date.dayOfWeek.getDisplayName(TextStyle.SHORT, Words.locale)
    else formatted(if (date.year == today.year) R.string.mmm_d else R.string.mmm_d_yyyy, date)
}

/** "Friday, November 27": a day's page heading. */
fun longDay(date: LocalDate): String = formatted(R.string.eeee_mmmm_d, date)

/** "10 h 32 min" of daylight. */
fun duration(seconds: Double): String {
    val m = (seconds / 60).toLong()
    return if (m >= 60) str(R.string.x_h_x_min, m / 60, m % 60) else str(R.string.x_min, m)
}
