// The US radar's pictures, read (Settings › Radar › Source › NOAA; radar/RadarLoad.kt): the Iowa Environmental Mesonet's
// NEXRAD composite and NOAA HRRR forecast tiles. Both come in fixed colour tables, so each pixel reads back to what it
// stands for. NEXRAD (N0Q): 256 colours, index i is (i / 2 - 32) dBZ. HRRR with precipitation type (REFP): index 0
// none, then 22 steps each of rain, snow, freezing rain and ice, step k about (2.5 k - 1) dBZ.
package com.jlees.miweather.radar

/**
 * The weakest return counted as precipitation (dBZ): NEXRAD's composite also shows what doesn't reach the ground (clouds,
 * dust, insects, ground clutter, the clear-air echoes of a dry day), as faint speckles and pale blobs that Smooth made into
 * spots everywhere (the user's report, 2026-12-09: "white blobs" over Ohio on a dry day while the Carolinas had storms).
 * Below this it's clear sky, in both styles, the card and rain arrival alike; HRRR's forecast is held to the same line so
 * the timeline doesn't change at now. ponytail: one line for all of it; the lightest snow (5-15 dBZ) goes too. Lower it
 * if snow is missed, raise it if specks remain.
 */
const val NEXRAD_FLOOR_DBZ = 15f

/** NEXRAD's index for an RGB colour, from its table (no two entries alike). */
private val N0Q_INDEX: Map<Int, Int> by lazy { IEM_N0Q.withIndex().associate { (i, c) -> c to i } }
/** HRRR REFP's index for an RGB colour. */
private val REFP_INDEX: Map<Int, Int> by lazy { IEM_REFP.withIndex().drop(1).associate { (i, c) -> c to i } }

/** The reflectivity (dBZ) a NEXRAD composite pixel ([argb]) shows, or null where clear or not its colour. */
fun n0qDbz(argb: Int): Float? {
    if (argb ushr 24 < 128) return null
    val i = N0Q_INDEX[argb and 0xFFFFFF] ?: return null
    return if (i == 0) null else i / 2f - 32
}

/**
 * A NEXRAD composite picture's pixels ([px]) as how strong the rain is (0 … 255, as [strength] reads RainViewer's): rain
 * and snow as one, NOAA's one Precipitation layer.
 */
fun n0qStrengths(px: IntArray): ByteArray = sameAsLast(px) { p ->
    val d = n0qDbz(p)?.takeIf { it >= NEXRAD_FLOOR_DBZ } ?: return@sameAsLast 0
    (255 * ((d - 2) / 58f).coerceIn(0f, 1f)).toInt().toByte()
}

/** Each of [px] read by [read], a run of one colour read once (a picture is mostly clear sky, and its rain in bands). */
private inline fun sameAsLast(px: IntArray, read: (Int) -> Byte): ByteArray {
    val out = ByteArray(px.size)
    var last = 0; var v = read(0)
    for (k in px.indices) { val p = px[k]; if (p != last) { last = p; v = read(p) }; out[k] = v }
    return out
}

/** An HRRR precipitation-type pixel ([argb]) read: (type 0 rain, 1 snow, 2 freezing rain, 3 ice) to dBZ, or null where clear. */
fun refpReading(argb: Int): Pair<Int, Float>? {
    if (argb ushr 24 < 128) return null
    val i = REFP_INDEX[argb and 0xFFFFFF] ?: return null
    val type = (i - 1) / 22; val step = (i - 1) % 22 + 1
    return type to (2.5f * step - 1)
}

/**
 * An HRRR precipitation-type picture's pixels ([px]) as how strong the rain (rain and freezing rain) or, for [snow], the
 * snow (snow and ice pellets) is: 0 … 255, on the same scales as the radar's.
 */
fun refpStrengths(px: IntArray, snow: Boolean?): ByteArray = sameAsLast(px) { p ->
    val (type, dbz) = refpReading(p)?.takeIf { it.second >= NEXRAD_FLOOR_DBZ } ?: return@sameAsLast 0
    val isSnow = type == 1 || type == 3
    // ([snow] null: every kind, each on its own scale, for one precipitation layer)
    if (snow != null && isSnow != snow) 0 else (255 * (if (isSnow) (dbz + 2) / 40f else (dbz - 2) / 58f).coerceIn(0f, 1f)).toInt().toByte()
}

/**
 * NOAA's pictures as the Original style draws them: what's under [NEXRAD_FLOOR_DBZ] taken out (see-through), NEXRAD's
 * ([refp] false) or HRRR's ([refp] true). [Tiles] does it when the picture arrives (the "#n0q" / "#refp" mark, [nexradOnly]).
 */
fun dropUnderFloor(pixels: IntArray, refp: Boolean) {
    for (i in pixels.indices) {
        val p = pixels[i]
        if (p ushr 24 == 0) continue
        val d = if (refp) refpReading(p)?.second else n0qDbz(p)
        if (d == null || d < NEXRAD_FLOOR_DBZ) pixels[i] = 0
    }
}

/** A NOAA tile address marked to have what's under the floor taken out when it arrives ([dropUnderFloor]). */
fun nexradOnly(url: String, refp: Boolean) = url + if (refp) "#refp" else "#n0q"

/** NEXRAD's own colour scale, as a ramp over the radar's strengths (from [NEXRAD_FLOOR_DBZ] to 65 dBZ), for the key. */
fun n0qRamp(): Ramp {
    val dbz = intArrayOf(15, 20, 25, 35, 45, 55, 65)
    return Ramp(FloatArray(dbz.size) { ((dbz[it] - 2) / 58f).coerceAtMost(1f) }, IntArray(dbz.size) { IEM_N0Q[(dbz[it] + 32) * 2] })
}

/** HRRR's own rain (or [snow]) colours, as a ramp over the same strengths, for the key. */
fun hrrrRamp(snow: Boolean): Ramp {
    val steps = intArrayOf(7, 10, 13, 16, 19, 22) // (from the floor up: step 7 is about 16.5 dBZ)
    fun at(k: Int) = (2.5f * k - 1).let { d -> if (snow) ((d + 2) / 40f) else ((d - 2) / 58f) }.coerceIn(0f, 1f)
    val pos = steps.map { at(it) }.toFloatArray()
    return Ramp(pos, IntArray(steps.size) { IEM_REFP[(if (snow) 22 else 0) + steps[it]] })
}

// the tables, RGB, from IEM's own indexed rasters (the N0Q composite and the REFP forecast)
private val IEM_N0Q = intArrayOf(
    0x000000, 0x85718F, 0x85728F, 0x86738D, 0x87758B, 0x87768B, 0x887789, 0x897987, 0x897A87, 0x8A7B85, 0x8B7D84, 0x8B7E84,
    0x8C7F82, 0x8D8180, 0x8D8280, 0x8E837E, 0x8F847C, 0x8F857C, 0x90877B, 0x918879, 0x918979, 0x928B77, 0x938D75, 0x969153,
    0x989457, 0x9B975B, 0x9D9A60, 0xA09D64, 0xA3A068, 0xA5A36D, 0xA8A671, 0xAAA976, 0xADAC7A, 0xB0AF7E, 0xB2B283, 0xB7B88C,
    0xBABB90, 0xBDBE94, 0xBFC199, 0xC2C49D, 0xC4C7A2, 0xC7CAA6, 0xCACDAA, 0xCCD0AF, 0xD2D4B4, 0xCFD2B4, 0xC9CCB4, 0xC6C9B4,
    0xC3C7B4, 0xC0C4B4, 0xBDC1B4, 0xB9BEB4, 0xB6BBB4, 0xB3B9B4, 0xB0B6B4, 0xADB3B4, 0xAAB0B4, 0xA4ABB4, 0xA0A8B4, 0x9DA5B4,
    0x9AA2B4, 0x97A0B4, 0x949DB4, 0x919AB4, 0x949BB5, 0x9098B4, 0x8C95B3, 0x8892B2, 0x808CB0, 0x7C89AF, 0x7886AE, 0x7483AC,
    0x7080AB, 0x6C7DAA, 0x6779A9, 0x6376A8, 0x5F73A7, 0x5B70A6, 0x576DA4, 0x4F67A2, 0x4B64A1, 0x4761A0, 0x435E9F, 0x415B9E,
    0x4361A2, 0x4568A6, 0x486FAA, 0x4A76AE, 0x4D7DB2, 0x4F84B6, 0x518BBB, 0x5699C3, 0x599FC7, 0x5BA6CB, 0x5EADCF, 0x60B4D4,
    0x62BBD8, 0x65C2DC, 0x67C9E0, 0x6AD0E4, 0x6FD6E8, 0x68D6D7, 0x59D6B3, 0x52D6A2, 0x4BD690, 0x43D67E, 0x3CD66D, 0x35D65B,
    0x11D518, 0x11D117, 0x10CD17, 0x10C816, 0x10C416, 0x0FBC15, 0x0FB714, 0x0EB314, 0x0EAF13, 0x0EAB13, 0x0DA612, 0x0DA212,
    0x0D9E11, 0x0C9911, 0x0C9510, 0x0C9110, 0x0B880F, 0x0B840E, 0x0A800E, 0x0A7C0D, 0x0A770D, 0x09730C, 0x096F0C, 0x096B0B,
    0x08660B, 0x08620A, 0x095E09, 0x327308, 0x467D08, 0x5B8807, 0x6F9207, 0x849D06, 0x98A806, 0xADB205, 0xC1BD05, 0xD6C704,
    0xEAD204, 0xFFE200, 0xFFD800, 0xFFD300, 0xFFCE00, 0xFFC900, 0xFFC400, 0xFFC000, 0xFFBB00, 0xFFB600, 0xFFB100, 0xFFAC00,
    0xFFA700, 0xFFA200, 0xFF9900, 0xFF9400, 0xFF8F00, 0xFF8A00, 0xFF8500, 0xFF8000, 0xFF0000, 0xF80000, 0xF10000, 0xEA0000,
    0xE30000, 0xD50000, 0xCD0000, 0xC60000, 0xBF0000, 0xB80000, 0xB10000, 0xAA0000, 0xA30000, 0x9B0000, 0x940000, 0x8D0000,
    0x7F0000, 0x780000, 0x710000, 0xFFFFFF, 0xFFF5FF, 0xFFEAFF, 0xFFDFFF, 0xFFD4FF, 0xFFC9FF, 0xFFBEFF, 0xFFB3FF, 0xFF9DFF,
    0xFF92FF, 0xFF75FF, 0xFC6BFD, 0xF960FA, 0xF656F7, 0xF34BF4, 0xF040F1, 0xED36EF, 0xEA2BEC, 0xE720E9, 0xE10BE3, 0xB200FF,
    0xAC00FC, 0xA400F7, 0x9B00F4, 0x9300EF, 0x8800EA, 0x8300E8, 0x7900E2, 0x7200DD, 0x6900DB, 0x05ECF0, 0x05EBF0, 0x05EAF0,
    0x05DDE0, 0x05DCE0, 0x05DBE0, 0x05CDD0, 0x05CCD0, 0x04BDC0, 0x04BCC0, 0x04BBC0, 0x04AEB0, 0x04ADB0, 0x049EA0, 0x049DA0,
    0x049CA0, 0x038E90, 0x038D90, 0x038C90, 0x037E80, 0x037D80, 0x036F70, 0x036E70, 0x036D70, 0x025F60, 0x025E60, 0x024F50,
    0x024E50, 0x024D50, 0x023F40, 0x023E40, 0x023D40, 0x013030, 0x012F30, 0x012020, 0x011F20, 0x011E20, 0x3A67B5, 0x3A66B5,
    0x3A65B5, 0x3A64B5, 0x3A63B5, 0x3A62B5,
)
private val IEM_REFP = intArrayOf(
    0x000000, 0xEEF8EA, 0xE5F5E0, 0xD6EFD0, 0xC7E9C0, 0xB4E1AD, 0xA0D99B, 0x8ACE88, 0x73C476, 0x5AB769, 0x40AA5D, 0x319A50,
    0x228A44, 0x117B38, 0x006C2C, 0x005723, 0x00441B, 0xFFE81A, 0xFFD710, 0xFFC505, 0xFFB700, 0xFFAB00, 0xFFA000, 0xB4DAE6,
    0x99CCDD, 0x81C0D5, 0x66B3CC, 0x4EA6C4, 0x3399BB, 0x1B8DB3, 0x0080AA, 0x0073A2, 0x006699, 0x005A91, 0x004D88, 0x003F7F,
    0x003377, 0x00266E, 0x001A66, 0x8D003B, 0xB80B4E, 0xD81B6A, 0xE53592, 0xDF66B0, 0xCD8BC2, 0xFFEEE6, 0xFEE6DA, 0xFEDECF,
    0xFDD0BC, 0xFCC2AA, 0xFCB499, 0xFCA588, 0xFC9576, 0xFC8767, 0xFB7858, 0xFB694A, 0xF7593F, 0xF24734, 0xEC382B, 0xDE2B25,
    0xD11E1F, 0xC4161C, 0xB61319, 0xA81016, 0x940B13, 0x7C0510, 0x67000D, 0xF8F6FA, 0xF3F1F7, 0xEEECF4, 0xE6E5F1, 0xDEDDED,
    0xD5D5E9, 0xCACAE3, 0xBEBFDD, 0xB4B4D7, 0xA9A7CF, 0x9E9AC8, 0x9390C3, 0x8885BE, 0x7E79B8, 0x7669AF, 0x6E58A7, 0x66499F,
    0x5E3A98, 0x552A90, 0x4E1C8A, 0x460D83, 0x3F007D,
)
