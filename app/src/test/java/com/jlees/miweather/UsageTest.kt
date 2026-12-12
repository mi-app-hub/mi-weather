package com.jlees.miweather

import com.jlees.miweather.weather.ApiUses
import com.jlees.miweather.weather.OpenMeteo
import com.jlees.miweather.weather.OpenMeteoUse
import org.junit.Assert.*
import org.junit.Test

/** The usage rings' counting (ApiUse.kt, OpenMeteoUse.kt). */
// (under Robolectric: the rings' words come from the app's resources)
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class UsageTest {
    @Test fun openMeteoWeighsRequestsAsItSays() {
        assertEquals(1f, OpenMeteoUse.weight(5, 7), 0f) // small: one call
        assertEquals(1.5f, OpenMeteoUse.weight(15, 7), 1e-6f) // 15 variables: one and a half
        assertEquals(2f, OpenMeteoUse.weight(10, 28), 1e-6f) // four weeks: two
        assertEquals(30f, OpenMeteoUse.weight(10, 7, places = 30), 1e-6f) // each place counts
        // a forecast refresh: about five and a half; air quality under two
        assertEquals(5.5f, OpenMeteo.FORECAST_WEIGHT, 0.2f)
        assertTrue(OpenMeteo.AIR_WEIGHT < 2f)
    }

    @Test fun requestsAreCountedByService() {
        assertEquals("Open-Meteo", ApiUses.serviceOf("api.open-meteo.com")); assertEquals("Open-Meteo", ApiUses.serviceOf("air-quality-api.open-meteo.com"))
        assertEquals("RainViewer", ApiUses.serviceOf("tilecache.rainviewer.com"))
        assertEquals(ApiUses.IOWA_STATE, ApiUses.serviceOf("mesonet.agron.iastate.edu"))
        assertNull(ApiUses.serviceOf("example.com"))
        val before = ApiUses.count("GitHub", 60_000)
        ApiUses.record("api.github.com"); ApiUses.record("api.github.com")
        assertEquals(before + 2, ApiUses.count("GitHub", 60_000))
        assertTrue(ApiUses.gitHub().share!! > 0f)
        assertNull("no set limit: a count, not a share", ApiUses.metNorway().share)
    }
}
