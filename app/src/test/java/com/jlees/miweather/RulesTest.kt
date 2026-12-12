package com.jlees.miweather

import com.jlees.miweather.data.*
import com.jlees.miweather.weather.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

// (under Robolectric: its words come from the app's resources, in English, as Words reads them)
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class RulesTest {
    private val us = Units.resolve("US", null, null, null, null, null)
    private val metric = Units.resolve("DE", null, null, null, null, null)

    @Test fun conditions() {
        assertEquals("Clear", condition(0).label)
        assertEquals("clear_night", condition(0).symbol(false))
        assertEquals("Thunderstorm with Hail", condition(99).label)
        assertEquals("Unknown", condition(12345).label)
        assertEquals("Snow", precipWord(73)); assertNull(precipWord(2))
        // the home page's default colours: clear day, a storm and night each their own
        assertNotEquals(skyColor(0, true), skyColor(0, false)); assertNotEquals(skyColor(0, true), skyColor(95, true)); assertNotEquals(skyColor(95, true), skyColor(0, false))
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
        assertEquals("5.0 km", metric.dist(5000.0))
        assertEquals("10 m/s", metric.copy(wind = WindUnit.MS).windSpeed(36.0)); assertEquals("10 kn", metric.copy(wind = WindUnit.KN).windSpeed(18.52))
        assertEquals("760 mmHg", metric.copy(pressure = PressureUnit.MMHG).press(1013.25)); assertEquals("1013 hPa", metric.copy(pressure = PressureUnit.HPA).press(1013.25))
        assertEquals("1.0 in", us.snowAmount(2.54)); assertEquals("2.5 cm", metric.snowAmount(2.54))
        // a dusting under one decimal: "<0.1", never "0.0 in"
        assertEquals("<0.1 in", us.snowAmount(0.1)); assertEquals("<0.1 cm", metric.snowAmount(0.05)); assertEquals("0.0 cm", metric.snowAmount(0.0))
    }

    @Test fun aWobbleOfMyLocationIsntAMove() {
        val a = Place("here", "Here", lat = 40.71, lon = -74.01, here = true)
        assertFalse(movedFar(a, a.copy(lat = 40.72))); assertFalse(movedFar(a, a.copy(lon = -74.00)))
        assertTrue(movedFar(a, a.copy(lat = 40.73))); assertTrue(movedFar(a, a.copy(lat = 41.5, lon = -73.0)))
    }

    @Test fun aFlickDecidesBySpeedASlowReleaseByDistance() {
        assertTrue(com.jlees.miweather.ui.common.swipeFinishes(0.3f, 0.2f, 0f, 700f)) // slow, past the threshold
        assertFalse(com.jlees.miweather.ui.common.swipeFinishes(0.1f, 0.2f, 0f, 700f))
        assertTrue(com.jlees.miweather.ui.common.swipeFinishes(0.05f, 0.2f, 900f, 700f)) // a flick on: finishes early
        // a flick back past the threshold: goes back (it used to finish, the sheet turning round as it closed)
        assertFalse(com.jlees.miweather.ui.common.swipeFinishes(0.6f, 0.2f, -900f, 700f))
    }

    @Test fun aRefusedHostIsLeftAloneAsLongAsItSays() {
        assertEquals(120_000L, com.jlees.miweather.weather.Http.waitAfterRefusal("120", ""))
        assertEquals(3_600_000L, com.jlees.miweather.weather.Http.waitAfterRefusal(null, "Daily API request limit exceeded"))
        assertEquals(600_000L, com.jlees.miweather.weather.Http.waitAfterRefusal(null, "Hourly API request limit exceeded"))
        assertEquals(60_000L, com.jlees.miweather.weather.Http.waitAfterRefusal(null, "")); assertEquals(10_000L, com.jlees.miweather.weather.Http.waitAfterRefusal("1", ""))
    }

    @Test fun meanings() {
        assertEquals("N", compass(0)); assertEquals("E", compass(90)); assertEquals("NNW", compass(340)); assertEquals("N", compass(359)); assertEquals("S", compass(-180))
        assertEquals(0, beaufort(0.5).first); assertEquals(12, beaufort(130.0).first); assertEquals(4, beaufort(25.0).first)
        assertEquals("Low", uvLevel(2.4).label); assertEquals("Extreme", uvLevel(11.0).label)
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
        assertEquals("Rain likely now, easing by 12h", outlook(now, t0, metric, clock))
        // falling now (measured), however low the chances: it says so, as the rain block does (it said "Dry" while it drizzled)
        val drizzle = forecast((0 until 24).map { hour(t0 + it * 3600L, 20, code = 53).let { h -> if (it < 3) h.copy(precip = 0.3) else h.copy(pop = 0) } })
            .let { it.copy(current = it.current.copy(precip = 0.2, code = 53)) }
        assertEquals("Drizzle, easing by 12h", outlook(drizzle, t0, metric, clock))
        // a small chance isn't "likely": a wet hour at 20% is a chance of it
        val small = forecast((0 until 24).map { hour(t0 + it * 3600L, if (it == 3) 20 else 0, code = 61).let { h -> if (it == 3) h.copy(precip = 0.5) else h } })
        assertEquals("Chance of rain around 12h", outlook(small, t0, metric, clock))
        assertEquals("Rain until about 12h", rainBlockLines(rainSpell(drizzle, t0), null, false, t0, metric, clock)!!.first)
        val maybe = forecast((0 until 24).map { hour(t0 + it * 3600L, if (it == 2) 35 else 0, code = 73) })
        assertEquals("Chance of snow around 11h", outlook(maybe, t0, metric, clock))
        val dry = forecast((0 until 24).map { hour(t0 + it * 3600L, 0) })
        assertEquals("Tomorrow cooler, 5° down", outlook(dry, t0, metric, clock))
        assertEquals("4° warmer than yesterday", vsYesterday(dry, t0, metric))
        assertEquals(1, todayIndex(dry, t0))
    }

    @Test fun aForecastRefreshesAtMostEvery15Minutes() {
        val now = 10_000_000L
        assertEquals("nothing yet: now", 0L, refreshWaitMs(null, now))
        assertEquals("5 minutes old: 10 to go", 10 * 60_000L, refreshWaitMs(now - 5 * 60_000, now))
        assertEquals("15 minutes old: now", 0L, refreshWaitMs(now - 15 * 60_000, now))
        assertEquals("an hour old: now", 0L, refreshWaitMs(now - 60 * 60_000, now))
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

    @Test fun whichAlertsNotify() {
        fun alert(sev: String) = WeatherAlert("a", "Flood Warning", "", sev, "", "", null, null, null, "", "", "", "")
        assertTrue(notifiable(alert("Extreme"))); assertTrue(notifiable(alert("Severe"))); assertTrue(notifiable(alert("Moderate")))
        assertFalse("advisories show in the app only", notifiable(alert("Minor")))
        assertFalse(notifiable(alert("Unknown"))); assertFalse(notifiable(alert("")))
        // in any language: NWS's and air.json's words are data, compared as they come (a pack that renames every shown
        // word must change neither: in Spanish no warning sent a notification, and mugwort read as a tree, 2026-12-10)
        com.jlees.miweather.ui.common.Words.pack = com.jlees.miweather.ui.common.Pack(java.util.Locale.forLanguageTag("xx"),
            mapOf("extreme" to "X1", "severe" to "X2", "moderate" to "X3", "mugwort" to "X4"), emptyMap())
        try {
            assertTrue(notifiable(alert("Extreme"))); assertTrue(notifiable(alert("Severe"))); assertTrue(notifiable(alert("Moderate")))
            assertEquals(pollenLevel("Ragweed", 60.0).step, pollenLevel("Mugwort", 60.0).step)
        } finally { com.jlees.miweather.ui.common.Words.pack = null }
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
    }

    // ---- the home page's cards

    @Test fun cardsFillRowsWithoutHoles() {
        // F H F H H: the half before a full waits for the next half, so no row has a gap beside a lone half
        assertEquals(listOf(listOf(0), listOf(2), listOf(1, 3), listOf(4)), cardRows(listOf(true, false, true, false, false)))
        // the page's own order: two halves, a full, two halves, a full, and so on
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3, 4), listOf(5)), cardRows(listOf(false, false, true, false, false, true)))
        assertEquals(emptyList<List<Int>>(), cardRows(emptyList()))
    }

    @Test fun whereTheSunIs() {
        assertEquals(0.5f, sunProgress(150, 100, 200)!!, 0.001f)
        assertNull(sunProgress(50, 100, 200)) // before sunrise
        assertNull(sunProgress(250, 100, 200)) // after sunset
        assertNull(sunProgress(150, 0, 0)) // polar night or day: no sunrise or sunset
    }

    @Test fun gaugeMarkers() {
        assertEquals(1, visibilitySteps(500.0)); assertEquals(3, visibilitySteps(9_999.0)); assertEquals(5, visibilitySteps(24_000.0))
        assertEquals(0f, pressureFraction(940.0), 0f); assertEquals(0.5f, pressureFraction(1010.0), 0.001f); assertEquals(1f, pressureFraction(1080.0), 0f)
        // US: 50 ends the first of six bands, 75 is halfway through the second; EU: 30 is halfway through its second (20–40)
        assertEquals(1 / 6f, aqiFraction(50, us = true), 0.001f)
        assertEquals(1.5f / 6, aqiFraction(75, us = true), 0.001f)
        assertEquals(1.5f / 6, aqiFraction(30, us = false), 0.001f)
        assertEquals(1f, aqiFraction(900, us = true), 0f)
    }

    @Test fun colorStyleAndHeroAreSavedByStableNames() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val older = json.decodeFromString(Settings.serializer(), "{}")
        assertEquals(ColorStyle.WEATHER, older.colorStyle) // the sky, as the home page had before
        assertEquals(HeroLayout.LARGE, older.heroLayout) // large by default since 2026-12-06, so its effects show (the user's choice)
        val out = json.encodeToString(Settings.serializer(), Settings(colorStyle = ColorStyle.MI, heroLayout = HeroLayout.LARGE))
        assertTrue(out.contains("\"colorStyle\":\"mi\"") && out.contains("\"heroLayout\":\"large\""))
    }

    @Test fun whyItFeelsAsItDoes() {
        assertEquals("about the same", feelsNote(10.0, 10.8, 30.0, 90))
        assertEquals("wind makes it colder", feelsNote(10.0, 6.0, 25.0, 50))
        assertEquals("feels colder", feelsNote(10.0, 6.0, 5.0, 50)) // colder without wind: not blamed on wind
        assertEquals("humidity makes it warmer", feelsNote(30.0, 34.0, 5.0, 80))
        assertEquals("sun makes it warmer", feelsNote(20.0, 23.0, 5.0, 40))
        assertEquals("humidity makes it warmer", feelsNote(20.0, 23.0, 5.0, 40, isDay = false)) // (no sun after dark)
    }

    @Test fun whatThePrecipitationCardSays() {
        fun h(t: Long, pop: Int) = Hour(t, 10.0, 10.0, pop, 0.0, 61, true, 5.0, 0, 8.0, 80, 5.0, 0.0, 10000.0, 1010.0, 90)
        val clock = { t: Long -> "${t}h" }
        assertNull(rainNote(emptyList(), clock)) // no hours left: no claim it'll be dry
        assertEquals("Dry for the next 3 hours", rainNote(listOf(h(1, 0), h(2, 10), h(3, 29)), clock))
        assertEquals("Dry for the next hour", rainNote(listOf(h(1, 0)), clock))
        assertEquals("Most likely around 3h (70%)", rainNote(listOf(h(1, 30), h(2, 50), h(3, 70), h(4, 40)), clock))
    }

    @Test fun cardsKeepTheOrderYouGaveThem() {
        assertEquals(CARD_KEYS, orderCards(emptyList())) // as they come
        // your order first; a card it doesn't know (a new one, or one dropped) comes after; nonsense and repeats are let go
        val mine = orderCards(listOf("moon", "feels", "bogus", "moon"))
        assertEquals(listOf("moon", "feels"), mine.take(2))
        assertEquals(CARD_KEYS.toSet(), mine.toSet()); assertEquals(CARD_KEYS.size, mine.size)
        // dragged onto another card, it takes that card's place and the ones between shift along
        assertEquals(listOf("b", "c", "a", "d"), moveCard(listOf("a", "b", "c", "d"), "a", "c"))
        assertEquals(listOf("a", "d", "b", "c"), moveCard(listOf("a", "b", "c", "d"), "d", "b"))
        assertEquals(listOf("a", "b"), moveCard(listOf("a", "b"), "a", "zz"))
    }

    @Test fun theNightTheMoonIsIn() {
        fun day(rise: Long, set: Long) = Day("2026-12-01", 3, 10.0, 5.0, 10.0, 5.0, rise, set, 30000.0, 2.0, 0.0, 0, 0.0, 0.0, 10.0, 20.0, 180)
        val days = listOf(day(100, 200), day(300, 400), day(500, 600))
        assertNull(nightSpan(350, days, 1)) // daytime
        assertEquals(400L to 500L, nightSpan(450, days, 1)) // after sunset: until tomorrow's sunrise
        assertEquals(200L to 300L, nightSpan(250, days, 1)) // before sunrise: since yesterday's sunset
        assertNull(nightSpan(250, listOf(day(300, 400)), 0)) // no yesterday to start from
        assertNull(nightSpan(450, listOf(day(0, 0), day(0, 0)), 0)) // polar: no sunrise or sunset
    }

    @Test fun aFetchForWhereYouWereIsNotKept() {
        val there = Place("here", "Old Town", lat = 40.71, lon = -74.01, here = true)
        assertTrue(stillFor(there, there.copy(fixedAt = 5))) // the same spot, a newer fix: kept
        assertFalse("My Location moved while it was fetched", stillFor(there, there.copy(lat = 41.5, lon = -73.2)))
        assertFalse("removed while it was fetched", stillFor(there, null))
    }

    @Test fun panelsSwitchedOffAreLeftOut() {
        val order = orderCards(listOf("wind", "radar"))
        // every card has a name for its switch
        assertTrue(CARD_KEYS.all { it in CARD_NAMES })
        // all on (as they start): every card the place has data for, in your order
        assertEquals(listOf("wind", "radar", "feels"), shownCards(order, setOf("radar", "feels", "wind"), emptySet()))
        // one switched off: gone, the rest in order
        assertEquals(listOf("radar", "feels"), shownCards(order, setOf("radar", "feels", "wind"), setOf("wind")))
        assertTrue(com.jlees.miweather.data.Settings().hiddenCards.isEmpty())
    }

    @Test fun refreshAllWithNoPlacesHasNothingToWaitFor() {
        // (no places: nothing, rather than a crash)
        assertEquals(null, soonestRefreshMs(emptyList(), 1_000_000))
        assertEquals(0L, soonestRefreshMs(listOf(null, 1_000_000), 1_000_000)) // one never fetched: now
    }

    @Test fun theBackgroundCheckRunsOnlyAsOftenAsWhereYouAreNeedsIt() {
        val home = Place("a", "Home", lat = 1.0, lon = 1.0, countryCode = "US")
        val hereUs = Place("here", "Here", lat = 2.0, lon = 2.0, here = true, countryCode = "US")
        val hereCa = hereUs.copy(countryCode = "CA")
        val severe = Settings(severeAlerts = true)
        assertEquals(30 * 60_000L, checkEvery(severe, listOf(hereUs, home), widgets = false))
        // Severe Weather is about My Location: in Canada it needs no check, whatever other US places there are
        assertEquals(null, checkEvery(severe, listOf(hereCa, home), widgets = false))
        assertEquals(60 * 60_000L, checkEvery(severe, listOf(hereCa, home), widgets = true))
        // the Daily Forecast alone needs none (its alarm takes its own fix), even following you
        assertEquals(null, checkEvery(Settings(dailyForecast = true, backgroundLocation = true), listOf(hereUs), widgets = false))
        assertEquals(60 * 60_000L, checkEvery(Settings(currentConditions = true), listOf(hereCa), widgets = false))
        assertEquals(null, checkEvery(Settings(currentConditions = true), listOf(home), widgets = false)) // no My Location
        // Rain Soon wants the half-hourly check anywhere; the morning notices hourly
        assertEquals(30 * 60_000L, checkEvery(Settings(rainSoon = true), listOf(hereCa), widgets = false))
        assertEquals(null, checkEvery(Settings(rainSoon = true), listOf(home), widgets = false))
        for (s in listOf(Settings(uvNotice = true), Settings(airNotice = true), Settings(pollenNotice = true)))
            assertEquals(60 * 60_000L, checkEvery(s, listOf(hereCa), widgets = false))
    }

    @Test fun updateMyLocationGoesWithTheLastNotificationThatTurnedItOn() {
        val on = Settings(rainSoon = true, uvNotice = true, backgroundLocation = true, locationForNotices = true)
        assertTrue(on.copy(rainSoon = false).afterNoticeOff().backgroundLocation) // one still on
        assertFalse(on.copy(rainSoon = false, uvNotice = false).afterNoticeOff().backgroundLocation)
        // turned on by hand (or before): kept
        assertTrue(on.copy(rainSoon = false, uvNotice = false, locationForNotices = false).afterNoticeOff().backgroundLocation)
        // any one notification still on keeps it
        val off = on.copy(rainSoon = false, uvNotice = false)
        for (one in listOf(off.copy(severeAlerts = true), off.copy(dailyForecast = true), off.copy(currentConditions = true), off.copy(airNotice = true), off.copy(pollenNotice = true)))
            assertTrue(one.afterNoticeOff().backgroundLocation)
    }

    @Test fun aRestoredBackupKeepsOnlyWhatThisPhoneAllows() {
        val b = Settings(rainSoon = true, dailyForecast = true, backgroundLocation = true, locationForNotices = true, wifiOnly = true)
        assertEquals(b, b.allowedHere(notify = true, locationAlways = true))
        val noNotify = b.allowedHere(notify = false, locationAlways = true)
        assertFalse(noNotify.rainSoon || noNotify.dailyForecast); assertTrue(noNotify.backgroundLocation && noNotify.wifiOnly)
        val noLocation = b.allowedHere(notify = true, locationAlways = false)
        assertTrue(noLocation.rainSoon); assertFalse(noLocation.backgroundLocation || noLocation.locationForNotices)
        // every notification off where notifications aren't allowed
        val all = Settings(severeAlerts = true, dailyForecast = true, currentConditions = true, rainSoon = true, airNotice = true, uvNotice = true, pollenNotice = true)
        assertFalse(all.allowedHere(notify = false, locationAlways = true).anyNotice)
    }

    @Test fun aWobbleKeepsMyLocationsSpotAndTakesTheFixsNaming() {
        // the first fix unnamed (the geocoder failed): no country; a named fix a grid step away puts it right
        val unnamed = hereNamed(null, null, 33.45, -112.07).copy(fixedAt = 1)
        val named = Place("here", "Phoenix", region = "Arizona", country = "United States", countryCode = "US", lat = 33.46, lon = -112.07, here = true, fixedAt = 2)
        assertFalse(movedFar(unnamed, named))
        val w = wobbled(unnamed, named)
        assertEquals("US", w.countryCode); assertTrue(w.usAlerts) // (it kept "", and Severe Weather off)
        assertEquals("Phoenix", w.name); assertEquals(33.45, w.lat, 0.0); assertEquals(2L, w.fixedAt)
    }

    @Test fun bestTimeFindsTheGoodHoursForEachOuting() {
        val z = java.time.ZoneOffset.UTC
        val t0 = java.time.Instant.parse("2026-12-06T06:00:00Z").epochSecond
        // a day: 6 AM on, each hour as given (feels, rain chance, wind; daylight 7 AM to 5 PM)
        fun h(i: Int, feels: Double, pop: Int = 0, wind: Double = 5.0, code: Int = 1, dew: Double = 5.0) =
            Hour(t0 + i * 3600L, feels, feels, pop, 0.0, code, i in 1..10, wind, 0, wind, 50, dew, 1.0, 20000.0, 1013.0, 20)
        val day = (0 until 16).map { i -> h(i, feels = 8.0 + i) } // 8° at 6 AM, warming a degree an hour
        // a walk best around 18° (noon to 2 PM here: 14–16°… up to 18° at 4 PM, but daylight ends at 5)
        val walk = bestWindow(Outing.WALK, day, z)!!
        // (14–22° all score full: the first of them, noon, and the two after it as good)
        assertEquals(t0 + 6 * 3600, walk.start); assertEquals(t0 + 9 * 3600, walk.end); assertEquals(t0 + 6 * 3600, walk.peak.time)
        // a run best cooler (10°): early
        val run = bestWindow(Outing.RUN, day, z)!!
        assertTrue(run.start < walk.start)
        // rain likely rules an hour out; a storm too; dark rules out a walk but not a run at 6 AM
        assertNull(outingScore(Outing.WALK, h(5, 18.0, pop = 60), 11))
        assertNull(outingScore(Outing.RUN, h(5, 12.0, code = 96), 11))
        assertNull(outingScore(Outing.WALK, h(0, 18.0), 6)); assertNotNull(outingScore(Outing.RUN, h(0, 10.0), 6))
        // a ride minds the wind most: fine walking, too windy riding
        assertNotNull(outingScore(Outing.WALK, h(5, 18.0, wind = 32.0), 11)); assertNull(outingScore(Outing.BIKE, h(5, 18.0, wind = 32.0), 11))
        // a run minds muggy air
        assertTrue(outingScore(Outing.RUN, h(5, 12.0, dew = 22.0), 11)!! < outingScore(Outing.RUN, h(5, 12.0, dew = 8.0), 11)!!)
        // nothing any good: none
        assertNull(bestWindow(Outing.WALK, day.map { it.copy(pop = 80) }, z))
        // an hour that scores but under the bar isn't good: the page and the bars go by the same line as the best stretch
        val poor = h(5, -4.0, wind = 20.0)
        assertTrue(outingScore(Outing.WALK, poor, 11)!! in 1 until GOOD_OUTING)
        assertFalse(goodFor(Outing.WALK, poor, 11)); assertNull(bestWindow(Outing.WALK, listOf(poor), z))
    }

    @Test fun tracesAndBareNumbersComeFromValuesNotTheirWords() {
        // (a translation may write "<0.01 in" without its "<", or the unit first: the rules never read the words back)
        val inch = Units(TempUnit.F, WindUnit.MPH, RainUnit.IN, PressureUnit.INHG, DistanceUnit.MI)
        assertTrue(inch.rainTrace(0.1)); assertFalse(inch.rainTrace(0.5)); assertFalse(inch.rainTrace(0.0))
        assertTrue(inch.snowTrace(0.2)); assertFalse(inch.snowTrace(1.0))
        assertEquals("29.92", inch.pressNumber(1013.2))
        assertEquals("1013", Units(TempUnit.C, WindUnit.KMH, RainUnit.MM, PressureUnit.HPA, DistanceUnit.KM).pressNumber(1013.2))
        com.jlees.miweather.ui.common.Words.pack = com.jlees.miweather.ui.common.Pack(java.util.Locale.forLanguageTag("xx"), mapOf("t_2f_in_2" to "under %.2f in"), emptyMap())
        try { assertTrue(inch.rainTrace(0.1)) } finally { com.jlees.miweather.ui.common.Words.pack = null }
    }

    @Test fun theCardSaysWhenAsAPartOfTheDay() {
        val z = java.time.ZoneOffset.UTC
        val now = java.time.Instant.parse("2026-12-06T09:30:00Z").epochSecond
        fun at(iso: String) = java.time.Instant.parse(iso).epochSecond.let { BestWindow(it, it + 3 * 3600, Hour(it, 10.0, 10.0, 0, 0.0, 1, true, 5.0, 0, 5.0, 50, 5.0, 1.0, 20000.0, 1013.0, 20)) }
        assertEquals("Now", partOfDayLabel(at("2026-12-06T09:00:00Z"), now, z)) // (started: go now)
        assertEquals("This morning", partOfDayLabel(at("2026-12-06T11:00:00Z"), now, z))
        assertEquals("This afternoon", partOfDayLabel(at("2026-12-06T12:00:00Z"), now, z))
        assertEquals("This evening", partOfDayLabel(at("2026-12-06T17:00:00Z"), now, z))
        assertEquals("Tonight", partOfDayLabel(at("2026-12-06T21:00:00Z"), now, z))
        assertEquals("Tomorrow morning", partOfDayLabel(at("2026-12-07T07:00:00Z"), now, z))
        assertEquals("Tomorrow night", partOfDayLabel(at("2026-12-07T03:00:00Z"), now, z)) // (before 5 AM: still the night)
    }

    @Test fun rainArrivesWhenTheRadarSaysItReachesThePlace() {
        val area = com.jlees.miweather.radar.Area(0.0, 0.0, 1.0, 1.0, 0f)
        // a 10 × 10 set, the place in the middle cell (5, 5); frames every 10 minutes, the newest radar the third
        fun field(wetAt: Set<Int>) = ByteArray(100) { i -> if (i in wetAt) 120.toByte() else 0 }
        val dry = field(emptySet()); val here = field(setOf(55)); val beside = field(setOf(56))
        fun set(vararg fs: ByteArray) = com.jlees.miweather.radar.smooth.RainBlobs(false, true, area, 10, 10, fs.toList(), 1, 1,
            fs.map { FloatArray(1) }, fs.map { FloatArray(1) }, fs.indices.map { 1000L + it * 600 }, 2, fs.map { true })
        val x = 0.55; val y = 0.55
        // (how far ahead it looked, checked on its own below)
        fun reading(s: com.jlees.miweather.radar.smooth.RainBlobs, x: Double, y: Double) = com.jlees.miweather.radar.arrivalAt(s, x, y)?.copy(reach = 7200)
        // dry now, rain over it two frames on, gone the frame after: starts at 3400, ends at 4000
        assertEquals(com.jlees.miweather.radar.RainArrival(false, 3400, 4000, false), reading(set(dry, dry, dry, dry, here, dry), x, y))
        // raining now (the next cell counts: a shower's edge), stopping a frame on
        assertEquals(com.jlees.miweather.radar.RainArrival(true, null, 2800, false), reading(set(dry, dry, beside, dry), x, y))
        // dry, and nothing coming: the radar read it dry (Rain Soon trusts that); outside the set: it can't say
        assertEquals(com.jlees.miweather.radar.RainArrival(false, null, null, false), reading(set(dry, dry, dry, dry), x, y))
        assertNull(reading(set(dry, dry, here), 1.5, y))
        // a set reaching 20 minutes past now looked 20 minutes ahead
        assertEquals(1200L, com.jlees.miweather.radar.arrivalAt(set(dry, dry, here, here, here), x, y)!!.reach)
        // raining through every frame: raining, no end in sight
        assertEquals(com.jlees.miweather.radar.RainArrival(true, null, null, false), reading(set(dry, dry, here, here, here), x, y))
        // only the radar's two hours: rain past them (a model's, hours ahead) isn't an arrival
        val far = (0 until 16).map { if (it == 15) here else dry }.toTypedArray()
        assertEquals(com.jlees.miweather.radar.RainArrival(false, null, null, false), reading(set(*far), x, y))
        // just under rain strength isn't rain
        assertEquals(com.jlees.miweather.radar.RainArrival(false, null, null, false), reading(set(dry, dry, dry, ByteArray(100) { if (it == 55) 59 else 0 }), x, y))
    }

    @Test fun rainArrivalIsSaidInPlainWords() {
        val z = java.time.ZoneOffset.UTC; val now = 1_000_000L
        fun words(a: com.jlees.miweather.radar.RainArrival) = com.jlees.miweather.radar.arrivalWords(a, now, z, false)
        assertEquals("Rain in about 25 minutes, for about 40 minutes", words(com.jlees.miweather.radar.RainArrival(false, now + 24 * 60, now + 64 * 60, false)))
        assertEquals("Snow any minute now", words(com.jlees.miweather.radar.RainArrival(false, now + 60, null, true)))
        assertEquals("Rain stopping in about 20 minutes", words(com.jlees.miweather.radar.RainArrival(true, null, now + 20 * 60, false)))
        assertEquals("Rain for two hours or more", words(com.jlees.miweather.radar.RainArrival(true, null, null, false)))
        // a set that looked an hour ahead (RainViewer's) says an hour, not two
        assertEquals("Rain for an hour or more", words(com.jlees.miweather.radar.RainArrival(true, null, null, false, reach = 3600)))
        assertNull(words(com.jlees.miweather.radar.RainArrival(false, now - 3600, null, false))) // (an old reading)
        assertTrue(words(com.jlees.miweather.radar.RainArrival(false, now + 80 * 60, null, false))!!.startsWith("Rain around "))
        assertEquals("Rain in about 10 minutes, for about an hour", words(com.jlees.miweather.radar.RainArrival(false, now + 10 * 60, now + 75 * 60, false)))
        assertEquals("Rain in about 10 minutes, for about 2 hours", words(com.jlees.miweather.radar.RainArrival(false, now + 10 * 60, now + 130 * 60, false)))
        assertNull(words(com.jlees.miweather.radar.RainArrival(true, null, now - 60, false))) // (stopped already)
        assertNull(words(com.jlees.miweather.radar.RainArrival(false, null, null, false))) // (dry: nothing to say)
    }

    @Test fun underATraceIsWrittenInTheAppsLanguage() {
        // the app in German (as Android's per-app language, or the phone's, sets it): its numbers written the German way,
        // "<0,1" beside "0,4" (the words are English until there's a German translation)
        org.robolectric.RuntimeEnvironment.setQualifiers("de-rDE")
        try {
            val u = Units(TempUnit.C, WindUnit.KMH, RainUnit.MM, PressureUnit.HPA, DistanceUnit.KM)
            assertEquals("<0,1 mm", u.rainAmount(0.05)); assertEquals("0,4 mm", u.rainAmount(0.4))
        } finally { org.robolectric.RuntimeEnvironment.setQualifiers("en-rUS") }
    }

    @Test fun highPollenIsStrongestFirstWithinALevelToo() {
        // two at the same level: the one with more grains first, whatever order the map has them in
        val a = Air(0, null, null, null, null, null, null, null, null, pollen = linkedMapOf("Birch" to 120.0, "Alder" to 400.0))
        assertEquals(pollenLevel("Birch", 120.0).step, pollenLevel("Alder", 400.0).step)
        assertEquals(listOf("Alder", "Birch"), highPollen(a).map { it.first })
    }

    @Test fun theRainBlockSaysWhenItStartsAndStops() {
        val z = java.time.ZoneOffset.UTC
        val t0 = java.time.Instant.parse("2026-12-06T12:00:00Z").epochSecond
        val u = Units(TempUnit.C, WindUnit.KMH, RainUnit.MM, PressureUnit.HPA, DistanceUnit.KM)
        fun clockOf(t: Long) = clock(t, z, false)
        fun h(i: Int, pop: Int, mm: Double, code: Int = 61) = Hour(t0 + i * 3600L, 10.0, 10.0, pop, mm, code, true, 5.0, 0, 8.0, 70, 5.0, 1.0, null, 1013.0, 90)
        fun f(precipNow: Double, vararg hs: Hour) = Forecast(0, 0, "UTC", Current(t0, 10.0, 10.0, 70, 5.0, 3, true, precipNow, 90, 1013.0, 5.0, 0, 8.0, 10000.0, 1.0), hs.toList(), emptyList())
        val now = t0 + 10 * 60
        // raining now, easing at 3 PM: until about 3 PM, heaviest at 1 PM
        val wet = f(0.8, h(0, 80, 0.8), h(1, 90, 3.0), h(2, 70, 0.5), h(3, 10, 0.0, 3), h(4, 0, 0.0, 3))
        val s = rainSpell(wet, now)!!
        assertTrue(s.falling); assertEquals(t0 + 3 * 3600, s.ends); assertEquals(4.3, s.total, 1e-9); assertEquals(90, s.chance)
        assertEquals("Rain until about 3:00 PM" to "Light now, moderate around 1:00 PM · about 4.3 mm in all",
            rainBlockLines(s, null, false, now, u, ::clockOf))
        // dry now, rain from 4 PM to 6 PM
        val coming = rainSpell(f(0.0, h(0, 10, 0.0, 3), h(1, 10, 0.0, 3), h(2, 20, 0.0, 3), h(3, 20, 0.0, 3), h(4, 70, 1.0), h(5, 80, 1.5), h(6, 10, 0.0, 3)), now)!!
        assertFalse(coming.falling); assertEquals(t0 + 4 * 3600, coming.starts)
        assertEquals("Rain from around 4:00 PM until about 6:00 PM" to "80% chance · light at its heaviest, around 5:00 PM · about 2.5 mm in all",
            rainBlockLines(coming, null, false, now, u, ::clockOf))
        // the radar's own minutes said first when it has them
        assertEquals("Rain in about 25 minutes", rainBlockLines(coming, "Rain in about 25 minutes", false, now, u, ::clockOf)!!.first)
        // dry for twelve hours: no block; rain only on the radar: its words, and said so
        assertNull(rainSpell(f(0.0, *(0 until 14).map { h(it, 10, 0.0, 3) }.toTypedArray()), now))
        assertEquals("Seen on the radar; the forecast didn't expect it", rainBlockLines(null, "Rain in about 10 minutes", false, now, u, ::clockOf)!!.second)
        assertNull(rainBlockLines(null, null, false, now, u, ::clockOf))
        // a trace: said so, not "about <0.1 mm in all"
        assertEquals("Light now · just a trace", rainBlockLines(rainSpell(f(0.05, h(0, 20, 0.0, 51), h(1, 10, 0.0, 3)), now), null, false, now, u, ::clockOf)!!.second)
        // snow: said as snow, its amount in snow
        val snow = rainSpell(f(0.5, h(0, 80, 1.0, 73), h(1, 80, 1.0, 73), h(2, 0, 0.0, 3)), now)!!
        assertTrue(snow.snow); assertTrue(rainBlockLines(snow, null, false, now, u, ::clockOf)!!.let { it.first.startsWith("Snow until") && "of snow" in it.second })
        // snow's strength by snow's limits: 2 mm of water an hour is heavy snow, not "light"
        assertEquals("Heavy", rainIntensity(2.6, snow = true)); assertEquals("Light", rainIntensity(2.0))
        // a likely hour that's dry isn't "raining now": a spell starting now, with its chance
        val likely = rainSpell(f(0.0, h(0, 70, 0.0), h(1, 70, 0.5), h(2, 0, 0.0, 3)), now)!!
        assertFalse(likely.falling); assertTrue(rainBlockLines(likely, null, false, now, u, ::clockOf)!!.second.startsWith("70% chance"))
        // the hours running out isn't "a day or more": rain to the last hour known, two hours out, ends then
        val short = rainSpell(f(0.5, h(0, 80, 1.0), h(1, 80, 1.0)), now)!!
        assertEquals(t0 + 2 * 3600, short.ends)
    }

    @Test fun anAlertsPageIsDressedForWhatItsAbout() {
        assertEquals(AlertKind.TORNADO, alertKind("Tornado Warning", ""))
        assertEquals(AlertKind.WIND, alertKind("Wind Advisory", ""))
        assertEquals(AlertKind.HEAT, alertKind("Excessive Heat Warning", ""))
        assertEquals(AlertKind.SNOW, alertKind("Winter Storm Watch", ""))
        assertEquals(AlertKind.COLD, alertKind("Wind Chill Advisory", "")) // (a cold alert, though it says wind)
        assertEquals(AlertKind.FLOOD, alertKind("Flash Flood Warning", ""))
        // a statement: by what it talks about
        assertEquals(AlertKind.WIND, alertKind("Special Weather Statement", "Gusts up to 50 mph are possible this afternoon."))
        assertEquals(AlertKind.STORM, alertKind("Special Weather Statement", "A strong thunderstorm will impact northern Sedgwick County."))
        assertEquals(AlertKind.OTHER, alertKind("Administrative Message", "This is a test."))
        // the cold in a statement about wind chill, and words not found inside others ("gust" in "August", "icy" in "policy")
        assertEquals(AlertKind.COLD, alertKind("Special Weather Statement", "Wind chills as low as 25 below with gusty winds."))
        assertEquals(AlertKind.OTHER, alertKind("Special Weather Statement", "This August policy update concerns the surface network."))
        // every kind NWS issues has its own scene
        mapOf("Hurricane Warning" to AlertKind.HURRICANE, "Tropical Storm Watch" to AlertKind.HURRICANE, "Hurricane Force Wind Warning" to AlertKind.MARINE,
            "Rip Current Statement" to AlertKind.SURF, "Tsunami Warning" to AlertKind.SURF, "Coastal Flood Advisory" to AlertKind.FLOOD,
            "Blizzard Warning" to AlertKind.BLIZZARD, "Snow Squall Warning" to AlertKind.BLIZZARD, "Avalanche Warning" to AlertKind.AVALANCHE,
            "Ice Storm Warning" to AlertKind.ICE, "Freezing Fog Advisory" to AlertKind.FOG, "Hard Freeze Warning" to AlertKind.COLD,
            "Dense Smoke Advisory" to AlertKind.SMOKE, "Air Quality Alert" to AlertKind.SMOKE, "Ashfall Advisory" to AlertKind.VOLCANO,
            "Blowing Dust Advisory" to AlertKind.DUST, "Earthquake Warning" to AlertKind.EARTHQUAKE, "Small Craft Advisory" to AlertKind.MARINE,
            "Gale Warning" to AlertKind.MARINE, "Extreme Wind Warning" to AlertKind.WIND, "Civil Emergency Message" to AlertKind.CIVIL,
            "Shelter In Place Warning" to AlertKind.CIVIL, "Red Flag Warning" to AlertKind.FIRE, "Extreme Heat Warning" to AlertKind.HEAT,
        ).forEach { (event, kind) -> assertEquals(event, kind, alertKind(event, "")) }
    }

    @Test fun anAlertIsSummedUpInALine() {
        val warning = "...WIND ADVISORY IN EFFECT UNTIL 6 PM CST...\n\n* WHAT...Northwest winds 25 to 35 mph with gusts up to 55\nmph.\n\n* WHERE...Sedgwick County."
        assertEquals("Northwest winds 25 to 35 mph with gusts up to 55 mph.", alertSummary(warning, "Wind Advisory issued"))
        val statement = "...STRONG THUNDERSTORM...\n\nAt 315 PM CST, Doppler radar was tracking a strong thunderstorm near Derby. Half inch hail is possible."
        assertEquals("At 315 PM CST, Doppler radar was tracking a strong thunderstorm near Derby.", alertSummary(statement, ""))
        assertEquals("Frost Advisory issued", alertSummary("", "Frost Advisory issued"))
        // a storm-based warning (no WHAT): its "* At …" bullet, never its product code ("TORFFC." was its first line)
        // not cut at a town's abbreviation
        assertEquals("At 4 PM, a storm was near St. Louis, moving east.", alertSummary("...STORM...\n\nAt 4 PM, a storm was near St. Louis, moving east. More follows.", ""))
        assertEquals("Until 6 p.m. Thursday, along U.S. Highway 50.", alertSummary("...X...\n\nUntil 6 p.m. Thursday, along U.S. Highway 50. Then more.", ""))
        val tor = SourcesTest::class.java.getResource("/api/nws_map_warnings.json")!!.readText().let { Nws.parseMapWarnings(it) }
            .first { it.event == "Tornado Warning" }.description
        assertEquals("At 558 PM EST, a severe thunderstorm capable of producing a tornado was located 6 miles northeast of Fort Benning/Lawson Army Air Fld, or 8 miles southeast of Columbus, moving northeast at 20 mph.",
            alertSummary(tor, "Tornado Warning issued"))
        assertEquals("Tornado.", alertSummary("TORFFC\n\nThe National Weather Service in Peachtree City has issued a\n\nHAZARD...Tornado.", "x"))
        assertEquals(listOf("Sedgwick", "Butler", "Harvey"), alertAreas("Sedgwick; Butler;  Harvey;"))
    }

    @Test fun rainSoonTrustsTheRadarWhenItCouldRead() {
        val z = java.time.ZoneOffset.UTC
        val t0 = 1_800_000_000L / 3600 * 3600; val now = t0 + 20 * 60
        fun h(t: Long, pop: Int, mm: Double, code: Int = 61) = Hour(t, 10.0, 10.0, pop, mm, code, true, 5.0, 0, 8.0, 70, 5.0, 1.0, null, 1013.0, 50)
        // the forecast: dry now, rain the next hour
        val f = Forecast(0, 0, "UTC", Current(now, 10.0, 10.0, 70, 5.0, 0, true, 0.0, 50, 1013.0, 5.0, 0, 8.0, 10000.0, 1.0),
            listOf(h(t0, 10, 0.0, 3), h(t0 + 3600, 70, 1.2), h(t0 + 7200, 80, 2.0)), emptyList())
        fun notice(r: com.jlees.miweather.radar.RainArrival?) = com.jlees.miweather.radar.rainSoonNotice(r, f, now, z, false)
        // the radar can't say: the forecast's hour
        assertEquals(t0 + 3600, notice(null)?.starts); assertEquals("Rain soon", notice(null)?.title)
        // the radar sees it raining already, or nothing coming: nothing told (the forecast's notice was posted then)
        assertNull(notice(com.jlees.miweather.radar.RainArrival(true, null, now + 1800, false)))
        assertNull(notice(com.jlees.miweather.radar.RainArrival(false, null, null, false)))
        // the radar's own minutes, within 90 of now; further off, not yet
        assertEquals("Rain in about 25 minutes", notice(com.jlees.miweather.radar.RainArrival(false, now + 25 * 60, null, false))?.words)
        assertNull(notice(com.jlees.miweather.radar.RainArrival(false, now + 100 * 60, null, false)))
        assertEquals("Snow soon", notice(com.jlees.miweather.radar.RainArrival(false, now + 25 * 60, null, true))?.title)
    }

    @Test fun oneRainIsToldOnce() {
        val t = 1_800_000_000L
        val sent = listOf("rain:a:$t", "alert-1")
        // the radar's estimate moving across an hour between checks, or the forecast's hour beside it: told already
        assertTrue(rainToldNear(sent, "a", t + 10 * 60)); assertTrue(rainToldNear(sent, "a", t - 50 * 60))
        // another place, or a rain hours later: not
        assertFalse(rainToldNear(sent, "b", t)); assertFalse(rainToldNear(sent, "a", t + 2 * 3600))
        assertFalse(rainToldNear(listOf("rain:a:3"), "a:3", 3)) // (a key that isn't this place's)
    }

    @Test fun theRadarShowsSnowWhenSnowIsWhatsComing() {
        fun h(t: Long, pop: Int, code: Int) = Hour(t, 0.0, 0.0, pop, 0.5, code, true, 5.0, 0, 8.0, 70, -2.0, 1.0, null, 1013.0, 90)
        fun f(now: Int, vararg hs: Hour) = Forecast(0, 0, "UTC", Current(1000, 0.0, 0.0, 70, -2.0, now, true, 0.0, 90, 1013.0, 5.0, 0, 8.0, 10000.0, 1.0), hs.toList(), emptyList())
        assertTrue(radarSnow(f(73))) // snowing now
        assertTrue(radarSnow(f(3, h(4600, 10, 61), h(8200, 60, 73)))) // dry, the next likely hour snow (a small chance of rain first)
        assertFalse(radarSnow(f(3, h(4600, 60, 61), h(8200, 60, 73)))) // the next likely hour rain
        assertFalse(radarSnow(f(3)))
        assertFalse(radarSnow(f(61, h(4600, 60, 73)))) // raining now: rain, whatever comes next
    }

    @Test fun onlyARealReadingOfTheRadarIsTrusted() {
        val area = com.jlees.miweather.radar.Area(0.0, 0.0, 1.0, 1.0, 0f)
        val now = 1_800_000_000L
        fun set(newest: Long, whole: List<Boolean>, partial: Boolean = false) = com.jlees.miweather.radar.smooth.RainBlobs(false, true, area, 2, 2,
            whole.map { ByteArray(4) }, 1, 1, whole.map { FloatArray(1) }, whole.map { FloatArray(1) }, whole.indices.map { newest + (it - 1) * 600L }, 1, whole, partial = partial)
        assertTrue(com.jlees.miweather.radar.readNow(set(now - 300, listOf(true, true, true, true)), now))
        // kept from an hour ago; now's picture not had; a frame ahead standing in for one not had; half read: can't say
        assertFalse(com.jlees.miweather.radar.readNow(set(now - 3600, listOf(true, true, true, true)), now))
        assertFalse(com.jlees.miweather.radar.readNow(set(now - 300, listOf(true, false, true, true)), now))
        assertFalse(com.jlees.miweather.radar.readNow(set(now - 300, listOf(true, true, false, true)), now))
        assertFalse(com.jlees.miweather.radar.readNow(set(now - 300, listOf(true, true, true, true), partial = true), now))
        // a frame read before now not had doesn't matter
        assertTrue(com.jlees.miweather.radar.readNow(set(now - 300, listOf(false, true, true, true)), now))
    }

    @Test fun theRadarIsOnlyAskedWhenRainIsExpected() {
        val f = OpenMeteo.parseForecast(javaClass.getResource("/api/forecast.json")!!.readText(), FIXTURE_FETCHED_MS)
        val now = f.current.time
        val dry = f.copy(current = f.current.copy(precip = 0.0), hours = f.hours.map { it.copy(pop = 0, precip = 0.0) })
        assertFalse(radarWorthAsking(dry, now))
        assertTrue(radarWorthAsking(dry.copy(hours = dry.hours.map { if (it.time in now + 3600..now + 7200) it.copy(pop = 40) else it }), now))
        assertFalse(radarWorthAsking(dry.copy(hours = dry.hours.map { if (it.time > now + 4 * 3600) it.copy(pop = 90) else it }), now)) // (too far off)
        assertTrue(radarWorthAsking(dry.copy(current = dry.current.copy(precip = 0.4)), now)) // falling now
        // "falling now" in a forecast hours old isn't news: not asked on it
        assertFalse(radarWorthAsking(dry.copy(current = dry.current.copy(precip = 0.4)), now + 3 * 3600))
    }

    @Test fun theTemperatureIsDressedForTheWeather() {
        // rain and drizzle run off it (drizzle smaller, heavy rain more), a storm flashes too, snow settles, fog, a clear day sunlit
        assertEquals(TempLook(drips = 6), tempLook(63, 10.0, true)); assertTrue(tempLook(65, 10.0, true).drips > tempLook(61, 10.0, true).drips)
        assertEquals(TempLook(drips = 3, small = true), tempLook(53, 10.0, true))
        assertTrue(tempLook(95, 20.0, true).let { it.flash && it.drips > 0 })
        assertEquals(TempLook(snow = true), tempLook(73, -2.0, true))
        assertEquals(TempLook(mist = true), tempLook(45, 5.0, true))
        assertEquals(TempLook(sunny = true), tempLook(0, 15.0, true)); assertEquals(TempLook(night = true), tempLook(0, 15.0, false)) // (no sun at night: the moon's cool light)
        assertTrue(tempLook(66, -1.0, true).let { it.icicles && it.icy }) // freezing rain glazes it
        // only the real extremes (the user's choice): icicles below -7°C, warmth from 35°C
        assertFalse(tempLook(3, -6.0, true).icicles); assertTrue(tempLook(3, -7.0, true).let { it.icicles && it.icy })
        assertFalse(tempLook(0, 34.0, true).warm); assertTrue(tempLook(0, 35.0, true).let { it.warm && !it.sunny })
        assertTrue(tempLook(73, -10.0, true).let { it.snow && it.icicles }) // snow in hard frost: both
        assertFalse(tempLook(3, 10.0, true).any)
        // fog by how far you can see too (as the sky has it), only where nothing else dresses it
        assertEquals(TempLook(mist = true), tempLook(3, 10.0, true, visibility = 400.0)); assertEquals(TempLook(drips = 6), tempLook(63, 10.0, true, visibility = 400.0))
        assertFalse(tempLook(3, 10.0, true, visibility = 5000.0).any)
    }

    @Test fun theLivingSkyShowsTheWeather() {
        fun c(code: Int, isDay: Boolean = true, cloud: Int = 20, vis: Double? = 20000.0) = Current(0, 10.0, 10.0, 70, 5.0, code, isDay, 0.0, cloud, 1013.0, 5.0, 0, 8.0, vis, 1.0)
        assertEquals(0.75f, skyLook(c(63)).rain); assertEquals(1f, skyLook(c(75)).snow); assertTrue(skyLook(c(95)).storm)
        assertTrue(skyLook(c(3, vis = 600.0)).fog) // fog by visibility, as the number has it
        assertTrue(skyLook(c(0, isDay = false)).stars); assertFalse(skyLook(c(0, isDay = false, cloud = 70)).stars)
        assertFalse(skyLook(c(0, isDay = false, vis = 600.0)).stars) // (no stars through fog)
        assertTrue(skyLook(c(0)).sun); assertFalse(skyLook(c(61)).sun)
        // a clear day with the sun down and no clouds moves nothing: its clock doesn't run (it drew 30 times a second)
        assertFalse(skyLook(c(0, cloud = 0)).moves(sunUp = false)); assertTrue(skyLook(c(0, cloud = 0)).moves(sunUp = true))
        assertTrue(skyLook(c(2, cloud = 40)).moves(sunUp = false))
    }

    @Test fun aStretchOfTimeIsWrittenShort() {
        val z = java.time.ZoneOffset.UTC
        val now = java.time.Instant.parse("2026-12-06T09:00:00Z").epochSecond
        fun t(iso: String) = java.time.Instant.parse(iso).epochSecond
        assertEquals("4–7 PM", spanLabel(t("2026-12-06T16:00:00Z"), t("2026-12-06T19:00:00Z"), now, z, false))
        assertEquals("11 AM–2 PM", spanLabel(t("2026-12-06T11:00:00Z"), t("2026-12-06T14:00:00Z"), now, z, false))
        assertEquals("16–19", spanLabel(t("2026-12-06T16:00:00Z"), t("2026-12-06T19:00:00Z"), now, z, true))
        assertEquals("Tomorrow 7–9 AM", spanLabel(t("2026-12-07T07:00:00Z"), t("2026-12-07T09:00:00Z"), now, z, false))
        assertEquals("10 PM–12 AM", spanLabel(t("2026-12-06T22:00:00Z"), t("2026-12-07T00:00:00Z"), now, z, false))
    }

    @Test fun eachPollutantSitsOnItsOwnBands() {
        // the European index's bands for each pollutant, none for carbon monoxide
        assertEquals(0, pollutantStep("pm25", 10.0)); assertEquals(1, pollutantStep("pm25", 11.0)); assertEquals(5, pollutantStep("pm25", 200.0))
        // graded as it's shown, whole µg/m³: 10.4 reads "10", the top of Good
        assertEquals(0, pollutantStep("pm25", 10.4)); assertEquals(1, pollutantStep("pm25", 10.6))
        assertEquals(3, pollutantStep("ozone", 200.0)); assertNull(pollutantStep("co", 300.0))
        assertTrue(isSnow(73) && isSnow(86)); assertFalse(isSnow(63))
    }

    // (the guard against the old mistake, a moment today that read "3:30 AM" the day the clocks went forward, is that
    // timeOfDay takes no date and no zone: a time of day, nothing more)
    @Test fun aDailyTimeIsWrittenAsATimeOfDay() {
        assertEquals("2:30 AM", timeOfDay(150, h24 = false)); assertEquals("02:30", timeOfDay(150, h24 = true))
        assertEquals("8:00 PM", timeOfDay(20 * 60, h24 = false))
    }

    @Test fun anUpdateTimeSaysItsDayWhenItWasntToday() {
        val z = java.time.ZoneOffset.UTC
        val now = java.time.Instant.parse("2026-12-05T18:00:00Z").epochSecond
        assertEquals("3:45 PM", momentLabel(now - (2 * 3600 + 15 * 60), now, z, false))
        assertEquals("Yesterday, 3:45 PM", momentLabel(now - (26 * 3600 + 15 * 60), now, z, false))
        assertEquals("Dec 2, 3:45 PM", momentLabel(now - (3 * 86400 + 2 * 3600 + 15 * 60), now, z, false))
    }

    @Test fun settingsSearchFindsEveryWordInAnyOrder() {
        val row = "Weather Daily Forecast notification morning time when"
        assertTrue(com.jlees.miweather.ui.settings.searchMatches("daily time", row))
        assertTrue(com.jlees.miweather.ui.settings.searchMatches("Time  DAILY", row))
        assertFalse(com.jlees.miweather.ui.settings.searchMatches("daily radar", row))
        assertFalse(com.jlees.miweather.ui.settings.searchMatches(" ", row))
    }

    @Test fun aFramesKeyIsTheSameWhicheverCacheItsPicturesCameFrom() {
        val t = 1_700_000_000L
        fun spec(now: Long) = com.jlees.miweather.radar.smooth.FrameSpec(t, listOf(com.jlees.miweather.radar.smooth.TileLayer(7, 256, "n0q", { z, x, y -> com.jlees.miweather.weather.Iem.n0q(t, z, x, y, now = now) }) { ByteArray(0) }))
        // a frame turning 30 minutes old moves from IEM's short cache to its long one: still the very same frame
        assertEquals(spec(t + 5 * 60).key, spec(t + 60 * 60).key)
        // read a level coarser (the quick look's), it's another frame: never kept as the full set's sharp one
        fun at(z: Int) = com.jlees.miweather.radar.smooth.FrameSpec(t, listOf(com.jlees.miweather.radar.smooth.TileLayer(z, 256, "n0q", { _, _, _ -> "same" }) { ByteArray(0) }))
        assertNotEquals(at(6).key, at(7).key)
    }

    @Test fun aFixTheGeocoderCouldntNameKeepsMyLocationsCountry() {
        val was = Place("here", "Phoenix", region = "Arizona", country = "United States", countryCode = "US", lat = 33.45, lon = -112.07, here = true)
        val p = hereNamed(null, was, 33.5, -112.1)
        assertEquals("US", p.countryCode); assertEquals("Phoenix", p.name); assertEquals(33.5, p.lat, 0.0); assertTrue(p.usAlerts)
        // named: as named
        val tempe = was.copy(name = "Tempe", lat = 33.42, lon = -111.94)
        assertEquals(tempe, hereNamed(tempe, was, 33.42, -111.94))
        // the very first, unnamed
        assertEquals("", hereNamed(null, null, 1.0, 2.0).countryCode)
    }

    @Test fun theHourUnderWayStillCountsUntilItsOver() {
        fun h(t: Long) = Hour(t, 10.0, 10.0, 0, 0.0, 0, true, 0.0, 0, 0.0, 50, 5.0, 0.0, null, 1013.0, 0)
        val f = Forecast(0, 0, "UTC", Current(0, 10.0, 10.0, 70, 5.0, 0, true, 0.0, 50, 1013.0, 5.0, 0, 8.0, 10000.0, 1.0), listOf(h(0), h(3600), h(7200)), emptyList())
        assertEquals(listOf(0L, 3600L, 7200L), upcoming(f, 3599).map { it.time }) // 59 minutes past: still this hour
        assertEquals(listOf(3600L, 7200L), upcoming(f, 3600).map { it.time }) // an hour past: the next
    }

    @Test fun visibilityIsSaidInBands() {
        assertEquals("Fog", visibilityWord(999.0)); assertEquals("Poor", visibilityWord(1000.0))
        assertEquals("Moderate", visibilityWord(9999.0)); assertEquals("Good", visibilityWord(10000.0))
        assertEquals("Very clear", visibilityWord(20000.0))
    }

    @Test fun uvIsGradedAsItsShownRounded() {
        assertEquals("Moderate", uvLevel(2.6).label); assertEquals("Low", uvLevel(2.4).label)
        assertEquals("High", uvLevel(5.6).label); assertEquals("Very High", uvLevel(7.5).label); assertEquals("Extreme", uvLevel(10.6).label)
        // a half, rounded up as it's shown (rounded to even, 2.5 was "3 · Low" and 10.5 "11 · Very High")
        assertEquals(3, uvShown(2.5)); assertEquals("Moderate", uvLevel(2.5).label)
        assertEquals(11, uvShown(10.5)); assertEquals("Extreme", uvLevel(10.5).label)
        assertEquals(0, uvShown(Double.NaN)); assertEquals("Low", uvLevel(Double.NaN).label) // nothing known: no crash
        // the dial's bands where the grades are: the marker sits in the band its grade names (2.6, "3 Moderate", sat in green)
        for (uv in listOf(0.0, 2.4, 2.5, 2.6, 5.4, 5.6, 7.4, 7.6, 10.4, 10.6, 12.0)) {
            val band = (0 until 5).first { uv < UV_EDGES[it + 1] || it == 4 }
            assertEquals("uv $uv", uvLevel(uv).step, band)
        }
    }

    @Test fun notificationsAreAboutMyLocationOnly() {
        val home = Place("a", "Home", lat = 1.0, lon = 1.0); val here = Place("here", "Here", lat = 2.0, lon = 2.0, here = true)
        assertEquals(here, notifyPlace(listOf(home, here)))
        // no My Location: nothing, not the first place standing in for it
        assertEquals(null, notifyPlace(listOf(home)))
    }

    @Test fun rainSoonIsTheFirstWetHourComingWhileItsDry() {
        fun h(t: Long, pop: Int, mm: Double, code: Int = 61) = Hour(t, 10.0, 10.0, pop, mm, code, true, 5.0, 0, 8.0, 70, 5.0, 1.0, null, 1013.0, 50)
        fun f(vararg hs: Hour) = Forecast(0, 0, "UTC", Current(0, 10.0, 10.0, 70, 5.0, 0, true, 0.0, 50, 1013.0, 5.0, 0, 8.0, 10000.0, 1.0), hs.toList(), emptyList())
        val t0 = 1_800_000_000L / 3600 * 3600
        // dry now, rain the next hour (40 minutes away): that hour
        assertEquals(t0 + 3600, rainSoon(f(h(t0, 10, 0.0, 3), h(t0 + 3600, 70, 1.2), h(t0 + 7200, 80, 2.0)), t0 + 20 * 60)?.time)
        // a likely hour that's dry isn't "raining already": the rain coming is still told
        assertEquals(t0 + 3600, rainSoon(f(h(t0, 70, 0.0, 3), h(t0 + 3600, 70, 1.2)), t0 + 20 * 60)?.time)
        // raining already: nothing to tell
        assertNull(rainSoon(f(h(t0, 80, 1.0), h(t0 + 3600, 80, 1.0)), t0 + 20 * 60))
        // dry for the next 90 minutes: nothing yet
        assertNull(rainSoon(f(h(t0, 10, 0.0, 3), h(t0 + 3600, 20, 0.0, 3), h(t0 + 7200, 90, 3.0)), t0 + 20 * 60))
        // a small chance and a trace isn't rain
        assertNull(rainSoon(f(h(t0, 10, 0.0, 3), h(t0 + 3600, 40, 0.1)), t0 + 20 * 60))
        assertTrue(snowy(h(t0, 80, 1.0, 73))); assertFalse(snowy(h(t0, 80, 1.0, 61)))
    }

    @Test fun theDaysNoticesAreDueWhenItsBad() {
        val zone = java.time.ZoneId.of("America/New_York")
        val nineAm = java.time.LocalDate.of(2026, 7, 1).atTime(9, 0).atZone(zone).toEpochSecond()
        assertTrue(morningAt(nineAm, zone)); assertFalse(morningAt(nineAm + 9 * 3600, zone)) // 6 PM: too late in the day
        fun day(uv: Double) = Day("2026-07-01", 0, 30.0, 20.0, 31.0, 21.0, 0, 0, 0.0, uv, 0.0, 0, 0.0, 0.0, 10.0, 20.0, 0)
        assertTrue(uvNoticeDue(day(9.0))); assertFalse(uvNoticeDue(day(7.0)))
        // the worst still to come today counts; tomorrow's doesn't
        val a = Air(0, 60, 30, null, null, null, null, null, null, hours = listOf(
            AirHour(nineAm + 3600, 160, 70), AirHour(nineAm + 20 * 3600, 250, 120),
        ))
        assertEquals(160, worstAqiToday(a, true, nineAm, zone))
        assertTrue(airNoticeDue(160, true)); assertFalse(airNoticeDue(120, true)) // Unhealthy, not "for sensitive groups"
        assertTrue(airNoticeDue(70, false)); assertFalse(airNoticeDue(55, false)) // Poor, not Moderate
        // pollen: only the high ones, strongest first
        val pollen = Air(0, null, null, null, null, null, null, null, null, pollen = mapOf("Grass" to 300.0, "Birch" to 100.0, "Alder" to 5.0))
        assertEquals(listOf("Grass", "Birch"), highPollen(pollen).map { it.first })
        // all off until switched on
        val s = com.jlees.miweather.data.Settings()
        assertFalse(s.currentConditions || s.rainSoon || s.airNotice || s.uvNotice || s.pollenNotice)
    }

    @Test fun myLocationIsAlwaysFirstAndABadColourFallsBack() {
        val a = Place("a", "A", lat = 1.0, lon = 1.0); val here = Place("here", "Here", lat = 2.0, lon = 2.0, here = true)
        assertEquals(listOf("here", "a"), hereFirst(listOf(a, here)).map { it.id })
        assertEquals(com.jlees.miweather.logic.hexColor("#3D9BFF"), com.jlees.miweather.logic.hexColor("#3d9bff"))
        assertEquals(com.jlees.miweather.logic.hexColor(null), com.jlees.miweather.logic.hexColor("not a colour"))
    }
}
