package com.jlees.miweather

import androidx.compose.ui.graphics.Color
import com.jlees.miweather.radar.*
import com.jlees.miweather.radar.smooth.*
import com.jlees.miweather.weather.tempArgb
import org.junit.Assert.*
import com.jlees.miweather.weather.Current
import com.jlees.miweather.weather.Forecast
import com.jlees.miweather.weather.Hour
import org.junit.Test
import kotlin.math.roundToInt

/**
 * The radar: its areas and grids, the sources' frames and timelines, GFS, Smooth's fields, the map, its caches, and the
 * rules the radar page and Rain Arrival go by.
 */
class RadarTest {
    @Test fun theSameFrameIsKeptByOneKeyWhicheverCacheItCameFrom() {
        val t = 1_700_000_000L
        val young = com.jlees.miweather.weather.Iem.n0q(t, 7, 30, 50, now = t + 5 * 60); val old = com.jlees.miweather.weather.Iem.n0q(t, 7, 30, 50, now = t + 60 * 60)
        assertNotEquals(young, old) // (asked of IEM's short cache, then its long one)
        assertEquals(com.jlees.miweather.radar.tileKey(young), com.jlees.miweather.radar.tileKey(old))
    }

    @Test fun warningsShowByKindAndNearYou() {
        // a tornado warning around Wichita, a flood warning around Dallas (rings as lon, lat pairs)
        fun box(lon: Double, lat: Double) = doubleArrayOf(lon - 0.2, lat - 0.2, lon + 0.2, lat - 0.2, lon + 0.2, lat + 0.2, lon - 0.2, lat + 0.2)
        fun w(event: String, lon: Double, lat: Double) = com.jlees.miweather.weather.MapWarning(event, event, "", "", "", "", null, listOf(box(lon, lat)))
        val all = listOf(w("Tornado Warning", -97.3, 37.7), w("Flood Warning", -96.8, 32.8))
        assertEquals(2, shownWarnings(all, emptySet(), null).size)
        assertEquals(listOf("Flood Warning"), shownWarnings(all, setOf("Tornado Warning"), null).map { it.event })
        // near Wichita (about 40 km off): only its own; near nowhere either: none
        assertEquals(listOf("Tornado Warning"), shownWarnings(all, emptySet(), 37.9 to -96.9).map { it.event })
        assertEquals(emptyList<String>(), shownWarnings(all, emptySet(), 40.0 to -90.0).map { it.event })
    }

    @Test fun theForecastLayersHaveATimelineOfTheirOwnWhenTheRadarsCantBeHad() {
        val now = 1_800_000_123L
        val (times, at) = forecastTimeline(now)
        assertEquals(19, times.size); assertEquals(now / 600 * 600, times[at])
        assertEquals(2 * 3600L, times[at] - times.first()); assertEquals(3600L, times.last() - times[at])
    }

    @Test fun theMapWrapsRoundAtTheDateLine() {
        assertEquals(listOf(-1, 0), worldCopies(-0.1, 0.2)) // over the line to the west: the world to the left too
        assertEquals(listOf(0), worldCopies(0.3, 0.6))
        assertEquals(listOf(0, 1), worldCopies(0.9, 1.1))
    }

    @Test fun aCacheFolderIsCappedAsThePhoneCountsIt() {
        // 20 small files: 2 KB by their lengths, 80 KB on the phone (a 4 KB block each, as Settings › Radar › Storage counts)
        val dir = kotlin.io.path.createTempDirectory("trim").toFile()
        try {
            repeat(20) { i -> java.io.File(dir, "t$i").apply { writeBytes(ByteArray(100)); setLastModified(1_000_000L + i * 1000) } }
            trimFolder(dir, cap = 40 * 1024L, to = 20 * 1024L)
            val left = dir.listFiles()!!.map { it.name }.toSet()
            assertEquals(5, left.size)
            assertEquals((15 until 20).map { "t$it" }.toSet(), left) // the longest unused gone first
            // under the cap: nothing touched
            trimFolder(dir, cap = 40 * 1024L, to = 20 * 1024L); assertEquals(5, dir.listFiles()!!.size)
        } finally { dir.deleteRecursively() }
    }

    @Test fun theRainsHeadingIsFromFramesThatWereRead() {
        // frames 0 … 4 to now, 1 and 2 standing in (not read): only the moves between two read frames count
        assertEquals(listOf(3), movesRead(booleanArrayOf(false, true, true, false, false), 4))
        assertEquals(listOf(0, 1, 2, 3), movesRead(BooleanArray(5), 4))
        assertEquals(emptyList<Int>(), movesRead(booleanArrayOf(false, true, false), 2))
    }
    @Test fun aGridCoversMoreThanTheViewAndIsFetchedAgainOnlyWhenLeft() {
        val view = viewArea(0.3, 0.4, 6f, 1080f, 2200f, 512f)
        val g = gridArea(view)
        assertTrue(g.contains(view))
        assertFalse(needsGrid(g, view))
        assertTrue("never fetched", needsGrid(null, view))
        // a little panning stays inside the extra sixth; well past it, a new grid
        val w = view.right - view.left
        assertFalse(needsGrid(g, view.copy(left = view.left + w * 0.15, right = view.right + w * 0.15)))
        assertTrue(needsGrid(g, view.copy(left = view.left + w * 0.7, right = view.right + w * 0.7)))
        // on a lattice: a view nudged a little gives the very same area (what was made for it is found again)
        val nudged = viewArea(0.3 + w * 1e-6, 0.4 - w * 1e-6, 6.05f, 1080f, 2200f, 512f)
        assertEquals(g, gridArea(nudged))
        // (before, each view gave an area of its own: the same place a moment later was never found again)
        // and never much bigger than it was (a view and a half): the detail stays
        assertTrue((g.right - g.left) / w < 1.85)
        assertTrue("zoomed well out", needsGrid(g, view.copy(zoom = 4.4f)))
        assertFalse("zoomed a little", needsGrid(g, view.copy(zoom = 6.6f)))
    }

    @Test fun gridPointsRunFromTheNorthWest() {
        val a = Area(0.25, 0.25, 0.75, 0.75, 3f)
        val (lats, lons) = gridPoints(a, 3, 3)
        assertEquals(9, lats.size)
        assertEquals(-90.0, lons[0], 1e-9); assertEquals(90.0, lons[2], 1e-9)
        assertTrue("north first", lats[0] > lats[6])
        assertEquals(0.0, lats[4], 1e-9) // the middle of the world at the equator
    }

    @Test fun rampsBlendBetweenTheirStops() {
        val r = Ramp(floatArrayOf(0f, 0.5f, 1f), intArrayOf(0x000000, 0xFF0000, 0xFFFFFF))
        assertEquals(0xFF000000.toInt(), r.at(-1f)) // below the first: the first
        assertEquals(0xFF800000.toInt(), r.at(0.25f))
        assertEquals(0xFFFFFFFF.toInt(), r.at(2f))
        // stops that meet (RainViewer's snow scale tops out early): the first of them, never a division by nothing
        val tops = Ramp(floatArrayOf(0f, 0.5f, 1f, 1f), intArrayOf(0, 0x123456, 0xABCDEF, 0xFFFFFF))
        assertEquals(0xFFABCDEF.toInt(), tops.at(1f)); assertEquals(0xFFFFFFFF.toInt(), tops.at(1.5f))
        // the key's ends: the coldest and hottest, at the ramp's ends
        assertEquals(0f, tempOnRamp(TEMP_LOW), 1e-6f); assertEquals(1f, tempOnRamp(TEMP_HIGH), 1e-6f)
        // Classic keeps the temperatures the cards use
        val classic = paletteOf(com.jlees.miweather.data.RadarColors.CLASSIC, androidx.compose.material3.darkColorScheme())
        assertEquals(tempArgb(0.0).toInt(), classic.temp.at(tempOnRamp(0.0)))
    }

    @Test fun colourScales() {
        assertEquals(0xFF5C6BC0, tempArgb(-30.0)) // colder than the scale: its coldest
        assertEquals(0xFFE53935, tempArgb(45.0))
        assertEquals(0xFF42A5F5, tempArgb(0.0))
    }

    @Test fun theWindsStreaksMoveWithTheWind() {
        // a wind blowing east everywhere (36 km/h east, none south): every streak moves right and not up or down
        val n = 3 * 3
        val grid = com.jlees.miweather.weather.Grid(3, 3, List(n) { 0.0 }, List(n) { 0.0 }, listOf(0L),
            List(n) { listOf(0.0) }, List(n) { listOf(36.0) }, List(n) { listOf(0.0) })
        val area = Area(0.4, 0.4, 0.6, 0.6, 5f)
        val flow = WindFlow(count = 50, rnd = java.util.Random(1)) // (seeded: the same streaks every run)
        flow.windFor(GridHere(grid, area), momentOf(grid, 0, 0, 0f))
        val view = Area(0.45, 0.45, 0.55, 0.55, 5f)
        flow.step(0f, view, 1e5) // seeds them over the view
        val before = (0 until 50).map { flow.position(it) }
        flow.step(0.016f, view, 1e5)
        // (a streak whose life ran out is born again somewhere else: those leave its row, and are left out)
        val stayed = (0 until 50).map { flow.position(it) }.zip(before).filter { (a, b) -> kotlin.math.abs(a.second - b.second) < 1e-12 }
        assertTrue("most streaks carried on", stayed.size > 40)
        assertTrue("east, every one", stayed.all { (a, b) -> a.first > b.first })
    }

    @Test fun aStreakGoingOffScreenTakesItsTailWithIt() {
        // the same wind east; a streak crossing the view's right edge carries on (its tail still following it out),
        // rather than being born again somewhere else the moment its head leaves
        val n = 3 * 3
        val grid = com.jlees.miweather.weather.Grid(3, 3, List(n) { 0.0 }, List(n) { 0.0 }, listOf(0L),
            List(n) { listOf(0.0) }, List(n) { listOf(36.0) }, List(n) { listOf(0.0) })
        val flow = WindFlow(count = 40, rnd = java.util.Random(2))
        flow.windFor(GridHere(grid, Area(0.4, 0.4, 0.6, 0.6, 5f)), momentOf(grid, 0, 0, 0f))
        val view = Area(0.45, 0.45, 0.55, 0.55, 5f)
        flow.step(0f, view, 1e3)
        var crossed = 0; var carried = 0
        repeat(240) {
            val before = (0 until 40).map { flow.position(it) }
            flow.step(1f / 60, view, 1e3)
            val after = (0 until 40).map { flow.position(it) }
            val out = (0 until 40).filter { before[it].first <= view.right && after[it].first > view.right }
            flow.step(1f / 60, view, 1e3)
            crossed += out.size; carried += out.count { flow.position(it).first > after[it].first }
        }
        assertTrue("some crossed: $crossed", crossed > 5)
        assertTrue("they carried on: $carried of $crossed", carried >= crossed * 0.8)
    }

    @Test fun aMomentBetweenHoursIsMixedFromBoth() {
        // 10° then 20°; a wind blowing south a little west, then a little east (from 350°, then from 10°): halfway it's
        // 15°, and blowing straight south (from the north)
        val grid = com.jlees.miweather.weather.Grid(1, 1, listOf(0.0), listOf(0.0), listOf(0L, 1L),
            listOf(listOf(10.0, 20.0)), listOf(listOf(3.47, -3.47)), listOf(listOf(19.7, 19.7)))
        val m = momentOf(grid, 0, 1, 0.5f)
        assertEquals(15f, m.temp[0], 1e-4f)
        assertEquals(0f, m.u[0], 1e-3f); assertTrue("blowing south (down the screen)", m.v[0] > 19f)
        // a missing hour takes the other's, not 0°
        val gap = com.jlees.miweather.weather.Grid(1, 1, listOf(0.0), listOf(0.0), listOf(0L, 1L),
            listOf(listOf(null, 20.0)), listOf(listOf(0.0, 0.0)), listOf(listOf(20.0, 20.0)))
        assertEquals(20f, momentOf(gap, 0, 1, 0.25f).temp[0], 0f)
    }

    @Test fun theRainsMotionIsFound() {
        // a soft shower in a 40 × 40 field, and the same shower 3 cells right and 2 down: every block that has rain finds that move
        val cols = 40; val rows = 40
        fun shower(cx: Int, cy: Int) = FloatArray(cols * rows) { i -> val x = i % cols - cx; val y = i / cols - cy; kotlin.math.exp(-(x * x + y * y) / 30.0).toFloat() }
        val (mx, my) = motion(shower(18, 18), shower(21, 20), cols, rows, block = 4, reach = 4)
        val mid = (18 / 4) * (cols / 4) + 18 / 4
        assertEquals(3f, mx[mid], 0.6f); assertEquals(2f, my[mid], 0.6f)
        // a block with no rain takes the storm's move (the median), not nothing
        assertEquals(mx[mid], mx[0], 1.2f)
    }

    @Test fun aMovedShowerMorphsRatherThanFades() {
        // a shower 10 cells to the right a frame later, and the motion found for it
        val cols = 40; val rows = 20
        fun shower(cx: Float) = ByteArray(cols * rows) { i -> val x = i % cols - cx; val y = i / cols - 10f; (255 * kotlin.math.exp(-(x * x + y * y) / 8f)).roundToInt().toByte() }
        val a = shower(10f); val b = shower(20f)
        val mx = FloatArray(8) { 10f }; val my = FloatArray(8)
        val out = FloatArray(cols * rows)
        fun at(t: Float) { out.fill(-1f); morph(a, b, cols, rows, mx, my, 4, 2, t) { k, v -> out[k] = v } }
        at(0.5f)
        // halfway: one shower, halfway along, as strong as it was; not two faint ones where it was and where it's going
        assertEquals(255f, out[10 * cols + 15], 3f)
        assertEquals(0f, out[10 * cols + 10], 13f); assertEquals(0f, out[10 * cols + 20], 13f)
        // and at either end, the frames themselves
        at(0f); for (k in a.indices) assertEquals((a[k].toInt() and 0xFF).toFloat(), out[k], 1e-3f)
        at(1f); for (k in b.indices) assertEquals((b[k].toInt() and 0xFF).toFloat(), out[k], 1e-3f)
        // only the cells asked for (what's on screen)
        out.fill(-1f); morph(a, b, cols, rows, mx, my, 4, 2, 0.5f, 5, 2, 9, 4) { k, v -> out[k] = v }
        assertEquals(8, out.count { it >= 0f })
    }

    @Test fun aFieldIsReadWhereItsPicturesAre() {
        // zoom 3 (8 tiles across); two tiles side by side from tile (2, 3); a spot at pixel (200, 100) of the right one
        val n = 8
        val right = ByteArray(256 * 256).also { it[100 * 256 + 200] = 255.toByte() }
        val grid = listOf(ByteArray(256 * 256), right)
        // the area: exactly those two tiles, a cell per pixel
        val area = Area(2.0 / n, 3.0 / n, 4.0 / n, 4.0 / n, 3f)
        val f = fieldFrom(grid, 2, 1, 2, 3, n, area, 512, 256)
        assertEquals(255f, f[100 * 512 + 256 + 200], 1e-3f)
        assertEquals(255f, f.max(), 1e-3f)
        // half the cells (each two pixels): the spot shared between the cells around it, in the same place
        val half = fieldFrom(grid, 2, 1, 2, 3, n, area, 256, 128)
        val k = half.indices.maxBy { half[it] }
        assertEquals(50, k / 256); assertEquals(128 + 100, k % 256)
    }

    @Test fun zoomedOutNoShowerFallsBetweenCells() {
        // three pixels a cell: a one-pixel shower off every cell's centre is still read
        val n = 8
        val t = ByteArray(256 * 256).also { it[90 * 256 + 91] = 200.toByte() }
        val f = fieldFrom(listOf(t), 1, 1, 2, 3, n, Area(2.0 / n, 3.0 / n, 3.0 / n, 4.0 / n, 3f), 85, 85)
        // (halfway between its cell's average and its strongest: there, without filling the cell to the full)
        assertEquals((200f / 9 + 200f) / 2, f.max(), 1f)
        assertEquals(1, f.count { it > 0f })
    }

    @Test fun smoothDropsLoneSpecksButNotStormsOrTheirNeighbours() {
        // 1 km cells: a 40 × 40 km storm at the left, a 2 × 2 km speck 5 km off its edge, and one alone 60 km away
        val cols = 200; val rows = 100
        val f = FloatArray(cols * rows)
        fun put(x0: Int, y0: Int, w: Int) { for (y in y0 until y0 + w) for (x in x0 until x0 + w) f[y * cols + x] = 40f }
        put(10, 30, 40); put(55, 50, 2); put(150, 50, 2)
        dropSpecks(f, cols, rows, 1.0)
        assertEquals("the storm stays, edge and all", 40f, f[30 * cols + 10])
        assertEquals("the speck near it stays", 40f, f[50 * cols + 55])
        assertEquals("the lone speck goes", 0f, f[50 * cols + 150])
        // a lone shower big enough to matter (8 × 8 km) stays
        val g = FloatArray(cols * rows).also { for (y in 40 until 48) for (x in 100 until 108) it[y * cols + x] = 40f }
        dropSpecks(g, cols, rows, 1.0)
        assertEquals(64, g.count { it != 0f })
        // a storm's strip at the edge (the rest of it past the edge, unseen) stays: 1.5 km of it along the side
        val e = FloatArray(cols * rows).also { for (y in 0 until rows) for (x in 0 until 3) it[y * cols + x] = 40f }
        dropSpecks(e, cols, rows, 0.5)
        assertEquals("the edge's strip stays", 3 * rows, e.count { it != 0f })
    }

    @Test fun smoothKeepsSmallShowersAndRoundsPixelsOff() {
        // a one-pixel light shower (just past the lightest colour) stays, at its own strength, not more
        val cols = 60; val rows = 60
        val one = FloatArray(cols * rows).also { it[30 * cols + 30] = 30f }
        roundOff(one, cols, rows, 1f)
        assertEquals("the small shower shows", 30f, one.max(), 0.5f)
        // a storm keeps its size: its edge smoothed, at most a cell further out
        val storm = FloatArray(100 * 100) { i -> if (i % 100 in 30 until 70 && i / 100 in 30 until 70) 60f else 0f }
        roundOff(storm, 100, 100, 1f)
        val shows = storm.count { it >= 13f }
        assertTrue("no volume added: $shows", shows in 1500..42 * 42)
        // zoomed in, 8 cells a pixel: a 3 × 3-pixel storm comes out round, not square (its edge as far out along the
        // diagonal as straight across, near enough), in its core as at its edge
        // (read from the picture as Smooth reads it: a 3 × 3-pixel storm, 8 cells a pixel, 25 pixels across)
        val c = 200; val k = 8
        val pic = ByteArray(256 * 256) { i -> val x = i % 256; val y = i / 256; if (x in 101..103 && y in 101..103) 120.toByte() else 0 }
        val a0 = 90 / 256.0; val a1 = a0 + 25 / 256.0
        val block = fieldFrom(listOf(pic), 1, 1, 0, 0, 1, Area(a0, a0, a1, a1, 0f), c, c)
        roundOff(block, c, c, k.toFloat())
        // (its middle: pixel 102's centre, 12.5 pixels in)
        val mid = (12.5 * k).toInt()
        fun reach(level: Float, dx: Int, dy: Int): Double { var s = 0; while (block[(mid + s * dy) * c + mid + s * dx] >= level) s++; return s * kotlin.math.hypot(dx.toDouble(), dy.toDouble()) }
        for (level in listOf(40f, 90f)) {
            val ratio = reach(level, 1, 1) / reach(level, 1, 0)
            assertTrue("round at $level: $ratio", ratio < 1.15)
        }
    }

    @Test fun forecastRainReadsOnTheRadarsScale() {
        assertEquals(0f, rainStrength(0.05), 0f) // a trace: none
        // 1 mm an hour is about 23 dBZ, 10 mm about 39 (as the radar reads them), heavier more
        assertEquals((23 - 2) / 58f, rainStrength(1.0), 1e-3f)
        assertEquals((39 - 2) / 58f, rainStrength(10.0), 1e-3f)
        assertTrue(rainStrength(50.0) > rainStrength(10.0))
        assertTrue(snowStrength(1.0) > snowStrength(0.2)); assertEquals(0f, snowStrength(0.0), 0f)
    }

    @Test fun rainIsCarriedAlongItsMotion() {
        val cols = 30; val rows = 10
        val f = ByteArray(cols * rows).also { it[5 * cols + 5] = 255.toByte() }
        // 2 cells a step to the right, three steps: the spot six cells on
        val moved = advect(f, cols, rows, FloatArray(4) { 2f }, FloatArray(4), 2, 2, 3f)
        assertEquals(255f, moved[5 * cols + 11], 1e-3f); assertEquals(0f, moved[5 * cols + 5], 1e-3f)
    }

    @Test fun coverageAndTheMomentsAhead() {
        // see-through: radar; black: none
        assertArrayEquals(intArrayOf(0, 0xFF000000.toInt()), intArrayOf(0x00FFFFFF, 0xFF336699.toInt()).also { shadeOf(it) })
        val ahead = aheadOf(1000)
        assertEquals(1000 + 600L, ahead.first()); assertEquals(1000 + 3600L, ahead.last()) // an hour, every 10 minutes
        assertTrue(ahead.zipWithNext().all { (a, b) -> b > a })
        // a field read from 512-pixel tiles lands where it does from 256-pixel ones
        val n = 4
        val t = ByteArray(512 * 512).also { it[300 * 512 + 100] = 255.toByte() }
        val f = fieldFrom(listOf(t), 1, 1, 1, 1, n, Area(1.0 / n, 1.0 / n, 2.0 / n, 2.0 / n, 2f), 512, 512, size = 512)
        assertEquals(255f, f[300 * 512 + 100], 1e-3f)
    }

    @Test fun theUsRadarsTimeline() {
        val latest = 1_800_000_000L / 300 * 300 // on a 5-minute step
        val run = latest - 105 * 60 // started an hour and three quarters before
        val (past, ahead) = usTimeline(latest, run)
        // two hours of NEXRAD, every 5 minutes, ending at the newest
        assertEquals(25, past.size); assertEquals(latest, past.last()); assertEquals(latest - 7200, past.first())
        // then forecast times HRRR has (15-minute steps from the run), all ahead, in order, to the run's 18 hours
        assertTrue(ahead.all { (t, m) -> m != null && (t - run) == m * 60L && m % 15 == 0 && t > latest })
        assertTrue(ahead.zipWithNext().all { (a, b) -> b.first > a.first })
        assertEquals(1080, ahead.last().second); assertEquals(latest + 15 * 60, ahead.first().first)
        // without a run, the next hour carried on only
        assertEquals(aheadOf(latest), usTimeline(latest, null).second.map { it.first })
        assertTrue(inUs(-95.0, 39.0)); assertFalse(inUs(-0.1, 51.5)); assertFalse("Honolulu", inUs(-157.9, 21.3))
        // the smooth timeline with NOAA: NEXRAD's every 10 minutes (half the pictures of its 5), ending at the newest, then HRRR's
        val (us, usNow) = smoothTimeline((0 until 13).map { 1000L + it * 600 }, latest to run)
        assertEquals(12, usNow); assertEquals(latest, us[usNow]); assertEquals(latest - 7200, us.first())
        assertTrue(us.take(usNow + 1).zipWithNext().all { (a, b) -> b - a == 600L }); assertTrue(us.zipWithNext().all { (a, b) -> b > a })
        // and the frames Smooth reads are just those: 13 radar frames, not 25
        val plan = usFrames(latest, run, level = 6)!!
        assertEquals(13, plan.now + 1); assertEquals(us.take(13), plan.frames.take(13).map { it.time })
    }

    @Test fun originalWithNoaaShowsItsOwnPictures() {
        val rv = (0 until 13).map { i -> RainFrame(1000L + i * 600) { z, x, y, s -> "rv/$i/$s/$z/$x/$y" } }
        val latest = 1_800_000_000L / 300 * 300; val run = latest - 105 * 60
        val (us, usNow) = originalFrames(rv, latest to run, snow = false)
        // the same NEXRAD times as Smooth's: one timeline in both styles
        assertEquals(13, usNow + 1); assertTrue(us[0].url(6, 10, 25).contains("USCOMP-N0Q"))
        assertEquals(smoothTimeline(emptyList(), latest to run).first.take(13), us.take(13).map { it.time })
        assertTrue("HRRR's own pictures ahead, rain and snow together", us.last().url(5, 8, 12).let { it.contains("REFP") && it.endsWith("#refp") })
        assertEquals("NEXRAD's 256-pixel tiles at the map's own zoom", 6, us[0].z(6))
        assertTrue("nothing of RainViewer's with NOAA", us.none { f -> f.url(5, 8, 12).startsWith("rv/") })
        // NEXRAD: index i is i / 2 - 32 dBZ (index 160, orange, is 48); HRRR: rain step 13 about 31.5, snow step 4 about 9
        assertEquals(48f, n0qDbz(0xFFFF8F00.toInt())!!, 0f); assertNull(n0qDbz(0))
        assertEquals(0 to 31.5f, refpReading(0xFF117B38.toInt())); assertEquals(1 to 9f, refpReading(0xFF66B3CC.toInt()))
        val snow19 = 0xFF000000.toInt() or 0x0080AA // (snow step 8, about 19 dBZ)
        assertEquals(0.toByte(), refpStrengths(intArrayOf(snow19), snow = false)[0])
        assertTrue((refpStrengths(intArrayOf(snow19), snow = true)[0].toInt() and 0xFF) > 0)
        // one precipitation layer (snow null): rain and snow alike, each on its own scale
        val both = refpStrengths(intArrayOf(0xFF117B38.toInt(), snow19), snow = null)
        assertTrue(both.all { (it.toInt() and 0xFF) > 0 })
    }

    @Test fun noaasFaintReturnsAreClearSky() {
        // a dry day's clouds and clutter (under 15 dBZ) aren't rain, in Smooth's strengths, Original's pictures and the
        // forecast alike: they made spots all over a dry Ohio (the user's report, 2026-12-09)
        val px = intArrayOf(0xFF000000.toInt() or 0xD2D4B4, 0xFF000000.toInt() or 0x4361A2, 0xFF000000.toInt() or 0x4BD690) // (-10, 10, 20 dBZ)
        val s = n0qStrengths(px)
        assertEquals(0.toByte(), s[0]); assertEquals(0.toByte(), s[1]); assertTrue((s[2].toInt() and 0xFF) > 0)
        dropUnderFloor(px, refp = false)
        assertEquals(0, px[0]); assertEquals(0, px[1]); assertTrue(px[2] != 0)
        // HRRR: a 9 dBZ snow step is taken out too, a 31.5 dBZ rain step kept
        assertEquals(0.toByte(), refpStrengths(intArrayOf(0xFF66B3CC.toInt()), snow = null)[0])
        val f = intArrayOf(0xFF66B3CC.toInt(), 0xFF117B38.toInt()); dropUnderFloor(f, refp = true)
        assertEquals(0, f[0]); assertTrue(f[1] != 0)
    }

    @Test fun smoothsTimelineIsKnownBeforeAnythingsRead() {
        val rv = (0 until 13).map { 1000L + it * 600 }
        // RainViewer's two hours, then the hour carried on, every 10 minutes
        val (line, now) = smoothTimeline(rv)
        assertEquals(19, line.size); assertEquals(12, now); assertEquals(rv.last() + 3600, line.last())
        assertEquals(emptyList<Long>() to -1, smoothTimeline(emptyList()))
        // a moment on it, then found among a set's frames by its time; past what's loaded, none
        assertEquals(1300L, momentAt(rv, 0.5f))
        assertEquals(Triple(0, 1, 0.5f), framesAround(rv, 1300))
        assertEquals(Triple(12, 12, 0f), framesAround(rv, rv.last()))
        assertNull(framesAround(rv, rv.last() + 1)); assertNull(framesAround(rv, 999))
    }

    @Test fun keptTilesAndWindowsComeBackAsTheyWere() {
        // a tile of mostly clear sky compresses to a sliver, and comes back exactly
        val t = ByteArray(256 * 256).also { for (k in 30000 until 30400) it[k] = (k % 200).toByte() }
        val small = deflate(t)
        assertTrue("a few KB at most", small.size < 4096)
        assertArrayEquals(t, inflate(small))
        // a frame is known by what it's made of: other pictures are another frame, though its time is the same
        val run1 = FrameSpec(5000, TileLayer(5, 256, "rv-rain", { z, x, y -> "rv-a/$z/$x/$y" }) { it.map { 0.toByte() }.toByteArray() })
        val run2 = FrameSpec(5000, TileLayer(5, 256, "rv-rain", { z, x, y -> "rv-b/$z/$x/$y" }) { it.map { 0.toByte() }.toByteArray() })
        assertNotEquals(run1.key, run2.key)
        assertEquals(run1.key, FrameSpec(5000, run1.layer).key)
        // and the hour carried on isn't reused (it follows the newest radar)
        assertNotEquals(FrameSpec(6000, null, carried = 1f).key, FrameSpec(6000, null).key)
    }

    @Test fun keptFilesAreWrittenWholeOrNotAtAll() {
        val dir = java.nio.file.Files.createTempDirectory("tiles").toFile()
        try {
            val f = java.io.File(dir, "tile")
            writeWhole(f, byteArrayOf(1, 2, 3))
            assertArrayEquals(byteArrayOf(1, 2, 3), f.readBytes())
            writeWhole(f, byteArrayOf(9)) // written again: replaced whole
            assertArrayEquals(byteArrayOf(9), f.readBytes())
            assertFalse("nothing half-written left beside it", java.io.File(dir, "tile.part").exists())
            // the rename failing (a folder in the way): it says so, and leaves nothing half-written behind
            val blocked = java.io.File(dir, "blocked").apply { mkdirs(); java.io.File(this, "x").writeText("x") }
            assertThrows(java.io.IOException::class.java) { writeWhole(blocked, byteArrayOf(1)) }
            assertFalse(java.io.File(dir, "blocked.part").exists())
        } finally { dir.deleteRecursively() }
    }

    @Test fun theScrubberCatchesAtNow() {
        // 45 frames, now the 25th (20 ahead): through the past the finger has it right up to now, never jumping on early
        assertEquals(23.9f, snapToNow(23.9f, 24, 45), 0f); assertEquals(22.7f, snapToNow(22.7f, 24, 45), 0f)
        // then held at now for 8% of what's ahead (1.6 frames) as the finger goes on; past that the finger has it
        assertEquals(24f, snapToNow(24f, 24, 45), 0f); assertEquals(24f, snapToNow(25.5f, 24, 45), 0f)
        assertEquals(25.7f, snapToNow(25.7f, 24, 45), 0f); assertEquals(30f, snapToNow(30f, 24, 45), 0f)
        // a short timeline: half a frame ahead
        assertEquals(3f, snapToNow(3.4f, 3, 8), 0f); assertEquals(3.6f, snapToNow(3.6f, 3, 8), 0f); assertEquals(2.8f, snapToNow(2.8f, 3, 8), 0f)
        // now at the end (nothing ahead): nothing to catch on
        assertEquals(11.8f, snapToNow(11.8f, 12, 13), 0f)
    }

    @Test fun theHourAheadFollowsWhereTheRainsBeenHeading() {
        // a steady move east: that's the heading
        val steady = List(12) { floatArrayOf(2f) to floatArrayOf(0f) }
        assertEquals(2f, heading(steady)!!.first[0], 1e-4f)
        // turning north in the last half hour: the heading leans north, more than an even average would
        val turning = List(9) { floatArrayOf(2f) to floatArrayOf(0f) } + List(3) { floatArrayOf(0f) to floatArrayOf(2f) }
        val (hx, hy) = heading(turning)!!
        assertTrue(hy[0] > 1f); assertTrue(hy[0] > 2f * 3 / 12); assertTrue(hx[0] > 0f)
        assertNull(heading(emptyList()))
        // the place's forecast growing the rain makes it stronger by the hour's end, fading makes it weaker, within
        // bounds; where the radar has none, none is added
        fun trended(now: Float, then: Float, lead: Float = 1f) = floatArrayOf(100f, 0f).also { trend(it, now, then, lead) }
        assertEquals(150f, trended(40f, 120f)[0], 1e-3f) // (120 + 24) / (40 + 24) = 2.25, held at half again
        assertEquals(60f, trended(40f, 0f)[0], 1e-3f) // 24 / 64 = 0.375, held at 0.6
        assertEquals(0f, trended(40f, 120f)[1], 0f)
        assertEquals(100f, trended(50f, 50f)[0], 1e-3f) // the forecast unchanged: the radar as it is
        assertEquals(125f, trended(40f, 120f, lead = 0.5f)[0], 1e-3f) // eased in: halfway through the hour, halfway there
    }

    @Test fun theHourAheadReadsThePlacesOwnForecast() {
        fun hour(t: Long, mm: Double, code: Int) = Hour(t, 10.0, 10.0, 50, mm, code, true, 0.0, 0, 0.0, 50, 5.0, 0.0, null, 1010.0, 50)
        val f = Forecast(0, 0, "UTC", Current(0, 10.0, 10.0, 50, 5.0, 61, true, 0.0, 50, 1010.0, 0.0, 0, 0.0, null, null),
            listOf(hour(0, 0.0, 3), hour(3600, 4.0, 63), hour(7200, 1.0, 73)), emptyList())
        val rain = forecastRain(f, snow = false)!!
        assertEquals(0f, rain(0)!!, 1e-3f)
        assertEquals(255 * rainStrength(4.0), rain(3600)!!, 1e-3f)
        assertEquals(255 * rainStrength(4.0) / 2, rain(1800)!!, 1e-3f) // between hours, blended
        assertEquals("snow's hours aren't rain", 255 * rainStrength(4.0) / 2, rain(5400)!!, 1e-3f)
        assertEquals(255 * snowStrength(1.0) / 2, forecastRain(f, snow = true)!!(5400)!!, 1e-3f)
        // one layer of all of it (a source that can't tell them apart): rain and snow together, each on its own scale
        assertEquals(255 * (rainStrength(4.0) + snowStrength(1.0)) / 2, forecastRain(f, snow = null)!!(5400)!!, 1e-3f)
        assertNull("past its hours: nothing", rain(9000)); assertNull(forecastRain(null, false))
    }

    @Test fun originalShowsRainViewersOwnPictures() {
        val rv = (0 until 13).map { i -> RainFrame(1000L + i * 600) { z, x, y, s -> "rv/$i/$s/$z/$x/$y" } }
        // RainViewer's two hours, nothing ahead, only the rain (or the snow) kept
        val (rain, now) = originalFrames(rv, null, snow = false)
        assertEquals(13, rain.size); assertEquals(12, now); assertTrue(rain[0].url(5, 1, 2).endsWith("#rain"))
        assertTrue(originalFrames(rv, null, snow = true).first[0].url(5, 1, 2).endsWith("#snow"))
    }

    @Test fun motionIsFoundBetweenCellsAndFromAGuess() {
        val cols = 48; val rows = 48
        fun shower(cx: Float, cy: Float) = FloatArray(cols * rows) { i -> val x = i % cols - cx; val y = i / cols - cy; kotlin.math.exp(-(x * x + y * y) / 30f) }
        // half a cell: found as a half, not rounded to 0 or 1
        val (mx, _) = motion(shower(20f, 20f), shower(22.5f, 20f), cols, rows, block = 4, reach = 4)
        val mid = (20 / 4) * (cols / 4) + 20 / 4
        assertEquals(2.5f, mx[mid], 0.35f)
        // a long move, past the search's reach, found around a coarser look's guess
        val guess = FloatArray((cols / 4) * (rows / 4)) { 9f }
        val (gx, _) = motion(shower(16f, 20f), shower(25f, 20f), cols, rows, block = 4, reach = 2, guessX = guess, guessY = FloatArray(guess.size))
        assertEquals(9f, gx[(20 / 4) * (cols / 4) + 16 / 4], 0.5f)
    }

    @Test fun rainAndSnowAreToldApart() {
        // RainViewer's colours (Universal Blue, snow apart): 20 dBZ of rain, 20 of snow, a faint 0 dBZ drizzle, clear
        val rain20 = 0xFF00A3E0.toInt(); val snow20 = 0xFF7FBFFF.toInt(); val drizzle = 0x49827B69
        assertEquals(30, readPixel(rain20))
        assertEquals(30 or SNOWY, readPixel(snow20))
        assertEquals(10, readPixel(drizzle))
        assertEquals(-1, readPixel(0))
        // a faint colour as Android hands it back (premultiplied, then not): close enough still reads the same
        assertEquals(10, readPixel(0x49847A6B))
        assertTrue(strength(30) > strength(10)); assertEquals(0f, strength(-1), 0f)
        // Original keeps only the layer's own
        val px = intArrayOf(rain20, snow20, 0)
        keepOnly(px, snow = false); assertArrayEquals(intArrayOf(rain20, 0, 0), px)
        assertEquals("a#snow", only("a", snow = true))
        // a picture read into how strong its rain is (snow and clear: none), or its snow
        assertArrayEquals(byteArrayOf((strength(30) * 255).roundToInt().toByte(), 0, 0), strengths(intArrayOf(rain20, snow20, 0), snow = false))
        assertEquals(0.toByte(), strengths(intArrayOf(rain20), snow = true)[0])
        // the remembering reader reads the same, even with more colours than it keeps
        val reader = PixelReader(); val rnd = java.util.Random(1)
        repeat(5000) { val c = rnd.nextInt(); assertEquals(readPixel(c), reader.read(c)) }
    }

    @Test fun blobsAreSoftAndColoured() {
        val ramp = Ramp(floatArrayOf(0.05f, 1f), intArrayOf(0x00FF00, 0xFF0000))
        assertEquals(0, blobArgb(0.02f, ramp)) // a trace: clear
        // see-through only at the very edge: a shower's body is solid, light or heavy (thinning shrinks it, not fades it)
        assertTrue((blobArgb(0.07f, ramp) ushr 24) < (blobArgb(0.2f, ramp) ushr 24))
        assertEquals(blobArgb(0.2f, ramp) ushr 24, blobArgb(0.9f, ramp) ushr 24)
        assertEquals(0xFF0000, blobArgb(1f, ramp) and 0xFFFFFF)
        assertTrue(needsBlobs(null, Area(0.0, 0.0, 1.0, 1.0, 5f)))
        assertFalse(needsBlobs(Area(0.0, 0.0, 1.0, 1.0, 5f), Area(0.2, 0.2, 0.8, 0.8, 5.5f)))
        assertTrue(needsBlobs(Area(0.0, 0.0, 1.0, 1.0, 5f), Area(0.2, 0.2, 0.8, 0.8, 6.2f)))
    }

    @Test fun noaaIsOnePrecipitationLayer() {
        // NEXRAD sees how much is falling, not whether it's rain or snow: NOAA's radar is one layer of all of it
        assertFalse(com.jlees.miweather.data.RadarSource.NOAA.snowApart); assertTrue(com.jlees.miweather.data.RadarSource.RAINVIEWER.snowApart)
        val latest = 1_800_000_000L / 300 * 300; val run = latest - 105 * 60
        val plan = usFrames(latest, run, 6)!!
        val first = plan.frames.first()
        assertTrue("NEXRAD alone, no model's guess at the kind", first.layer!!.url(6, 10, 20).contains("USCOMP-N0Q"))
        assertTrue(plan.frames.drop(plan.now + 1).mapNotNull { it.layer }.all { it.kind == "refp-all" })
    }

    @Test fun nothingIsAskedOfNoaaOutsideTheLower48() {
        fun tileAt(z: Int, lon: Double, lat: Double): Pair<Int, Int> {
            val n = 1 shl z
            return ((lon + 180) / 360 * n).toInt() to (worldY(lat) * n).toInt()
        }
        val (kx, ky) = tileAt(6, -98.0, 38.0) // Kansas
        val (px, py) = tileAt(6, 2.35, 48.85) // Paris
        assertTrue(inUsTile(6, kx, ky)); assertFalse(inUsTile(6, px, py))
        assertTrue("the whole world at zoom 0 meets it", inUsTile(0, 0, 0))
        assertTrue(meetsUs(Area(worldX(-100.0), worldY(45.0), worldX(-90.0), worldY(35.0), 6f)))
        assertFalse(meetsUs(Area(worldX(0.0), worldY(52.0), worldX(10.0), worldY(45.0), 6f)))
        // every NOAA layer and picture carries the check
        val latest = 1_800_000_000L / 300 * 300
        val plan = usFrames(latest, latest - 105 * 60, level = 6)!!
        assertTrue(plan.frames.mapNotNull { it.layer }.all { it.covers != null })
        assertTrue(originalFrames(emptyList(), latest to latest - 105 * 60, snow = false).first.all { it.covers != null })
    }

    @Test fun gfsWindBecomesTheWindMapsGrid() {
        // the world blowing east at 10 m/s, then north at 5
        fun field(v: Float) = com.jlees.miweather.weather.GribField(360, 181, 90.0, 0.0, 1.0, 1.0, FloatArray(360 * 181) { v })
        fun wind(t: Long, u: Float, v: Float) = com.jlees.miweather.weather.GfsStep(t, mapOf(com.jlees.miweather.weather.GfsField.WIND_U to field(u), com.jlees.miweather.weather.GfsField.WIND_V to field(v)))
        val winds = listOf(wind(1000, 10f, 0f), wind(1000 + 10800, 0f, 5f))
        val area = Area(worldX(-100.0), worldY(45.0), worldX(-90.0), worldY(35.0), 6f)
        val g = gfsGrid(area, winds, RadarLayer.WIND)
        assertEquals(listOf(1000L, 11800L), g.times); assertEquals(g.rows * g.cols, g.u.size)
        assertTrue("about a degree apart", g.cols in 9..13)
        assertEquals(36.0, g.u[0][0]!!, 1e-6); assertEquals(0.0, g.v[0][0]!!, 1e-6) // east, in km/h
        assertEquals(0.0, g.u[0][1]!!, 1e-6); assertEquals(-18.0, g.v[0][1]!!, 1e-6) // north: up the screen
        // and the wind map moves with it: east, then north (screen up)
        val m = momentOf(g, 0, 1, 0f)
        assertEquals(36f, m.u[0], 1e-3f); assertEquals(0f, m.v[0], 1e-3f)
        assertEquals(-18f, momentOf(g, 0, 1, 1f).v[0], 1e-3f)
    }

    @Test fun gfsLayersReadInTheirOwnUnits() {
        fun field(v: Float) = com.jlees.miweather.weather.GribField(360, 181, 90.0, 0.0, 1.0, 1.0, FloatArray(360 * 181) { v })
        fun one(f: com.jlees.miweather.weather.GfsField, v: Float) = listOf(com.jlees.miweather.weather.GfsStep(1000, mapOf(f to field(v))))
        val area = Area(worldX(-100.0), worldY(45.0), worldX(-90.0), worldY(35.0), 6f)
        // kelvin to °C, pascals to hPa
        assertEquals(20.0, gfsGrid(area, one(com.jlees.miweather.weather.GfsField.TEMP, 293.15f), RadarLayer.TEMPERATURE).temp[0][0]!!, 1e-3)
        assertEquals(1013.0, gfsGrid(area, one(com.jlees.miweather.weather.GfsField.PRESSURE, 101300f), RadarLayer.PRESSURE).value[0][0]!!, 1e-3)
        // each layer asks only for its own fields
        assertEquals(listOf(com.jlees.miweather.weather.GfsField.PRESSURE), fieldsOf(RadarLayer.PRESSURE))
        assertTrue(fieldsOf(RadarLayer.RAIN).isEmpty())
        // and a moment mixes its value between steps
        val two = com.jlees.miweather.weather.Grid(1, 1, listOf(0.0), listOf(0.0), listOf(0L, 1L), listOf(emptyList()), listOf(emptyList()), listOf(emptyList()), value = listOf(listOf(1000.0, 1010.0)))
        assertEquals(1005f, momentOf(two, 0, 1, 0.5f).value[0], 1e-3f)
    }

    @Test fun isobarsFollowThePressureAndHighsAndLowsAreFound() {
        // pressure rising west to east, 1001 to 1013 over 4 columns: lines at 1004, 1008 and 1012, straight down, each
        // three quarters of the way between its points
        val rows = 3; val cols = 4
        val v = FloatArray(rows * cols) { k -> 1001f + 4f * (k % cols) }
        val lines = isobars(v, rows, cols, 4f)
        assertEquals(setOf(0.75f, 1.75f, 2.75f), lines.flatMap { listOf(it[0], it[2]) }.toSet())
        assertEquals("each piece knows its level", setOf(1004f, 1008f, 1012f), lines.map { it[4] }.toSet())
        // coloured low red, high blue
        assertTrue(Color(PRESSURE_RAMP.at(pressureOnRamp(990.0))).red > 0.7f && Color(PRESSURE_RAMP.at(pressureOnRamp(1035.0))).blue > 0.7f)
        assertEquals("about normal: no wash", 0, pressureArgb(1013f) ushr 24)
        assertEquals(3 * (rows - 1), lines.size) // a piece a square, down each line
        // a high in the middle of a bowl of lower pressure, a low in another
        val n = 9
        val bowl = FloatArray(n * n) { k -> val r = k / n - 4; val c = k % n - 4; 1020f - (r * r + c * c) }
        assertEquals(listOf(Triple(4, 4, true)), extremes(bowl, n, n))
        assertEquals(listOf(Triple(4, 4, false)), extremes(FloatArray(n * n) { 2040f - bowl[it] }, n, n))
        // a level round the high closes on itself (crosses the bowl in every direction)
        assertTrue(isobars(bowl, n, n, 4f).size >= 8)
    }

    @Test fun originalShowsThePicturesSmoothHasRead() {
        // NOAA: for the same view, Original's frames ask for the very tiles Smooth's build reads, past and ahead, zoomed in or out
        val latest = 1_800_000_000L / 300 * 300; val run = latest - 105 * 60
        for (zi in listOf(3, 6, 8)) {
            val (orig, now) = originalFrames(emptyList(), latest to run, snow = false)
            val plan = com.jlees.miweather.radar.usFrames(latest, run, smoothLevel(zi.toFloat(), true))!!
            fun smoothUrl(i: Int) = plan.frames[i].layer?.let { l -> l.url(l.z, 1, 2) }
            fun origUrl(i: Int) = orig[i].let { it.url(it.z(zi), 1, 2).substringBefore('#') } // (the same picture; Original's marked to drop what's under the floor when it arrives)
            assertEquals("the newest radar at zoom $zi", smoothUrl(plan.now), origUrl(now))
            // the first forecast picture ahead of the carried-on hour (HRRR's alone)
            val k = plan.frames.indexOfFirst { it.carried == 0f && it.layer != null }
            val t = plan.frames[k].time
            assertEquals("the forecast at zoom $zi", smoothUrl(k), origUrl(orig.indexOfFirst { it.time == t }))
        }
    }

    @Test fun blurringOnlyWhereThereIsRainChangesNothing() {
        // the plain box blur, as it was, against the one that skips the empty map: the same, to the last digit (and with
        // values below nothing too, as the motion's sharing blurs them)
        fun plain(f: FloatArray, cols: Int, rows: Int, r: Int): FloatArray {
            val tmp = FloatArray(f.size); val out = FloatArray(f.size)
            for (y in 0 until rows) for (x in 0 until cols) { var s = 0f; var n = 0; for (d in -r..r) if (x + d in 0 until cols) { s += f[y * cols + x + d]; n++ }; tmp[y * cols + x] = s / n }
            for (x in 0 until cols) for (y in 0 until rows) { var s = 0f; var n = 0; for (d in -r..r) if (y + d in 0 until rows) { s += tmp[(y + d) * cols + x]; n++ }; out[y * cols + x] = s / n }
            return out
        }
        val rnd = java.util.Random(7)
        val cols = 41; val rows = 29
        for (signed in listOf(false, true)) for (r in listOf(1, 3, 8)) {
            val f = FloatArray(cols * rows) { if (rnd.nextInt(9) == 0) (rnd.nextFloat() * 200) * (if (signed && rnd.nextBoolean()) -1 else 1) else 0f }
            val a = plain(f, cols, rows, r); val b = blur(f, cols, rows, r)
            for (k in f.indices) assertEquals("r $r at $k", a[k], b[k], 1e-3f)
        }
        // an empty field: nothing, without a pass over it
        assertTrue(blur(FloatArray(100), 10, 10, 2).all { it == 0f })
    }

    @Test fun theOverlaysPictureServesWhileItCovers() {
        // drawn at the middle of the world, 1.6 times a 400 × 800 view, 1000 px a world unit
        val kept = OverlayKept().apply { drawn = true; cx = 0.5; cy = 0.5; zoom = 6f; w = 640; h = 1280; world = 1000.0 }
        assertTrue("where it was drawn", kept.serves(0.5, 0.5, 6f, 400f, 800f, 1000.0))
        assertTrue("panned a little", kept.serves(0.5 + 0.1, 0.5, 6f, 400f, 800f, 1000.0))
        assertFalse("panned past it", kept.serves(0.5 + 0.2, 0.5, 6f, 400f, 800f, 1000.0))
        assertFalse("zoomed in, stretched too far", kept.serves(0.5, 0.5, 6.3f, 400f, 800f, 1000.0 * 1.25))
        assertTrue("zoomed out a little, still covering", kept.serves(0.5, 0.5, 5.9f, 400f, 800f, 1000.0 * 0.95))
    }

    @Test fun aFastStormIsFollowedAtAnyZoom() {
        // zoomed in (0.3 km cells): a storm 45 cells (13.5 km) east 10 minutes later, further than a fixed search reaches
        val cols = 360; val rows = 360
        fun storm(x0: Int) = ByteArray(cols * rows) { k -> val x = k % cols; val y = k / cols; if (x in x0 until x0 + 36 && y in 150 until 186) 200.toByte() else 0 }
        val (mx, my) = motionBetween(storm(100), storm(145), cols, rows, cellKm = 0.3, stepS = 600)
        val bx = cols / 3 / 4
        val inStorm = (0 until mx.size).filter { q -> val cx = (q % bx) * 12 + 6; val cy = (q / bx) * 12 + 6; cx in 106..130 && cy in 156..180 }
        assertTrue(inStorm.isNotEmpty())
        inStorm.forEach { q -> assertEquals("east", 45f, mx[q], 4f); assertEquals("not north or south", 0f, my[q], 3f) }
    }

    @Test fun aStormsClumpsMoveTogether() {
        // a band of separate showers, all moving 18 cells east and 6 south: every shower gets about the same move
        val cols = 480; val rows = 360
        // showers as a real band has them: each its own size and strength, unevenly spaced
        val cells = listOf(80 to 100, 137 to 146, 171 to 104, 228 to 158, 262 to 118, 318 to 166)
        val sizes = listOf(16, 9, 13, 20, 11, 15); val strengths = listOf(120, 220, 160, 90, 250, 180)
        fun band(dx: Int, dy: Int) = ByteArray(cols * rows) { k ->
            val x = k % cols; val y = k / cols
            cells.indices.firstOrNull { c -> val (cx, cy) = cells[c]; (x - cx - dx) * (x - cx - dx) + (y - cy - dy) * (y - cy - dy) < sizes[c] * sizes[c] }
                ?.let { strengths[it].toByte() } ?: 0
        }
        val (mx, my) = motionBetween(band(0, 0), band(18, 6), cols, rows, cellKm = 0.5, stepS = 600)
        val bx = cols / 3 / 4
        cells.forEach { (cx, cy) -> val q = (cy / 12) * bx + cx / 12; assertEquals(18f, mx[q], 3f); assertEquals(6f, my[q], 3f) }
        // and the frames either side's motion, given as the guess, gives the same
        val again = motionBetween(band(0, 0), band(18, 6), cols, rows, cellKm = 0.5, stepS = 600, prior = mx to my)
        cells.forEach { (cx, cy) -> val q = (cy / 12) * bx + cx / 12; assertEquals(18f, again.first[q], 3f) }
    }

    @Test fun aNewTimelineKeepsTheMomentShowing() {
        val ten = (0 until 13).map { 1000L + it * 600 }; val five = (0 until 25).map { 1000L + it * 300 }
        val pos = 4.5f // between the 5th and 6th of the 10-minute frames
        val moment = momentAt(ten, pos)!!
        assertEquals(9f, positionAt(five, moment), 1e-4f) // the same moment, where the 5-minute timeline has it
        assertEquals(0f, positionAt(ten, 0)); assertEquals(12f, positionAt(ten, 99_999))
        // and the scrubber puts now in the middle whatever each side holds
        assertEquals(0.5f, scrubFraction(12f, 12, 19), 1e-6f); assertEquals(0.5f, scrubFraction(24f, 24, 40), 1e-6f)
        assertEquals(6f, scrubPosition(0.25f, 12, 19), 1e-5f); assertEquals(1f, scrubFraction(12f, 12, 13), 1e-6f) // nothing ahead: now at the end
    }

    @Test fun howMuchOfTheViewASetCovers() {
        val view = Area(0.0, 0.0, 1.0, 1.0, 5f)
        assertEquals(1.0, Area(-1.0, -1.0, 2.0, 2.0, 5f).covering(view), 1e-9)
        assertEquals(0.5, Area(0.5, -1.0, 2.0, 2.0, 5f).covering(view), 1e-9)
        assertEquals(0.0, Area(3.0, 3.0, 4.0, 4.0, 5f).covering(view), 1e-9)
    }

    @Test fun theRadarsCachesFitThePhonesHeap() {
        // a share of the heap, up to what each took before: a 48 MB phone's caches are small, a big one's as they were
        assertEquals(4_800_000, com.jlees.miweather.radar.heapShare(0.1, 32L shl 20, heap = 48_000_000))
        assertEquals(32 shl 20, com.jlees.miweather.radar.heapShare(0.1, 32L shl 20, heap = 512L shl 20))
    }

    @Test fun anOlderGfsRunIsTriedOnlyWhenTheNewestIsntOut() {
        // not published yet (404, a missing index entry): an older run; the network failing: no use trying four more
        assertTrue(com.jlees.miweather.weather.Gfs.missingRun(java.io.IOException("HTTP 404")))
        assertTrue(com.jlees.miweather.weather.Gfs.missingRun(java.io.IOException("no UGRD:10 m above ground")))
        assertFalse(com.jlees.miweather.weather.Gfs.missingRun(java.net.SocketTimeoutException("timeout")))
        assertFalse(com.jlees.miweather.weather.Gfs.missingRun(java.io.IOException("HTTP 503")))
    }
}
