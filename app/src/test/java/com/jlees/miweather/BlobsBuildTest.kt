package com.jlees.miweather

import android.graphics.Bitmap
import com.jlees.miweather.radar.Area
import com.jlees.miweather.radar.smooth.SmoothTiles
import com.jlees.miweather.radar.smooth.clearTile
import com.jlees.miweather.radar.smooth.isClearTile
import com.jlees.miweather.radar.smooth.region
import com.jlees.miweather.radar.smooth.twice
import com.jlees.miweather.radar.smooth.Blobs
import com.jlees.miweather.radar.smooth.FrameSpec
import com.jlees.miweather.radar.smooth.RainBlobs
import com.jlees.miweather.radar.smooth.TileLayer
import com.jlees.miweather.radar.smooth.enlarge
import com.jlees.miweather.radar.smooth.inner
import com.jlees.miweather.radar.smooth.spread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Smooth's engine (radar/smooth/), run whole and in its parts: what's read is shown as it comes, never waiting on every frame. */
@RunWith(RobolectricTestRunner::class)
class BlobsBuildTest {
    // the app gone to the background: the last set let go whole, kept packed, and found again (unpacked) when the radar opens
    @Test fun theLastSetIsPackedNotLostInTheBackground() = runBlocking {
        val now = System.currentTimeMillis() / 1000
        val area = Area(0.20, 0.30, 0.30, 0.40, 7f)
        val f = ByteArray(16 * 16) { (it % 7 * 30).toByte() }
        val set = RainBlobs(false, true, area, 16, 16, listOf(f, f.copyOf()), 1, 1, listOf(FloatArray(1), FloatArray(1)), listOf(FloatArray(1), FloatArray(1)),
            listOf(now - 600, now), 1, listOf(true, true))
        Blobs.forget(); Blobs.keep(set)
        Blobs.packLast()?.join()
        assertEquals(null, Blobs.last)
        val back = Blobs.find(Area(0.22, 0.32, 0.28, 0.38, 7f), snow = false)
        assertTrue(back != null && back.fields[0].contentEquals(f))
        Blobs.forget()
    }

    // a build finishing while the app's in the background: packed away, never held whole
    @Test fun aSetBuiltInTheBackgroundIsPackedNotHeld() = runBlocking {
        val now = System.currentTimeMillis() / 1000
        val area = Area(0.20, 0.30, 0.30, 0.40, 7f)
        val f = ByteArray(16 * 16) { (it % 5 * 40).toByte() }
        val set = RainBlobs(false, true, area, 16, 16, listOf(f, f.copyOf()), 1, 1, listOf(FloatArray(1), FloatArray(1)), listOf(FloatArray(1), FloatArray(1)),
            listOf(now - 600, now), 1, listOf(true, true))
        Blobs.forget()
        try {
            Blobs.background = true
            Blobs.keep(set)
            assertEquals(null, Blobs.last)
            // (packed off to one side: found once it's done)
            var back: RainBlobs? = null
            for (i in 0 until 50) { back = Blobs.find(area, snow = false); if (back != null) break; kotlinx.coroutines.delay(20) }
            assertTrue(back != null && back.fields[0].contentEquals(f))
        } finally { Blobs.background = false; Blobs.forget() }
    }

    // a set begun before the kept ones were forgotten (the radar's source switched while it built) keeps nothing
    @Test fun aBuildBegunBeforeForgettingKeepsNothing() {
        val now = System.currentTimeMillis() / 1000
        val area = Area(0.20, 0.30, 0.30, 0.40, 7f)
        val f = ByteArray(16 * 16) { (it % 3 * 50).toByte() }
        val set = RainBlobs(false, true, area, 16, 16, listOf(f, f.copyOf()), 1, 1, listOf(FloatArray(1), FloatArray(1)), listOf(FloatArray(1), FloatArray(1)),
            listOf(now - 600, now), 1, listOf(true, true))
        val began = Blobs.generation
        Blobs.forget()
        Blobs.keep(set, began)
        assertEquals(null, Blobs.last)
        Blobs.forget()
    }

    // the home page's quick look over a set kept for here that's behind: brought up to the newest frame (it waited ~20 s
    // doing nothing, so the card and Rain Arrival stayed on the old radar for up to two hours)
    @Test fun aKeptSetBehindTheRadarIsBroughtUpToDate() = runBlocking {
        Blobs.forget()
        try { keptSetBroughtUpToDate() } finally { Blobs.forget() }
    }

    private suspend fun keptSetBroughtUpToDate() {
        val newest = System.currentTimeMillis() / 1000 / 600 * 600
        fun frames(last: Long) = (11 downTo 0).map { k -> com.jlees.miweather.radar.RainFrame(last - k * 600) { z, x, y, size -> "test://rv/${last - k * 600}/$z/$x/$y/$size" } }
        // (clear pictures of the size asked: what's read doesn't matter here, only which frames)
        val fetch: suspend (String) -> Bitmap? = { url -> url.substringAfterLast('/').toInt().let { n -> Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888) } }
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val tiles = com.jlees.miweather.radar.TileStore.of(ctx)
        val view = com.jlees.miweather.radar.viewArea(0.25, 0.35, 7f, 1080f, 1080f, 512f)
        var first: RainBlobs? = null
        com.jlees.miweather.radar.loadBlobs(view, frames(newest - 600), snow = false, have = null, quickOnly = true, tiles = tiles, rainAt = null, fetch = fetch) { first = it }
        assertEquals(newest - 600, first!!.times[first!!.now])
        // ten minutes on: a newer frame out
        var next: RainBlobs? = null
        val took = kotlin.system.measureTimeMillis {
            com.jlees.miweather.radar.loadBlobs(view, frames(newest), snow = false, have = first, quickOnly = true, tiles = tiles, rainAt = null, fetch = fetch) { next = it }
        }
        assertEquals(newest, next?.let { it.times[it.now] })
        assertTrue("brought up to date at once, not after idling: $took ms", took < 10_000)
    }

    // a world of showers, each tile's picture carrying its strengths
    private fun worldTile(url: String): Bitmap {
        val (x, y) = url.substringAfter("test://world/").split("/").drop(1).map { it.toInt() }
        val rnd = java.util.Random(11)
        val storms = List(240) { Triple(rnd.nextInt(2048), rnd.nextInt(2048), 2 + rnd.nextInt(40)) }
        val px = IntArray(256 * 256) { k ->
            val gx = x % 8 * 256 + k % 256; val gy = y % 8 * 256 + k / 256
            var v = 0
            for ((sx, sy, r) in storms) { val d = Math.hypot((gx - sx).toDouble(), (gy - sy).toDouble()); if (d < r) v = maxOf(v, (200 * (1 - d / r)).toInt() + 30) }
            (0xFF shl 24) or v
        }
        return Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { it.setPixels(px, 0, 256, 0, 0, 256, 256) }
    }
    private fun worldFrames(name: String, n: Int, z: Int = 3, km: Double = 0.0) = (0 until n).map { i ->
        FrameSpec(1000L + i * 600, TileLayer(z, 256, "test-$name-$i", { zz, x, y -> "test://world/$zz/$x/$y" }, nativeKm = km) { px -> ByteArray(px.size) { px[it].toByte() } })
    }
    private fun at(x: Int, y: Int, w: Int, h: Int, per: Double = 2048.0, zoom: Float = 3f) = Area(x / per, y / per, (x + w) / per, (y + h) / per, zoom)
    private fun ByteArray.at(k: Int) = this[k].toInt() and 0xFF

    @Test fun aLoneSpeckIsTakenOutBeforeRoundingOffSpreadsIt() {
        // 2 km pixels (a state's view): a one-pixel speck alone is gone, though rounding off spreads it over 25 cells;
        // a storm stays, and so does a speck just across the tile's edge from it (judged with the neighbour in view)
        fun tile(vararg px: Pair<Int, Int>) = ByteArray(64 * 64).also { for ((x, y) in px) it[y * 64 + x] = 90.toByte() }
        val lone = List(9) { k -> if (k == 4) tile(30 to 30) else clearTile(64) }
        assertTrue("the lone speck's gone", isClearTile(SmoothTiles.of("speck-lone", lone, 3, 3, 1, 1, 64, 1, 0f, pxKm = 2.0)!!))
        val storm = (52 until 64).flatMap { x -> (20 until 40).map { y -> x to y } }.toTypedArray()
        val beside = List(9) { k -> when (k) { 3 -> tile(*storm); 4 -> tile(3 to 30); else -> clearTile(64) } }
        val t = SmoothTiles.of("speck-beside", beside, 3, 3, 1, 1, 64, 1, 0f, pxKm = 2.0)!!
        assertTrue("the speck beside the storm next door stays", t.at(30 * 64 + 3) > 0)
        assertTrue("the storm stays", SmoothTiles.of("speck-storm", beside, 3, 3, 0, 1, 64, 1, 0f, pxKm = 2.0)!!.at(30 * 64 + 58) > 0)
    }

    @Test fun aTileIsRoundedOffAsAWholeFieldIs() {
        // nine tiles of 64 as one field, rounded off whole (the reference, RoundOffReference.kt); the middle tile rounded off on
        // its own, with its neighbours
        val rnd = java.util.Random(5)
        val storms = List(30) { Triple(rnd.nextInt(192), rnd.nextInt(192), 1 + rnd.nextInt(14)) }
        fun v(x: Int, y: Int): Int { var m = 0; for ((sx, sy, r) in storms) { val d = Math.hypot((x - sx).toDouble(), (y - sy).toDouble()); if (d <= r) m = maxOf(m, (200 * (1 - d / (r + 1))).toInt() + 30) }; return m }
        val grid = List(9) { t -> ByteArray(64 * 64) { k -> v(t % 3 * 64 + k % 64, t / 3 * 64 + k / 64).toByte() } }
        for (px in listOf(1f, 1.4f, 2f, 3f)) {
            val whole = FloatArray(192 * 192) { v(it % 192, it / 192).toFloat() }.also { roundOff(it, 192, 192, px) }
            val tile = SmoothTiles.of("test-tile-$px", grid, 3, 3, 1, 1, 64, spread(px), inner(px))!!
            for (k in tile.indices) assertEquals("px $px pixel $k", whole[(64 + k / 64) * 192 + 64 + k % 64], tile.at(k).toFloat(), 0.51f)
        }
        // a clear tile among clear neighbours is the one clear tile, no work; missing, nothing
        val clear = List(9) { ByteArray(64 * 64) }
        assertTrue(SmoothTiles.of("test-clear", clear, 3, 3, 1, 1, 64, 1, 0f)!!.all { it.toInt() == 0 })
        assertEquals(null, SmoothTiles.of("test-missing", List(9) { null }, 3, 3, 1, 1, 64, 1, 0f))
        // made at the edge of what's read, then again with its neighbour there: made anew with it
        val alone = SmoothTiles.of("test-edge", listOf(grid[4]), 1, 1, 0, 0, 64, 1, 0f)!!
        val among = SmoothTiles.of("test-edge", grid, 3, 3, 1, 1, 64, 1, 0f)!!
        assertFalse(alone.contentEquals(among))
        assertTrue("kept: the very same once made", among === SmoothTiles.of("test-edge", grid, 3, 3, 1, 1, 64, 1, 0f))
    }

    @Test fun aBigTileWorkedOutInQuartersIsTheSame() {
        // RainViewer's 512 tiles are rounded off a quarter at a time (a quarter of the memory): number for number the whole
        // field's, storms across the quarters' seams and the tile's edges included
        val rnd = java.util.Random(9)
        val storms = List(60) { Triple(400 + rnd.nextInt(736), 400 + rnd.nextInt(736), 1 + rnd.nextInt(30)) } + Triple(768, 768, 20) + Triple(512, 700, 25)
        fun v(x: Int, y: Int): Int { var m = 0; for ((sx, sy, r) in storms) { val d = Math.hypot((x - sx).toDouble(), (y - sy).toDouble()); if (d <= r) m = maxOf(m, (200 * (1 - d / (r + 1))).toInt() + 30) }; return m }
        val n = 512; val all = 3 * n
        val grid = List(9) { t -> ByteArray(n * n) { k -> v(t % 3 * n + k % n, t / 3 * n + k / n).toByte() } }
        for (px in listOf(1f, 2f)) {
            val whole = FloatArray(all * all) { v(it % all, it / all).toFloat() }.also { roundOff(it, all, all, px) }
            val tile = SmoothTiles.of("test-big-$px", grid, 3, 3, 1, 1, n, spread(px), inner(px))!!
            for (k in tile.indices) assertEquals("px $px pixel $k", whole[(n + k / n) * all + n + k % n], tile.at(k).toFloat(), 0.51f)
        }
    }

    @Test fun doubledIsEnlargedSmoothly() {
        val rnd = java.util.Random(3)
        val fc = 40; val fr = 30
        val src = ByteArray(fc * fr) { if (rnd.nextInt(4) == 0) rnd.nextInt(256).toByte() else 0 }
        // (with one more all round, as [twice] takes it: here nothing past the edges)
        val padded = region(listOf(ByteArray(64 * 64).also { t -> for (y in 0 until fr) System.arraycopy(src, y * fc, t, y * 64, fc) }), 1, 1, 64, -1, -1, fc + 2, fr + 2)
        val big = twice(padded, fc, fr)
        val want = enlarge(src, fc, fr, 2 * fc, 2 * fr)
        // (away from the edges, where enlarge holds the last pixel and [twice] reads what's past it)
        for (y in 2 until 2 * fr - 2) for (x in 2 until 2 * fc - 2) assertTrue("$x,$y", kotlin.math.abs(big.at(y * 2 * fc + x) - want.at(y * 2 * fc + x)) <= 1)
    }

    @Test fun framesShowAsTheyAreReadAndTheFrameLookedAtFirst() = runBlocking {
        val area = Area(0.0, 0.0, 1.0, 1.0, 0f)
        fun shower(x0: Int) = ByteArray(256 * 256) { k -> if (k % 256 in x0 until x0 + 30 && k / 256 in 100 until 130) 200.toByte() else 0 }
        fun frames(run: String) = (0..8).map { i -> FrameSpec(1000L + i * 600, TileLayer(0, 256, "test-$run-$i", { _, _, _ -> "test://focus$i" }) { shower(20 + i * 10) }) }
        val asked = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val parts = mutableListOf<RainBlobs>()
        val tile: suspend (String) -> Bitmap? = { asked += it.removePrefix("test://focus").toInt(); Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888) }
        val full = Blobs.build(area, frames("focus"), now = 4, detail = 0 to 256, snow = false, fine = true, reuse = null, onPart = { parts += it }, tile = tile, focus = 7)
        assertEquals("the frame looked at first", 7, asked.first())
        assertTrue("near before far: $asked", asked.indexOf(6) < asked.indexOf(2) && asked.indexOf(8) < asked.indexOf(0))
        // shown as it's read: the newest radar first, every radar frame holding it; each part a set that can be drawn
        val first = parts.first()
        assertTrue(first.partial); assertFalse(first.complete)
        assertTrue(first.fields.all { it.contentEquals(first.fields[4]) })
        parts.forEach { p -> assertEquals(p.times.size, p.fields.size); assertEquals(p.fields.size, p.moveX.size) }
        assertTrue(parts.last().fields.indices.all { parts.last().fields[it].contentEquals(full.fields[it]) })
        assertTrue(full.complete); assertFalse(full.partial)
        // the shower moves east 10 cells a frame: found
        assertTrue("moving east: ${full.moveX[1].max()}", full.moveX[1].max() > 5f)
        // only the frames asked for read; the others hold the nearest that is, still
        asked.clear()
        val some = Blobs.build(area, frames("only"), now = 4, detail = 0 to 256, snow = false, fine = false, reuse = null, onPart = {}, tile = tile, focus = 7, only = { it == 4 || it in 6..8 })
        assertEquals(setOf(4, 6, 7, 8), asked.toSet())
        assertFalse(some.complete)
        assertTrue(some.fields[0].contentEquals(some.fields[4]))
        assertEquals("held still", 0f, some.moveX[0].maxOf { kotlin.math.abs(it) }, 0f)
        // the same area again with what it has: those frames and the motion between them kept, only the rest read
        asked.clear()
        val again = Blobs.build(area, frames("only"), now = 4, detail = 0 to 256, snow = false, fine = false, reuse = some, onPart = {}, tile = tile)
        assertTrue(again.fields[7] === some.fields[7] && again.moveX[6] === some.moveX[6] && again.moveX[7] === some.moveX[7])
        assertTrue(again.complete)
    }

    @Test fun theHourAheadIsCarriedOnAndAQuickLookStandsIn() = runBlocking {
        val area = Area(0.0, 0.0, 1.0, 1.0, 0f)
        fun shower(x0: Int) = ByteArray(256 * 256) { k -> if (k % 256 in x0 until x0 + 30 && k / 256 in 100 until 130) 200.toByte() else 0 }
        val radar = (0..3).map { i -> FrameSpec(1000L + i * 600, TileLayer(0, 256, "lean-ahead-$i", { _, _, _ -> "test://ahead$i" }) { shower(40 + i * 12) }) }
        val frames = radar + (1..2).map { FrameSpec(1000L + (3 + it) * 600, null, carried = 1f) }
        val blank: suspend (String) -> Bitmap? = { Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888) }
        val set = Blobs.build(area, frames, now = 3, detail = 0 to 256, snow = false, fine = true, reuse = null, onPart = {}, tile = blank)
        fun centre(f: ByteArray): Float { var s = 0L; var w = 0L; for (k in f.indices) { val v = f.at(k); s += v.toLong() * (k % set.cols); w += v }; return s.toFloat() / w }
        assertTrue("carried east: ${centre(set.fields[3])} then ${centre(set.fields[5])}", centre(set.fields[5]) > centre(set.fields[3]) + 12)
        assertTrue(set.complete)
        // a quicker look standing in for frames not asked for at this detail yet, with its motion (3 cells a frame, to tell it by)
        val threes = RainBlobs(false, false, set.area, set.cols, set.rows, set.fields, set.blocksX, set.blocksY, set.moveX.map { FloatArray(it.size) { 3f } },
            set.moveY.map { FloatArray(it.size) { 3f } }, set.times, set.now, set.whole, set.sharp, set.keys)
        val near = Blobs.build(area, frames.map { f -> FrameSpec(f.time, f.layer?.let { l -> TileLayer(l.z, l.size, l.kind + "-near", l.url, read = l.read) }, f.carried) }, now = 3, detail = 0 to 256,
            snow = false, fine = false, reuse = null, onPart = {}, tile = blank, base = threes, sharpOnly = { it >= 2 })
        assertEquals(listOf(false, false, true, true, true, true), near.sharp)
        assertEquals(3f, near.moveX[0][near.moveX[0].size / 2], 1e-3f)
    }

    @Test fun aMoveOverTheSameTilesReadsNoneOfThemAgain() = runBlocking {
        // (each tile's reading is asked of [covers] first: counted there)
        var read = 0
        val frames = (0..1).map { i -> FrameSpec(1000L + i * 600, TileLayer(3, 256, "lean-lazy-$i", { z, x, y -> "test://world/$z/$x/$y" }, covers = { _, _, _ -> read++; true }) { px -> ByteArray(px.size) { px[it].toByte() } }) }
        suspend fun build(a: Area) = Blobs.build(a, frames, now = 1, detail = 3 to 256, snow = false, fine = true, reuse = null, onPart = {}, tile = ::worldTile)
        val first = build(at(600, 480, 360, 480))
        assertTrue(read > 0)
        // moved a little, over the same tiles: every one rounded off already, none read; and the rain where it was
        read = 0
        val moved = build(at(612, 504, 360, 480))
        assertEquals(0, read)
        assertTrue(moved.complete)
        assertEquals(first.fields[0][240 * 360 + 180], moved.fields[0][(240 - 24) * 360 + 180 - 12])
        // moved on to new tiles: only those and the ones beside them
        read = 0
        build(at(900, 480, 360, 480))
        assertTrue("some, not all: $read", read in 1 until 2 * 3 * 3)
    }

    @Test fun tilesOutsideTheSourceAreClearAndNeverAsked() = runBlocking {
        val area = Area(0.0, 0.0, 1.0, 1.0, 0f)
        val frames = (0..2).map { i -> FrameSpec(1000L + i * 300, TileLayer(0, 256, "lean-outside-$i", { _, _, _ -> "test://outside$i" }, covers = { _, _, _ -> false }) { ByteArray(256 * 256) }) }
        var asked = 0
        val set = Blobs.build(area, frames, now = 2, detail = 0 to 256, snow = false, fine = true, reuse = null, onPart = {}, tile = { asked++; Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888) })
        assertEquals("nothing fetched", 0, asked)
        assertTrue(set.complete)
    }

    @Test fun motionBetweenKeptFramesIsKept() = runBlocking {
        val area = at(600, 480, 360, 480)
        val first = Blobs.build(area, worldFrames("kept", 3), now = 2, detail = 3 to 256, snow = false, fine = true, reuse = null, onPart = {}, tile = ::worldTile)
        // a new frame arrives: the three before are kept, and so the two motions between them, as they were
        val next = Blobs.build(area, worldFrames("kept", 4), now = 3, detail = 3 to 256, snow = false, fine = true, reuse = first, onPart = {}, tile = ::worldTile)
        assertTrue(next.moveX[0] === first.moveX[0] && next.moveY[1] === first.moveY[1])
        assertFalse(next.moveX[2] === first.moveX[2])
    }

    @Test fun framesStandingInKeepTheQuickLooksMotion() = runBlocking {
        val area = at(600, 480, 360, 480)
        val quick = Blobs.build(area, worldFrames("stand-q", 4), now = 1, detail = 2 to 256, snow = false, fine = false, reuse = null, onPart = {}, tile = ::worldTile)
        // (its motion made 3 cells a frame everywhere, to tell it by)
        val threes = RainBlobs(false, false, quick.area, quick.cols, quick.rows, quick.fields, quick.blocksX, quick.blocksY,
            quick.moveX.map { FloatArray(it.size) { 3f } }, quick.moveY.map { FloatArray(it.size) { 3f } }, quick.times, quick.now, quick.whole, quick.sharp, quick.keys)
        // the first two frames read in full, the last two standing in: between those, the quick look's motion, in this set's cells
        val near = Blobs.build(area, worldFrames("stand-q", 4), now = 1, detail = 3 to 256, snow = false, fine = false, reuse = null, onPart = {}, tile = ::worldTile,
            base = threes, sharpOnly = { it <= 1 })
        assertEquals(listOf(true, true, false, false), near.sharp)
        assertEquals(3f * near.cols / quick.cols, near.moveX[2][near.moveX[2].size / 2], 1e-3f)
        assertEquals(near.blocksX * near.blocksY, near.moveX[2].size)
    }

    @Test fun cellsThatAreThePicturesPixelsAreJustThose() {
        // a field whose cells are a tile's pixels exactly (copied, region): each the pixel, the same as the curve gives a hair off them
        val tile = ByteArray(256 * 256) { ((it * 31 + it / 256 * 7) % 251).toByte() }
        val exact = com.jlees.miweather.radar.smooth.region(listOf(tile), 1, 1, 256, 24, 36, 120, 96).map { (it.toInt() and 0xFF).toFloat() }
        val curve = com.jlees.miweather.radar.smooth.fieldFrom(listOf(tile), 1, 1, 0, 0, 1, Area((24 + 1e-4) / 256, 36 / 256.0, (144 + 1e-4) / 256, 132 / 256.0, 0f), 120, 96)
        assertEquals((tile[36 * 256 + 24].toInt() and 0xFF).toFloat(), exact[0], 0f)
        for (k in exact.indices) assertEquals("cell $k", curve[k], exact[k], 0.05f)
    }

    @Test fun clearSkyIsCarriedNowhereAndNothingMoves() {
        val clear = ByteArray(360 * 480)
        val m = com.jlees.miweather.radar.smooth.motionBetween(clear, clear, 360, 480, 1.0, 600)
        assertTrue(m.first.all { it == 0f } && m.second.all { it == 0f })
        // and rain carried on is the same whether or not the empty map is passed over: a shower 5 cells east
        val f = ByteArray(360 * 480).also { for (y in 200 until 230) for (x in 100 until 130) it[y * 360 + x] = 200.toByte() }
        val mx = FloatArray(30 * 40) { 5f }; val my = FloatArray(30 * 40)
        val out = com.jlees.miweather.radar.smooth.advect(f, 360, 480, mx, my, 30, 40, 1f)
        assertEquals(200f, out[215 * 360 + 120], 0.01f); assertEquals(0f, out[215 * 360 + 102], 0.01f); assertEquals(200f, out[215 * 360 + 133], 0.01f)
    }

    @Test fun anAreaOnTheLatticeHoldsTheViewAndSharesItsCells() {
        val a = com.jlees.miweather.radar.smooth.latticeArea(Area(0.2301, 0.3907, 0.2513, 0.4371, 7f), 7 to 256)
        val per = 128 * 256.0
        assertTrue(a.left <= 0.2301 && a.right >= 0.2513 && a.top <= 0.3907 && a.bottom >= 0.4371)
        for (v in listOf(a.left, a.top, a.right, a.bottom)) assertEquals(0.0, (v * per) % 12, 1e-6)
        // too wide for a cell a pixel: left as it is
        val wide = Area(0.1, 0.1, 0.3, 0.3, 7f)
        assertEquals(wide, com.jlees.miweather.radar.smooth.latticeArea(wide, 7 to 256))
    }
}
