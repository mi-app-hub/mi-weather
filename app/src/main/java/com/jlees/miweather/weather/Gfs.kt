// The radar's forecast layers (wind, temperature, pressure): NOAA's GFS model,
// from NOAA's open data on Amazon (noaa-gfs-bdp-pds; public domain, no key, no set limit). Each run's 1° file holds the
// whole world every 3 hours; its index says where each field sits, so only the fields the layer showing needs are fetched
// (about 50 to 80 KB each, the 10 m wind's east and north side by side in one request): the world's for that hour, so
// panning and zooming ask nothing more (the user's choice over Open-Meteo's grid of points, 2026-12-04).
// GRIB2's packing is read here (pure, tested against a real field in SourcesTest's resources).
package com.jlees.miweather.weather

import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.pow

/** One field over the world: [ni] × [nj] values, row by row from [la1] (degrees, north first) west to east from [lo1], [di] apart. */
class GribField(val ni: Int, val nj: Int, val la1: Double, val lo1: Double, val di: Double, val dj: Double, val values: FloatArray) {
    /** The value at [lat], [lon], read smoothly between the four points around it (longitude wrapping round). */
    fun at(lat: Double, lon: Double): Float {
        val fy = ((la1 - lat) / dj).coerceIn(0.0, (nj - 1).toDouble())
        val fx = ((lon - lo1) / di).mod(ni.toDouble())
        // (a hair west of the first column comes out as exactly [ni]: read as the last column, not the next row's first)
        val x0 = fx.toInt().coerceAtMost(ni - 1); val y0 = fy.toInt().coerceAtMost(nj - 2)
        val x1 = (x0 + 1) % ni; val tx = (fx - x0).toFloat(); val ty = (fy - y0).toFloat()
        fun v(x: Int, y: Int) = values[y * ni + x]
        val top = v(x0, y0) + (v(x1, y0) - v(x0, y0)) * tx; val bot = v(x0, y0 + 1) + (v(x1, y0 + 1) - v(x0, y0 + 1)) * tx
        return top + (bot - top) * ty
    }
}

/** A field the radar reads from GFS: its name in the file's index ("VAR:level"), and a short name for keeping it. */
enum class GfsField(val key: String, val short: String) {
    /** The 10 m wind, east and north (m/s). */
    WIND_U("UGRD:10 m above ground", "u"), WIND_V("VGRD:10 m above ground", "v"),
    /** The temperature 2 m up (kelvin). */
    TEMP("TMP:2 m above ground", "t2m"),
    /** Pressure at sea level (Pa). */
    PRESSURE("PRMSL:mean sea level", "mslp"),
}

/** The [fields] asked for at one time; [raw], each as fetched (GRIB2, to keep on the phone). */
class GfsStep(val time: Long, val fields: Map<GfsField, GribField>, val raw: Map<GfsField, ByteArray> = emptyMap())

object Gfs {
    const val HOST = "noaa-gfs-bdp-pds.s3.amazonaws.com"
    private const val BASE = "https://$HOST"
    /** Runs start every 6 hours; the 1° file has a step every 3. */
    const val RUN_EVERY = 6 * 3600L
    const val STEP = 3 * 3600L
    /** How long after a run starts its files are out (about 3.5 to 4.5 hours). */
    private const val PUBLISHED_AFTER = 4 * 3600L + 30 * 60

    private fun path(run: Long, hour: Int): String {
        val t = Instant.ofEpochSecond(run).atOffset(ZoneOffset.UTC)
        // (Western digits whatever the phone's language: "%02d" alone wrote Arabic or Persian digits, a path NOAA hasn't)
        val day = DateTimeFormatter.ofPattern("yyyyMMdd").format(t); val hh = String.format(java.util.Locale.US, "%02d", t.hour)
        return "$BASE/gfs.$day/$hh/atmos/gfs.t${hh}z.pgrb2.1p00.f${String.format(java.util.Locale.US, "%03d", hour)}"
    }

    /** Whether [e] says a run isn't published (yet): Amazon's 404 (403 for a file not there), or its index lacking a field. */
    internal fun missingRun(e: Throwable) = e.message.let { m -> m == "HTTP 404" || m == "HTTP 403" || m?.startsWith("no ") == true }

    /**
     * [fields] at [time] (a 3-hour step, unix seconds) from the newest run that has it: runs are tried from the newest
     * likely out (a run's files appear about 4 hours after it starts: asking for a newer one first only meets a miss),
     * back a day. Throws when none can be had.
     */
    fun step(time: Long, fields: Collection<GfsField>, now: Long = System.currentTimeMillis() / 1000): GfsStep {
        var run = minOf(now - PUBLISHED_AFTER, time) / RUN_EVERY * RUN_EVERY
        repeat(5) {
            val hour = ((time - run) / 3600).toInt()
            if (hour in 0..384) runCatching { return stepFrom(run, hour, time, fields) }.onFailure { e ->
                // (an older run only when this one isn't there yet: a 404, or its index without the field; any other
                // failure, the network's, is the same for every run, and five tries of a stalled connection took minutes)
                if (!missingRun(e)) throw e
            }
            run -= RUN_EVERY
        }
        throw IOException("no GFS for $time")
    }

    private fun stepFrom(run: Long, hour: Int, time: Long, wanted: Collection<GfsField>): GfsStep {
        val url = path(run, hour)
        val idx = parseIdx(Http.get("$url.idx", "text/plain"))
        val at = wanted.associateWith { f -> idx[f.key] ?: throw IOException("no ${f.key}") }
        // fields side by side in the file (the wind's east and north) fetched in one request; the rest one each
        val raw = HashMap<GfsField, ByteArray>()
        for (group in groups(at)) {
            val bytes = Http.bytes(url, "application/octet-stream", range = group.first().second.first..group.last().second.last)
            val start = group.first().second.first
            for ((f, r) in group) raw[f] = bytes.copyOfRange((r.first - start).toInt(), (r.last - start + 1).toInt().coerceAtMost(bytes.size))
        }
        return GfsStep(time, raw.mapValues { (_, b) -> decode(b) }, raw)
    }

    /** [at]'s fields in the file's order, those that follow straight on from each other together (one request each group). */
    fun groups(at: Map<GfsField, LongRange>): List<List<Pair<GfsField, LongRange>>> {
        val out = ArrayList<MutableList<Pair<GfsField, LongRange>>>()
        for (p in at.toList().sortedBy { it.second.first }) {
            val last = out.lastOrNull()?.last()
            if (last != null && last.second.last + 1 == p.second.first) out.last() += p else out += mutableListOf(p)
        }
        return out
    }

    /** A field kept on the phone ([bytes], one GRIB2 message as fetched), or null. */
    fun fromKept(bytes: ByteArray): GribField? = runCatching { decode(bytes) }.getOrNull()

    /**
     * A GRIB2 index ("n:offset:d=…:UGRD:10 m above ground:…") as each field's byte range in its file, by "VAR:level"; a
     * field listed twice (cloud cover: the moment, then the 3 hours' average) is its first, the moment's.
     */
    fun parseIdx(text: String): Map<String, LongRange> {
        val rows = text.lines().mapNotNull { l -> l.split(':').takeIf { it.size >= 5 }?.let { p -> p[1].toLongOrNull()?.let { it to "${p[3]}:${p[4]}" } } }
        val out = LinkedHashMap<String, LongRange>()
        for (k in 0 until rows.lastIndex) out.putIfAbsent(rows[k].second, rows[k].first until rows[k + 1].first)
        return out
    }

    /**
     * One GRIB2 field's values: a latitude/longitude grid (template 3.0) packed simply (5.0) or with complex packing and
     * spatial differencing (5.3, as GFS packs its wind); no bitmap. Throws on anything else.
     */
    fun decode(b: ByteArray): GribField {
        if (b.size < 16 || String(b, 0, 4, Charsets.US_ASCII) != "GRIB" || b[7].toInt() != 2) throw IOException("not GRIB2")
        fun u8(i: Int) = b[i].toInt() and 0xFF
        fun u16(i: Int) = (u8(i) shl 8) or u8(i + 1)
        fun u32(i: Int) = (u8(i).toLong() shl 24) or (u8(i + 1).toLong() shl 16) or (u8(i + 2).toLong() shl 8) or u8(i + 3).toLong()
        fun s16(i: Int) = u16(i).let { if (it and 0x8000 != 0) -(it and 0x7FFF) else it }
        fun s32(i: Int) = u32(i).let { if (it and 0x80000000L != 0L) -(it and 0x7FFFFFFFL) else it }
        var ni = 0; var nj = 0; var la1 = 0.0; var lo1 = 0.0; var di = 0.0; var dj = 0.0; var scan = 0
        var tmpl = -1; var sec5 = 0; var points = 0; var sec7 = 0; var sec7len = 0
        var i = 16
        while (i + 5 <= b.size && String(b, i, 4, Charsets.US_ASCII) != "7777") {
            val len = u32(i).toInt(); val num = u8(i + 4)
            if (len <= 0) throw IOException("bad section")
            when (num) {
                3 -> {
                    if (u16(i + 12) != 0) throw IOException("grid template ${u16(i + 12)}")
                    ni = u32(i + 30).toInt(); nj = u32(i + 34).toInt()
                    la1 = s32(i + 46) / 1e6; lo1 = s32(i + 50) / 1e6; di = u32(i + 63) / 1e6; dj = u32(i + 67) / 1e6; scan = u8(i + 71)
                }
                5 -> { points = u32(i + 5).toInt(); tmpl = u16(i + 9); sec5 = i }
                6 -> if (u8(i + 5) != 255) throw IOException("bitmap")
                7 -> { sec7 = i + 5; sec7len = len - 5 }
            }
            i += len
        }
        if (ni * nj != points || points == 0 || sec5 == 0 || sec7 == 0) throw IOException("incomplete GRIB2")
        val r = java.lang.Float.intBitsToFloat(u32(sec5 + 11).toInt()).toDouble()
        val e = s16(sec5 + 15); val d = s16(sec5 + 17); val nbits = u8(sec5 + 19)
        val bits = Bits(b, sec7, sec7 + sec7len)
        val raw: LongArray = when (tmpl) {
            0 -> LongArray(points) { if (nbits == 0) 0L else bits.read(nbits) }
            3 -> complex(b, sec5, bits, points, nbits)
            else -> throw IOException("packing template $tmpl")
        }
        val scale = 2.0.pow(e); val dec = 10.0.pow(-d)
        val out = FloatArray(points) { k -> ((r + raw[k] * scale) * dec).toFloat() }
        // rows north first, west to east (GFS's own order); a grid scanned south first is turned over
        if (scan and 0x40 != 0) { for (y in 0 until nj / 2) for (x in 0 until ni) { val a = y * ni + x; val z = (nj - 1 - y) * ni + x; val t = out[a]; out[a] = out[z]; out[z] = t }; la1 = la1 + (nj - 1) * dj }
        return GribField(ni, nj, la1, lo1, di, dj, out)
    }

    /** Template 5.3's values, before scaling: its groups unpacked, then the spatial differences added back up. */
    private fun complex(b: ByteArray, s5: Int, bits: Bits, n: Int, nbits: Int): LongArray {
        fun u8(i: Int) = b[i].toInt() and 0xFF
        fun u32(i: Int) = (u8(i).toLong() shl 24) or (u8(i + 1).toLong() shl 16) or (u8(i + 2).toLong() shl 8) or u8(i + 3).toLong()
        if (u8(s5 + 22) != 0) throw IOException("missing values in the field")
        val ng = u32(s5 + 31).toInt(); val widthRef = u8(s5 + 35); val widthBits = u8(s5 + 36)
        val lenRef = u32(s5 + 37); val lenInc = u8(s5 + 41); val lastLen = u32(s5 + 42); val lenBits = u8(s5 + 46)
        val order = u8(s5 + 47); val extra = u8(s5 + 48)
        // the first value (or two) and the smallest difference, in sign and magnitude
        fun signed(): Long { val v = bits.read(extra * 8); val top = 1L shl (extra * 8 - 1); return if (v and top != 0L) -(v and (top - 1)) else v }
        val first = LongArray(order) { signed() }
        val minDiff = if (order > 0) signed() else 0L
        val refs = LongArray(ng) { if (nbits == 0) 0L else bits.read(nbits) }; bits.align()
        val widths = IntArray(ng) { widthRef + (if (widthBits == 0) 0 else bits.read(widthBits).toInt()) }; bits.align()
        val lens = LongArray(ng) { lenRef + (if (lenBits == 0) 0 else bits.read(lenBits)) * lenInc }; bits.align()
        if (ng > 0) lens[ng - 1] = lastLen
        val out = LongArray(n); var k = 0
        for (g in 0 until ng) for (j in 0 until lens[g]) { if (k < n) out[k++] = refs[g] + (if (widths[g] == 0) 0L else bits.read(widths[g])) }
        if (k != n) throw IOException("groups $k of $n")
        when (order) {
            1 -> { out[0] = first[0]; for (q in 1 until n) out[q] = out[q] + minDiff + out[q - 1] }
            2 -> { out[0] = first[0]; out[1] = first[1]; for (q in 2 until n) out[q] = out[q] + minDiff + 2 * out[q - 1] - out[q - 2] }
        }
        return out
    }

    /** Bits read big-end first from [b] between [from] and [to]. */
    private class Bits(private val b: ByteArray, from: Int, private val to: Int) {
        private var pos = from.toLong() * 8
        fun read(n: Int): Long {
            var v = 0L
            repeat(n) {
                val byte = (pos ushr 3).toInt(); if (byte >= to) throw IOException("past the data")
                v = (v shl 1) or ((b[byte].toInt() ushr (7 - (pos and 7).toInt())) and 1).toLong(); pos++
            }
            return v
        }
        fun align() { pos = (pos + 7) / 8 * 8 }
    }
}
