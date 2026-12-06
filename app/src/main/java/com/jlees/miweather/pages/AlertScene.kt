// An alert's page, dressed for what it's about (the user's asks, 2026-12-06): behind its name, the weather it warns of,
// moving: a tornado's funnel turning under its wall cloud, a storm's lightning, a hurricane's bands wheeling, gusts
// streaking across, floodwater rising, surf breaking, heat shimmering, snow and blizzards, an avalanche, frost and
// icicles, fog, smoke, a fire's embers, dust, ash from a volcano, the ground shaking, the sea, a civil emergency's
// lights. Every kind NWS issues has one (Rules.kt's alertKind). Moving only while on screen, with animations on.
package com.jlees.miweather.pages

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import com.jlees.miweather.home.rememberSeconds
import com.jlees.miweather.ui.common.animationsOff
import com.jlees.miweather.ui.common.onScreen
import com.jlees.miweather.weather.AlertKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private const val TAU = (2 * PI).toFloat()

// one weather for every scene (the user's ask, 2026-12-06): the wind always blows to the right, and the rain, the same in
// every scene, leans with it; scenes differ only in how much of each there is
/** How far rain moves sideways for each step down, with the wind (to the right). */
private const val RAIN_LEAN = 0.3f
/** Rain's speed (heights a second) and its look. */
private const val RAIN_SPEED = 0.85f
private const val RAIN_ALPHA = 0.38f

/** The sky for [kind]: deep at the top, lighter below, so the page's words sit on it in white. */
private fun skyOf(kind: AlertKind): Pair<Color, Color> = when (kind) {
    AlertKind.TORNADO -> Color(0xFF151C18) to Color(0xFF55604F)
    AlertKind.HURRICANE -> Color(0xFF101A2A) to Color(0xFF3B5470)
    AlertKind.STORM -> Color(0xFF14142E) to Color(0xFF3A3F6E)
    AlertKind.WIND -> Color(0xFF1F3347) to Color(0xFF4F6E8A)
    AlertKind.FLOOD -> Color(0xFF12303A) to Color(0xFF2F6474)
    AlertKind.SURF -> Color(0xFF0D2A40) to Color(0xFF2B6C8E)
    AlertKind.HEAT -> Color(0xFF5A1E0E) to Color(0xFFC2541E)
    AlertKind.SNOW, AlertKind.AVALANCHE -> Color(0xFF243246) to Color(0xFF6C84A3)
    AlertKind.BLIZZARD -> Color(0xFF3A4656) to Color(0xFF8C9AAD)
    AlertKind.ICE, AlertKind.COLD -> Color(0xFF17304A) to Color(0xFF5A8DB5)
    AlertKind.FOG -> Color(0xFF2E3338) to Color(0xFF6D747B)
    AlertKind.FIRE -> Color(0xFF2B0E08) to Color(0xFF8A2A12)
    AlertKind.SMOKE -> Color(0xFF3A2E28) to Color(0xFF8A7466)
    AlertKind.DUST -> Color(0xFF4A3622) to Color(0xFF9C7A50)
    AlertKind.VOLCANO -> Color(0xFF241A18) to Color(0xFF6A4A3C)
    AlertKind.EARTHQUAKE -> Color(0xFF2A2420) to Color(0xFF6E5E50)
    AlertKind.MARINE -> Color(0xFF0E2238) to Color(0xFF2E5378)
    AlertKind.CIVIL -> Color(0xFF1C1E2A) to Color(0xFF3C4058)
    AlertKind.OTHER -> Color(0xFF26303C) to Color(0xFF52627A)
}

/** The scrim at the bottom of every scene, under the page's words. */
private val SCRIM = Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))

/** The kinds whose scenes only drift, glow or pulse: drawn 30 times a second, where what falls, blows or shakes is drawn 60. */
private val SLOW = setOf(AlertKind.FOG, AlertKind.SMOKE, AlertKind.VOLCANO, AlertKind.CIVIL, AlertKind.OTHER)

/**
 * What a scene keeps between frames, so a frame makes next to nothing anew: one path to draw every changing shape
 * with, and the shapes that never change (a gust's curve and its fade, a hurricane's arms, the funnel's shading), made
 * once for the card's size.
 */
private class Kit {
    val path = Path()
    class Gust(val path: Path, val brush: Brush, val stroke: Stroke)
    var gusts = emptyList<Gust>(); private set
    var arms = emptyList<Path>(); private set
    var wide = Stroke(1f); private set
    var mid = Stroke(1f); private set
    var thin = Stroke(1f); private set
    // (the rest a scene draws that only its size decides: made here once, not a new shader or stroke every frame)
    var band = Stroke(1f); private set
    var line = Stroke(1f); private set
    var crack = Stroke(1f); private set
    var boltGlow = Stroke(1f); private set
    var boltCore = Stroke(1f); private set
    var funnelFill: Brush = SolidColor(Color.Transparent); private set
    var funnelEdge: Brush = SolidColor(Color.Transparent); private set
    var sunGlow: Brush = SolidColor(Color.Transparent); private set
    var slope = Path(); private set
    var slopeFill: Brush = SolidColor(Color.Transparent); private set
    var cone = Path(); private set
    var coneFill: Brush = SolidColor(Color.Transparent); private set
    var crater: Brush = SolidColor(Color.Transparent); private set
    val random = java.util.Random()
    private var madeFor = Size.Unspecified

    fun fit(scope: DrawScope, seeds: List<FloatArray>) = with(scope) {
        if (madeFor == size) return@with
        madeFor = size
        gusts = List(20) { i ->
            val s = seeds[i]; val len = size.width * (0.18f + 0.18f * s[2])
            Gust(Path().apply { moveTo(0f, 0f); quadraticTo(len * 0.5f, -10f * density * s[2], len, 4f * density) },
                Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.8f), Color.Transparent), 0f, len),
                Stroke((2f + 2f * s[1]) * density, cap = StrokeCap.Round))
        }
        // (a hurricane's arms, about its eye at the origin)
        arms = List(4) { arm ->
            Path().apply {
                for (k in 0..60) {
                    val f = k / 60f; val a = arm * TAU / 4 + f * TAU * 0.9f; val r = size.width * (0.06f + 0.6f * f)
                    if (k == 0) moveTo(cos(a) * r, sin(a) * r * 0.8f) else lineTo(cos(a) * r, sin(a) * r * 0.8f)
                }
            }
        }
        wide = Stroke(26f * density, cap = StrokeCap.Round); mid = Stroke(8f * density, cap = StrokeCap.Round); thin = Stroke(1.8f * density, cap = StrokeCap.Round)
        band = Stroke(3f * density); line = Stroke(2f * density); crack = Stroke(4f * density, cap = StrokeCap.Round)
        boltGlow = Stroke(7f * density, cap = StrokeCap.Round); boltCore = Stroke(2.5f * density, cap = StrokeCap.Round)
        val ground = size.height * TORNADO_GROUND; val funnel = size.width * 0.222f
        funnelFill = Brush.verticalGradient(listOf(Color(0xFF39433A), Color(0xFF7B847A), Color(0xFF9A9284)), 0f, ground)
        // (about the card's middle: drawn moved along with the funnel's sway)
        funnelEdge = Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.35f)), size.width / 2 - funnel, size.width / 2 + funnel)
        sunGlow = Brush.radialGradient(listOf(Color(0xFFFFE3A0).copy(alpha = 0.8f), Color(0xFFFFA040).copy(alpha = 0.25f), Color.Transparent), sunAt(size), size.width * 0.55f)
        // (the slope's foot at the bottom left, rising to the right: the page's white title sits at the bottom left, and on
        // the light snow it was hard to read, about 2.6:1)
        slope = Path().apply { moveTo(size.width, size.height * 0.2f); lineTo(0f, size.height * 0.95f); lineTo(0f, size.height); lineTo(size.width, size.height); close() }
        slopeFill = Brush.verticalGradient(listOf(Color(0xFFEFF4FA), Color(0xFFB8C6D6)), size.height * 0.2f, size.height)
        val peak = peakOf(size)
        cone = Path().apply { moveTo(size.width * 0.05f, size.height); lineTo(peak.x - size.width * 0.06f, peak.y); lineTo(peak.x + size.width * 0.06f, peak.y); lineTo(size.width * 0.95f, size.height); close() }
        coneFill = Brush.verticalGradient(listOf(Color(0xFF3B2E28), Color(0xFF1A1412)), peak.y, size.height)
        crater = Brush.radialGradient(listOf(Color(0xFFFF7A2A).copy(alpha = 0.7f), Color.Transparent), peak, size.width * 0.06f)
    }
}

/** Where a tornado's ground is, as a share of the card's height. */
private const val TORNADO_GROUND = 0.86f
/** The sun's middle in a card of [size]. */
private fun sunAt(size: Size) = Offset(size.width * 0.85f, size.height * 0.12f)
/** A volcano's peak in a card of [size]. */
private fun peakOf(size: Size) = Offset(size.width * 0.5f, size.height * 0.55f)
/** The washes over everything (their shaders made once for the card's size, by Compose, as the brushes are kept). */
private val EMBER_GLOW = Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xFFFF6A1A).copy(alpha = 0.5f))
private val SMOKE_HAZE = Brush.verticalGradient(listOf(Color(0xFFB09080).copy(alpha = 0.15f), Color(0xFFB09080).copy(alpha = 0.4f)))
private val DUST_HAZE = Brush.verticalGradient(listOf(Color(0xFFD9B98A).copy(alpha = 0.15f), Color(0xFFD9B98A).copy(alpha = 0.4f)))

/** The scene behind an alert of [kind], filling [modifier]. */
@Composable
fun AlertScene(kind: AlertKind, modifier: Modifier) {
    // (still under the place search's results, which cover the page whole: it went on at 60 a second, unseen)
    val moving = onScreen() && !animationsOff() && !LocalPagesCovered.current
    val t = rememberSeconds(moving, if (kind in SLOW) 30 else 60)
    val seeds = remember { val r = java.util.Random(41); List(120) { floatArrayOf(r.nextFloat(), r.nextFloat(), 0.6f + r.nextFloat() * 0.8f) } }
    val sky = remember(kind) { skyOf(kind).let { (top, bottom) -> Brush.verticalGradient(listOf(top, bottom)) } }
    val kit = remember { Kit() }
    // (a layer of its own: its frames don't redraw what's beside it, the still icicles and the page's words)
    Canvas(modifier.graphicsLayer()) {
        drawRect(sky)
        kit.fit(this, seeds)
        val time = t()
        when (kind) {
            AlertKind.TORNADO -> { tornado(time, seeds, kit); rain(time, seeds, 45); flash(time, 9f, 0.25f) }
            AlertKind.HURRICANE -> { hurricane(time, kit); rain(time, seeds, 75); gusts(time, seeds, 10, kit) }
            AlertKind.STORM -> { clouds(time, seeds, 0.45f); rain(time, seeds, 75); lightning(time, 5.5f, kit) }
            AlertKind.WIND -> { clouds(time * 3, seeds, 0.2f); gusts(time, seeds, 20, kit) }
            AlertKind.FLOOD -> { rain(time, seeds, 50); water(time, 0.42f, kit.path) }
            AlertKind.SURF -> surf(time, seeds, kit.path)
            AlertKind.HEAT -> { sun(time, kit); shimmer(time, seeds, kit) }
            AlertKind.SNOW -> snow(time, seeds, 70, sideways = 0.5f)
            AlertKind.BLIZZARD -> { snow(time, seeds, 120, sideways = 4f); gusts(time, seeds, 12, kit) }
            AlertKind.AVALANCHE -> avalanche(time, seeds, kit)
            AlertKind.ICE -> { sparkles(time, seeds); rain(time, seeds, 30) }
            AlertKind.COLD -> { sparkles(time, seeds); snow(time, seeds, 18, sideways = 0.2f) }
            AlertKind.FOG -> fog(time, seeds, Color.White)
            AlertKind.FIRE -> embers(time, seeds)
            AlertKind.SMOKE -> { fog(time * 1.5f, seeds, Color(0xFF6E5E55)); drawRect(SMOKE_HAZE) }
            AlertKind.DUST -> { drawRect(DUST_HAZE); dust(time, seeds) }
            AlertKind.VOLCANO -> volcano(time, seeds, kit)
            AlertKind.EARTHQUAKE -> earthquake(time, seeds, kit)
            AlertKind.MARINE -> { gusts(time, seeds, 12, kit); water(time, 0.3f, kit.path) }
            AlertKind.CIVIL -> siren(time, kit)
            AlertKind.OTHER -> rings(time, kit)
        }
        drawRect(SCRIM)
    }
    // the icicles of ice and cold, still: on a canvas of their own, drawn once, not with every frame of what moves
    if (kind == AlertKind.ICE || kind == AlertKind.COLD) Canvas(modifier) { icicles(seeds) }
}

/** A soft round blob of each colour used, fading to nothing at its edge: made once, then only placed and stretched. */
private const val BLOB = 128
private val blobs = androidx.collection.MutableIntObjectMap<ImageBitmap>() // (by colour, unboxed: a lookup per oval per frame)
private fun blob(color: Color): ImageBitmap = blobs.getOrPut(color.copy(alpha = 1f).toArgb()) {
    ImageBitmap(BLOB, BLOB).also { image ->
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(image), Size(BLOB.toFloat(), BLOB.toFloat())) {
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 1f), Color.Transparent), center, BLOB / 2f), BLOB / 2f, center)
        }
    }
}

/**
 * A soft oval of [color] (as strong as its alpha) at [x], [y]: [r] across each way, [squash] as tall. Soft all the way
 * round: it was a round fade cut off flat by the oval's outline, so every cloud and fog bank had a hard edge top and
 * bottom; and a picture placed, not a fade made anew for each of them every frame.
 */
private fun DrawScope.softOval(color: Color, x: Float, y: Float, r: Float, squash: Float = 0.5f) =
    withTransform({ translate(x - r, y - r * squash); scale(2 * r / BLOB, 2 * r * squash / BLOB, Offset.Zero) }) { drawImage(blob(color), alpha = color.alpha) }

/** Dark clouds drifting along the top, as thick as [k]. */
private fun DrawScope.clouds(t: Float, seeds: List<FloatArray>, k: Float) {
    for (i in 0 until 7) {
        val s = seeds[i]
        val r = size.width * (0.22f + 0.14f * s[2])
        val x = ((s[0] + t * 0.01f * s[2]) % 1.3f - 0.15f) * size.width
        softOval(Color.Black.copy(alpha = k), x, size.height * (0.04f + 0.16f * s[1]), r)
    }
}

/**
 * Rain, the same in every scene: [n] streaks (how hard it rains) falling at one speed and leaning with the wind, to the
 * right, moving the way they lean.
 */
private fun DrawScope.rain(t: Float, seeds: List<FloatArray>, n: Int) {
    val len = 18f * density
    for (i in 0 until n) {
        val s = seeds[i % seeds.size]
        val y = ((s[1] + t * RAIN_SPEED * (0.85f + 0.3f * s[2])) % 1f) * (size.height + len) - len
        // (carried right as it falls, by as much as it leans)
        val x = ((s[0] * size.width + (i / seeds.size) * 41f + (y + len) * RAIN_LEAN) % size.width + size.width) % size.width
        drawLine(Color.White.copy(alpha = RAIN_ALPHA), Offset(x - len * RAIN_LEAN, y - len), Offset(x, y), 1.4f * density, StrokeCap.Round)
    }
}

/** A flash every [every] seconds or so: the sky lit for a moment, twice, as strong as [k]. */
private fun DrawScope.flash(t: Float, every: Float, k: Float) {
    val p = (t + every * 0.5f) % every // (half a turn in at the start: a scene held still, animations off, isn't held mid-flash)
    val a = when { p < 0.08f -> 1f - p / 0.08f; p in 0.18f..0.3f -> (1f - (p - 0.18f) / 0.12f) * 0.7f; else -> 0f }
    if (a > 0f) drawRect(Color.White.copy(alpha = k * a))
}

/** Lightning: every [every] seconds a jagged bolt from the clouds, somewhere new, with the sky flashing. */
private fun DrawScope.lightning(t: Float, every: Float, kit: Kit) {
    // (half a turn in at the start: a scene held still, animations off, isn't held with its bolt showing)
    val turn = ((t + every * 0.5f) / every).toInt(); val p = (t + every * 0.5f) % every
    if (p > 0.35f) return
    val a = if (p < 0.08f) 1f else if (p in 0.16f..0.26f) 0.8f else 0.25f
    drawRect(Color.White.copy(alpha = 0.3f * a))
    val r = kit.random.apply { setSeed(turn * 7919L) }
    var x = size.width * (0.2f + 0.6f * r.nextFloat()); var y = size.height * 0.08f
    val bolt = kit.path.apply { reset(); moveTo(x, y) }
    while (y < size.height * 0.9f) {
        x += (r.nextFloat() - 0.5f) * size.width * 0.12f; y += size.height * (0.06f + 0.06f * r.nextFloat())
        bolt.lineTo(x, y)
        // (a fork now and then)
        if (r.nextFloat() < 0.2f) drawLine(Color.White.copy(alpha = 0.6f * a), Offset(x, y), Offset(x + (r.nextFloat() - 0.5f) * size.width * 0.2f, y + size.height * 0.08f), 1.5f * density)
    }
    drawPath(bolt, Color(0xFFCBD7FF).copy(alpha = 0.5f * a), style = kit.boltGlow)
    drawPath(bolt, Color.White.copy(alpha = a), style = kit.boltCore)
}

/**
 * A tornado: a dark wall cloud turning overhead, a solid funnel tapering to the ground, swaying, with bands spiralling
 * down it, and a cloud of debris churning at its foot over the dark ground.
 */
private fun DrawScope.tornado(t: Float, seeds: List<FloatArray>, kit: Kit) {
    val funnel = kit.path
    val ground = size.height * TORNADO_GROUND
    // the ground, a darker strip
    drawRect(Color(0xFF1B211B).copy(alpha = 0.85f), Offset(0f, ground), Size(size.width, size.height - ground))
    // the wall cloud: a heavy, dark mass across the top, its underside turning
    val cloudY = size.height * 0.16f
    for (i in 0 until 9) {
        val s = seeds[i]
        val a = t * 0.15f + i * TAU / 9
        softOval(Color(0xFF0A0F0B).copy(alpha = 0.55f), size.width * 0.5f + cos(a) * size.width * (0.18f + 0.2f * s[0]), cloudY + sin(a) * size.height * 0.035f,
            size.width * (0.28f + 0.1f * s[2]), 0.35f)
    }
    // the funnel's centre line at height f (0 the card's top … 1 the ground), swaying and bending
    fun cx(f: Float) = size.width * 0.5f + sin(t * 0.45f) * size.width * 0.06f * f + sin(t * 1.1f + f * 3.5f) * size.width * 0.025f * f
    fun half(f: Float) = size.width * (0.2f * (1 - f).pow(1.7f) + 0.022f)
    val top = 0f // (from the very top of the card, out of the wall cloud)
    fun y(f: Float) = top + (ground - top) * f
    val steps = 28
    funnel.reset()
    funnel.moveTo(cx(0f) - half(0f), y(0f))
    for (k in 1..steps) { val f = k / steps.toFloat(); funnel.lineTo(cx(f) - half(f), y(f)) }
    for (k in steps downTo 0) { val f = k / steps.toFloat(); funnel.lineTo(cx(f) + half(f), y(f)) }
    funnel.close()
    drawPath(funnel, kit.funnelFill, alpha = 0.92f)
    // bands spiralling down it: arcs across the funnel, sliding down, lighter on the side turning toward you
    clipPath(funnel) {
        for (k in 0 until 14) {
            val f = ((k / 14f) + t * 0.22f) % 1f
            val w = half(f) * 2.2f; val yy = y(f)
            val shift = sin(t * 4f + k) * half(f) * 0.4f
            drawArc(Color(0xFFD6DCD2).copy(alpha = 0.22f + 0.14f * sin(t * 3f + k * 1.3f).let { it * it }), 200f, 140f, false,
                Offset(cx(f) - w / 2 + shift, yy - w * 0.12f), Size(w, w * 0.24f), style = kit.band)
        }
        // its edges darker, so it reads round
        translate(cx(0.5f) - size.width / 2) { drawRect(kit.funnelEdge, Offset(-size.width, 0f), Size(size.width * 3, size.height)) }
    }
    // the debris cloud at its foot: dust churning round, and bits flung out and around
    val fx = cx(1f)
    for (i in 0 until 6) {
        val a = t * 1.6f + i * TAU / 6
        softOval(Color(0xFF8A7F6C).copy(alpha = 0.45f), fx + cos(a) * size.width * 0.07f, ground - size.height * 0.02f + sin(a) * size.height * 0.015f, size.width * 0.09f, 0.45f)
    }
    for (i in 0 until 24) {
        val s = seeds[20 + i]
        val a = t * (2f + s[2]) + i * 0.7f
        val r = size.width * (0.04f + 0.12f * s[0])
        val h = size.height * (0.02f + 0.18f * s[1])
        drawRect(Color(0xFF4A4238).copy(alpha = 0.85f), Offset(fx + cos(a) * r, ground - h + sin(a) * r * 0.25f), Size((2f + 3f * s[2]) * density, (1.5f + 2f * s[1]) * density))
    }
}

/** A hurricane from above: spiral bands wheeling round a clear eye. */
private fun DrawScope.hurricane(t: Float, kit: Kit) {
    val c = Offset(size.width * 0.62f, size.height * 0.42f)
    withTransform({ translate(c.x, c.y); rotate(-t * 18f, Offset.Zero) }) {
        for (arm in kit.arms) {
            drawPath(arm, Color.White.copy(alpha = 0.16f), style = kit.wide)
            drawPath(arm, Color.White.copy(alpha = 0.22f), style = kit.mid)
        }
    }
    // the eye
    softOval(Color(0xFF0B1220).copy(alpha = 0.8f), c.x, c.y, size.width * 0.08f, 1f)
}

/**
 * Gusts, the same in every scene: [n] curved streaks racing right at a steady speed, brighter in bursts (the bursts
 * once sped them up and slowed them down, so they seemed to move, go back, and move again).
 */
private fun DrawScope.gusts(t: Float, seeds: List<FloatArray>, n: Int, kit: Kit) {
    val burst = 0.55f + 0.45f * sin(t * 0.9f).let { it * it }
    for (i in 0 until n) {
        val s = seeds[i]; val g = kit.gusts[i]
        translate(((s[0] + t * (0.45f + 0.45f * s[2])) % 1.6f - 0.3f) * size.width, size.height * (0.12f + 0.75f * s[1])) { drawPath(g.path, g.brush, alpha = burst, style = g.stroke) }
    }
}

/** Water rising to [level] of the height, in waves. */
private fun DrawScope.water(t: Float, level: Float, p: Path) {
    val rise = level + 0.03f * sin(t * 0.4f)
    for (k in 0 until 3) {
        val base = size.height * (1f - rise + k * 0.05f)
        p.apply {
            reset()
            moveTo(0f, size.height); lineTo(0f, base)
            var x = 0f
            while (x <= size.width) { lineTo(x, base + sin(x / size.width * 4 * PI.toFloat() + t * (1.2f + k * 0.4f) + k) * 7f * density); x += 8f * density }
            lineTo(size.width, size.height); close()
        }
        drawPath(p, Color(0xFF5FB0C8).copy(alpha = 0.28f + 0.12f * k))
    }
}

/**
 * Surf: big swells rolling in with the wind (to the right, their steep faces leading) and breaking, spray thrown up
 * off the crests of the furthest and falling back. (They rolled against the wind, steep side behind, and the spray
 * hung in a straight line above them, nowhere near a crest.)
 */
private fun DrawScope.surf(t: Float, seeds: List<FloatArray>, p: Path) {
    fun wrap(v: Float) = (v % 1f + 1f) % 1f
    // (a breaking wave's shape: a slow rise, a steep face)
    fun swell(u: Float) = if (u < 0.8f) (u / 0.8f).pow(2f) else 1f - (u - 0.8f) / 0.2f
    for (k in 0 until 4) {
        val base = size.height * (0.5f + k * 0.12f)
        val amp = (22f - k * 3f) * density
        val phase = t * (0.25f + k * 0.07f)
        p.reset()
        p.moveTo(0f, size.height); p.lineTo(0f, base - swell(wrap(-phase)) * amp)
        var x = 0f
        while (x <= size.width) { p.lineTo(x, base - swell(wrap(x / size.width * 2.2f - phase)) * amp); x += 6f * density }
        p.lineTo(size.width, size.height); p.close()
        drawPath(p, Color(0xFF3F8FB8).copy(alpha = 0.35f + 0.12f * k))
    }
    // spray: each drop thrown forward and up off one of the furthest swell's crests (where it is now), then falling
    val amp = 22f * density; val crest = wrap(0.8f + t * 0.25f)
    for (i in 0 until 30) {
        val s = seeds[i]
        val life = wrap(t * 0.8f * s[2] + s[0])
        val x = size.width * (crest + i % 3 - 1) / 2.2f + (s[1] - 0.5f) * 14f * density + life * 22f * density * s[2]
        val y = size.height * 0.5f - amp - sin(life * PI.toFloat()) * amp * 0.9f * s[2]
        drawCircle(Color.White.copy(alpha = 0.7f * (1 - life)), (1.2f + 1.5f * s[2]) * density, Offset(x, y))
    }
}

/** The sun's glare in the corner, breathing. */
private fun DrawScope.sun(t: Float, kit: Kit) {
    val c = sunAt(size); val r = size.width * 0.55f
    val k = 1f + 0.04f / 0.55f * sin(t * 0.6f) // (breathing: the one glow scaled, not a new one each frame)
    withTransform({ scale(k, k, c) }) { drawCircle(kit.sunGlow, r, c) }
}

/**
 * Heat rising: short wavering wisps climbing from the ground, each easing in and out. (They were lines the whole
 * height of the card, and read as weed growing, not air shimmering.)
 */
private fun DrawScope.shimmer(t: Float, seeds: List<FloatArray>, kit: Kit) {
    val p = kit.path
    for (i in 0 until 12) {
        val s = seeds[i]
        val life = (t * 0.16f * s[2] + s[1]) % 1f
        val x0 = size.width * (0.06f + 0.88f * s[0])
        var y = size.height * (1f - 0.7f * life); val top = y - size.height * 0.16f
        // (the waves travel up, as heat rises)
        fun x(y: Float) = x0 + sin(y / (14f * density) + t * 2.2f * s[2]) * 5f * density
        p.reset(); p.moveTo(x(y), y)
        while (y > top) { y -= 5f * density; p.lineTo(x(y), y) }
        drawPath(p, Color.White.copy(alpha = 0.3f * sin(life * PI.toFloat())), style = kit.thin)
    }
}

/** Snow: [n] flakes falling, blown [sideways]. */
private fun DrawScope.snow(t: Float, seeds: List<FloatArray>, n: Int, sideways: Float) {
    for (i in 0 until n) {
        val s = seeds[i % seeds.size]
        val y = ((s[1] + t * 0.12f * s[2] * (1 + sideways * 0.3f)) % 1f) * size.height
        val x = (((s[0] + t * 0.05f * sideways * s[2]) % 1f) * size.width + sin(t * 0.8f + i) * 6f * density + size.width) % size.width
        drawCircle(Color.White.copy(alpha = 0.85f), (1.4f + 1.4f * s[2]) * density, Offset(x, y))
    }
}

/** An avalanche: a white slope with snow pouring down it in a billowing cloud. */
private fun DrawScope.avalanche(t: Float, seeds: List<FloatArray>, kit: Kit) {
    // (down to the bottom corner, on the ground all along: it ended a little above it and seemed lifted off)
    drawPath(kit.slope, kit.slopeFill)
    for (i in 0 until 26) {
        val s = seeds[i]
        val f = (s[0] + t * 0.12f * s[2]) % 1f
        softOval(Color.White.copy(alpha = 0.8f), (1 - f) * size.width, size.height * (0.2f + 0.75f * f) - size.height * 0.1f * s[1], size.width * (0.05f + 0.08f * s[1] * f), 0.7f)
    }
    snow(t * 2f, seeds, 30, sideways = 2f)
}

/** Icicles hanging from the top edge (still). */
private fun DrawScope.icicles(seeds: List<FloatArray>) {
    val n = 16
    for (i in 0 until n) {
        val s = seeds[30 + i]
        val x = size.width * (i + 0.5f) / n; val w = size.width / n * 0.5f; val l = size.height * (0.06f + 0.14f * s[1])
        drawPath(Path().apply { moveTo(x - w / 2, 0f); lineTo(x + w / 2, 0f); lineTo(x, l); close() },
            Brush.verticalGradient(listOf(Color(0xFFE6F4FF).copy(alpha = 0.85f), Color(0xFFB8DFFF).copy(alpha = 0.3f)), 0f, l))
    }
}

/** Frost glinting here and there. */
private fun DrawScope.sparkles(t: Float, seeds: List<FloatArray>) {
    for (i in 0 until 18) {
        val s = seeds[i]
        val k = (0.5f + 0.5f * sin(t * 1.6f * s[2] + i)).let { it * it }
        val c = Offset(s[0] * size.width, size.height * (0.25f + 0.7f * s[1]))
        val r = (2f + 3f * s[2]) * density * k
        drawLine(Color.White.copy(alpha = 0.8f * k), c - Offset(r, 0f), c + Offset(r, 0f), 1.2f * density)
        drawLine(Color.White.copy(alpha = 0.8f * k), c - Offset(0f, r), c + Offset(0f, r), 1.2f * density)
    }
}

/** Fog (or smoke, in [color]): soft banks drifting. */
private fun DrawScope.fog(t: Float, seeds: List<FloatArray>, color: Color) {
    for (i in 0 until 8) {
        val s = seeds[i]
        val r = size.width * (0.4f + 0.25f * s[2])
        softOval(color.copy(alpha = 0.24f), ((s[0] * 1.4f + t * 0.012f * s[2]) % 1.4f - 0.2f) * size.width, size.height * (0.15f + 0.8f * s[1]), r)
    }
}

/** A fire's embers rising and flickering over a glow. */
private fun DrawScope.embers(t: Float, seeds: List<FloatArray>) {
    drawRect(EMBER_GLOW)
    for (i in 0 until 50) {
        val s = seeds[i]
        val y = size.height - ((s[1] + t * 0.15f * s[2]) % 1f) * size.height
        val x = s[0] * size.width + sin(t * 1.5f + i) * 10f * density
        val flicker = 0.5f + 0.5f * sin(t * 6f * s[2] + i)
        drawCircle(Color(0xFFFFB347).copy(alpha = 0.8f * flicker * (y / size.height)), (1.2f + 1.6f * s[2]) * density, Offset(x, y))
    }
}


/** Dust: grains streaming sideways. */
private fun DrawScope.dust(t: Float, seeds: List<FloatArray>) {
    for (i in 0 until 70) {
        val s = seeds[i % seeds.size]
        val x = ((s[0] + t * 0.15f * s[2]) % 1f) * size.width
        drawCircle(Color(0xFFF1DDB8).copy(alpha = 0.5f), (0.8f + s[2]) * density, Offset(x, size.height * s[1] + sin(t + i) * 4f * density))
    }
}

/** A volcano: its cone against the sky, a plume of ash billowing up and spreading, ash falling. */
private fun DrawScope.volcano(t: Float, seeds: List<FloatArray>, kit: Kit) {
    val peak = peakOf(size)
    for (i in 0 until 10) {
        val s = seeds[i]
        val f = (s[0] + t * 0.08f) % 1f
        // (ash grey, lighter than the sky behind it: near black, the plume couldn't be seen against it)
        softOval(Color(0xFF8A7C72).copy(alpha = 0.5f * (1 - f * 0.6f)), peak.x + (s[1] - 0.5f) * size.width * 0.5f * f + sin(t + i) * 8f, peak.y - f * size.height * 0.5f,
            size.width * (0.08f + 0.25f * f), 0.7f)
    }
    drawPath(kit.cone, kit.coneFill)
    drawCircle(kit.crater, size.width * 0.06f, peak)
    for (i in 0 until 50) {
        val s = seeds[i]
        val y = ((s[1] + t * 0.06f * s[2]) % 1f) * size.height
        drawCircle(Color(0xFF8C8178).copy(alpha = 0.6f), (0.8f + 0.8f * s[2]) * density, Offset(s[0] * size.width + sin(t * 0.5f + i) * 5f * density, y))
    }
}

/** An earthquake: the ground shaking, a crack opening across it. */
private fun DrawScope.earthquake(t: Float, seeds: List<FloatArray>, kit: Kit) {
    if (size.width <= 0f) return // (its crack steps by the width: none, and it never reached the end)
    val crack = kit.path
    val shake = sin(t * 30f) * 4f * density * (0.5f + 0.5f * sin(t * 0.8f)).let { it * it }
    translate(shake, 0f) {
        val ground = size.height * 0.6f
        drawRect(Color(0xFF4A3E34), Offset(-20f, ground), Size(size.width + 40f, size.height - ground))
        crack.apply {
            // (across the whole card, edge to edge, beyond the shake; jagged unevenly, long runs and short, deep and
            // shallow: evenly up and down, it read as a chart's line, not a crack)
            reset()
            moveTo(-20f, ground + size.height * 0.04f)
            var x = -20f; var k = 0
            while (x < size.width + 20f) {
                val s = seeds[50 + k % 40]
                x += size.width * (0.025f + 0.07f * s[0])
                lineTo(x, ground + size.height * (0.06f + (0.015f + 0.06f * s[1]) * (if (k++ % 2 == 0) 1 else -1) + 0.15f * x / size.width))
            }
        }
        drawPath(crack, Color(0xFF14100C), style = kit.crack)
        for (k in 0 until 3) drawLine(Color.White.copy(alpha = 0.15f), Offset(0f, ground - (k + 1) * 6f * density), Offset(size.width, ground - (k + 1) * 6f * density), 1f * density)
    }
}

/** A civil emergency: red and blue lights pulsing, as an emergency vehicle's. */
private fun DrawScope.siren(t: Float, kit: Kit) {
    val red = (sin(t * 6f) + 1) / 2
    softOval(Color(0xFFFF3B30).copy(alpha = 0.55f * red), size.width * 0.3f, size.height * 0.35f, size.width * 0.5f, 0.8f)
    softOval(Color(0xFF3D9BFF).copy(alpha = 0.55f * (1 - red)), size.width * 0.7f, size.height * 0.35f, size.width * 0.5f, 0.8f)
    rings(t, kit)
}

/** Something else: soft rings spreading from the middle. */
private fun DrawScope.rings(t: Float, kit: Kit) {
    for (k in 0 until 3) {
        val p = (t * 0.25f + k / 3f) % 1f
        drawCircle(Color.White.copy(alpha = 0.25f * (1 - p)), size.minDimension * 0.6f * p, center, style = kit.line)
    }
}
