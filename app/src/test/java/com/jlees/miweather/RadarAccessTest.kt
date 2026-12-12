package com.jlees.miweather

import com.jlees.miweather.radar.staleMinutes
import com.jlees.miweather.radar.warningsIn
import com.jlees.miweather.radar.worldX
import com.jlees.miweather.radar.worldY
import com.jlees.miweather.weather.MapWarning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the radar tells TalkBack is in view, and when its newest radar stops being called "Now". */
class RadarAccessTest {
    private fun box(lon: Double, lat: Double) = doubleArrayOf(lon - 0.2, lat - 0.2, lon + 0.2, lat - 0.2, lon + 0.2, lat + 0.2, lon - 0.2, lat + 0.2)
    private fun w(event: String, lon: Double, lat: Double, expires: Long? = null) = MapWarning(event, event, "", "", "", "", expires, listOf(box(lon, lat)))

    @Test fun warningsInViewAreThoseReachingIntoItStillInForceTheMostSeriousFirst() {
        val tornado = w("Tornado Warning", -97.3, 37.7); val flood = w("Flood Warning", -97.0, 37.5)
        val dallas = w("Flood Warning", -96.8, 32.8); val over = w("Severe Thunderstorm Warning", -97.2, 37.6, expires = 1_000)
        val all = listOf(flood, dallas, over, tornado)
        // a view round Wichita: the two there, the tornado first; Dallas's out of view, the storm's over
        val seen = warningsIn(all, 2_000, worldX(-98.5), worldX(-96.0), worldY(38.5), worldY(37.0))
        assertEquals(listOf(tornado, flood), seen)
        // a view round Dallas
        assertEquals(listOf(dallas), warningsIn(all, 2_000, worldX(-97.5), worldX(-96.0), worldY(33.5), worldY(32.0)))
    }

    @Test fun theNewestRadarIsNowUntilItsTwentyMinutesOld() {
        val t = 1_700_000_000L
        assertNull(staleMinutes(t, t + 20 * 60))
        assertEquals(21L, staleMinutes(t, t + 21 * 60))
        assertEquals(125L, staleMinutes(t, t + 125 * 60))
    }
}
