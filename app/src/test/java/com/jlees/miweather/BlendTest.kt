package com.jlees.miweather

import com.jlees.miweather.weather.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** The forecast from more than one provider (Blend.kt), and the other providers' answers read (saved samples, offline). */
// (under Robolectric: its words come from the app's resources, in English, as Words reads them)
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class BlendTest {
    private fun res(name: String) = javaClass.getResource("/api/$name")!!.readText()

    @Test fun metNorwaysForecastReads() {
        val hs = MetNo.parse(res("met_sample.json"))
        assertEquals(4, hs.size)
        val a = hs[0]
        assertEquals(4.0, a.temp, 0.0); assertEquals(18.0, a.wind!!, 1e-9); assertEquals(32.4, a.gusts!!, 1e-9) // m/s to km/h
        assertEquals(61, a.code); assertEquals(60, a.pop); assertEquals(0.4, a.precip!!, 0.0); assertEquals(1, a.span)
        assertEquals(5.0, a.max6!!, 0.0); assertEquals(1012.4, a.pressure!!, 0.0)
        // six-hourly further out: the six hours' rain spread over them, the night's symbol
        val c = hs[2]
        assertEquals(6, c.span); assertEquals(0.1, c.precip!!, 1e-9); assertEquals(2, c.code); assertEquals(false, c.isDay)
        assertEquals(6, hs[3].span); assertEquals(85, hs[3].code) // the last step: six hours, snow showers
    }

    @Test fun theNwsHourlyForecastReads() {
        val hs = Nws.parseHourly(res("nws_hourly.json"))
        assertEquals(156, hs.size)
        val a = hs[0]
        assertEquals(14.0, a.temp, 0.0); assertEquals(13.0, a.wind!!, 0.0); assertEquals(180, a.windDir); assertEquals(0, a.pop)
        assertEquals(72, a.humidity); assertEquals(3, a.code); assertEquals(true, a.isDay)
        assertEquals("hour by hour", 3600L, hs[1].time - hs[0].time)
    }

    @Test fun symbolsAndCompassPoints() {
        assertEquals(0, metCode("clearsky_day")); assertEquals(95, metCode("heavyrainandthunder")); assertEquals(73, metCode("snow"))
        assertEquals(80, metCode("lightrainshowers_night")); assertEquals(67, metCode("sleet"))
        assertEquals(80, nwsCode("https://api.weather.gov/icons/land/day/rain_showers,40?size=small"))
        assertEquals(95, nwsCode("https://api.weather.gov/icons/land/night/tsra_sct,20?size=small"))
        assertEquals(0, nwsCode("https://api.weather.gov/icons/land/day/skc?size=small"))
        assertEquals(315, compassDegrees("NW")); assertEquals(158, compassDegrees("SSE")); assertNull(compassDegrees("X"))
    }

    @Test fun theBlendIsTheMiddleOfTheSourcesWhereTheyOverlap() {
        val om = OpenMeteo.parseForecast(res("forecast.json"), FIXTURE_FETCHED_MS)
        // MET 2° warmer and the NWS 4° warmer every hour: the middle is 2° warmer
        val met = om.hours.map { PointHour(it.time, it.temp + 2, pop = 100, wind = it.wind) }
        val nws = om.hours.map { PointHour(it.time, it.temp + 4, pop = 100, wind = it.wind) }
        val b = blendForecast(om, listOf(MET_NORWAY to met, NWS_NAME to nws))
        val h = om.hours[30]; val bh = b.hours[30]
        assertEquals(h.temp + 2, bh.temp, 1e-9); assertEquals(h.feels + 2, bh.feels, 1e-9)
        assertEquals("the chance of rain the middle of the three", 100, bh.pop)
        assertEquals("the sky stays Open-Meteo's", h.code, bh.code)
        assertEquals(listOf(OPEN_METEO, MET_NORWAY, NWS_NAME), b.sources)
        // each covered day's high and low moved with its hours; now too
        val d = om.days.indexOfFirst { day -> om.hours.count { java.time.Instant.ofEpochSecond(it.time).atZone(om.zone).toLocalDate().toString() == day.date } >= 24 }
        assertEquals(om.days[d].hi + 2, b.days[d].hi, 1e-9); assertEquals(om.days[d].lo + 2, b.days[d].lo, 1e-9)
        assertEquals(om.current.temp + 2, b.current.temp, 1e-9)
        // nothing to blend with: as it was
        assertSame(om, blendForecast(om, emptyList()))
        assertSame(om, blendForecast(om, listOf(MET_NORWAY to listOf(PointHour(5, 0.0)))))
    }

    @Test fun withoutOpenMeteoTheOthersMakeTheForecast() {
        val met = MetNo.parse(res("met_sample.json"))
        val now = java.time.Instant.parse("2026-12-02T12:00:00Z").toEpochMilli()
        val f = forecastFrom(listOf(MET_NORWAY to met), ZoneOffset.UTC, 59.91, 10.75, now, blended = true)!!
        assertEquals(listOf(MET_NORWAY), f.sources); assertTrue(f.blended)
        assertEquals(4, f.hours.size); assertEquals(2, f.days.size)
        val today = f.days[0]
        assertEquals("the six-hour highs count", 5.0, today.hi, 0.0); assertEquals("and lows (18:00 to midnight)", -1.0, today.lo, 0.0)
        assertEquals("a six-hour step's rain counts six hours", 0.4 + 1.0 + 0.1 * 6, today.precip, 1e-9)
        assertTrue("the sun's times worked out", today.sunrise in 1..today.sunset)
        assertEquals(4.0, f.current.temp, 0.0)
        assertNull(forecastFrom(emptyList(), ZoneOffset.UTC, 0.0, 0.0, now, false))
    }

    @Test fun theBlendIsTheMedianNotTheMean() {
        // uneven offsets tell them apart: MET +1°, the NWS +5° → the middle is +1 (the mean would be +2); rain chances
        // 20 / 30 / 90 → 30 (the mean 47, the most 90); a MET six-hour step at the same hour isn't averaged in
        val om = OpenMeteo.parseForecast(res("forecast.json"), FIXTURE_FETCHED_MS)
        val h = om.hours[30]
        val met = listOf(PointHour(h.time, h.temp + 1, pop = 30, wind = h.wind), PointHour(h.time, h.temp + 40, pop = 100, wind = h.wind, span = 6))
        val nws = listOf(PointHour(h.time, h.temp + 5, pop = 90, wind = h.wind))
        val b = blendForecast(om.copy(hours = om.hours.map { if (it.time == h.time) it.copy(pop = 20) else it }), listOf(MET_NORWAY to met, NWS_NAME to nws))
        val bh = b.hours.first { it.time == h.time }
        assertEquals(h.temp + 1, bh.temp, 1e-9); assertEquals(30, bh.pop)
    }

    @Test fun theOthersAreUsedWhileFresh() {
        val now = 10L * 365 * 24 * 3_600_000
        val pts = listOf(PointHour(now / 1000, 5.0))
        assertEquals(listOf(MET_NORWAY), OtherForecasts(metAt = now - 3_600_000, met = pts).usable(now).map { it.first })
        // 12 hours old, or nothing in it: not used
        assertTrue(OtherForecasts(metAt = now - 12 * 3_600_000, met = pts).usable(now).isEmpty())
        assertTrue(OtherForecasts(metAt = now).usable(now).isEmpty())
    }

    @Test fun anEveningStepsSixHoursDontReachIntoToday() {
        // hourly steps carry MET's next six hours' max and min too: 21:00's run to 03:00 tomorrow, so its -9° is
        // tomorrow's low, not today's
        val day = java.time.Instant.parse("2026-12-02T00:00:00Z").epochSecond
        val pts = (12..23).map { h -> PointHour(day + h * 3600L, 4.0, pop = 0, wind = 5.0, max6 = if (h == 21) 6.0 else 4.0, min6 = if (h == 21) -9.0 else 4.0) }
        val f = forecastFrom(listOf(MET_NORWAY to pts), ZoneOffset.UTC, 59.91, 10.75, (day + 12 * 3600) * 1000, blended = false)!!
        assertEquals(4.0, f.days[0].lo, 0.0); assertEquals(4.0, f.days[0].hi, 0.0)
    }

    @Test fun theCreditSaysWhoseForecastItIs() {
        val om = OpenMeteo.parseForecast(res("forecast.json"), FIXTURE_FETCHED_MS)
        assertEquals("Weather data by Open-Meteo.com", forecastCredit(om))
        assertEquals("Weather data by Open-Meteo.com", forecastCredit(om.copy(sources = emptyList()))) // saved before there were others
        assertEquals("A blend of Open-Meteo, MET Norway and the National Weather Service", forecastCredit(om.copy(sources = listOf(OPEN_METEO, MET_NORWAY, NWS_NAME))))
        assertEquals("Weather data by MET Norway", forecastCredit(om.copy(sources = listOf(MET_NORWAY))))
    }

    @Test fun samplesMoveOnByWholeDays() {
        // saved 5 days and 3 hours ago: moved on 5 days, so its hours keep their time of day
        val then = 1_795_752_900L
        assertEquals(5 * 86_400L, Samples.shiftFor(then, then + 5 * 86_400 + 3 * 3600))
        assertEquals(0L, Samples.shiftFor(then, then + 3600))
    }

    @Test fun theSunAndHowItFeels() {
        // Oslo on Dec 2: up about 8:45, down about 15:15, local (UTC+1)
        val (up, down) = sunTimes(LocalDate.of(2026, 12, 2), 59.91, 10.75)!!
        val upAt = java.time.Instant.ofEpochSecond(up).atOffset(ZoneOffset.ofHours(1)).toLocalTime()
        val downAt = java.time.Instant.ofEpochSecond(down).atOffset(ZoneOffset.ofHours(1)).toLocalTime()
        assertTrue(upAt.toString(), upAt.hour == 8 && upAt.minute in 30..59)
        assertTrue(downAt.toString(), downAt.hour == 15 && downAt.minute in 0..30)
        assertNull("the polar night", sunTimes(LocalDate.of(2026, 12, 2), 78.2, 15.6))
        assertEquals(20.0, apparent(20.0, 50, 0.0), 1.5) // mild and still: about the air's own
        assertTrue("wind makes it feel colder", apparent(5.0, 70, 30.0) < 1.0)
        assertEquals(10.0, dewPoint(20.0, 53), 0.5)
    }
}
