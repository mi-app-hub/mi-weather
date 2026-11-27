package com.jlees.miweather

import com.jlees.miweather.weather.*
import org.junit.Assert.*
import org.junit.Test

/** The parsers against real answers from each source (app/src/test/resources/api, fetched for New York). */
class SourcesTest {
    private fun res(name: String) = javaClass.getResource("/api/$name")!!.readText()

    @Test fun forecast() {
        val f = OpenMeteo.parseForecast(res("forecast.json"), 1L)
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
        val f = OpenMeteo.parseForecast(kotlinx.serialization.json.JsonObject(o).toString(), 1L)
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
        assertEquals(r.frames.sortedBy { it.time }, r.frames)
        assertTrue(RainViewer.tile(r.host, r.frames[0], 5, 9, 12).endsWith("/256/5/9/12/2/1_1.png"))
    }

    @Test fun climate() {
        val c = OpenMeteo.parseClimate(res("archive.json"), 1L)
        assertEquals(366, c.days.size)
        val jan = c["01-15"]!!; val jul = c["07-15"]!!
        assertTrue("summer warmer than winter", jul.normHi > jan.normHi + 15)
        assertTrue(jul.recHi >= jul.normHi && jan.recLo <= jan.normLo)
        assertTrue(jul.recHiYear in c.firstYear..c.lastYear)
        assertNotNull("Feb 29 has a row", c["02-29"])
    }
}
