package com.jlees.miweather

import com.jlees.miweather.data.Backup
import com.jlees.miweather.data.DataTransfer
import com.jlees.miweather.data.ImportError
import com.jlees.miweather.data.JsonStore
import com.jlees.miweather.data.Settings
import com.jlees.miweather.weather.ForecastStore
import com.jlees.miweather.weather.OpenMeteo
import com.jlees.miweather.weather.Part
import com.jlees.miweather.weather.duePlace
import com.jlees.miweather.weather.Place
import com.jlees.miweather.weather.PlaceStore
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class StoresTest {
    private fun dir() = Files.createTempDirectory("miweather").toFile()
    private val nyc = Place("om:1", "New York", "New York", "United States", "US", 40.71, -74.01)
    private val paris = Place("om:2", "Paris", "Île-de-France", "France", "FR", 48.85, 2.35)
    private val here = Place("here", "Brooklyn", lat = 40.65, lon = -73.95, here = true)

    @Test fun places() {
        val d = dir()
        val s = PlaceStore(JsonStore(d))
        assertTrue(s.add(nyc)); assertTrue(s.add(paris)); assertFalse("already saved", s.add(nyc))
        assertTrue(s.add(here))
        assertEquals("My Location goes first", listOf("here", "om:1", "om:2"), s.places.map { it.id })
        val at = s.remove("om:1")
        assertEquals(1, at)
        s.put(nyc, at)
        assertEquals(listOf("here", "om:1", "om:2"), s.places.map { it.id })
        s.moveHere(here.copy(name = "Queens", lat = 40.72))
        assertEquals("Queens", s["here"]!!.name)
        s.saver.writeNow()
        val again = PlaceStore(JsonStore(d)).apply { load() }
        assertEquals(s.places, again.places)
    }

    @Test fun brokenFileIsKeptAside() {
        val d = dir()
        java.io.File(d, "places.json").writeText("{not json")
        val js = JsonStore(d)
        val s = PlaceStore(js).apply { load() }
        assertTrue(s.places.isEmpty())
        assertTrue(js.keptAside)
        assertTrue(d.listFiles()!!.any { it.name.startsWith("places.json.broken-") })
    }

    @Test fun forgettingAPlaceDropsWhatWasFetched() {
        val f = ForecastStore(JsonStore(dir()))
        f.air["om:1"] = com.jlees.miweather.weather.Air(0, 10, 10, null, null, null, null, null, null)
        f.air["om:2"] = com.jlees.miweather.weather.Air(0, 10, 10, null, null, null, null, null, null)
        f.forget(setOf("om:2"))
        assertEquals(setOf("om:2"), f.air.keys)
    }

    @Test fun whatsDueToFetch() {
        val f = ForecastStore(JsonStore(dir()))
        val now = 10L * 365 * 24 * 3_600_000
        assertEquals("never fetched: everything (alerts for a US place)", Part.entries.toSet(), duePlace(nyc, f, force = false, now = now))
        assertEquals("no alerts outside the US", setOf(Part.FORECAST, Part.AIR, Part.CLIMATE), duePlace(paris, f, false, now))
        f.forecasts[nyc.id] = OpenMeteo.parseForecast(javaClass.getResource("/api/forecast.json")!!.readText(), now - 5 * 60_000)
        f.air[nyc.id] = com.jlees.miweather.weather.Air(now - 5 * 60_000, 1, 1, null, null, null, null, null, null)
        f.alerts[nyc.id] = com.jlees.miweather.weather.Alerts(now - 5 * 60_000, emptyList())
        f.climate[nyc.id] = com.jlees.miweather.weather.Climate(now - 5 * 60_000, 1940, 2025, emptyList())
        assertEquals("all fresh: nothing", emptySet<Part>(), duePlace(nyc, f, false, now))
        assertEquals("pulled to refresh: all but climate", setOf(Part.FORECAST, Part.AIR, Part.ALERTS), duePlace(nyc, f, true, now))
        assertEquals("20 minutes on: forecast and alerts", setOf(Part.FORECAST, Part.ALERTS), duePlace(nyc, f, false, now + 15 * 60_000))
        assertEquals("a year on: climate too", Part.entries.toSet(), duePlace(nyc, f, false, now + 366L * 24 * 3_600_000))
    }

    @Test fun backupRoundTrip() {
        val b = Backup(Settings(cornerRadius = 12, severeAlerts = true), listOf(nyc, here))
        val back = DataTransfer.decode(DataTransfer.encode(b))
        assertEquals(b.places, back.places)
        assertEquals(12, back.settings.cornerRadius)
        assertTrue(back.settings.severeAlerts)
    }

    @Test fun backupIsRepaired() {
        val bad = """{"settings":{"cornerRadius":99,"fontScale":5,"tempUnit":"kelvin"},"places":[
            {"id":"om:1","name":"A","lat":1,"lon":2},{"id":"om:1","name":"A again","lat":1,"lon":2},
            {"id":"om:9","name":"Nowhere","lat":200,"lon":2},{"id":"","name":"Blank","lat":1,"lon":1}],"unknown":true}"""
        val b = DataTransfer.decode(bad)
        assertEquals(listOf("om:1"), b.places.map { it.id })
        assertEquals(28, b.settings.cornerRadius)
        assertEquals(1.2f, b.settings.fontScale, 0f)
        assertNull("an unknown unit falls back to Auto", b.settings.tempUnit)
        assertThrows(ImportError::class.java) { DataTransfer.decode("[1,2]") }
    }
}
