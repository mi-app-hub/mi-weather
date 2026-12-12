// The living sky behind the home page (the user's ask, 2026-12-06; Look & Feel › Living Sky, with Color Style › Weather):
// the weather now at the place showing, drawn over the sky's colour: clouds as thick as its cloud cover, rain or snow as
// hard as it's falling, fog, stars on a clear night, the sun's light, a storm's flash (what shows: skyLook, Rules.kt). It's
// there while the page is scrolled to the top (its header open), fading away as you scroll down and back as you return,
// moving on while it fades (the user's asks, 2026-12-06).
package com.jlees.miweather.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.Current
import com.jlees.miweather.weather.skyLook
import kotlin.math.PI
import kotlin.math.sin

/**
 * A storm's flash now (0 … 1): twice in quick succession every 9 seconds, by the clock, so the sky and the temperature
 * (HeroTemperature) light up together.
 */
fun stormFlash(): Float {
    val p = (android.os.SystemClock.uptimeMillis() % 9000) / 1000f
    // (and one fired by shaking the temperature in a storm, Play: the same two strokes, from then)
    val d = playNow() - tappedFlash
    return maxOf(flashAt(p - 1.2f), flashAt(d))
}

/** A flash's two strokes, [s] seconds in. */
private fun flashAt(s: Float) = when { s < 0f -> 0f; s <= 0.1f -> 1f - s / 0.1f; s in 0.25f..0.35f -> 0.6f; else -> 0f }

private var tappedFlash = -100f

/** The temperature shaken in a storm fires its flash now (Play, HeroEffects.kt), at most once every 4 seconds. */
fun flashNow() { val now = playNow(); if (now - tappedFlash > 4f) tappedFlash = now }

/** Whether the home page is wholly behind a sheet (the radar, Settings, a page): nothing of it moves then, unseen. */
val LocalHomeCovered = compositionLocalOf { false }

/**
 * Seconds ticking while [moving], [fps] times a second at most (for effects to read as they draw, so nothing
 * recomposes); held still otherwise. A 120 Hz screen would otherwise have everything drawn 120 times a second: rain
 * looks the same at 60, and clouds, fog, stars and the sun's rays (a few pixels a second) at 30, for half and a quarter
 * of the work.
 */
@Composable
internal fun rememberSeconds(moving: Boolean, fps: Int): () -> Float {
    val t = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(moving, fps) {
        if (!moving) return@LaunchedEffect
        // (on the clock's own steps of a 60th or 30th of a second, the same for every clock: two counting from their own
        // first frames could tick on alternate frames of a 120 Hz screen, so the window drew at its full rate)
        // (or a whole step since the last, less a frame's wobble: a screen a touch over 60 Hz put two frames in one step and
        // skipped a tick now and then)
        val step = 1_000_000_000L / fps
        var last = 0L; var at = -1L
        while (true) withFrameNanos { n ->
            val b = n / step
            if (at < 0) { at = b; last = n } else if (b != at || n - last >= step - 2_000_000L) { t.floatValue += ((n - last) / 1e9f).coerceAtMost(0.1f); at = b; last = n }
        }
    }
    return remember { { t.floatValue } }
}

/**
 * Each cloud drawn once into a picture of its own (its puffs on a flat base, lit on top and shaded underneath), then
 * only placed each frame at its strength: a layer made for every cloud every frame, so its puffs didn't darken where
 * they overlap, was the dearest thing in the sky. Made again when the screen's width or the theme changes.
 */
private class CloudPictures {
    private val pictures = arrayOfNulls<androidx.compose.ui.graphics.ImageBitmap>(5)
    private var madeWidth = 0f; private var madeDark = false
    /** Cloud [i]'s picture, [w] px across its base ([k] its own shape): 1.2 [w] wide, 0.65 [w] tall, the base's middle at (0.6, 0.5) [w]. */
    fun of(i: Int, w: Float, k: Float, ink: Color, shade: Color, width: Float, dark: Boolean, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.ImageBitmap {
        if (madeWidth != width || madeDark != dark) { pictures.fill(null); madeWidth = width; madeDark = dark }
        return pictures[i] ?: androidx.compose.ui.graphics.ImageBitmap((w * 1.2f).toInt().coerceAtLeast(1), (w * 0.65f).toInt().coerceAtLeast(1)).also { image ->
            val x = w * 0.6f; val y = w * 0.5f
            androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(density, androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(image), androidx.compose.ui.geometry.Size(w * 1.2f, w * 0.65f)) {
                val shape = Brush.verticalGradient(0f to ink, 1f to lerp(ink, shade, 0.55f), startY = y - w * 0.45f, endY = y + w * 0.1f)
                drawRoundRect(shape, Offset(x - w * 0.5f, y - w * 0.13f), androidx.compose.ui.geometry.Size(w, w * 0.22f), androidx.compose.ui.geometry.CornerRadius(w * 0.11f))
                drawCircle(shape, w * 0.17f * k, Offset(x - w * 0.25f, y - w * 0.1f))
                drawCircle(shape, w * 0.25f, Offset(x - w * 0.02f, y - w * 0.19f * k))
                drawCircle(shape, w * 0.16f / k, Offset(x + w * 0.25f, y - w * 0.08f))
            }
            pictures[i] = image
        }
    }
}

/**
 * The sky's gradients, made once for a size and theme and placed by moving the canvas (the sun's bloom, its rays, fog's
 * veil and banks were made anew every frame). [at] brings them up to date.
 */
private class SkyBrushes {
    private var w = -1f; private var h = -1f; private var dark = false
    lateinit var bloom: Brush; lateinit var veil: Brush
    /** Ray i's widths k (i * 3 + k): each along +x from the origin, its own length, faint at full strength (drawn with alpha). */
    val rays = arrayOfNulls<Brush>(21)
    /** Fog bank i: a radial fade round the origin, its radius. */
    val banks = arrayOfNulls<Brush>(7)

    fun at(w: Float, h: Float, dark: Boolean, light: Color, ink: Color, seeds: List<FloatArray>) {
        if (w == this.w && h == this.h && dark == this.dark) return
        this.w = w; this.h = h; this.dark = dark
        bloom = Brush.radialGradient(listOf(light, light.copy(alpha = 0f)), Offset.Zero, w * 0.75f)
        veil = Brush.verticalGradient(0f to ink.copy(alpha = 0.16f), 0.7f to ink.copy(alpha = 0.22f), 1f to ink.copy(alpha = 0f), startY = 0f, endY = h * 1.1f)
        for (i in 0 until 7) {
            val len = rayLength(h, seeds[70 + i])
            for (k in 0 until 3) rays[i * 3 + k] = Brush.linearGradient(listOf(light.copy(alpha = 1f / (1 + k)), light.copy(alpha = 0f)), Offset.Zero, Offset(len, 0f))
            banks[i] = Brush.radialGradient(listOf(ink, ink.copy(alpha = 0f)), Offset.Zero, bankRadius(w, seeds[60 + i]))
        }
    }
}

private fun rayLength(h: Float, s: FloatArray) = h * (1.0f + 0.5f * s[1])
private fun bankRadius(w: Float, s: FloatArray) = w * (0.45f + 0.25f * s[2] / 1.4f)

/**
 * The sky for the weather [now], over the top of the page, fading out by its middle; as strong as [shown] (the header's
 * openness). [sun]: how far through its day the sun is (0 sunrise … 1 sunset), null when it's down: on a clear or partly
 * cloudy day it's there, along its arc (the user's ask, 2026-12-06: a sunny day showed only clouds).
 */
@Composable
fun LivingSky(now: Current, shown: () -> Float, modifier: Modifier = Modifier, sun: Float? = null) {
    val ui = LocalUi.current
    val dark = ui.isDark
    val awake by remember { derivedStateOf { shown() > 0.01f } }
    // (what shows, by Rules.kt's skyLook)
    val look = skyLook(now)
    val storm = look.storm
    // (each part eased to what it's become, read as it's drawn: a new forecast or another
    // place brings the rain on and the stars out over a moment, where they switched at once)
    val rainS = eased(look.rain); val snowS = eased(look.snow); val fogS = eased(if (look.fog) 1f else 0f); val cloudsS = eased(look.clouds)
    val starsS = eased(if (look.stars) 1f else 0f); val sunS = eased(if (look.sun && sun != null) 1f else 0f)
    // (which side the sun's light comes from: kept while it fades out after dark)
    val sunSide = remember { floatArrayOf(0.25f) }
    if (sun != null) sunSide[0] = sun
    val moving = awake && onScreen() && !animationsOff() && !LocalHomeCovered.current && look.moves(sunUp = sun != null)
    // seconds of motion, ticking while any of it shows (moving on as it fades: the user's ask, 2026-12-06), on screen and
    // not behind a sheet, with animations on: what falls 60 times a second, what only drifts 30
    val t = rememberSeconds(moving, if (look.rain > 0f || look.snow > 0f) 60 else 30)
    // the same drops, flakes and stars every frame (and for every opening: the sky doesn't reshuffle)
    val seeds = remember { val r = java.util.Random(23); List(90) { floatArrayOf(r.nextFloat(), r.nextFloat(), 0.6f + r.nextFloat() * 0.8f) } }
    val cloudInk = if (dark) Color(0xFFC3CCD6) else Color.White
    val cloudShade = if (dark) Color(0xFF5E6B7A) else Color(0xFFB8C6D6)
    val cloudPictures = remember { CloudPictures() }
    val beam = remember { androidx.compose.ui.graphics.Path() }
    val brushes = remember { SkyBrushes() }
    val drop = if (dark) Color(0xFFBFD9F2) else Color(0xFF5B7EA3)
    val flake = if (dark) Color.White else Color(0xFFF4F8FC)
    Canvas(modifier.graphicsLayer { alpha = shown().coerceIn(0f, 1f) }) {
        if (shown() <= 0.01f) return@Canvas
        val time = t()
        val rain = rainS.value; val snow = snowS.value; val fog = fogS.value; val clouds = cloudsS.value; val stars = starsS.value; val sunlit = sunS.value
        val h = size.height * 0.55f
        // (a sunny yellow, as the rays are: the user's ask, 2026-12-06)
        val light = if (dark) Color(0xFFFFD45E) else Color(0xFFFFD86E)
        brushes.at(size.width, h, dark, light, cloudInk, seeds)
        // (everything fades out toward the page's middle, so the cards and rows below sit on the plain sky)
        fun fade(y: Float) = (1f - y / h).coerceIn(0f, 1f)
        if (stars > 0.01f) for (i in 0 until 40) {
            val sx = seeds[i][0]; val k = seeds[i][2]
            val y = seeds[i][1] * h * 0.8f
            val twinkle = 0.6f + 0.4f * sin((time * k * 0.4f + i) * 2 * PI).toFloat() // (slow: it blinked too fast)
            drawCircle(Color.White.copy(alpha = 0.7f * twinkle * fade(y) * (1f - clouds) * stars), (0.8f + k).dp.toPx() / 2, Offset(sx * size.width, y))
        }
        // the sun, by day in a clear or partly cloudy sky: no disc, only its light (the user's ask, 2026-12-06): a soft warm
        // bloom from the top corner on its side of the sky (the left in the morning, the right after noon) and faint rays
        // fanning out from it, their edges feathered (each drawn as a few widths, faint), breathing slowly
        if (sunlit > 0.01f) {
            val strong = (1f - clouds / 0.8f).coerceIn(0.3f, 1f) * sunlit
            val left = sunSide[0] < 0.5f
            val o = Offset(if (left) -size.width * 0.06f else size.width * 1.06f, -h * 0.12f)
            translate(o.x, o.y) { drawCircle(brushes.bloom, size.width * 0.75f, Offset.Zero, alpha = (if (dark) 0.16f else 0.3f) * strong) }
            for (i in 0 until 7) {
                val s = seeds[70 + i]
                // spread from steep to shallow, each swaying a degree and breathing on its own
                val deg = 18.0 + i * 9.5 + sin((time * 0.04f * s[2] + i) * 2 * PI) * 1.2
                val len = rayLength(h, s)
                val breathe = 0.6f + 0.4f * sin((time * 0.08f * s[2] + i * 1.7f) * 2 * PI).toFloat()
                val base = (if (dark) 0.05f else 0.085f) * strong * breathe
                // (each drawn along +x from the corner, the canvas turned to it: mirrored on the right)
                withTransform({ translate(o.x, o.y); rotate(if (left) deg.toFloat() else 180f - deg.toFloat(), Offset.Zero) }) {
                    // (three widths over each other, the widest faintest: a soft edge without a blur)
                    for (k in 0 until 3) {
                        val wid = size.width * (0.025f + 0.03f * s[0]) * (1f + k * 0.8f)
                        beam.reset()
                        beam.moveTo(0f, 0f)
                        beam.lineTo(len, wid)
                        beam.lineTo(len, -wid)
                        beam.close()
                        drawPath(beam, brushes.rays[i * 3 + k]!!, alpha = base)
                    }
                }
            }
        }
        // clouds: a few drifting along the top, more the cloudier: each puffs on a flat base, lit on top and shaded
        // underneath, a picture made once (CloudPictures: its puffs don't darken where they overlap); the nearer ones
        // bigger, brighter and quicker than those behind
        // (as many as the cloud cover on its way has got to; the newest of them fading in)
        val count = (clouds * 5 + 0.65f).toInt().coerceAtMost(5)
        for (i in 0 until count) {
            val s = seeds[40 + i]
            val near = (s[2] - 0.6f) / 0.8f // 0 far … 1 near
            val w = size.width * (0.26f + 0.24f * near)
            val x = ((s[0] * 1.5f + time * (0.006f + 0.012f * near)) % 1.5f - 0.25f) * size.width
            val y = h * (0.1f + 0.32f * s[1])
            val alpha = (0.1f + 0.14f * clouds) * (0.6f + 0.4f * near) * fade(y) * ((clouds * 5 - 0.5f - i) / 0.15f + 1f).coerceIn(0f, 1f)
            if (alpha <= 0.01f) continue
            // (each its own shape: 0.85 + 0.3 s[1])
            drawImage(cloudPictures.of(i, w, 0.85f + 0.3f * s[1], cloudInk, cloudShade, size.width, dark, this), Offset(x - w * 0.6f, y - w * 0.5f), alpha = alpha)
        }
        // rain: thin slanted streaks falling; snow: flakes drifting down and sideways
        if (rain > 0f) for (i in 0 until (20 + 50 * rain).toInt()) {
            val s = seeds[i % seeds.size]
            val len = (14 + 16 * rain).dp.toPx()
            val y = ((s[1] + time * (0.55f + 0.3f * rain) * s[2]) % 1f) * (h + len) - len
            val x = (s[0] * size.width + (i / seeds.size) * 37f) % size.width
            // (coming on or easing off: fainter under a drizzle's strength)
            drawLine(drop.copy(alpha = (0.18f + 0.22f * rain) * fade(y) * (rain * 4f).coerceAtMost(1f)), Offset(x, y), Offset(x - len * 0.18f, y + len), 1.2.dp.toPx(), StrokeCap.Round)
        }
        if (snow > 0f) for (i in 0 until (25 + 45 * snow).toInt()) {
            val s = seeds[i % seeds.size]
            val y = ((s[1] + time * 0.12f * s[2]) % 1f) * h
            val x = s[0] * size.width + sin((time * 0.16f * s[2] + i) * 2 * PI).toFloat() * 10.dp.toPx() // (a slow sway)
            drawCircle(flake.copy(alpha = 0.8f * fade(y) * (snow * 2f).coerceAtMost(1f)), (1.4f + 1.3f * s[2]).dp.toPx(), Offset(x, y))
        }
        // fog: filling the whole of it, the temperature in it too (the user's ask, 2026-12-06): a veil, and big soft banks
        // over it, all but still, drifting a little
        if (fog > 0.01f) {
            drawRect(brushes.veil, alpha = fog)
            for (i in 0 until 7) {
                val s = seeds[60 + i]
                val r = bankRadius(size.width, s)
                val cx = ((s[0] * 1.4f + time * 0.004f * s[2]) % 1.4f - 0.2f) * size.width
                val cy = h * (0.08f + 0.8f * s[1]) + sin((time * 0.05f + i) * 2 * PI).toFloat() * h * 0.02f
                val alpha = 0.2f * fade(cy * 0.6f) * fog
                withTransform({ translate(cx, cy); scale(1f, 0.42f, Offset.Zero) }) { drawCircle(brushes.banks[i]!!, r, Offset.Zero, alpha = alpha) }
            }
        }
        // a storm's flash now and then while it moves (at the same moment as the temperature's: stormFlash)
        if (storm && moving) {
            val k = stormFlash()
            if (k > 0f) drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.35f * k), 1f to Color.Transparent, startY = 0f, endY = h))
        }
    }
}

/** [v] eased to each new value over a moment, for reading as the sky's drawn (nothing composed again as it goes). */
@Composable
private fun eased(v: Float): State<Float> = androidx.compose.animation.core.animateFloatAsState(v, androidx.compose.animation.core.tween(450), label = "sky")
