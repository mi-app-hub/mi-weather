// RainViewer's radar pictures, read. Its free pictures come in one colour scale (Universal Blue), with snow in a scale
// of its own when asked for ("_1" in the address). Matching a pixel to the nearest colour of the two scales (RainViewer
// publishes them: rainviewer.com/files/rainviewer_api_colors_table.csv; here -10 to 74 dBZ) says whether it's rain or
// snow, and how strong: the radar draws each as a layer of its own, from that.
package com.jlees.miweather.radar

import kotlin.math.roundToInt
/** Added to a reading for snow. */
const val SNOWY = 0x100

/**
 * A RainViewer pixel ([argb], as Android hands it over, not premultiplied) read: -1 clear, else its dBZ + 10 (0 … 84),
 * plus [SNOWY] for snow. Compared premultiplied, as the picture was stored: a faint pixel's colour is only roughly kept.
 */
fun readPixel(argb: Int): Int {
    val a = argb ushr 24
    if (a < 6) return -1
    fun pm(c: Int, s: Int, al: Int) = ((c shr s) and 0xFF) * al / 255
    val r = pm(argb, 16, a); val g = pm(argb, 8, a); val b = pm(argb, 0, a)
    var best = -1; var bd = Int.MAX_VALUE
    for (k in 0..1) {
        val t = if (k == 0) RAIN else SNOW
        for (i in t.indices) {
            val c = t[i].toInt(); val ca = c ushr 24
            if (ca == 0) continue
            val da = a - ca; val dr = r - pm(c, 16, ca); val dg = g - pm(c, 8, ca); val db = b - pm(c, 0, ca)
            val d = da * da + dr * dr + dg * dg + db * db
            if (d < bd) { bd = d; best = i or (k shl 8) }
        }
    }
    return best
}

/**
 * [readPixel], remembered per colour (a picture has few, and it's asked hundreds of thousands of times a frame): a small
 * table of plain numbers, no boxing. One per build or tile, not shared between threads.
 */
class PixelReader {
    private val keys = IntArray(SIZE); private val values = IntArray(SIZE); private val used = BooleanArray(SIZE)
    private var count = 0
    fun read(argb: Int): Int {
        if (argb ushr 24 == 0) return -1
        var h = (argb * -0x61c88647) ushr (32 - BITS)
        while (used[h]) { if (keys[h] == argb) return values[h]; h = (h + 1) and (SIZE - 1) }
        val v = readPixel(argb)
        if (count < SIZE / 2) { used[h] = true; keys[h] = argb; values[h] = v; count++ } // full: just read, not kept
        return v
    }
    private companion object { const val BITS = 12; const val SIZE = 1 shl BITS }
}

/**
 * The two scales for the graphics chip (GpuCompute.kt): each colour premultiplied as a picture stores it (red, green,
 * blue, alpha, 0 … 255; rain's then snow's, as [readPixel] tries them, a see-through one out of reach), and what each
 * stands for (0 … 255, as [strengths] reads it) in the rain layer and in the snow layer.
 */
fun paletteForChip(): Triple<FloatArray, FloatArray, FloatArray> {
    val all = RAIN.map { it.toInt() } + SNOW.map { it.toInt() }
    val pal = FloatArray(all.size * 4); val rain = FloatArray(all.size); val snow = FloatArray(all.size)
    for ((i, c) in all.withIndex()) {
        val a = c ushr 24
        if (a == 0) { for (k in 0..3) pal[i * 4 + k] = -1000f; continue }
        pal[i * 4] = ((c shr 16) and 0xFF) * a / 255f; pal[i * 4 + 1] = ((c shr 8) and 0xFF) * a / 255f
        pal[i * 4 + 2] = (c and 0xFF) * a / 255f; pal[i * 4 + 3] = a.toFloat()
        val reading = if (i < RAIN.size) i else (i - RAIN.size) or SNOWY
        val v = Math.round(strength(reading) * 255).toFloat()
        if (i < RAIN.size) rain[i] = v else snow[i] = v
    }
    return Triple(pal, rain, snow)
}

/** How strong a reading is (0 … 1), for rain or for snow (snow shows weaker on radar, so its scale tops out sooner). */
fun strength(reading: Int): Float {
    if (reading < 0) return 0f
    val dbz = (reading and 0xFF) - 10
    return (if (reading and SNOWY != 0) (dbz + 2) / 40f else (dbz - 2) / 58f).coerceIn(0f, 1f)
}

/** [pixels] with only the rain left (or only the snow, [snow]): the radar's Original style draws each layer this way. */
fun keepOnly(pixels: IntArray, snow: Boolean) {
    val reader = PixelReader()
    for (i in pixels.indices) {
        val p = pixels[i]
        if (p ushr 24 == 0) continue
        val r = reader.read(p)
        if (r < 0 || (r and SNOWY != 0) != snow) pixels[i] = 0
    }
}

/** A tile address with only its rain, or snow, kept ([Tiles] does it when the picture arrives). */
fun only(url: String, snow: Boolean) = url + if (snow) "#snow" else "#rain"

/** RainViewer's colour (opaque RGB) for [dbz] (-10 … 74) of rain, or of [snow]. */
fun originalColor(dbz: Int, snow: Boolean): Int = (if (snow) SNOW else RAIN)[(dbz + 10).coerceIn(0, RAIN.size - 1)].toInt() and 0xFFFFFF

// Universal Blue, from -10 dBZ, a step a dBZ (alpha first)
private val RAIN = longArrayOf(
    0x14636159, 0x1966635A, 0x1E69665C, 0x246C685D, 0x296F6B5F, 0x2E726E61, 0x34757062, 0x39787364,
    0x3E7C7565, 0x447F7867, 0x49827B69, 0x4E857D6A, 0x5488806C, 0x598B826D, 0x5E8E856F, 0x64928871,
    0x6E9E9375, 0x78AA9E79, 0x82B6A97E, 0x8CC2B482, 0x96CEC087, 0xA0D2C48B, 0xAAD6C88F, 0xB4DACC93,
    0xBEDED097, 0xFF88DDEE, 0xFF6CD1EB, 0xFF51C5E8, 0xFF36BAE5, 0xFF1BAEE2, 0xFF00A3E0, 0xFF009AD5,
    0xFF0091CA, 0xFF0088BF, 0xFF007FB4, 0xFF0077AA, 0xFF0070A3, 0xFF00699C, 0xFF006295, 0xFF005B8E,
    0xFF005588, 0xFF005180, 0xFF004E78, 0xFF004A70, 0xFF004768, 0xFFFFEE00, 0xFFFFE000, 0xFFFFD200,
    0xFFFFC500, 0xFFFFB700, 0xFFFFAA00, 0xFFFF9F00, 0xFFFF9500, 0xFFFF8B00, 0xFFFF8100, 0xFFFF4400,
    0xFFF23600, 0xFFE62800, 0xFFD91B00, 0xFFCD0D00, 0xFFC10000, 0xFFA80000, 0xFF8F0000, 0xFF760000,
    0xFF5D0000, 0xFFFFAAFF, 0xFFFF9FFF, 0xFFFF95FF, 0xFFFF8BFF, 0xFFFF81FF, 0xFFFF77FF, 0xFFFF6CFF,
    0xFFFF62FF, 0xFFFF58FF, 0xFFFF4EFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF,
    0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF,
)
private val SNOW = longArrayOf(
    0x00CFFFFF, 0x0CCEFFFF, 0x19CDFFFF, 0x26CCFFFF, 0x33CBFFFF, 0x3FCBFFFF, 0x4CCAFFFF, 0x59C9FFFF,
    0x66C8FFFF, 0x72C7FFFF, 0x7FC7FFFF, 0x8CC6FFFF, 0x99C5FFFF, 0xA5C4FFFF, 0xB2C3FFFF, 0xBFC3FFFF,
    0xCCC2FFFF, 0xD8C1FFFF, 0xE5C0FFFF, 0xF2BFFFFF, 0xFFBFFFFF, 0xFFB8F8FF, 0xFFB2F2FF, 0xFFABEBFF,
    0xFFA5E5FF, 0xFF9FDFFF, 0xFF98D8FF, 0xFF92D2FF, 0xFF8BCBFF, 0xFF85C5FF, 0xFF7FBFFF, 0xFF78B8FF,
    0xFF72B2FF, 0xFF6BABFF, 0xFF65A5FF, 0xFF5F9FFF, 0xFF5B9BFF, 0xFF5898FF, 0xFF5595FF, 0xFF5292FF,
    0xFF4F8FFF, 0xFF4B8BFF, 0xFF4888FF, 0xFF4585FF, 0xFF4282FF, 0xFF3F7FFF, 0xFF3B7BFF, 0xFF3878FF,
    0xFF3575FF, 0xFF3272FF, 0xFF2F6FFF, 0xFF2B6BFF, 0xFF2868FF, 0xFF2565FF, 0xFF2262FF, 0xFF1F5FFF,
    0xFF1B5BFF, 0xFF1858FF, 0xFF1555FF, 0xFF1252FF, 0xFF0F4FFF, 0xFF0C4BFF, 0xFF0948FF, 0xFF0645FF,
    0xFF0242FF, 0xFF003FFF, 0xFF003BFF, 0xFF0038FF, 0xFF0035FF, 0xFF0032FF, 0xFF002FFF, 0xFF002BFF,
    0xFF0028FF, 0xFF0025FF, 0xFF0022FF, 0xFF001FFF, 0xFF001BFF, 0xFF0018FF, 0xFF0015FF, 0xFF0012FF,
    0xFF000FFF, 0xFF000CFF, 0xFF0009FF, 0xFF0006FF, 0xFF0002FF,
)

/** How strong the rain (or [snow]) is at each RainViewer pixel ([px]): 0 … 255, 0 where clear or the other kind. */
fun strengths(px: IntArray, snow: Boolean): ByteArray {
    val reader = PixelReader()
    return ByteArray(px.size) { i ->
        val p = px[i]
        if (p ushr 24 == 0) 0 else {
            val r = reader.read(p)
            if (r < 0 || (r and SNOWY != 0) != snow) 0 else (strength(r) * 255).roundToInt().toByte()
        }
    }
}
