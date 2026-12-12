package com.jlees.miweather

import com.jlees.miweather.data.JsonStore
import com.jlees.miweather.pages.matchesSearch
import com.jlees.miweather.pages.reorderStep
import com.jlees.miweather.ui.common.Notices
import com.jlees.miweather.ui.common.Undo
import com.jlees.miweather.weather.Place
import com.jlees.miweather.weather.PlaceStore
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Your places' list: dragging a row into another's place, Undo for more than one removal, and the search's matching. */
class PlacesListTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun aHeldRowTakesTheNextOnesPlacePastItsMiddle() {
        val rows = listOf(100f, 100f, 100f, 100f)
        assertEquals("not yet past the next row's middle", 1 to 40f, reorderStep(1, 40f, rows, 80f))
        assertEquals("past it: one down, the rest of the way left", 2 to -40f, reorderStep(1, 60f, rows, 80f))
        assertEquals("two rows at once", 3 to 10f, reorderStep(1, 210f, rows, 80f))
        assertEquals("up", 0 to 40f, reorderStep(1, -60f, rows, 80f))
        assertEquals("never past the ends", 3 to 400f, reorderStep(3, 400f, rows, 80f))
        assertEquals(0 to -300f, reorderStep(0, -300f, rows, 80f))
        // rows of different heights: it's the row being passed that counts
        assertEquals(1 to 20f, reorderStep(1, 20f, listOf(100f, 40f, 300f), 80f))
        assertEquals(2 to -149f, reorderStep(1, 151f, listOf(100f, 40f, 300f), 80f))
    }

    @Test fun rowsNeverLaidOutCountAsTallAsTheOthers() {
        // (a long list: the rows below the screen never measured; counted as 0 tall, a small drag sent the place to the end)
        val rows = listOf(100f, 100f, null, null, null)
        assertEquals(1 to 10f, reorderStep(1, 10f, rows, 80f))
        assertEquals(2 to -40f, reorderStep(1, 60f, rows, 80f))
        assertEquals("as tall as the tallest known", 3 to -40f, reorderStep(1, 160f, rows, 80f))
        // none known yet: the guess
        assertEquals(0 to 30f, reorderStep(0, 30f, listOf(null, null), 80f))
        assertEquals(1 to -30f, reorderStep(0, 50f, listOf(null, null), 80f))
    }

    @Test fun aNoticeWaitsForALiveUndo() {
        try {
            val undo = Undo("Removed Paris", action = "Undo", ok = false)
            Notices.current = undo
            Notices.show("Refreshed 2 places")
            assertSame("a notice never takes an Undo's place", undo, Notices.current)
            Notices.current = null // (the Undo's time is up, or it was tapped)
            assertEquals("Refreshed 2 places", Notices.current?.message)
            Notices.show("Moved Rome to the top")
            assertEquals("a plain notice still replaces a plain one", "Moved Rome to the top", Notices.current?.message)
            Notices.current = null
            assertNull(Notices.current)
        } finally { Notices.current = null; Notices.current = null }
    }

    @Test fun anotherActionWaitsForALiveUndoToo() {
        try {
            val undo = Undo("Removed Paris", action = "Undo", ok = false)
            Notices.current = undo
            val retry = Undo("Couldn't reach Open-Meteo", action = "Try Again", ok = false)
            Notices.current = retry
            assertSame("a Try Again never takes a removal's Undo away", undo, Notices.current)
            Notices.show("Refreshed"); Notices.show("Refreshed")
            Notices.current = null
            assertSame(retry, Notices.current)
            Notices.current = null
            assertEquals("Refreshed", Notices.current?.message)
            Notices.current = null
            assertNull("the same notice waiting twice is said once", Notices.current)
            // the removals' own Undo, grown to cover one more, takes the place of what's up at once
            Notices.current = undo
            val both = Undo("Removed 2 places", action = "Undo", ok = false)
            Notices.swap(both)
            assertSame(both, Notices.current)
            Notices.current = null
            assertNull(Notices.current)
        } finally { repeat(4) { Notices.current = null } }
    }

    @Test fun placesRemovedTogetherComeBackWhereTheyWere() {
        // (as WeatherViewModel.remove keeps them: each at the place it had when it went, put back last first)
        val a = Place("om:1", "A", lat = 1.0, lon = 1.0); val b = Place("om:2", "B", lat = 2.0, lon = 2.0)
        val c = Place("om:3", "C", lat = 3.0, lon = 3.0); val here = Place("here", "Here", lat = 0.0, lon = 0.0, here = true)
        val s = PlaceStore(JsonStore(temp.newFolder())).apply { add(here); add(a); add(b); add(c) }
        val gone = listOf(c, a).map { it to s.remove(it.id) }
        assertEquals(listOf("here", "om:2"), s.places.map { it.id })
        gone.asReversed().forEach { (p, at) -> s.put(p, at) }
        assertEquals(listOf("here", "om:1", "om:2", "om:3"), s.places.map { it.id })
        // a saved place dragged to the top of Your Places lands under My Location
        s.move(3, 1)
        assertEquals(listOf("here", "om:3", "om:1", "om:2"), s.places.map { it.id })
    }

    @Test fun searchingYourPlacesIgnoresAccentsAndCase() {
        assertTrue(matchesSearch("zurich", "Zürich", ""))
        assertTrue(matchesSearch("Sao Paulo", "São Paulo", "Brazil"))
        assertTrue(matchesSearch("québec", "Quebec City", ""))
        assertTrue("by region", matchesSearch("ile-de", "Paris", "Île-de-France"))
        assertFalse(matchesSearch("zurich", "Geneva", "Switzerland"))
        assertFalse("nothing typed matches nothing", matchesSearch("", "Zürich", ""))
    }
}
