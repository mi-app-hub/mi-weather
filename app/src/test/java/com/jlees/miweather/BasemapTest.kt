package com.jlees.miweather

import com.jlees.miweather.radar.Basemaps
import com.jlees.miweather.radar.search
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** The radar's offline world map (Basemap.kt): the one that comes with the app reads, and a broken file is refused. */
@RunWith(RobolectricTestRunner::class)
class BasemapTest {
    // (through the app's own assets, as Robolectric serves them: a path from the working folder broke from an IDE's runner)
    private val medium = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets.open("basemap/medium.bin").use { it.readBytes() }

    @Test fun theBuiltInMapReads() {
        val m = Basemaps.read(medium)
        assertEquals("each island and continent its own shape", 1421, m.shapes[0]!!.size) // land
        assertTrue(m.shapes[1]!!.isNotEmpty() && m.shapes[3]!!.isNotEmpty()) // lakes, borders
        assertEquals(1251, m.cities.size)
        assertEquals("most important first", 0, m.cities.first().rank)
        // everything inside the world, as the map draws it (0 … 1 across and down)
        assertTrue(m.cities.all { it.x in 0.0..1.0 && it.y in 0.0..1.0 })
        assertTrue(m.shapes.values.flatten().all { it.x0 <= it.x1 && it.y0 <= it.y1 && it.x1 <= 1.0 })
        // London where it should be: west of 0°, north of the middle
        val london = m.cities.first { it.name == "London" }
        assertEquals(0.5, london.x, 0.001); assertTrue(london.y in 0.30..0.35)
    }

    @Test fun placeSearchWorksFromTheMapsOwnCities() {
        val m = Basemaps.read(medium)
        val phoenix = m.search("phoenix").first()
        assertEquals("Phoenix", phoenix.name); assertEquals("Arizona", phoenix.region); assertEquals(33.4, phoenix.lat, 0.3)
        // the name then where it is, as people type it
        assertEquals("Phoenix", m.search("Phoenix Arizona").first().name)
        assertEquals("Phoenix", m.search("phoenix, az").first().name); assertEquals("Phoenix", m.search("phoenix us").first().name)
        assertEquals("France", m.search("Paris, France").first().country)
        assertTrue("somewhere else isn't it", m.search("Phoenix France").isEmpty())
        // accents and case don't matter
        assertEquals("São Paulo", m.search("sao paulo").first().name)
        assertTrue(m.search("   ").isEmpty())
    }

    @Test fun anOlderDetailedMapIsntTakenForTheNewOne() {
        // (offline-map-1's file, kept as fine.bin: without the roads and towns, so not what Download now gets)
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        // (a map with towns' built-up areas, kind 6, which the built-in one hasn't: so reading it would show)
        val withTowns = java.io.ByteArrayOutputStream().apply {
            write("MIBM".toByteArray()); write(2); write(1)
            write(6); write(1); listOf(10, 10, 20, 20).forEach { write(it) }; write(1); write(2); listOf(20, 20, 20, 20).forEach { write(it) }
        }.toByteArray()
        val old = File(Basemaps.fineFile(ctx).parentFile, "fine.bin").apply { parentFile!!.mkdirs(); writeBytes(withTowns) }
        Basemaps.forget()
        val m = Basemaps.get(ctx)!!
        assertTrue("the built-in one (no towns' built-up areas), offered the download again", m.shapes[6].isNullOrEmpty())
        assertFalse("the old one cleared away", old.exists())
        assertFalse(Basemaps.fineFile(ctx).exists())
        Basemaps.forget()
    }

    @Test fun theDetailedMapsOwnKindsRead() {
        // a built-up area (kind 6, closed like land) and a road (kind 7): read as shapes of their own
        val b = java.io.ByteArrayOutputStream().apply {
            write("MIBM".toByteArray()); write(2); write(2)
            for (kind in listOf(6, 7)) { write(kind); write(1); listOf(10, 10, 20, 20).forEach { write(it) }; write(1); write(2); listOf(20, 20, 20, 20).forEach { write(it) } }
        }.toByteArray()
        val m = Basemaps.read(b)
        assertEquals(1, m.shapes[6]!!.size); assertEquals(1, m.shapes[7]!!.size)
    }

    @Test fun aFileThatIsntTheMapIsRefused() {
        assertThrows(Exception::class.java) { Basemaps.read("not a map at all".toByteArray()) }
        assertThrows(Exception::class.java) { Basemaps.read(medium.copyOf(medium.size / 2)) } // cut short
    }
}
