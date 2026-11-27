package com.jlees.miweather

import com.jlees.miweather.data.*
import com.jlees.miweather.weather.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class RulesTest {
    private val us = Units.resolve("US", null, null, null, null, null)
    private val metric = Units.resolve("DE", null, null, null, null, null)

    @Test fun conditions() {
        assertEquals("Clear", condition(0).label)
        assertEquals("clear_night", condition(0).symbol(false))
        assertEquals("Thunderstorm with Hail", condition(99).label)
        assertEquals("Unknown", condition(12345).label)
        assertEquals("Snow", precipWord(73)); assertNull(precipWord(2))
        assertNotEquals(skyColor(0, true), skyColor(0, false))
    }

    @Test fun units() {
        assertEquals(TempUnit.F, us.temp); assertEquals(WindUnit.MPH, us.wind); assertEquals(PressureUnit.INHG, us.pressure)
        assertEquals(TempUnit.C, metric.temp); assertEquals(WindUnit.KMH, metric.wind)
        assertEquals(WindUnit.MPH, Units.resolve("GB", null, null, null, null, null).wind)
        // a choice beats the region
        assertEquals(TempUnit.C, Units.resolve("US", TempUnit.C, null, null, null, null).temp)
        assertEquals("72°", us.t(22.2))
        assertEquals("22°", metric.t(22.2))
        assertEquals("-18°", us.t(-27.8))
        assertEquals("9°", us.tDelta(-5.0)) // a difference, not a temperature: no +32
        assertEquals("10 mph", us.windSpeed(16.0934))
        assertEquals("1.00 in", us.rainAmount(25.4))
        assertEquals("<0.1 mm", metric.rainAmount(0.04))
        assertEquals("29.92 inHg", us.press(1013.25))
        assertEquals("12 km", metric.dist(12_400.0))
        assertEquals("0.6 mi", us.dist(1000.0))
    }

    @Test fun meanings() {
        assertEquals("N", compass(0)); assertEquals("E", compass(90)); assertEquals("NNW", compass(340)); assertEquals("N", compass(359)); assertEquals("S", compass(-180))
        assertEquals(0, beaufort(0.5).first); assertEquals(12, beaufort(130.0).first); assertEquals(4, beaufort(25.0).first)
        assertEquals("Low", uvLevel(2.9).label); assertEquals("Extreme", uvLevel(11.0).label)
        assertEquals("Good", usAqiLevel(50).label); assertEquals("Moderate", usAqiLevel(51).label); assertEquals("Hazardous", usAqiLevel(400).label)
        assertEquals("Fair", euAqiLevel(30).label)
        assertTrue(usesUsAqi("US")); assertFalse(usesUsAqi("FR"))
        assertEquals("None", pollenLevel("Grass", 0.0).label); assertEquals("High", pollenLevel("Grass", 50.0).label); assertEquals("Low", pollenLevel("Birch", 10.0).label)
        assertEquals("Humid", dewComfort(20.0))
    }

    @Test fun moonPhases() {
        // full moon 25 Jan 2024 17:54 UTC; new moon 11 Jan 2024 11:57 UTC
        val full = moon(LocalDate.of(2024, 1, 25).atTime(18, 0).toEpochSecond(ZoneOffset.UTC))
        assertEquals("Full Moon", full.name); assertTrue(full.illumination > 97)
        val new = moon(LocalDate.of(2024, 1, 11).atTime(12, 0).toEpochSecond(ZoneOffset.UTC))
        assertEquals("New Moon", new.name); assertTrue(new.illumination < 3)
        assertTrue(new.nextNew in LocalDate.of(2024, 2, 8)..LocalDate.of(2024, 2, 10))
        assertTrue(new.nextFull in LocalDate.of(2024, 1, 24)..LocalDate.of(2024, 1, 26))
    }

    @Test fun moonDrawing() {
        // waxing (lit right): a crescent's inner edge on the right, a gibbous moon's on the left; waning mirrors it
        assertEquals(1, terminatorSide(0.1f)); assertEquals(-1, terminatorSide(0.4f))
        assertEquals(1, terminatorSide(0.6f)); assertEquals(-1, terminatorSide(0.9f))
    }

    @Test fun hoursFollowDaylightSaving() {
        // 8 March 2026, New York springs forward at 2am: 07:00 UTC is 3am there, not 2am as a fixed EST offset would say
        val t = LocalDate.of(2026, 3, 8).atTime(7, 0).toEpochSecond(ZoneOffset.UTC)
        assertEquals("03", hourLabel(t, java.time.ZoneId.of("America/New_York"), true))
        // fetched in summer, when New York is UTC-4: the rules agree with the offset sent, so they're used
        val summer = LocalDate.of(2026, 7, 1).atStartOfDay().toEpochSecond(ZoneOffset.UTC) * 1000
        val f = forecast(emptyList()).copy(tz = "America/New_York", utcOffset = -4 * 3600, fetchedAt = summer)
        assertEquals(java.time.ZoneId.of("America/New_York"), f.zone)
        assertEquals(java.time.ZoneOffset.ofHours(-4), f.copy(tz = "Not/AZone").zone)
        // the phone's rules disagree with the server (its time-zone data is older than the country's change): the server wins
        assertEquals(java.time.ZoneOffset.ofHours(-3), f.copy(utcOffset = -3 * 3600).zone)
    }

    private fun hour(t: Long, pop: Int, code: Int = 61, temp: Double = 10.0, pressure: Double = 1010.0) =
        Hour(t, temp, temp, pop, 0.0, code, true, 10.0, 0, 20.0, 50, 5.0, 1.0, 10000.0, pressure, 50)
    private fun day(date: String, hi: Double) = Day(date, 0, hi, hi - 8, hi, hi - 8, 0, 0, 36000.0, 3.0, 0.0, 0, 0.0, 0.0, 10.0, 20.0, 0)
    private val t0 = LocalDate.of(2026, 11, 26).atTime(9, 0).toEpochSecond(ZoneOffset.UTC)
    private fun forecast(hours: List<Hour>, days: List<Day> = listOf(day("2026-11-25", 10.0), day("2026-11-26", 14.0), day("2026-11-27", 9.0))) =
        Forecast(0, 0, "UTC", Current(t0, 10.0, 9.0, 50, 5.0, 0, true, 0.0, 0, 1010.0, 10.0, 0, 20.0, 10000.0, 1.0), hours, days)
    private val clock = { t: Long -> "${java.time.Instant.ofEpochSecond(t).atOffset(ZoneOffset.UTC).hour}h" }

    @Test fun outlookSentence() {
        val wet = forecast((0 until 24).map { hour(t0 + it * 3600L, if (it in 5..8) 70 else 0) })
        assertEquals("Rain likely from 14h", outlook(wet, t0, metric, clock))
        // rain after midnight is tomorrow's, and says so
        val overnight = forecast((0 until 24).map { hour(t0 + it * 3600L, if (it in 17..19) 70 else 0) })
        assertEquals("Rain likely from 2h tomorrow", outlook(overnight, t0, metric, clock))
        val now = forecast((0 until 24).map { hour(t0 + it * 3600L, if (it < 3) 80 else 0) })
        assertEquals("Rain, easing by 12h", outlook(now, t0, metric, clock))
        val maybe = forecast((0 until 24).map { hour(t0 + it * 3600L, if (it == 2) 35 else 0, code = 73) })
        assertEquals("Chance of snow around 11h", outlook(maybe, t0, metric, clock))
        val dry = forecast((0 until 24).map { hour(t0 + it * 3600L, 0) })
        assertEquals("Tomorrow cooler, 5° down", outlook(dry, t0, metric, clock))
        assertEquals("4° warmer than yesterday", vsYesterday(dry, t0, metric))
        assertEquals(1, todayIndex(dry, t0))
        assertEquals("2° above normal", vsNormal(14.0, ClimateDay("11-26", 12.0, 4.0, 2.0, 20.0, 1990, -5.0, 1950), metric))
        assertEquals("near normal", vsNormal(12.4, ClimateDay("11-26", 12.0, 4.0, 2.0, 20.0, 1990, -5.0, 1950), metric))
    }

    @Test fun pressureTrends() {
        val hs = (0..6).map { hour(t0 - (6 - it) * 3600L, 0, pressure = 1010.0 - it) }
        assertEquals(Trend.FALLING, pressureTrend(hs, t0))
        assertEquals(Trend.STEADY, pressureTrend(hs.map { it.copy(pressure = 1010.0) }, t0))
    }

    @Test fun staleForecastHasNoToday() {
        val f = forecast((0 until 3).map { hour(t0 + it * 3600L, 0) })
        assertEquals(1, todayOrNull(f, t0))
        val weekLater = t0 + 7 * 86_400
        assertNull("a week-old forecast has no today", todayOrNull(f, weekLater))
        assertEquals("the screen still shows something", 1, todayIndex(f, weekLater))
    }

    @Test fun alertsAnnouncedOnce() {
        assertEquals(listOf("a", "b"), markSent(listOf("a"), "b"))
        assertNull(markSent(listOf("a", "b"), "a"))
        assertEquals(300, markSent((1..300).map { "$it" }, "new")!!.size)
        assertEquals("new", markSent((1..300).map { "$it" }, "new")!!.last())
    }

    @Test fun fetching() {
        assertEquals(0, backoffMs(0)); assertEquals(5_000, backoffMs(1)); assertEquals(10_000, backoffMs(2)); assertEquals(300_000, backoffMs(20))
        val a = WeatherAlert("a", "Gale Warning", "", "Severe", "", "", null, 100, null, "", "", "", "")
        assertEquals(listOf(a), active(listOf(a), 50)); assertEquals(emptyList<WeatherAlert>(), active(listOf(a), 150))
        assertEquals("Updated just now", updatedAgo(0, 30_000)); assertEquals("Updated 5 min ago", updatedAgo(0, 5 * 60_000)); assertEquals("Updated 3 hr ago", updatedAgo(0, 3 * 3_600_000))
    }

    @Test fun dates() {
        // a daily value's local midnight read with the offset from the far side of a DST change stays on its date
        val midnightEdt = LocalDate.of(2026, 3, 9).atStartOfDay().toEpochSecond(ZoneOffset.ofHours(-4))
        assertEquals(LocalDate.of(2026, 3, 9), dateOf(midnightEdt, -5 * 3600))
        val today = LocalDate.of(2026, 11, 26)
        assertEquals("Today", dayLabel(today, today)); assertEquals("Tomorrow", dayLabel(today.plusDays(1), today)); assertEquals("Yesterday", dayLabel(today.minusDays(1), today))
        assertEquals("3:45 PM", clock(LocalDate.of(2026, 1, 1).atTime(15, 45).toEpochSecond(ZoneOffset.UTC), ZoneOffset.UTC, false).uppercase())
        assertEquals("15:45", clock(LocalDate.of(2026, 1, 1).atTime(15, 45).toEpochSecond(ZoneOffset.UTC), ZoneOffset.UTC, true))
        assertEquals("10 h 30 min", duration(37_800.0))
        assertEquals("11-26", md(today))
    }

    @Test fun climateFromRows() {
        val rows = (1985..2020).flatMap { y -> listOf(ClimateRow(LocalDate.of(y, 7, 1), 30.0 + (y % 3), 20.0, 1.0), ClimateRow(LocalDate.of(y, 1, 1), 2.0, -5.0 - (y % 5), 0.0)) }
        val c = climateOf(rows, 0)
        val jul = c["07-01"]!!
        assertEquals(32.0, jul.recHi, 0.0); assertEquals(1985, jul.recHiYear) // the first year with the highest
        assertTrue(jul.normHi in 30.0..32.0)
    }
}
