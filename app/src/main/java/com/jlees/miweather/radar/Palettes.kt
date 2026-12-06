// The radar's colours (Settings › Radar › Colors): a pack colours every layer mi. draws itself (rain and snow
// in Smooth, and temperature; the wind map is drawn uncoloured, so it has no ramp), from built-in packs or the app's own colours. Each layer's colours are a ramp from
// its least to its most, and the radar's key shows the ramp in use, so any pack can be read.
package com.jlees.miweather.radar

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.jlees.miweather.data.RadarColors
import kotlin.math.roundToInt

/** Colours along 0 … 1: [colors] (RGB) at [stops], blended between; below the first stop, the first. */
class Ramp(val stops: FloatArray, val colors: IntArray) {
    /** The colour at [t] (opaque ARGB). */
    fun at(t: Float): Int {
        val k = (1 until stops.size).firstOrNull { t <= stops[it] } ?: return 0xFF shl 24 or (colors.last() and 0xFFFFFF)
        if (t <= stops[0]) return 0xFF shl 24 or (colors[0] and 0xFFFFFF)
        val span = stops[k] - stops[k - 1]
        val f = if (span <= 0f) 1f else ((t - stops[k - 1]) / span).coerceIn(0f, 1f)
        fun ch(c: Int, s: Int) = (c shr s) and 0xFF
        fun mix(s: Int) = (ch(colors[k - 1], s) + (ch(colors[k], s) - ch(colors[k - 1], s)) * f).roundToInt()
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }
}

/** A pack: a ramp for each coloured layer. Rain and snow run over their strength (0 … 1), temperature over -15 … 38 °C. */
class RadarPalette(val rain: Ramp, val snow: Ramp, val temp: Ramp)

/** Where a temperature (°C) sits on its ramp. */
fun tempOnRamp(c: Double) = ((c + 15) / 53).toFloat()

/** The temperatures the ramp's ends stand for, for the key. */
const val TEMP_LOW = -15.0
const val TEMP_HIGH = 38.0

// rain: a trace (0.05, about 5 dBZ), 15, 30, 35, 40, 45, 50 and 60 dBZ (red from 45, as weather services draw it); snow
// from a trace to the heaviest; temperature stops at -15, 0, 10, 18, 24, 30, 38 °C
private val RAIN_AT = floatArrayOf(0.05f, 0.22f, 0.48f, 0.57f, 0.66f, 0.74f, 0.83f, 1f)
private val SNOW_AT = floatArrayOf(0.05f, 0.35f, 0.6f, 0.8f, 1f)
private val TEMP_AT = floatArrayOf(0f, 0.283f, 0.472f, 0.623f, 0.736f, 0.849f, 1f)

private fun pack(rain: IntArray, snow: IntArray, temp: IntArray) =
    RadarPalette(Ramp(RAIN_AT, rain), Ramp(SNOW_AT, snow), Ramp(TEMP_AT, temp))

private val CLASSIC = pack(
    intArrayOf(0xA5E8A5, 0x3FB65A, 0x1F8F4A, 0xF2D24A, 0xF5A13A, 0xE8483C, 0xB5172F, 0xD13BB0),
    intArrayOf(0xE6F2FF, 0xB3D4FF, 0x6FA4FF, 0x4A6BEA, 0x7B4FE0),
    intArrayOf(0x5C6BC0, 0x42A5F5, 0x26C6DA, 0x9CCC65, 0xFFCA28, 0xFF7043, 0xE53935),
)
private val OCEAN = pack(
    intArrayOf(0xB3E5FC, 0x4FC3F7, 0x039BE5, 0x01579B, 0x3949AB, 0x6A1B9A, 0xAD1457, 0xF06292),
    intArrayOf(0xF3E5F5, 0xE1BEE7, 0xBA68C8, 0x8E24AA, 0x4A148C),
    intArrayOf(0x1A237E, 0x1565C0, 0x0097A7, 0x4DB6AC, 0xB2DFDB, 0xF8BBD0, 0xEC407A),
)
private val SUNSET = pack(
    intArrayOf(0xFFF3B0, 0xFFD166, 0xFFB347, 0xF4845F, 0xE63946, 0xC9184A, 0xB5179E, 0x7209B7),
    intArrayOf(0xFFFFFF, 0xFFD6E8, 0xF7A8C4, 0xC77DFF, 0x7B2CBF),
    intArrayOf(0x3A0CA3, 0x7209B7, 0xB5179E, 0xF72585, 0xF4845F, 0xFFB347, 0xFFE066),
)
// teal and green through violet to pink, as the northern lights
private val AURORA = pack(
    intArrayOf(0x9BE7D8, 0x4FD1B5, 0x22B07D, 0x2E8BC0, 0x5B5BD6, 0x8E44C9, 0xC2338F, 0xF26BB5),
    intArrayOf(0xE8F7FF, 0xB8E4F5, 0x7CC8EB, 0x7A8BE0, 0x9B5DE5),
    intArrayOf(0x2D1E6B, 0x3F51B5, 0x1E9C9A, 0x4FD1B5, 0xC6E377, 0xF7B267, 0xF25F5C),
)
// pale yellow through orange and red to deep crimson, as television radar drew it
private val HEAT = pack(
    intArrayOf(0xFFF5B8, 0xFFE066, 0xFFC233, 0xFF9A1F, 0xFF6A13, 0xE8340E, 0xB3122E, 0x6B0F3A),
    intArrayOf(0xFFFFFF, 0xE9E5FF, 0xC5B8FF, 0x9C86F5, 0x6E54D9),
    intArrayOf(0x3B4CC0, 0x6F92F3, 0xAAC7FD, 0xF6CDB5, 0xF39878, 0xD9534A, 0xB40426),
)
// bright and saturated: cyan, lime, yellow, orange, red, magenta, each step plain against the last
private val VIVID = pack(
    intArrayOf(0x7DF9FF, 0x00E5FF, 0x00E676, 0xC6FF00, 0xFFEA00, 0xFF9100, 0xFF1744, 0xF500F5),
    intArrayOf(0xFFFFFF, 0xB3E5FC, 0x40C4FF, 0x448AFF, 0x7C4DFF),
    intArrayOf(0x651FFF, 0x2979FF, 0x00E5FF, 0x00E676, 0xFFEA00, 0xFF9100, 0xFF1744),
)
// viridis: even steps of lightness, and read alike by every kind of colour vision
private val COLORBLIND = pack(
    intArrayOf(0x46327E, 0x3E4A89, 0x31688E, 0x26828E, 0x1F9E89, 0x35B779, 0x6ECE58, 0xFDE725),
    intArrayOf(0x3B528B, 0x2C728E, 0x21918C, 0x5EC962, 0xFDE725),
    intArrayOf(0x440154, 0x3B528B, 0x2C728E, 0x21918C, 0x5EC962, 0xA0DA39, 0xFDE725),
)

/** The pack for [choice]; Theme is made from the app's colours ([cs]), each ramp from its quietest to its strongest. */
fun paletteOf(choice: RadarColors, cs: ColorScheme): RadarPalette = when (choice) {
    RadarColors.CLASSIC -> CLASSIC
    RadarColors.OCEAN -> OCEAN
    RadarColors.SUNSET -> SUNSET
    RadarColors.AURORA -> AURORA
    RadarColors.HEAT -> HEAT
    RadarColors.VIVID -> VIVID
    RadarColors.COLORBLIND -> COLORBLIND
    RadarColors.THEME -> {
        fun c(vararg cols: Int): IntArray = IntArray(cols.size) { cols[it] and 0xFFFFFF }
        fun androidx.compose.ui.graphics.Color.i() = toArgb()
        val p = cs.primary; val s = cs.secondary; val t = cs.tertiary; val e = cs.error
        val pc = cs.primaryContainer; val sc = cs.secondaryContainer; val tc = cs.tertiaryContainer
        pack(
            c(pc.i(), lerp(pc, p, 0.5f).i(), p.i(), lerp(p, t, 0.5f).i(), t.i(), lerp(t, e, 0.5f).i(), e.i(), lerp(e, androidx.compose.ui.graphics.Color.White, 0.35f).i()),
            c(sc.i(), lerp(sc, s, 0.5f).i(), s.i(), lerp(s, cs.inversePrimary, 0.5f).i(), cs.inversePrimary.i()),
            c(p.i(), lerp(p, s, 0.5f).i(), s.i(), lerp(s, tc, 0.5f).i(), tc.i(), t.i(), e.i()),
        )
    }
}

/** RainViewer's own scale (the Original style's), as a ramp over the same strengths, for the key. */
fun originalRamp(snow: Boolean): Ramp {
    val dbz = intArrayOf(5, 15, 25, 35, 45, 55, 65)
    // strength (dbz - 2) / 58 for rain, (dbz + 2) / 40 for snow, as strength() reads them
    val at = FloatArray(dbz.size) { if (snow) ((dbz[it] + 2) / 40f).coerceAtMost(1f) else ((dbz[it] - 2) / 58f).coerceAtMost(1f) }
    return Ramp(at, IntArray(dbz.size) { originalColor(dbz[it], snow) })
}

/**
 * A little radar for a pack's preview (Settings › Radar › Colors, and the key's choice on the radar): a squall line
 * curving across, heavier at its middle, a strong cell in it, and two small showers, as strengths (0 … 1), [PREVIEW_W]
 * × [PREVIEW_H]; drawn in each pack's rain colours, so you see the radar as it would look.
 */
val PREVIEW_FIELD: FloatArray by lazy {
    fun g(x: Float, y: Float, cx: Float, cy: Float, s: Float) = kotlin.math.exp(-((x - cx) * (x - cx) + (y - cy) * (y - cy)) / s)
    FloatArray(PREVIEW_W * PREVIEW_H) { k ->
        val x = (k % PREVIEW_W) / PREVIEW_W.toFloat(); val y = (k / PREVIEW_W) / PREVIEW_H.toFloat()
        val bend = 0.38f + 0.22f * kotlin.math.sin(x * 3.4f)
        val line = kotlin.math.exp(-(y - bend) * (y - bend) / 0.011f) * (0.45f + 0.4f * kotlin.math.exp(-(x - 0.55f) * (x - 0.55f) / 0.04f))
        val cell = 0.95f * g(x, y, 0.55f, bend + 0.02f, 0.004f)
        val showers = 0.4f * g(x, y, 0.18f, 0.82f, 0.004f) + 0.3f * g(x, y, 0.86f, 0.8f, 0.003f)
        (maxOf(line, cell) + showers).coerceIn(0f, 1f)
    }
}
const val PREVIEW_W = 72
const val PREVIEW_H = 48
