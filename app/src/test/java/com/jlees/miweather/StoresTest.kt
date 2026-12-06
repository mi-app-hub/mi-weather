package com.jlees.miweather

import com.jlees.miweather.data.Backup
import com.jlees.miweather.data.DataTransfer
import com.jlees.miweather.data.ImportError
import com.jlees.miweather.data.importedOver
import com.jlees.miweather.data.JsonStore
import com.jlees.miweather.data.Settings
import com.jlees.miweather.data.RadarSource
import com.jlees.miweather.data.migrated
import com.jlees.miweather.data.newPlaces
import com.jlees.miweather.weather.ForecastStore
import com.jlees.miweather.weather.OpenMeteo
import com.jlees.miweather.weather.Part
import com.jlees.miweather.weather.duePlace
import com.jlees.miweather.weather.Place
import com.jlees.miweather.weather.PlaceStore
import com.jlees.miweather.weather.fetchForecast
import com.jlees.miweather.weather.OtherForecasts
import com.jlees.miweather.weather.PointHour
import com.jlees.miweather.weather.MET_NORWAY
import com.jlees.miweather.weather.OPEN_METEO
import com.jlees.miweather.weather.OthersOnly
import com.jlees.miweather.weather.keptFrom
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

    @Test fun myLocationStaysPinnedAtTheTop() {
        val s = PlaceStore(JsonStore(dir()))
        s.add(nyc); s.add(paris); s.add(here)
        s.move(2, 0) // Paris to the very top: it lands under My Location
        assertEquals(listOf("here", "om:2", "om:1"), s.places.map { it.id })
        s.put(here.copy(name = "Undo"), 2) // My Location brought back by Undo goes back to the top, wherever it's put
        assertEquals("here", s.places.first().id)
        s.addAll(listOf(Place("om:3", "Rome", lat = 41.9, lon = 12.5)))
        assertEquals("here", s.places.first().id)
        // an older saved file with My Location further down is put right on load
        val d = dir()
        PlaceStore(JsonStore(d)).apply { add(nyc); add(paris); saver.writeNow() }
        JsonStore(d).write("places", kotlinx.serialization.builtins.ListSerializer(Place.serializer()), listOf(nyc, here, paris))
        assertEquals(listOf("here", "om:1", "om:2"), PlaceStore(JsonStore(d)).apply { load() }.places.map { it.id })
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

    @Test fun historyKeptBeforeIsCleared() {
        // History & Records is gone: the copies it saved (about 230 KB a place) go on the next start
        val d = dir(); java.io.File(d, "climate.json").writeText("{}")
        ForecastStore(JsonStore(d)).load()
        assertFalse(java.io.File(d, "climate.json").exists())
    }

    @Test fun whatsDueToFetch() {
        val f = ForecastStore(JsonStore(dir()))
        val now = 10L * 365 * 24 * 3_600_000
        assertEquals("never fetched: everything (alerts for a US place)", Part.entries.toSet(), duePlace(nyc, f, force = false, now = now))
        assertEquals("no alerts outside the US", setOf(Part.FORECAST, Part.AIR), duePlace(paris, f, false, now))
        f.forecasts[nyc.id] = OpenMeteo.parseForecast(javaClass.getResource("/api/forecast.json")!!.readText(), now - 5 * 60_000)
        f.air[nyc.id] = com.jlees.miweather.weather.Air(now - 5 * 60_000, 1, 1, null, null, null, null, null, null)
        f.alerts[nyc.id] = com.jlees.miweather.weather.Alerts(now - 5 * 60_000, emptyList())
        // (the saved forecast is best match's alone)
        assertEquals("all fresh: nothing", emptySet<Part>(), duePlace(nyc, f, false, now, blend = false))
        assertEquals("the forecast setting changed to the blend: the forecast at once", setOf(Part.FORECAST), duePlace(nyc, f, false, now, blend = true))
        assertEquals("pulled to refresh: only alerts early (Open-Meteo's limit is per network)", setOf(Part.ALERTS), duePlace(nyc, f, true, now, blend = false))
        assertEquals("20 minutes on: forecast and alerts", setOf(Part.FORECAST, Part.ALERTS), duePlace(nyc, f, false, now + 15 * 60_000, blend = false))
    }

    @Test fun backupRoundTrip() {
        val b = Backup(Settings(cornerRadius = 12, severeAlerts = true), listOf(nyc, here))
        val back = DataTransfer.decode(DataTransfer.encode(b))
        assertEquals(b.places, back.places)
        assertEquals(12, back.settings.cornerRadius)
        assertTrue(back.settings.severeAlerts)
    }

    @Test fun aRestoreAddsOnlyNewPlacesNeverTheOtherPhonesMyLocation() {
        // the backup holds My Location and New York; this phone has New York already: nothing new, and not My Location
        val b = Backup(Settings(), listOf(nyc, here))
        assertEquals(emptyList<Place>(), b.newPlaces(listOf(nyc)))
        assertEquals(listOf(nyc), b.newPlaces(emptyList())) // (a new phone: New York, still not the other phone's spot)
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

    // ---- fetching the forecast gently (Open-Meteo's free limit is per network)

    private val nowMs = 10L * 365 * 24 * 3_600_000
    private fun om() = OpenMeteo.parseForecast(javaClass.getResource("/api/forecast.json")!!.readText(), nowMs)
    /** MET Norway's hours from now on, warmer by [plus] than Open-Meteo's where they meet [at]. */
    private fun met(at: List<Long>, plus: Double = 2.0) = OtherForecasts(metAt = nowMs, met = at.map { PointHour(it, 10.0 + plus, pop = 20, wind = 10.0) })

    @Test fun aFreshForecastAsksNothing() {
        val d = ForecastStore(JsonStore(dir()))
        d.forecasts[nyc.id] = om().copy(fetchedAt = nowMs - 60_000)
        var asked = false
        assertNull(fetchForecast(nyc, d, force = true, blend = false, now = nowMs, limited = false, openMeteo = { asked = true; om() }, fetchOthers = { _, o, _ -> asked = true; o }))
        assertFalse("pulled to refresh within 15 minutes: nothing's asked", asked)
    }

    @Test fun openMeteoTurningUsAwayIsNotAskedAndTheOthersStandIn() {
        val d = ForecastStore(JsonStore(dir()))
        val hours = (0 until 48).map { nowMs / 1000 / 3600 * 3600 + it * 3600L }
        var asked = false
        val r = fetchForecast(paris, d, force = false, blend = true, now = nowMs, limited = true, openMeteo = { asked = true; om() }, fetchOthers = { _, _, _ -> met(hours) })!!
        assertFalse("limited: Open-Meteo isn't asked at all", asked)
        assertEquals(listOf(MET_NORWAY), r.forecast.sources)
        assertTrue(r.forecast.hours.isNotEmpty() && r.forecast.days.isNotEmpty())
    }

    @Test fun nothingAtAllKeepsTheLastForecast() {
        val d = ForecastStore(JsonStore(dir()))
        val last = om().copy(fetchedAt = nowMs - 30 * 60_000)
        d.forecasts[paris.id] = last
        // throws (the forecast on screen stays), and nothing else: an IOException, not any error at all
        assertThrows(java.io.IOException::class.java) { fetchForecast(paris, d, false, true, nowMs, limited = false, openMeteo = { throw java.io.IOException("offline") }, fetchOthers = { _, o, _ -> o }) }
    }

    @Test fun whatTheOthersSentIsKeptWhenNoForecastIsMadeFromIt() {
        val hours = (0 until 48).map { nowMs / 1000 / 3600 * 3600 + it * 3600L }
        val metNow = met(hours).copy(metAt = nowMs - 2 * 3_600_000)
        // the saved forecast is newer than MET's hours, so nothing's made from them; but MET was asked, and its answer kept
        // (it was thrown away, and MET asked again at every try, against its terms' 3 hours)
        val d = ForecastStore(JsonStore(dir())).also { it.forecasts[paris.id] = om().copy(fetchedAt = nowMs - 30 * 60_000) }
        val e = assertThrows(OthersOnly::class.java) { fetchForecast(paris, d, false, true, nowMs, limited = false, openMeteo = { throw java.io.IOException("offline") }, fetchOthers = { _, _, _ -> metNow }) }
        d.keptFrom(paris.id, e)
        assertEquals(metNow, d.others[paris.id])
        // nothing new from the others: a plain failure, nothing to keep
        assertFalse(runCatching { fetchForecast(paris, d, false, true, nowMs, limited = false, openMeteo = { throw java.io.IOException("offline") }, fetchOthers = { _, o, _ -> o }) }.exceptionOrNull() is OthersOnly)
    }

    @Test fun todaysHighAndLowAreWidenedOnlyByAForecastMadeToday() {
        val noon = nowMs + 12 * 3_600_000 // (nowMs is midnight in Paris's hour)
        val hours = (0 until 36).map { noon / 1000 / 3600 * 3600 + it * 3600L }
        val metEarlier = met(hours).copy(metAt = noon - 2 * 3_600_000)
        val offline = { _: Place -> throw java.io.IOException("offline") }
        val plain = fetchForecast(paris, ForecastStore(JsonStore(dir())), false, true, noon, limited = false, openMeteo = offline, fetchOthers = { _, _, _ -> metEarlier })!!.forecast
        fun savedAt(at: Long) = plain.copy(fetchedAt = at, days = plain.days.mapIndexed { i, d -> if (i == 0) d.copy(hi = d.hi + 10) else d })
        fun hiWith(saved: com.jlees.miweather.weather.Forecast) =
            fetchForecast(paris, ForecastStore(JsonStore(dir())).also { it.forecasts[paris.id] = saved }, false, true, noon, limited = false, openMeteo = offline, fetchOthers = { _, _, _ -> metEarlier })!!.forecast.days[0].hi
        // made this morning: it saw today's earlier hours, so its high stands
        assertEquals(plain.days[0].hi + 10, hiWith(savedAt(noon - 3 * 3_600_000)), 0.0)
        // made three days ago: it only guessed today, so it widens nothing
        assertEquals(plain.days[0].hi, hiWith(savedAt(noon - 3 * 24 * 3_600_000)), 0.0)
    }

    @Test fun theStandInsOffsetIsAsAtItsStamp() {
        // the US clocks went forward at 07:00 UTC on 2026-03-08; MET's hours from before that, made into a forecast after
        val now = java.time.Instant.parse("2026-03-08T08:00:00Z").toEpochMilli()
        val hours = (0 until 36).map { now / 1000 / 3600 * 3600 + it * 3600L }
        val others = OtherForecasts(metAt = now - 2 * 3_600_000, met = hours.map { PointHour(it, 5.0, pop = 0, wind = 5.0) }, nwsZone = "America/New_York")
        val r = fetchForecast(nyc, ForecastStore(JsonStore(dir())), false, true, now, limited = false, openMeteo = { throw java.io.IOException("offline") }, fetchOthers = { _, _, _ -> others })!!
        // its zone kept by name (its offset at its stamp agrees with the zone's), not a fixed offset an hour off after the change
        assertEquals(java.time.ZoneId.of("America/New_York"), r.forecast.zone)
    }

    @Test fun offlineTheOthersSavedHoursNeverPassForANewForecast() {
        val hours = (0 until 48).map { nowMs / 1000 / 3600 * 3600 + it * 3600L }
        val metTwoHoursAgo = met(hours).copy(metAt = nowMs - 2 * 3_600_000)
        val offline = { _: Place -> throw java.io.IOException("offline") }
        // a saved forecast newer than the others' hours: kept, nothing made from them
        val d = ForecastStore(JsonStore(dir())).also { it.forecasts[paris.id] = om().copy(fetchedAt = nowMs - 30 * 60_000) }
        assertThrows(java.io.IOException::class.java) { fetchForecast(paris, d, false, true, nowMs, limited = false, openMeteo = offline, fetchOthers = { _, o, _ -> metTwoHoursAgo }) }
        // nothing saved: the stand-in, stamped as old as its hours (not "just now")
        val r = fetchForecast(paris, ForecastStore(JsonStore(dir())), false, true, nowMs, limited = false, openMeteo = offline, fetchOthers = { _, _, _ -> metTwoHoursAgo })!!
        assertEquals(nowMs - 2 * 3_600_000, r.forecast.fetchedAt)
        // and in the place's own hour by its longitude, not the phone's (no forecast or NWS zone known): Tokyo's +9, which
        // no test machine's own zone matches by chance (Paris's 0 passed with the bug back on any machine set to UTC)
        val tokyo = Place("om:3", "Tokyo", "Tokyo", "Japan", "JP", 35.68, 139.69)
        val t = fetchForecast(tokyo, ForecastStore(JsonStore(dir())), false, true, nowMs, limited = false, openMeteo = offline, fetchOthers = { _, _, _ -> metTwoHoursAgo })!!
        assertEquals(java.time.ZoneOffset.ofHours(9), t.forecast.zone.rules.getOffset(java.time.Instant.ofEpochMilli(nowMs)))
    }

    @Test fun blendAveragesInTheOthersAndBestMatchAsksOnlyOpenMeteo() {
        val d = ForecastStore(JsonStore(dir()))
        val f = om()
        val blended = fetchForecast(paris, d, false, blend = true, now = nowMs, limited = false, openMeteo = { f }, fetchOthers = { _, _, _ -> met(f.hours.map { it.time }) })!!
        assertEquals(listOf(OPEN_METEO, MET_NORWAY), blended.forecast.sources)
        assertTrue(blended.forecast.blended)
        var othersAsked = false
        val best = fetchForecast(paris, ForecastStore(JsonStore(dir())), false, blend = false, now = nowMs, limited = false, openMeteo = { f }, fetchOthers = { _, o, _ -> othersAsked = true; o })!!
        assertFalse("Best Match: MET Norway and the NWS aren't asked", othersAsked)
        assertEquals(listOf(OPEN_METEO), best.forecast.sources)
    }

    @Test fun aBackupsSettingsKeepThisPhonesOwnState() {
        val here = Settings(lastPlace = "om:1", lastSeenVersion = 7, lastUpdateCheck = 99)
        val b = Settings(lastPlace = "om:2", lastSeenVersion = 3, lastUpdateCheck = 1, cornerRadius = 99, rainSoon = true)
        val r = b.importedOver(here)
        assertEquals("om:1", r.lastPlace); assertEquals(7, r.lastSeenVersion); assertEquals(99L, r.lastUpdateCheck)
        assertTrue(r.rainSoon) // the rest comes across
        assertEquals("repaired", Settings().cornerRadius, r.cornerRadius)
    }

    @Test fun theCurrentTemperatureIsLargeByDefault() {
        assertEquals(com.jlees.miweather.data.HeroLayout.LARGE, Settings().heroLayout)
        // saved on the old default (version 2): moved to Large, once; Small picked since: kept
        assertEquals(com.jlees.miweather.data.HeroLayout.LARGE, Settings(heroLayout = com.jlees.miweather.data.HeroLayout.SMALL, settingsVersion = 2).migrated().heroLayout)
        assertEquals(com.jlees.miweather.data.HeroLayout.SMALL, Settings(heroLayout = com.jlees.miweather.data.HeroLayout.SMALL).migrated().heroLayout)
    }

    @Test fun noaaIsTheRadarsDefaultSource() {
        assertEquals(RadarSource.NOAA, Settings().radarSource)
        // saved before the change (version 1, on the old default): moved to NOAA, once
        val moved = Settings(radarSource = RadarSource.RAINVIEWER, settingsVersion = 1).migrated()
        assertEquals(RadarSource.NOAA, moved.radarSource); assertEquals(com.jlees.miweather.data.SETTINGS_VERSION, moved.settingsVersion)
        // RainViewer picked since: kept
        assertEquals(RadarSource.RAINVIEWER, Settings(radarSource = RadarSource.RAINVIEWER).migrated().radarSource)
        // a backup from before: moved too
        assertEquals(RadarSource.NOAA, DataTransfer.decode("""{"settings":{"radarSource":"rainviewer","settingsVersion":1},"places":[]}""").settings.radarSource)
    }
}
