package com.jlees.miweather

import com.jlees.miweather.summary.*
import com.jlees.miweather.weather.*
import org.junit.Assert.*
import org.junit.Test

/** Settings › Forecast › Summary: what Gemini Nano is asked, how its answer is tidied, and which model is used. */
// (under Robolectric: its words come from the app's resources, in English, as Words reads them)
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class SummaryTest {
    private fun res(name: String) = javaClass.getResource("/api/$name")!!.readText()

    @Test fun thePromptCarriesTheDaysFactsInYourUnits() {
        val f = OpenMeteo.parseForecast(res("forecast.json"), FIXTURE_FETCHED_MS)
        val now = f.days[1].sunrise + 3600
        val p = Place("nyc", "New York", lat = 40.71, lon = -74.01)
        val us = Units.resolve("US", null, null, null, null, null)
        val text = summaryPrompt(p, f, now, us) { "noon" }
        assertTrue(text.contains("New York"))
        assertTrue(text.contains("high ${us.t(f.days[todayIndex(f, now)].hi)}"))
        assertTrue("only these facts", text.contains("using only these facts"))
    }

    @Test fun theUvPeakIsSaidAsItsShown() {
        val f = OpenMeteo.parseForecast(res("forecast.json"), FIXTURE_FETCHED_MS)
        val now = f.days[1].sunrise + 3600
        val ti = todayIndex(f, now)
        val us = Units.resolve("US", null, null, null, null, null)
        fun prompt(uv: Double) = summaryPrompt(Place("nyc", "New York", lat = 40.71, lon = -74.01), f.copy(days = f.days.mapIndexed { i, d -> if (i == ti) d.copy(uvMax = uv) else d }), now, us) { "noon" }
        // 2.6 is shown as "3 · Moderate": said so (cut to "2" and left out under 3 before)
        assertTrue(prompt(2.6).contains("UV peaks at 3 (moderate)"))
        assertTrue(prompt(5.6).contains("UV peaks at 6 (high)"))
        assertFalse(prompt(2.4).contains("UV peaks"))
    }

    @Test fun answersAreTidied() {
        assertEquals("Cloudy and mild. Rain later.", cleanSummary("**Cloudy** and mild.\n\nRain later."))
        assertEquals("A. B. C.", cleanSummary("\"A. B. C. D. E.\""))
        assertNull(cleanSummary("   "))
        assertNull(cleanSummary(null))
    }

    @Test fun theBestModelThePhoneHasIsUsed() {
        assertEquals(NanoStatus.READY to 1, pickNano(listOf(NanoStatus.NEEDS_DOWNLOAD, NanoStatus.READY)))
        assertEquals(NanoStatus.UNKNOWN to 0, pickNano(listOf(NanoStatus.UNSUPPORTED, null))) // a hiccup, not "unsupported"
        assertEquals(NanoStatus.UNSUPPORTED to 0, pickNano(listOf(NanoStatus.UNSUPPORTED, NanoStatus.UNSUPPORTED)))
    }
}
