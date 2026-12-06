package com.jlees.miweather

import com.jlees.miweather.weather.*
import org.junit.Assert.*
import org.junit.Test

/** The parsers against real answers from each source (app/src/test/resources/api, fetched for New York). */
class SourcesTest {
    private fun res(name: String) = javaClass.getResource("/api/$name")!!.readText()

    @Test fun forecast() {
        val f = OpenMeteo.parseForecast(res("forecast.json"), FIXTURE_FETCHED_MS)
        assertEquals(-18000, f.utcOffset)
        assertEquals("America/New_York", f.tz)
        assertEquals(17 * 24, f.hours.size) // yesterday + 16 days
        assertEquals(17, f.days.size)
        assertEquals(11.3, f.current.temp, 0.001)
        assertEquals(53, f.current.code)
        assertFalse(f.current.isDay)
        assertEquals(12500.0, f.current.visibility!!, 0.1)
        // days are local dates, one apart, and each one's sunrise falls on it
        f.days.zipWithNext().forEach { (a, b) -> assertEquals(java.time.LocalDate.parse(a.date).plusDays(1), java.time.LocalDate.parse(b.date)) }
        f.days.forEach { d -> assertEquals(d.date, dateAt(d.sunrise, f.zone).toString()) }
        assertTrue(f.days.all { it.hi >= it.lo })
    }

    @Test fun emptyLastDayIsDropped() {
        // Open-Meteo sends null for the far end of its range: those days and hours must not show as 0°
        val o = kotlinx.serialization.json.Json.parseToJsonElement(res("forecast.json")).let { it as kotlinx.serialization.json.JsonObject }.toMutableMap()
        fun nullLast(key: String, n: Int) {
            val part = (o[key] as kotlinx.serialization.json.JsonObject).mapValues { (k, v) ->
                if (k == "time") v else kotlinx.serialization.json.JsonArray((v as kotlinx.serialization.json.JsonArray).dropLast(n) + List(n) { kotlinx.serialization.json.JsonNull })
            }
            o[key] = kotlinx.serialization.json.JsonObject(part)
        }
        nullLast("daily", 1); nullLast("hourly", 24)
        val f = OpenMeteo.parseForecast(kotlinx.serialization.json.JsonObject(o).toString(), FIXTURE_FETCHED_MS)
        assertEquals(16, f.days.size)
        assertEquals(16 * 24, f.hours.size)
        assertTrue(f.days.none { it.hi == 0.0 && it.lo == 0.0 })
    }

    @Test fun air() {
        val a = OpenMeteo.parseAir(res("air.json"), 1L)
        assertEquals(41, a.usAqi)
        assertEquals(29, a.euAqi)
        assertEquals(2.3, a.pm25!!, 0.001)
        assertTrue("no pollen outside Europe", a.pollen.isEmpty())
        assertEquals(96, a.hours.size)
    }

    @Test fun search() {
        val ps = OpenMeteo.parseSearch(res("geo.json"))
        assertEquals(3, ps.size)
        val p = ps[0]
        assertEquals("om:4409896", p.id)
        assertEquals("Springfield", p.name)
        assertEquals("Missouri, United States", p.detail)
        assertTrue(p.usAlerts)
        assertEquals(emptyList<Place>(), OpenMeteo.parseSearch("""{"generationtime_ms":0.1}"""))
    }

    @Test fun alerts() {
        val a = Nws.parseAlerts(res("nws.json"))
        assertTrue(a.isNotEmpty())
        // worst first, and the text joined back into paragraphs
        assertEquals(a.sortedBy { severityRank(it.severity) }, a)
        a.forEach { al ->
            assertTrue(al.event.isNotBlank())
            al.description.split("\n\n").forEach { para -> assertFalse("rewrapped: $para", para.contains('\n')) }
            assertNotNull(al.expires ?: al.ends)
        }
    }

    @Test fun nwsNamesTheAppAndNothingElse() {
        // NWS answers 403 to Android's default user agent: alerts silently never arrived without one
        assertTrue(Nws.USER_AGENT.startsWith("mi-weather"))
        assertFalse("no device or version in it", Nws.USER_AGENT.contains("Android") || Nws.USER_AGENT.contains("Dalvik"))
    }

    @Test fun radar() {
        val r = RainViewer.parseRadar(res("rv.json"), 1L)
        assertEquals("https://tilecache.rainviewer.com", r.host)
        assertEquals(13, r.frames.size)
        assertTrue(RainViewer.tile(r.host, r.frames[0], 5, 9, 12).endsWith("/256/5/9/12/2/1_1.png"))
    }

    @Test fun middleAndSky() {
        assertEquals(2.0, median(listOf(3.0, 1.0, 2.0))!!, 0.0)
        assertEquals(2.5, median(listOf(4.0, 1.0, 2.0, 3.0))!!, 0.0)
        assertNull(median(emptyList()))
        assertEquals(61, sky(listOf(3, 61, 61, 80), best = 3)) // most agree on rain: rain, though best match says cloudy
        assertEquals(3, sky(listOf(3, 3, 61, 61), best = 3)) // a tie: best match decides
        assertEquals(61, sky(listOf(3, 3, 61, 61), best = 95)) // a tie best match isn't in: the stormier
    }

    @Test fun aSearchsLastWordsCanBeWhereThePlaceIs() {
        val phx = com.jlees.miweather.weather.Place("om:1", "Phoenix", "Arizona", "United States", "US", 33.45, -112.07)
        assertTrue(inPlace(phx, listOf("arizona"))); assertTrue(inPlace(phx, listOf("ariz"))); assertTrue(inPlace(phx, listOf("us")))
        assertTrue(inPlace(phx, listOf("united", "states")))
        assertFalse(inPlace(phx, listOf("oregon")))
        assertTrue("a state's letters", inPlace(phx, listOf("az"))); assertFalse(inPlace(phx, listOf("or")))
    }

    @Test fun readsIemsNewestRadarAndHrrrRun() {
        val tms = """{"services": [{"id": "ridge_uscomp_n0q", "layername": "ridge::USCOMP-N0Q-202612021445", "utc_valid": "2026-12-02T14:45:00Z"}, {"id": "ridge_uscomp_n0r", "layername": "x", "utc_valid": "2026-12-02T14:40:00Z"}], "generated_at": "2026-12-02T14:45:19Z"}"""
        assertEquals(java.time.Instant.parse("2026-12-02T14:45:00Z").epochSecond, com.jlees.miweather.weather.Iem.parseLatest(tms))
        val run = """{"model_init_utc": "2026-12-02T13:00:00Z", "forecast_minute": 1080.0, "model_forecast_utc": "2026-12-03T07:00:00Z"}"""
        val t = java.time.Instant.parse("2026-12-02T13:00:00Z").epochSecond
        assertEquals(t, com.jlees.miweather.weather.Iem.parseRun(run))
        assertThrows(java.io.IOException::class.java) { com.jlees.miweather.weather.Iem.parseLatest("""{"services": []}""") }
        val at = java.time.Instant.parse("2026-12-02T14:45:00Z").epochSecond
        assertTrue(com.jlees.miweather.weather.Iem.n0q(at, 6, 10, 25, now = at + 3600).endsWith("/c/tile.py/1.0.0/ridge::USCOMP-N0Q-202612021445/6/10/25.png"))
        assertTrue(com.jlees.miweather.weather.Iem.n0q(at, 6, 10, 25, now = at + 300).contains("/cache/tile.py/"))
        assertTrue(com.jlees.miweather.weather.Iem.refp(t, 75, 5, 8, 12).endsWith("/cache/tile.py/1.0.0/hrrr::REFP-F0075-202612021300/5/8/12.png"))
    }

    @Test fun gfsIndexGivesEachFieldsBytes() {
        val idx = Gfs.parseIdx(res("gfs.idx"))
        assertEquals(34445785L until 34524550L, idx["UGRD:10 m above ground"])
        assertEquals(34524550L until 34603865L, idx["VGRD:10 m above ground"])
        assertNull("the last line has no end to read to", idx["ICEG:10 m above mean sea level"])
        // a field listed twice (cloud cover: the moment, then the 3 hours' average): the moment's, the first
        val twice = Gfs.parseIdx("1:0:d=1:TCDC:entire atmosphere:3 hour fcst:\n2:100:d=1:TCDC:entire atmosphere:0-3 hour ave fcst:\n3:250:d=1:X:y:z:")
        assertEquals(0L until 100L, twice["TCDC:entire atmosphere"])
        // fields side by side in the file go in one request; the rest one each
        val g = Gfs.groups(mapOf(
            com.jlees.miweather.weather.GfsField.WIND_V to (200L until 300L), com.jlees.miweather.weather.GfsField.WIND_U to (100L until 200L),
            com.jlees.miweather.weather.GfsField.TEMP to (500L until 600L),
        ))
        assertEquals(listOf(listOf(com.jlees.miweather.weather.GfsField.WIND_U, com.jlees.miweather.weather.GfsField.WIND_V), listOf(com.jlees.miweather.weather.GfsField.TEMP)), g.map { grp -> grp.map { it.first } })
    }

    @Test fun gfsWindReadsAsTheWorldsWind() {
        // a real GFS 1° east-west wind field (complex packing with spatial differencing, as NOAA sends it)
        val f = Gfs.decode(javaClass.getResource("/api/gfs_u10.grb2")!!.readBytes())
        assertEquals(360, f.ni); assertEquals(181, f.nj); assertEquals(90.0, f.la1, 1e-6); assertEquals(0.0, f.lo1, 1e-6); assertEquals(1.0, f.di, 1e-6)
        assertTrue("winds as winds are (under 70 m/s)", f.values.all { it in -70f..70f })
        // smooth, as wind is (a misread field is noise): neighbours a little apart, the field itself far more spread
        val mean = f.values.average()
        val spread = kotlin.math.sqrt(f.values.sumOf { (it - mean) * (it - mean) } / f.values.size)
        val step = (1 until f.values.size).filter { it % 360 != 0 }.sumOf { kotlin.math.abs(f.values[it] - f.values[it - 1]).toDouble() } / f.values.size
        assertTrue("neighbours $step against a spread of $spread", step < spread / 3)
        // the trade winds blow from the east in the tropics (east-west wind below 0), the westerlies from the west further out
        fun bandMean(lat0: Int, lat1: Int) = (lat0..lat1).flatMap { lat -> (0 until 360).map { lon -> f.at(lat.toDouble(), lon.toDouble()) } }.average()
        assertTrue("trades ${bandMean(-15, 15)}", bandMean(-15, 15) < -1)
        assertTrue("southern westerlies ${bandMean(-55, -40)}", bandMean(-55, -40) > 3)
        // read between points smoothly, and round the world's seam
        assertEquals(f.values[0], f.at(90.0, 0.0), 1e-4f); assertEquals(f.at(10.0, 359.5), f.at(10.0, -0.5), 1e-4f)
    }

    @Test fun gfsKeptFieldsReadBackOrAreRefused() {
        val one = javaClass.getResource("/api/gfs_u10.grb2")!!.readBytes()
        assertNotNull(Gfs.fromKept(one)); assertNull(Gfs.fromKept(one.copyOf(100)))
    }

    @Test fun aHairWestOfTheFirstColumnReadsTheLastNotTheNextRow() {
        // (-1e-16 mod 4 is exactly 4: read as column 4, the next row's first value, and past the end on the last row)
        val f = GribField(4, 2, 0.0, 0.0, 1.0, 1.0, floatArrayOf(1f, 2f, 3f, 4f, 50f, 60f, 70f, 80f))
        assertEquals(1f, f.at(0.0, -1e-16), 1e-3f)
        assertEquals(50f, f.at(-1.0, -1e-16), 1e-3f)
    }

    @Test fun nwsWarningsForTheMapKeepTheirOutlines() {
        val ws = Nws.parseMapWarnings(res("nws_map_warnings.json"))
        // a tornado warning and a flood warning, each with its outline; the statement without one isn't drawn
        assertEquals(listOf("Tornado Warning", "Flood Warning"), ws.map { it.event })
        val t = ws[0]
        assertTrue(t.rings.isNotEmpty() && t.rings.all { it.size >= 6 && it.size % 2 == 0 })
        // longitude then latitude, in the US
        assertTrue(t.rings[0][0] in -125.0..-66.0 && t.rings[0][1] in 24.0..50.0)
        assertNotNull(t.expires); assertTrue(t.headline.isNotBlank())
        // tapped inside its outline it's found; well away, nothing
        val r = t.rings[0]; val n = r.size / 2
        val lon = (0 until n).sumOf { r[2 * it] } / n; val lat = (0 until n).sumOf { r[2 * it + 1] } / n
        assertEquals(t.id, com.jlees.miweather.radar.warningAt(ws, t.expires!! - 60, com.jlees.miweather.radar.worldX(lon), com.jlees.miweather.radar.worldY(lat))?.id)
        assertNull(com.jlees.miweather.radar.warningAt(ws, 0, com.jlees.miweather.radar.worldX(0.0), com.jlees.miweather.radar.worldY(0.0)))
        // ended: not found
        assertNull(com.jlees.miweather.radar.warningAt(ws, t.expires!! + 60, com.jlees.miweather.radar.worldX(lon), com.jlees.miweather.radar.worldY(lat)))
    }

    @Test fun coordinatesAreSentRoundedAndInDots() {
        // the privacy rule: two decimals (about a kilometre), never the phone's own locale ("40,71" in Germany)
        assertEquals("40.71", coord(40.7128)); assertEquals("-74.01", coord(-74.006))
        val was = java.util.Locale.getDefault()
        try { java.util.Locale.setDefault(java.util.Locale.GERMANY); assertEquals("40.71", coord(40.7128)) } finally { java.util.Locale.setDefault(was) }
    }

    @Test fun testsAndExercisesArentShown() {
        // NWS's "Test" and "Exercise" messages: never shown, never notified (alerts and the radar's warnings both)
        fun asTest(json: String) = json.replace("\"status\": \"Actual\"", "\"status\": \"Test\"").replace("\"status\":\"Actual\"", "\"status\":\"Test\"")
        val alerts = res("nws.json"); val map = res("nws_map_warnings.json")
        assertTrue(Nws.parseAlerts(alerts).isNotEmpty() && Nws.parseMapWarnings(map).isNotEmpty())
        assertTrue(Nws.parseAlerts(asTest(alerts)).isEmpty()); assertTrue(Nws.parseMapWarnings(asTest(map)).isEmpty())
    }

    @Test fun unitTestsNeverReachAServer() {
        // a test calling a real fetch by mistake is refused before anything's sent
        assertTrue(inUnitTests)
        assertThrows(java.io.IOException::class.java) { Http.bytes("https://api.open-meteo.com/v1/forecast", "application/json") }
    }
}

/** When forecast.json was fetched (its own current time): parsed as of then, so the time-zone check sees that day's rules. */
const val FIXTURE_FETCHED_MS = 1_795_752_900_000L
