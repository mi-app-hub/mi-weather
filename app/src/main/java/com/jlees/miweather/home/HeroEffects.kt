// The home header's temperature, dressed for the weather (the user's asks, 2026-12-06):
// HeroTemperature: rain running down the digits and off them, snow settled on their tops, icicles and a glaze in ice and
// hard frost, fog swallowing its base, a storm's flash, sunlight on its tops, warmth and shimmer in great heat (TempLook, Rules.kt;
// the type itself never changes). Each effect sits on the digits' own outline, read once from the glyphs (DigitShape).
// They move while the header is open and on screen with animations on, fading as it folds; folded into the bar, nothing.
package com.jlees.miweather.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.TempLook
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The digits' outline, column by column ([step] px apart): where each column's ink starts ([top]) and ends ([bottom]),
 * -1 where it has none, and how [solid] it is between (1: a stroke all the way). And the number itself, not the box of
 * each column (the user's ask, 2026-12-08: a drop running from a column's top to its bottom crossed the gaps and holes
 * between, in the air): its [strokes], every unbroken run of ink down a column that has ink a little way to either side
 * of it too, so what runs down one or sits on one is on the number all the way, clear of its edges. Read once from
 * the number drawn into a mask exactly as it's drawn on screen (the glyphs' outline, getPathForRange, covered the whole
 * box with this variable font, and the snow and icicles ran along its edges: found 2026-12-06).
 */
private class DigitShape(val width: Int, val height: Int, val step: Int, val top: IntArray, val bottom: IntArray, val solid: FloatArray, private val strokes: IntArray) {
    val inkTop = top.filter { it >= 0 }.minOrNull() ?: 0
    val inkBottom = bottom.maxOrNull()?.coerceAtLeast(0) ?: height
    val inkHeight get() = (inkBottom - inkTop).coerceAtLeast(1)
    // where each effect can sit, found once (they were searched for again every frame):
    /** How many [strokes] there are; stroke [k]'s column, and where its ink starts and ends. */
    val strokeCount get() = strokes.size / 3
    fun strokeCol(k: Int) = strokes[k * 3]
    fun strokeTop(k: Int) = strokes[k * 3 + 1]
    fun strokeBottom(k: Int) = strokes[k * 3 + 2]
    /** The strokes long enough for a drop to run down (a third of the number's height; on a number with none so long, the longer of what it has). */
    val runs by lazy {
        (0 until strokeCount).filter { strokeBottom(it) - strokeTop(it) > inkHeight * 0.3f }.ifEmpty { (0 until strokeCount).filter { strokeBottom(it) - strokeTop(it) > inkHeight * 0.12f } }
    }
    /**
     * Columns a drop can hang from: the underside of every part of the number, wherever its lowest ink runs level (the
     * edge carrying on either side): the digits' bases, and the degree sign's too, which sits high and never had a drop
     * (the user's report, 2026-12-08), and the underside of a 7's bar.
     */
    val edges by lazy { bottom.indices.filter { c -> bottom[c] >= 0 && (c - 2 >= 0 && bottom[c - 2] >= bottom[c] - 2) && (c + 2 < bottom.size && bottom[c + 2] >= bottom[c] - 2) } }
    /** Every column with ink. */
    val inked by lazy { top.indices.filter { top[it] >= 0 } }
    /** Places along the bottom edge at least [gap] columns apart: where drops hang without sitting on each other. */
    fun slots(gap: Int): IntArray = slotsFor.getOrPut(gap) { var last = -gap; edges.filter { c -> (c - last >= gap).also { far -> if (far) last = c } }.toIntArray() }
    private val slotsFor = HashMap<Int, IntArray>()
    /** Columns along the tops, where the sky's rain splashes. */
    val tops by lazy { top.indices.filter { top[it] >= 0 && top[it] <= inkTop + inkHeight * 0.12f } }

    companion object {
        fun of(layout: TextLayoutResult, density: androidx.compose.ui.unit.Density): DigitShape {
            val w = layout.size.width.coerceAtLeast(1); val h = layout.size.height.coerceAtLeast(1)
            val image = androidx.compose.ui.graphics.ImageBitmap(w, h, androidx.compose.ui.graphics.ImageBitmapConfig.Alpha8)
            androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(density, androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(image), Size(w.toFloat(), h.toFloat())) {
                drawText(layout, Color.Black)
            }
            val mask = image.asAndroidBitmap()
            // (rows as Android lays them out: padded to a multiple of 4 bytes, so a row is [stride] long, not [w]; read as
            // [w] they slid sideways a little more each row, and the snow, ice and drips landed off the digits)
            val stride = mask.rowBytes
            val px = ByteArray(stride * h); mask.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(px)); mask.recycle()
            val step = 2; val cols = w / step
            val top = IntArray(cols) { -1 }; val bottom = IntArray(cols) { -1 }; val solid = FloatArray(cols)
            for (c in 0 until cols) {
                val x = c * step; var filled = 0
                for (y in 0 until h) if ((px[y * stride + x].toInt() and 0xFF) > 96) { if (top[c] < 0) top[c] = y; bottom[c] = y; filled++ }
                if (top[c] >= 0) solid[c] = filled / (bottom[c] - top[c] + 1f)
            }
            // its strokes: down each column, every run of ink with ink [beside] it on both sides (so a drop there doesn't
            // hang over the stroke's edge), long enough to hold one
            val inkH = ((bottom.maxOrNull() ?: 0) - (top.filter { it >= 0 }.minOrNull() ?: 0)).coerceAtLeast(1)
            val beside = maxOf(3, (inkH * 0.02f).toInt()); val least = 2 * beside
            fun ink(x: Int, y: Int) = x in 0 until w && (px[y * stride + x].toInt() and 0xFF) > 96
            val strokes = ArrayList<Int>()
            for (c in 0 until cols) {
                if (top[c] < 0) continue
                val x = c * step; var from = -1
                for (y in top[c]..bottom[c] + 1) {
                    val on = y <= bottom[c] && ink(x, y) && ink(x - beside, y) && ink(x + beside, y)
                    if (on && from < 0) from = y
                    if (!on && from >= 0) { if (y - from >= least) { strokes.add(c); strokes.add(from); strokes.add(y - 1) }; from = -1 }
                }
            }
            return DigitShape(w, h, step, top, bottom, solid, strokes.toIntArray())
        }
    }
}

/**
 * The big temperature [text] at [sp] (scaled by Font Size), dressed as [look] says (null: plain); [moving] while the
 * header's open (until it's all but folded) and on screen; [shown] how open it is (1 open … 0 folded), the effects fading with it. Dressed, it
 * sits in the weather rather than over it (the user's ask, 2026-12-06): a soft shadow behind it, lit by the day's light
 * (warm sun on its tops, a clear night's cool light), wet and darker at the base in rain with the sky's rain splashing on
 * its tops and running and dripping off it, a few drops passing in front; snow drifting in front of it and settled on
 * it; fog swallowing its base; heat shimmering off it; frost on its edges.
 *
 * With [play] (Weather Effects › Play) it squishes: touched, it's the finger's at once, whichever way it's pulled (the
 * user's choice, 2026-12-08: a swipe to another place starts off the number): it squashes under the press, follows the
 * pull closely at first and ever less as it nears the edge of the play area ([room]: how far it may go left, up, right
 * and down; it slows into the edge, never stopping dead: the user's ask), stretches along the pull (keeping its area,
 * 12% at most) and leans from where it's held, then springs back with a wobble when let go, carrying the finger's speed; a tick as it's
 * taken. What it wears comes off, whatever it is, where the number is nearest its centre (the user's asks, 2026-12-08): let
 * go after a pull, a little at once and most at the moment it snaps back through its centre, the way it's going then,
 * with a firm snap (it's felt as elastic: a pluck as it's taken, the snap, then a weaker beat each time it wobbles back
 * through, to rest: the user's ask); shaken to and fro under the finger, most each time it passes nearest its centre (the nearer and
 * faster, the more) and a little at each far end; a tap knocks some off there and then ([Pokes]): the very drops on it
 * then are thrown off, with the beads of rain that have gathered all over it (they build up over a few seconds, as the
 * snow and the icicles do: only what's built up can fly), and new ones gather in their own time;
 * the snow on it breaks off in clumps and settles again; icicles swing, and snap off and grow back when it's pulled hard;
 * frost sparkles off, fog puffs away, sunlight and starlight glint, heat shimmers up harder, and a storm flashes. Never the
 * same twice: each poke has its own seed. With Remove Animations it takes no touch at all: nothing would move, and the
 * swipe or scroll that starts on it is the page's.
 *
 * Only what's on the number moves with it (the user's rule, 2026-12-08): the drops running down it and hanging off it,
 * the snow on its tops, its icicles and frost, its light. The weather round it doesn't: the rain and snow passing in
 * front of it, and anything once it's left the number (a drop that's dripped off, drops, snow and ice thrown off by a
 * poke, the heat rising off it) are drawn on a layer of their own that never moves, from where the number was as they
 * left it ([Pose]).
 */
@Composable
fun HeroTemperature(text: String, sp: Float, look: TempLook?, moving: Boolean, shown: () -> Float, modifier: Modifier = Modifier, play: Boolean = false, room: FloatArray? = null) {
    val ui = LocalUi.current
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = (sp * ui.fontScale).sp, fontFamily = ui.font, fontWeight = ui.extrabold, color = ui.cs.onSurface)
    val layout = remember(text, style) { measurer.measure(text, style, maxLines = 1) }
    val density = LocalDensity.current
    val shape = remember(layout, look?.any) { if (look?.any == true && text.isNotEmpty()) DigitShape.of(layout, density) else null }
    // (ticking only for a look with something that moves: a sunny day's, a clear night's, fog's and frost's are still,
    // and were drawn again every frame all the same)
    val animated = look != null && (look.drips > 0 || look.snow || look.warm || look.flash)
    // Play: the pull (the finger's, px) and the press (0 … 1), followed 1:1 and sprung back; read only in the layer below,
    // so a frame of it is the layer moved, nothing drawn or composed again
    val pull = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val press = remember { Animatable(0f) }
    val pivot = remember { floatArrayOf(0.5f, 0.5f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHaptics.current
    val still = animationsOff()
    // (what it wears reacts for a while after a poke, its clock running for that on a look otherwise still: a few
    // seconds where something grows back, the snow and the icicles)
    val pokes = remember { Pokes() }
    // (where the squish has the number now: kept as it's drawn, for what leaves it)
    val pose = remember { Pose() }
    var poking by remember { mutableStateOf(false) }
    val slow = look?.snow == true || look?.icicles == true
    LaunchedEffect(pokes.count.intValue) { if (pokes.count.intValue > 0) { poking = true; delay(if (slow) 6200 else 1700); poking = false } }
    // (60 a second where something falls, 30 where it only drifts: warmth's shimmer alone)
    val clock = rememberSeconds(moving && (animated || (poking && look?.any == true)), if (look?.let { it.drips > 0 || it.snow || it.flash } == true || poking) 60 else 30)
    // (for the gesture, which outlives a composition)
    val lookNow = rememberUpdatedState(look); val livelyNow = rememberUpdatedState(moving && !still); val shownNow = rememberUpdatedState(shown)
    val grab = if (!play) Modifier else Modifier
        .pointerInput(Unit) {
            val slop = viewConfiguration.touchSlop; val pullAt = 24.dp.toPx(); val fast = 900.dp.toPx(); val full = 120.dp.toPx()
            // (felt as elastic, the user's asks, 2026-12-08: a pluck as it's taken; let go, a firm snap through its centre
            // and a weaker beat each time it wobbles back through, to rest: Haptics.snap, wobble)
            val lively = 120.dp.toPx()
            fun poke(hard: Float, way: Offset) {
                if (!livelyNow.value) return
                pokes.fire(clock(), hard, way.x, way.y, pose)
                if (lookNow.value?.flash == true) flashNow()
            }
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // (folding, or nothing may move (Remove animations): not taken, so the swipe and the scroll it starts are
                // the page's; it held every drag and showed nothing, the audit, 2026-12-10)
                if (shownNow.value() < 0.98f || !livelyNow.value) return@awaitEachGesture
                pivot[0] = (down.position.x / size.width).coerceIn(0f, 1f); pivot[1] = (down.position.y / size.height).coerceIn(0f, 1f)
                scope.launch { press.animateTo(1f, Motion.fastSpatial()) }
                val speed = VelocityTracker(); speed.addPosition(down.uptimeMillis, down.position)
                var d = Offset.Zero; var taken = false; var pulled = false
                // shaken about under the finger: how far from its centre it was a moment ago and whether it was nearing
                // it, and the fastest it's gone since the last throw
                var was = 0f; var nearing = false; var peak = 0f; var threwAt = 0L
                try {
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        if (c == null || !c.pressed) break
                        // it's the number's from the first move, whichever way (the pager and the page never see it)
                        c.consume(); speed.addPosition(c.uptimeMillis, c.position)
                        d = c.position - down.position
                        val far = d.getDistance()
                        if (!taken && far > slop) { taken = true; haptics?.pluck() }
                        if (far > pullAt) pulled = true
                        val to = d; scope.launch { pull.snapTo(to) }
                        // shaken to and fro, stuff comes off as it goes: most as it passes nearest its centre (the nearer
                        // and the faster, the more), a little at each turn back out at the far end (the user's ask)
                        val v = speed.calculateVelocity().let { Offset(it.x, it.y) }; val going = v.getDistance()
                        peak = maxOf(peak, going)
                        if (far != was) {
                            val closer = far < was
                            if (closer != nearing && c.uptimeMillis - threwAt > 120) {
                                val quick = (peak / fast).coerceAtMost(1f)
                                // (was nearing, now leaving: that was its nearest; was leaving, now nearing: its far end)
                                val hard = if (nearing) quick * (1f - was / full).coerceIn(0f, 1f) else 0.18f * quick
                                if (hard > 0.12f && going > 0f) { poke(hard, v / going); threwAt = c.uptimeMillis; peak = 0f }
                            }
                            nearing = closer; was = far
                        }
                    }
                    // a tap only knocks it, there and then
                    if (!pulled) poke(0.5f, Offset.Zero)
                } finally {
                    // let go (or the touch taken away, a sheet opening over it: never left pulled): it springs back. A
                    // little comes off as it's let go; most holds on until the number snaps through its centre, then is
                    // flicked off the way it's going, with a soft thud (the user's ask, 2026-12-08)
                    val v = speed.calculateVelocity(); val from = d; val length = from.getDistance()
                    var flicked = !pulled; var side = 1f; var first = 1f
                    if (pulled && length > 0f) poke(0.2f, -from / length) // (let go just where it was taken: no way to throw)
                    scope.launch {
                        pull.animateTo(Offset.Zero, Motion.springBack(), Offset(v.x, v.y)) {
                            // (each time it passes its centre: the first a thud, and the flick; after, wobbling to rest,
                            // a light tick while it's still lively)
                            val across = (value.x * from.x + value.y * from.y) * side <= 0f
                            if (!across || !pulled) return@animateTo
                            side = -side
                            val way = velocity.getDistance()
                            if (!flicked) {
                                flicked = true; first = maxOf(way, 1f)
                                haptics?.snap((length / full).coerceIn(0.4f, 1f)); poke((length / full).coerceIn(0.6f, 1f), if (way > 0f) velocity / way else if (length > 0f) -from / length else Offset.Zero)
                            } else if (way > lively) haptics?.wobble((length / full).coerceIn(0.4f, 1f) * 0.7f * way / first)
                        }
                    }
                    scope.launch { press.animateTo(0f, Motion.spatial()) }
                }
            }
        }
    val squish = if (!play) Modifier else Modifier
        .graphicsLayer {
            val d = pull.value; val p = press.value
            pose.pivotX = pivot[0] * size.width; pose.pivotY = pivot[1] * size.height
            if (still || (d == Offset.Zero && p == 0f)) { pose.rest(); return@graphicsLayer }
            // it follows the finger closely at first and ever less the nearer it gets to the play area's edge that way,
            // slowing into it (never a dead stop); with no area given, as if it had a little room every way
            // (a little short of the edge itself: stretched and leaning, it would be cut by it)
            val least = 16.dp.toPx(); val any = 64.dp.toPx(); val shy = 12.dp.toPx()
            // ([grown]: what its stretch that way adds to it at most)
            fun toward(d: Float, before: Float, after: Float, grown: Float): Float { val r = maxOf(least, (if (d < 0f) before else after) - shy - grown); return r * kotlin.math.tanh(0.8f * d / r) }
            pose.tx = toward(d.x, room?.get(0) ?: any, room?.get(2) ?: any, size.width * SQUISH / 2); pose.ty = toward(d.y, room?.get(1) ?: any, room?.get(3) ?: any, size.height * SQUISH / 2)
            // stretched along the pull (wider pulled sideways, taller pulled up or down), flattened a little by the press;
            // as much wider as it's shorter, so its area holds
            val len = d.getDistance()
            val along = if (len > 0f) (d.x * d.x - d.y * d.y) / (len * len) else 0f
            // (the stretch and the lean ease to their most too, as the pull does: nothing stops dead)
            val e = (SQUISH * kotlin.math.tanh(len / 140.dp.toPx()) * along + 0.06f * p).coerceIn(-SQUISH, SQUISH)
            pose.sx = 1f + e; pose.sy = 1f / (1f + e)
            // and leaning from where it's held: pulled sideways by its top it tips that way, by its base the other
            pose.rot = kotlin.math.tanh(d.x / 220.dp.toPx()) * 5f * (1f - 2f * pivot[1])
            translationX = pose.tx; translationY = pose.ty; scaleX = pose.sx; scaleY = pose.sy; rotationZ = pose.rot
            transformOrigin = TransformOrigin(pivot[0], pivot[1])
        }
    val dark = ui.isDark
    val ink = ui.cs.onSurface
    // (one path for every drop, reset for each: nothing made anew a frame)
    val drop = remember { Path() }
    val scratch = remember { Path() }
    val spot = remember { FloatArray(3) }
    val floor = remember { FloatArray(2) }
    Box(modifier.size(with(density) { layout.size.width.toDp() }, with(density) { layout.size.height.toDp() }).then(grab).semantics { contentDescription = text }) {
        // the number and what's on it: all of it moves as one with the squish
        Box(Modifier.matchParentSize().then(squish)) {
        // a glow round it only in fog (pale, as fog lights round things) and on a clear sunny day (warm): not in rain or
        // the rest (the user's choice, 2026-12-06). A blurred copy, on a layer reaching well past the number's box, so the
        // glow isn't cut off at its edges (Android 12 and up, as blurring a layer needs; older phones go without)
        val glow = when { look?.mist == true -> if (dark) Color(0xFFD6DEE6) else Color.White; look?.sunny == true -> Color(0xFFFFD98A); else -> null }
        if (glow != null && android.os.Build.VERSION.SDK_INT >= 31) {
            val unit = (shape?.inkHeight ?: layout.size.height).toFloat()
            val room = unit * 0.3f
            Canvas(Modifier.requiredSize(with(density) { (layout.size.width + 2 * room).toDp() }, with(density) { (layout.size.height + 2 * room).toDp() }).graphicsLayer {
                renderEffect = androidx.compose.ui.graphics.BlurEffect(unit * 0.07f, unit * 0.07f, androidx.compose.ui.graphics.TileMode.Decal)
                alpha = shown().coerceIn(0f, 1f)
            }) { translate(room, room) { drawText(layout, glow.copy(alpha = if (look?.mist == true) 0.55f else 0.4f)) } }
        }
        // (drawn apart, so light and glints fall only on what's already inked: SrcAtop)
        // (a buffer of its own only for rain's sheen, which needs one: every number kept one, effects or none)
        Canvas(Modifier.matchParentSize().graphicsLayer { compositingStrategy = if ((look?.drips ?: 0) > 0) androidx.compose.ui.graphics.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.CompositingStrategy.Auto }) {
            val l = look; val s = shape
            val a = shown().coerceIn(0f, 1f)
            if (l == null || s == null || a <= 0.01f) { drawText(layout); return@Canvas }
            val top = s.inkTop.toFloat(); val base = s.inkBottom.toFloat()
            // the number in the day's light: deepest at the base, as heat, frost, wet and fog sit low
            // (as strong as the header's open: folding, it eases back to the plain number the bar shows, where it used to
            // stay full and snap plain at the very end)
            fun lit(vararg stops: Pair<Float, Color>) = Brush.verticalGradient(*Array(stops.size) { stops[it].first to lerp(ink, stops[it].second, a) }, startY = top, endY = base)
            val brush = when {
                l.warm -> lit(0f to ink, 1f to lerp(ink, Color(0xFFFF8A3D), 0.72f))
                l.icy -> lit(0f to lerp(ink, Color.White, 0.25f), 1f to lerp(ink, Color(0xFF8FD3FF), 0.6f))
                l.mist -> lit(0f to ink, 0.55f to ink.copy(alpha = 0.9f), 1f to ink.copy(alpha = 0.35f))
                l.drips > 0 -> lit(0f to ink, 1f to lerp(ink, Color(0xFF7FA9D1), if (dark) 0.45f else 0.3f))
                l.sunny -> lit(0f to lerp(ink, Color(0xFFFFE2A8), if (dark) 0.35f else 0.25f), 0.6f to ink)
                l.night -> lit(0f to ink, 1f to lerp(ink, Color(0xFFB9CCFF), 0.3f))
                l.snow -> lit(0f to lerp(ink, Color.White, 0.2f), 1f to ink)
                else -> null
            }
            if (brush != null) drawText(layout, brush) else drawText(layout)
            // a wet sheen along its tops in rain
            if (l.drips > 0) drawRect(lit(0f to Color.White.copy(alpha = 0.22f * a), 0.12f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop)
        }
        // what's settled on it and hangs off it, still: drawn once, not with every frame of what moves over it
        if (look != null && (look.icicles || look.snow)) Canvas(Modifier.matchParentSize()) {
            val s = shape ?: return@Canvas
            val a = shown().coerceIn(0f, 1f)
            if (a <= 0.01f) return@Canvas
            val unit = s.inkHeight.toFloat()
            // (poked: drawn each frame only while it reacts: icicles swinging, snapped ones falling and growing back, the
            // snow broken off and settling again)
            pokes.count.intValue
            if (poking && moving) clock()
            val now = playNow()
            if (look.icicles) { icicles(scratch, s, unit, a, pokes, now, moving); frost(s, unit, a) }
            if (look.snow) snowCap(scratch, s, unit, dark, a, pokes.capNow(now))
        }
        // what moves on it: drops running down it and gathering on its edges, the sky's rain splashing on its tops, heat
        // rising off it, light glinting on it, a storm's flash (on a layer of its own, so its frames redraw only it)
        // (there for every look, drawn once where nothing moves: a poke gives each of them something)
        if (look?.any == true) Canvas(Modifier.matchParentSize().graphicsLayer()) {
            val l = look; val s = shape ?: return@Canvas
            val a = shown().coerceIn(0f, 1f)
            if (a <= 0.01f) return@Canvas
            pokes.count.intValue
            val t = if (animated || poking) clock() else 0f
            val unit = s.inkHeight.toFloat()
            // a storm's flash over the number (here, so the lit number isn't drawn again offscreen every frame for it)
            if (l.flash && moving) stormFlash().takeIf { it > 0f }?.let { k -> drawText(layout, Color.White.copy(alpha = 0.8f * k * a)) }
            val r = unit * (if (l.small) 0.024f else 0.032f)
            if (l.drips > 0) {
                splashes(s, unit, t, moving, a, r)
                runners(drop, s, unit, if (l.small) 1 else 2, t, moving, a, r, pokes)
                drippers(drop, s, unit, l.drips, t, moving, a, r, pokes)
                beads(drop, s, unit, beadCount(l.drips), playNow(), a, r, pokes, spot)
            }
            if (moving) pokes.each(playNow()) { p, age ->
                if (l.sunny) glints(drop, s, unit, p, age, a, Color(0xFFFFE9B8))
                if (l.night) glints(drop, s, unit, p, age, a, Color(0xFFDCE6FF))
            }
        }
        }
        // the weather round it, which the squish never moves: the sky's rain and snow passing in front of it, and
        // whatever's left the number: a drop dripped off its edge, and the drops, snow, ice and fog a poke threw off,
        // each from where the number was as it left (Pose). Unclipped, on a layer of its own.
        if (look?.any == true) Canvas(Modifier.matchParentSize().graphicsLayer()) {
            val l = look; val s = shape ?: return@Canvas
            val a = shown().coerceIn(0f, 1f)
            if (a <= 0.01f) return@Canvas
            pokes.count.intValue
            val t = if (l.drips > 0 || l.snow || l.warm || poking) clock() else 0f
            val unit = s.inkHeight.toFloat(); val top = s.inkTop.toFloat(); val base = s.inkBottom.toFloat()
            // (the bottom of the play area: whatever falls has faded away by the time it gets there, never cut off at it: the user's ask, 2026-12-08)
            floor[0] = size.height + (room?.get(3) ?: 64.dp.toPx()); floor[1] = unit * 0.5f
            // (heat rising off it is the air's once it's left: the number pulled away, it carries on up where it was: the user's ask)
            if (l.warm) shimmer(s, unit, t, moving, a, (1f - (playNow() - pokes.latest.at) / 1.2f).coerceIn(0f, 1f) * pokes.latest.hard, pokes, pose)
            val r = unit * (if (l.small) 0.024f else 0.032f)
            if (l.drips > 0) { streaks(unit, top, base, t, moving, a, l.drips); if (moving) dripped(drop, s, unit, l.drips, t, a, r, pokes, pose, floor) }
            if (l.snow) flakes(unit, top, base, t, moving, a)
            if (moving) {
                val now = playNow()
                if (l.drips > 0) flungBeads(drop, s, unit, beadCount(l.drips), now, a, r, pokes, spot, floor)
                pokes.each(now) { p, age ->
                    if (l.drips > 0) thrown(drop, s, unit, l, p, age, a, r, floor)
                    if (l.snow) clumps(s, unit, dark, p, age, a, floor)
                    if (l.icicles) sparks(s, unit, p, age, a)
                    if (l.mist) puff(s, unit, p, age, a)
                }
                if (l.icicles) icicles(scratch, s, unit, a, pokes, now, true, shards = true, floor = floor)
            }
        }
    }
}

/** Each stretch of the digits' tops level and wide enough to hold snow: its first and last column. */
private inline fun snowRuns(s: DigitShape, unit: Float, each: (c: Int, e: Int) -> Unit) {
    val n = s.top.size; var c = 0
    while (c < n) {
        // a run of columns whose tops are level (a few px between neighbours)
        if (s.top[c] < 0) { c++; continue }
        var e = c
        while (e + 1 < n && s.top[e + 1] >= 0 && kotlin.math.abs(s.top[e + 1] - s.top[e]) <= maxOf(2, (unit * 0.025f).toInt())) e++
        if ((e - c + 1) * s.step >= unit * 0.12f) each(c, e)
        c = e + 1
    }
}

/**
 * Snow settled along the digits' tops where they're flat enough to hold it: a soft, lumpy cap with a faint shadow, as
 * deep as [grow] (1: all of it; less after it's been knocked off, settling again).
 */
private fun DrawScope.snowCap(cap: Path, s: DigitShape, unit: Float, dark: Boolean, a: Float, grow: Float = 1f) {
    if (grow <= 0.03f) return
    val snow = if (dark) Color.White else Color(0xFFFBFDFF)
    val shade = Color(0xFF476A8C).copy(alpha = 0.28f * a)
    snowRuns(s, unit) { c, e ->
        // (thickest in the middle of a run, thinning to its ends, with a gentle lumpiness across it)
        cap.reset()
        cap.moveTo((c * s.step).toFloat(), s.top[c] + 1f)
        for (i in c..e) cap.lineTo((i * s.step).toFloat(), s.top[i] - grow * unit * (0.05f + 0.012f * sin(i * s.step / (unit * 0.09f))) * (1f - 0.75f * (kotlin.math.abs((i - c) - (e - c) / 2f) / ((e - c) / 2f + 1)).let { it * it * it }))
        for (i in e downTo c) cap.lineTo((i * s.step).toFloat(), s.top[i] + 1.5f)
        cap.close()
        translate(0f, unit * 0.012f) { drawPath(cap, shade) }
        drawPath(cap, snow.copy(alpha = 0.96f * a))
    }
}

/**
 * Poked in the snow: what was on its tops broken off in clumps, each thrown its own way and falling, a little powder
 * hanging behind; [age] seconds on. As much as was there to knock off ([Poke.had]) and as the poke was hard.
 */
private fun DrawScope.clumps(s: DigitShape, unit: Float, dark: Boolean, p: Poke, age: Float, a: Float, floor: FloatArray) {
    if (age >= 1.3f || p.had < 0.2f) return
    val snow = if (dark) Color.White else Color(0xFFFBFDFF)
    val whole = (1f - age / 1.3f) * a
    var k = 0
    snowRuns(s, unit) { c, e ->
        val n = maxOf(1, ((e - c) * s.step / (unit * 0.13f)).toInt())
        for (j in 0 until n) {
            k++
            if (!p.falls(k)) continue
            // (anywhere along its share of the run, big and small, leaving one after another: not a row of beads)
            val col = (c + (e - c) * (j + p.rnd(k, 6)) / n).toInt().coerceIn(c, e)
            val t = (age - 0.16f * p.rnd(k, 7)).coerceAtLeast(0f)
            p.pose.place((col * s.step).toFloat(), s.top[col] - unit * 0.03f)
            val x0 = p.pose.outX; val y0 = p.pose.outY
            val vx = p.dx * unit * (0.6f + 1.2f * p.rnd(k, 8)) * p.hard + (p.rnd(k, 1) - 0.5f) * unit * 1.1f
            val vy = p.dy * unit * (0.6f + 1.2f * p.rnd(k, 9)) * p.hard - p.rnd(k, 2) * unit * 0.6f
            val x = x0 + vx * t; val y = y0 + vy * t + unit * 4.5f * t * t / 2
            val fade = whole * above(y, floor)
            val rad = unit * (0.018f + 0.04f * p.rnd(k, 3) * p.rnd(k, 3)) * (0.5f + 0.5f * p.had)
            // (a lump: three rounds of its own arrangement, turning as it goes)
            val turn = t * (p.rnd(k, 10) - 0.5f) * 9f
            drawCircle(snow.copy(alpha = 0.95f * fade), rad, Offset(x, y))
            drawCircle(snow.copy(alpha = 0.95f * fade), rad * 0.75f, Offset(x + rad * 0.9f * kotlin.math.cos(turn), y + rad * 0.9f * sin(turn)))
            drawCircle(snow.copy(alpha = 0.95f * fade), rad * 0.55f, Offset(x - rad * 0.8f * kotlin.math.cos(turn + 1f), y - rad * 0.8f * sin(turn + 1f)))
            // (its powder: lighter, slower, drifting)
            for (d in 0 until 2) drawCircle(snow.copy(alpha = 0.4f * fade), rad * (0.25f + 0.15f * d), Offset(x0 + vx * t * (0.3f + 0.25f * d) + (p.rnd(k, 4 + d) - 0.5f) * unit * 0.35f * t, y0 + vy * t * 0.3f + unit * (0.35f + 0.2f * d) * t))
        }
    }
}

/**
 * Thin icicles hanging from the digits' bottom edges (where the ink reaches the baseline), longer and shorter by turns.
 * Poked ([pokes], at [now]), each swings from its root at its own pace, dying away; pulled hard, some snap off, tumble
 * and fall, and grow back over a few seconds ([moving]: only then; still, they hang whole). Drawn twice: those hanging,
 * with the number; and with [shards], only those that have snapped off and are falling, in the world round it, from
 * where the number was as they snapped.
 */
private fun DrawScope.icicles(p: Path, s: DigitShape, unit: Float, a: Float, pokes: Pokes? = null, now: Float = 0f, moving: Boolean = false, shards: Boolean = false, floor: FloatArray? = null) {
    val ice = Color(0xFFD9F2FF); val edge = Color(0xFF8FC9EE)
    val gap = unit * 0.07f; var lastX = -1e9f
    val last = pokes?.takeIf { moving }?.latest
    val swing = last?.let { now - it.at }?.takeIf { it < 1.8f }
    var k = -1
    for (c in s.bottom.indices) {
        val b = s.bottom[c]; if (b < 0 || b < s.inkBottom - unit * 0.05f) continue
        val x = (c * s.step).toFloat(); if (x - lastX < gap) continue
        // (only where the edge carries on either side: not off the very tip of a curve)
        val both = (c - 2 >= 0 && s.bottom[c - 2] >= b - 2) && (c + 2 < s.bottom.size && s.bottom[c + 2] >= b - 2)
        if (!both) continue
        lastX = x; k++
        // (each icicle's own length, width and swing, the same every frame: hashed from its place, not a new Random a frame)
        val full = unit * (0.07f + 0.13f * unit01(k, 11)); val w = unit * (0.028f + 0.014f * unit01(k, 12))
        val pace = unit01(k, 13); val phase = unit01(k, 14)
        // (snapped off: falling, then growing back from a stub)
        val since = if (moving && pokes != null && k < Pokes.ICICLES) now - pokes.snapAt[k] else 99f
        val len = full * if (since < 6f) ease(((since - 0.7f) / 5f).coerceIn(0f, 1f)) else 1f
        if (shards && since < 1.1f) {
            val seed = pokes!!.snapSeed[k]
            val from = pokes.snapPose[k]; from.place(x, b.toFloat())
            val fx = from.outX + (mix(k * 31 + 1, seed) % 1000 / 1000f - 0.5f) * unit * 0.5f * since
            val fy = from.outY + unit * 0.2f * since + unit * 6f * since * since / 2
            withTransform({ translate(fx, fy); rotate((mix(k * 31 + 2, seed) % 1000 / 1000f - 0.5f) * 420f * since, Offset.Zero) }) {
                p.reset(); p.moveTo(-w / 2, 0f); p.lineTo(w / 2, 0f); p.lineTo(w * 0.1f, full); p.lineTo(-w * 0.1f, full * 0.96f); p.close()
                drawPath(p, ice, alpha = 0.92f * a * (1f - since / 1.1f) * (floor?.let { above(fy + full, it) } ?: 1f))
            }
        }
        if (shards || len < 1f) continue
        // (its tip swings from its root: the longer ones further, each at its own pace)
        val tip = x + if (swing != null && last != null) unit * 0.04f * last.hard * sin(swing * (20f + 14f * pace) + phase * 6.28f) * exp(-swing * 2.8f) * len / (unit * 0.2f) else 0f
        p.reset(); p.moveTo(x - w / 2, b.toFloat()); p.lineTo(x + w / 2, b.toFloat()); p.lineTo(tip + w * 0.1f, b + len); p.lineTo(tip - w * 0.1f, b + len * 0.96f); p.close()
        drawPath(p, ice.copy(alpha = 0.92f * a))
        drawLine(edge.copy(alpha = 0.6f * a), Offset(x - w * 0.3f, b.toFloat()), Offset(tip, b + len * 0.9f), 1f)
    }
}

/** How much of something falling still shows at height [y]: all of it until it nears the [floor] (its y, and how far above it the fade starts), none at it. */
private fun above(y: Float, floor: FloatArray) = ((floor[0] - y) / floor[1]).coerceIn(0f, 1f)

/** 0 … 1 eased at both ends. */
private fun ease(x: Float) = x * x * (3 - 2 * x)

/** Frost along the digits' edges in hard cold: fine white specks where the ink starts and ends. */
private fun DrawScope.frost(s: DigitShape, unit: Float, a: Float) {
    for (c in s.top.indices step 3) {
        if (s.top[c] < 0) continue
        val x = (c * s.step).toFloat()
        if (unit01(c, 5) < 0.5f) drawCircle(Color.White.copy(alpha = 0.75f * a), unit * (0.006f + 0.006f * unit01(c, 6)), Offset(x, s.top[c] + unit * 0.01f))
        if (unit01(c, 7) < 0.3f) drawCircle(Color.White.copy(alpha = 0.6f * a), unit * 0.006f, Offset(x, s.bottom[c] - unit * 0.01f))
    }
}

/** Heat shimmering up off the digits' tops: faint wavering lines rising and fading. */
private fun DrawScope.shimmer(s: DigitShape, unit: Float, t: Float, moving: Boolean, a: Float, stirred: Float, pokes: Pokes, pose: Pose) {
    if (!moving) return
    val tops = s.tops
    val n = if (stirred > 0f) 8 else 4
    for (i in 0 until n) {
        // (rising off the digits' own tops, spread along them: at fixed places across the box, some rose from empty air beside the number)
        val x0 = if (tops.isEmpty()) size.width * (0.15f + 0.23f * i) else (tops[(tops.size * (if (i < 4) (i + 0.5f) / 4 else (i - 3f) / 4)).toInt().coerceIn(0, tops.lastIndex)] * s.step).toFloat()
        val turn = ((t * 0.35f) + i * 0.27f).toInt(); val p = ((t * 0.35f) + i * 0.27f) % 1f
        // (each rises from where the number was as it set off)
        val from = pokes.risePose[i]
        if (pokes.riseTurn[i] != turn) { pokes.riseTurn[i] = turn; from.set(pose) }
        from.place(x0, s.inkTop.toFloat())
        // (easing in as it leaves the number and out as it rises: it used to appear at full strength)
        // (stirred by a poke: stronger, and wavering wider, for a moment)
        val strength = (if (i < 4) 0.26f + 0.4f * stirred else 0.6f * stirred) * sin(p * PI).toFloat() * a
        val x1 = from.outX; val y0 = from.outY - unit * 0.05f - unit * 0.35f * p
        var x = x1; var y = y0
        for (k in 0 until 6) {
            val nx = x1 + sin((t * 2.2f + k * 0.9f + i) * 1.0).toFloat() * unit * (0.025f + 0.04f * stirred); val ny = y - unit * 0.035f
            drawLine(Color(0xFFFFE0C2).copy(alpha = strength), Offset(x, y), Offset(nx, ny), unit * 0.008f, StrokeCap.Round)
            x = nx; y = ny
        }
    }
}

/**
 * A teardrop of water at [x], [y] (its round bottom's middle), radius [r]: pointed at the top, round at the bottom, light
 * from the upper left (a bright glint, a darker rim); [stretch] above 1 draws its point out, as a drop pulling away.
 */
private fun DrawScope.teardrop(p: Path, x: Float, y: Float, r: Float, alpha: Float, stretch: Float = 1f) {
    if (r <= 0.3f || alpha <= 0.01f) return
    // (drawn as a drop of radius 1 at the origin, the canvas moved and scaled to it: one gradient for every drop, where a
    // new one was made for each drop every frame)
    withTransform({ translate(x, y); scale(r, r, Offset.Zero) }) {
        val tip = 2.3f * stretch
        p.reset()
        p.moveTo(0f, -tip)
        p.cubicTo(0.15f, -tip * 0.6f, 1f, -0.75f, 1f, 0f)
        p.cubicTo(1f, 0.56f, 0.56f, 1f, 0f, 1f)
        p.cubicTo(-0.56f, 1f, -1f, 0.56f, -1f, 0f)
        p.cubicTo(-1f, -0.75f, -0.15f, -tip * 0.6f, 0f, -tip)
        p.close()
        drawPath(p, DROP_LIGHT, alpha = alpha)
        drawPath(p, DROP_RIM, alpha = 0.35f * alpha, style = rimStroke(r))
        drawOval(Color.White, Offset(-0.55f, -0.55f), Size(0.42f, 0.6f), alpha = 0.9f * alpha)
    }
}

private val DROP_WATER = Color(0xFFB5DCFF)
private val DROP_RIM = Color(0xFF2E5C86)
/** A drop's light, from the upper left, for a drop of radius 1 at the origin ([teardrop]). */
private val DROP_LIGHT = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.95f), DROP_WATER.copy(alpha = 0.8f), DROP_WATER.copy(alpha = 0.55f)), Offset(-1f, -2.3f), Offset(1f, 1f))

/** A well-mixed number from two (a drop's slot and its turn), never negative: each turn of each drop its own place and pace. */
/** 0 … 1, the same for the same [i] and [salt] (in place of a Random made each frame). */
private fun unit01(i: Int, salt: Int) = (mix(i, salt) % 10_000) / 10_000f

/**
 * A drop's rim, as wide as at least a pixel, in the drop's own units ([r] its radius): kept, not made anew for every drop
 * every frame (about 0.12 for any drop over 8 px; 1 / r below). Widths in hundredths, so at most a hundred or so.
 */
private val rims = arrayOfNulls<androidx.compose.ui.graphics.drawscope.Stroke>(128)
private fun rimStroke(r: Float): androidx.compose.ui.graphics.drawscope.Stroke {
    val w = maxOf(1f, r * 0.12f) / r
    val i = (w * 100).toInt().coerceIn(0, rims.lastIndex)
    return rims[i] ?: androidx.compose.ui.graphics.drawscope.Stroke(i / 100f).also { rims[i] = it }
}

private fun mix(a: Int, b: Int): Int {
    var h = a * 0x27d4eb2d xor (b * 0x165667b1)
    h = h xor (h ushr 15); h *= -0x7a143595; h = h xor (h ushr 13)
    return h and 0x7fffffff
}

/**
 * Where drop [i] is in its own rhythm at [t]: its turn (a new place each time) plus how far through it (0 … 1), so the
 * whole number is the turn and the fraction the phase; NaN while it rests between turns (no pair made a drop a frame). Each drop keeps its own pace and rests a different while each turn, so none repeats in
 * step with another (heavy rain read as a pattern going round: the user's report, 2026-12-06).
 */
private fun dropTurn(i: Int, t: Float, base: Float): Float {
    val period = base * (0.8f + 0.5f * (mix(i, 7) % 1000) / 1000f)
    val x = t / period + (mix(i, 3) % 1000) / 1000f
    val turn = x.toInt(); val p = x - turn
    val busy = 0.6f + 0.4f * (mix(i, turn) % 1000) / 1000f // the rest of the turn it waits
    return if (p < busy) turn + minOf(p / busy, 0.999f) else Float.NaN
}

/**
 * Drops running down the digits' strokes as teardrops (no trail: it looked wrong on some digits), gathering into the
 * edge at the bottom. Held part way when not [moving].
 */
private fun DrawScope.runners(p: Path, s: DigitShape, unit: Float, n: Int, t: Float, moving: Boolean, a: Float, r: Float, pokes: Pokes) {
    val runs = s.runs; if (runs.isEmpty()) return
    for (i in 0 until n) {
        // (a new stroke each turn; still, each where it was put)
        val v = if (moving) dropTurn(100 + i, t, 4.4f) else i + 0.45f
        if (v.isNaN()) continue
        val turn = v.toInt(); val phase = v - turn
        if (moving && pokes.shook(100 + i, turn, 4.4f)) continue // (shaken off: gone until its next turn)
        // (down one stroke of the number, from its top to where it ends: never across a gap)
        val run = runs[mix(100 + i, turn) % runs.size]
        val x = (s.strokeCol(run) * s.step).toFloat(); val from = s.strokeTop(run) + r; val to = s.strokeBottom(run) - r
        // easing in as it gathers, sliding, slowing into the edge
        val k = phase * phase * (3 - 2 * phase)
        val y = from + (to - from) * k
        val fade = minOf(1f, phase * 6f, (1f - phase) * 8f) * a
        teardrop(p, x, y, r, fade)
    }
}

/**
 * Drops gathering on the digits' bottom edges (where the ink reaches the base): swelling, pulling away on a thin neck,
 * then breaking off and falling, fading. Held swelling when not [moving].
 */
private fun DrawScope.drippers(p: Path, s: DigitShape, unit: Float, n: Int, t: Float, moving: Boolean, a: Float, r: Float, pokes: Pokes) {
    // places a drop's width and a half apart, each drop keeping to its own share of them (every [live]th), so no two
    // hang on top of each other (heavy rain piled five drops on one spot); as many drops as there are places for
    val slots = s.slots(maxOf(1, (r * 3f / s.step).toInt())); if (slots.isEmpty()) return
    val live = minOf(n, slots.size)
    for (i in 0 until live) {
        // (a new place of its own each turn, at its own pace with its own rests; still, spread along the edge)
        val v = if (moving) dropTurn(i, t, 3.9f) else i + 0.35f
        if (v.isNaN()) continue
        val turn = v.toInt(); val phase = v - turn
        if (moving && pokes.shook(i, turn, 3.9f)) continue // (shaken off: gone until its next turn)
        val c = if (moving) slots[i + live * (mix(i, turn) % ((slots.size - 1 - i) / live + 1))] else slots[(slots.size * (i + 0.5f) / live).toInt().coerceIn(0, slots.size - 1)]
        val x = (c * s.step).toFloat(); val b = s.bottom[c].toFloat()
        when {
            phase < 0.6f -> { // swelling, hanging from the edge (its point at the edge)
                val g = phase / 0.6f; val rr = r * (0.35f + 0.65f * g)
                teardrop(p, x, b + rr * 1.3f, rr, a)
            }
            phase < 0.7f -> { // pulling away: the drop sinks on a thinning neck
                val g = (phase - 0.6f) / 0.1f
                val y = b + r * (1.3f + 1.6f * g)
                drawLine(Color(0xFFB5DCFF).copy(alpha = 0.5f * (1 - g) * a), Offset(x, b), Offset(x, y - r), r * 0.25f * (1 - g) + 0.5f, StrokeCap.Round)
                teardrop(p, x, y, r, a, stretch = 1f + 0.5f * g)
            }
            else -> {} // (broken off and falling: no longer the number's, drawn by [dripped])
        }
    }
}

/** The sky's rain splashing on the digits' tops: now and then, a tiny crown of spray at a top edge. */
private fun DrawScope.splashes(s: DigitShape, unit: Float, t: Float, moving: Boolean, a: Float, r: Float) {
    if (!moving) return
    val tops = s.tops; if (tops.isEmpty()) return
    for (i in 0 until 4) {
        val period = 1.3f + i * 0.37f
        val cycle = ((t / period) + i * 0.23f).toInt(); val phase = ((t / period) + i * 0.23f) % 1f
        if (phase > 0.22f) continue
        // (a new spot each time it splashes)
        val c = tops[((cycle * 7919 + i * 104729) % tops.size + tops.size) % tops.size]
        val x = (c * s.step).toFloat(); val y = s.top[c].toFloat()
        val g = phase / 0.22f; val fade = (1f - g) * a
        for (k in -1..1) {
            val dx = k * r * 1.6f * g; val dy = -r * 2.2f * g * (1.2f - g) - r * 0.2f
            drawCircle(Color(0xFFDDF0FF).copy(alpha = 0.85f * fade), r * 0.22f, Offset(x + dx, y + dy))
        }
        drawLine(Color(0xFFDDF0FF).copy(alpha = 0.5f * fade), Offset(x - r * 1.2f * g, y), Offset(x + r * 1.2f * g, y), r * 0.18f, StrokeCap.Round)
    }
}

/** A few of the sky's raindrops passing in front of the number (its slant, its speed): the number's in the rain. */
private fun DrawScope.streaks(unit: Float, top: Float, base: Float, t: Float, moving: Boolean, a: Float, heavy: Int) {
    if (!moving) return
    val n = 3 + heavy
    val len = unit * 0.16f; val span = (base - top) + unit * 0.6f
    for (i in 0 until n) {
        val speed = 0.55f + 0.09f * (i % 4)
        val y = top - unit * 0.3f + ((t * speed + i * 0.37f) % 1f) * span
        val x = size.width * ((i * 0.618f) % 1f)
        drawLine(Color(0xFFCFE6FF).copy(alpha = 0.35f * a), Offset(x, y), Offset(x - len * 0.18f, y + len), unit * 0.006f + 1f, StrokeCap.Round)
    }
}

/** Snow drifting down in front of the number, as the sky's does behind it. */
private fun DrawScope.flakes(unit: Float, top: Float, base: Float, t: Float, moving: Boolean, a: Float) {
    val span = (base - top) + unit * 0.5f
    for (i in 0 until 9) {
        val speed = 0.07f + 0.02f * (i % 3)
        val y = top - unit * 0.25f + (((if (moving) t else 0f) * speed + i * 0.31f) % 1f) * span
        val x = size.width * ((i * 0.618f) % 1f) + sin(((if (moving) t else 0f) * 0.22f + i) * 1.0).toFloat() * unit * 0.05f // (a slow sway)
        drawCircle(Color.White.copy(alpha = 0.85f * a), unit * (0.012f + 0.006f * (i % 3)), Offset(x, y))
    }
}

/**
 * Where the squish has put the number: moved by ([tx], [ty]), scaled ([sx], [sy]) and turned ([rot] degrees) about
 * ([pivotX], [pivotY]), as its layer is. [place] takes a point on the number to where that is in the world round it (the
 * number's box at rest), for what leaves the number to start from and then go its own way.
 */
private class Pose {
    var tx = 0f; var ty = 0f; var sx = 1f; var sy = 1f; var rot = 0f; var pivotX = 0f; var pivotY = 0f
    var outX = 0f; private set
    var outY = 0f; private set
    fun rest() { tx = 0f; ty = 0f; sx = 1f; sy = 1f; rot = 0f }
    fun set(o: Pose) { tx = o.tx; ty = o.ty; sx = o.sx; sy = o.sy; rot = o.rot; pivotX = o.pivotX; pivotY = o.pivotY }
    fun place(x: Float, y: Float) {
        val dx = (x - pivotX) * sx; val dy = (y - pivotY) * sy
        val c = kotlin.math.cos(rot * 0.017453292f); val s = sin(rot * 0.017453292f)
        outX = pivotX + tx + dx * c - dy * s; outY = pivotY + ty + dx * s + dy * c
    }
}

/** How many beads of rain gather on the number: a few, more the harder it rains ([drips]): light, not a coat of them. */
private fun beadCount(drips: Int) = minOf(Pokes.BEADS, 4 + drips)

/**
 * Where bead [i] sits at its [spot]th place, into [out] (x, y, and its size beside a hanging drop's): always on one of
 * the number's own strokes ([DigitShape.strokes]: ink all the way, clear of its sides), just under its top, just over
 * its end, or part way down it (put by the columns' tops and bottoms, some hung in the air beside the digits or in
 * their gaps: the user's report, 2026-12-08).
 */
private fun beadAt(s: DigitShape, i: Int, spot: Int, r: Float, out: FloatArray) {
    val k = mix(i * 7 + 1, spot) % s.strokeCount
    val where = mix(i * 7 + 2, spot) % 100
    val size = 0.3f + 0.3f * (mix(i * 7 + 3, spot) % 100) / 100f
    val top = s.strokeTop(k); val bottom = s.strokeBottom(k)
    // (no further in than half the stroke: a short one's bead stays on it)
    val inset = minOf(r * size * 1.6f, (bottom - top) / 2f)
    out[0] = (s.strokeCol(k) * s.step).toFloat()
    out[1] = when {
        where < 38 -> top + inset
        where < 60 -> bottom - inset
        else -> top + inset + (bottom - top - 2 * inset) * (mix(i * 7 + 4, spot) % 100) / 100f
    }
    out[2] = size
}

/**
 * The rain gathered on the number at [now]: small, faint beads sitting on it, each swelling, then trickling a little
 * way down and gone, to gather again elsewhere (so none sits there for good).
 */
private fun DrawScope.beads(p: Path, s: DigitShape, unit: Float, n: Int, now: Float, a: Float, r: Float, pokes: Pokes, at: FloatArray) {
    if (s.strokeCount == 0) return
    for (i in 0 until n) {
        val run = pokes.beadRun(i, now)
        if (run >= 1f) { pokes.beadAgain(i, now + 2f * (mix(i, pokes.beadSpot[i]) % 100) / 100f); continue }
        val size = pokes.beadSize(i, now); if (size <= 0.05f) continue
        beadAt(s, i, pokes.beadSpot[i], r, at)
        teardrop(p, at[0], at[1] + unit * 0.1f * run * run, r * at[2] * kotlin.math.sqrt(size), 0.55f * a, stretch = 0.45f + 0.5f * run)
    }
}

/** The beads a poke knocked off, flying: each as big as it had grown, from where it sat, the poke's way and its own. */
private fun DrawScope.flungBeads(p: Path, s: DigitShape, unit: Float, n: Int, now: Float, a: Float, r: Float, pokes: Pokes, at: FloatArray, floor: FloatArray) {
    if (s.strokeCount == 0) return
    for (i in 0 until n) {
        val age = now - pokes.beadFlungAt[i]; if (age >= 1f) continue
        val by = pokes.beadBy[i] ?: continue
        beadAt(s, i, pokes.beadFlungSpot[i], r, at)
        fling(p, by, 300 + i, at[0], at[1], r * at[2] * kotlin.math.sqrt(pokes.beadFlungSize[i]), 0.8f * (1f - age * age) * a, unit, age, floor)
    }
}

/**
 * The drops that have dripped off the number's edges and are falling (the last part of a [drippers] drop's turn): the
 * world's now, each falling from where the number was as it broke off, whatever the number does after.
 */
private fun DrawScope.dripped(p: Path, s: DigitShape, unit: Float, n: Int, t: Float, a: Float, r: Float, pokes: Pokes, pose: Pose, floor: FloatArray) {
    val slots = s.slots(maxOf(1, (r * 3f / s.step).toInt())); if (slots.isEmpty()) return
    val live = minOf(n, slots.size, Pokes.DRIPS)
    for (i in 0 until live) {
        val v = dropTurn(i, t, 3.9f); if (v.isNaN()) continue
        val turn = v.toInt(); val phase = v - turn
        if (phase < 0.7f || pokes.shook(i, turn, 3.9f)) continue
        val from = pokes.leftPose[i]
        if (pokes.leftTurn[i] != turn) { pokes.leftTurn[i] = turn; from.set(pose) }
        val c = slots[i + live * (mix(i, turn) % ((slots.size - 1 - i) / live + 1))]
        val g = (phase - 0.7f) / 0.3f
        from.place((c * s.step).toFloat(), s.bottom[c] + r * 2.9f)
        teardrop(p, from.outX, from.outY + unit * 0.35f * g * g, r * 0.95f, (1f - g) * a * above(from.outY + unit * 0.35f * g * g, floor))
    }
}

/**
 * A poke at what the number wears: when ([at], play's seconds; [clockAt], the effects' clock then, by which the drops
 * keep their turns), how [hard] (0 … 1), which way it throws ([dx], [dy]: a unit, or nothing for a tap), how much snow
 * there [had] been to knock off, and a [seed] of its own, so no two go the same.
 */
private class Poke {
    /** Where the squish had the number then: what it threw off starts from there. */
    val pose = Pose()
    var at = -100f; var clockAt = -1000f; var hard = 0f; var dx = 0f; var dy = 0f; var had = 1f; var seed = 0
    /** A number 0 … 1 of this poke's own for thing [i]'s property [salt]. */
    fun rnd(i: Int, salt: Int) = (mix(i * 31 + salt, seed) % 1000) / 1000f
    /** Whether thing [i] is knocked off by it: all of them by a hard one, about half by a tap. */
    fun falls(i: Int) = rnd(i, 17) < hard
}

/**
 * The last few pokes (one let go, then shaken a few times: all still in the air), and what they've left: how much snow
 * is on the tops, which icicles have snapped off and when, and where each drop that's dripped off left the number.
 */
private class Pokes {
    private val ring = Array(8) { Poke() }
    private var head = 0
    /** Counts each poke: read where it's drawn, so a poke draws it again. */
    val count = mutableIntStateOf(0)
    val latest get() = ring[head]
    private var cap = 1f; private var capAt = -100f
    val snapAt = FloatArray(ICICLES) { -100f }; val snapSeed = IntArray(ICICLES); val snapPose = Array(ICICLES) { Pose() }
    /** Each hanging drop's last turn to drip off, and where the number was as it did ([dripped]). */
    val leftTurn = IntArray(DRIPS) { -1 }; val leftPose = Array(DRIPS) { Pose() }
    // The rain gathered on it (the user's asks, 2026-12-08: it builds up, as the snow and the icicles do, and only what's
    // built up can fly; lightly, so it blends in, and never frozen there): a few small beads on the number, each swelling
    // in its own time from when it was [beadBorn] (play's seconds), sitting a while, then trickling off, to gather again
    // at another spot ([beadSpot]: a new one each time it runs or is knocked off). Knocked off, it's remembered
    // as it was ([beadFlungAt], its size and spot then, the poke that did it) to be drawn flying, and starts again.
    val beadBorn = FloatArray(BEADS).also { val now = playNow(); for (i in it.indices) it[i] = now - 9f * (mix(i, 77) % 100) / 100f }
    val beadSpot = IntArray(BEADS)
    val beadFlungAt = FloatArray(BEADS) { -100f }; val beadFlungSize = FloatArray(BEADS); val beadFlungSpot = IntArray(BEADS); val beadBy = arrayOfNulls<Poke>(BEADS)
    /** How long bead [i] takes to swell at its place now, and how long it then sits before it runs off (seconds). */
    fun beadSwell(i: Int) = 3f + 5f * (mix(i * 13 + 1, beadSpot[i]) % 100) / 100f
    fun beadStay(i: Int) = 2f + 5f * (mix(i * 13 + 2, beadSpot[i]) % 100) / 100f
    /** How far bead [i] has run off at [now], 0 … 1 (0 while it swells and sits): it trickles a little way down and is gone. */
    fun beadRun(i: Int, now: Float) = ((now - beadBorn[i] - beadSwell(i) - beadStay(i)) / RUN_S).coerceIn(0f, 1f)
    /** How big bead [i] is at [now], 0 … 1: swelling in its own time, then dwindling as it runs off. */
    fun beadSize(i: Int, now: Float) = ((now - beadBorn[i]) / beadSwell(i)).coerceIn(0f, 1f) * (1f - beadRun(i, now))
    /** Bead [i] has run off (or been knocked off): it gathers again a moment later, somewhere new. */
    fun beadAgain(i: Int, at: Float) { beadBorn[i] = at; beadSpot[i]++ }
    /** Each line of heat's last turn to rise, and where the number was as it set off ([shimmer]). */
    val riseTurn = IntArray(8) { -1 }; val risePose = Array(8) { Pose() }

    /** How deep the snow lies at [now], 0 … 1: what the last poke left, settling back over a few seconds. */
    fun capNow(now: Float) = cap + (1f - cap) * ((now - capAt - 0.4f) / 5f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    fun fire(clock: Float, hard: Float, dx: Float, dy: Float, pose: Pose) {
        val now = playNow()
        head = (head + 1) % ring.size
        val p = ring[head]
        p.pose.set(pose); p.at = now; p.clockAt = clock; p.hard = hard; p.dx = dx; p.dy = dy; p.seed = count.intValue * 7919 + 13
        p.had = capNow(now); cap = p.had * (1f - 0.85f * hard); capAt = now
        // (a firm one snaps some of the icicles that are whole: about half at its hardest)
        if (hard >= 0.4f) for (k in 0 until ICICLES) if (now - snapAt[k] > 6f && p.rnd(k, 9) < 0.55f * hard) { snapAt[k] = now; snapSeed[k] = p.seed; snapPose[k].set(pose) }
        // (the beads it knocks off: those big enough to see fly; each starts again a moment later, somewhere new)
        for (i in 0 until BEADS) if (p.falls(300 + i)) {
            val size = beadSize(i, now)
            if (size > 0.15f) { beadFlungAt[i] = now; beadFlungSize[i] = size; beadFlungSpot[i] = beadSpot[i]; beadBy[i] = p }
            if (size > 0f) beadAgain(i, now + 0.3f + 1.5f * p.rnd(300 + i, 8))
        }
        count.intValue++
    }

    /** Each poke still playing out at [now], and how long ago it was. */
    inline fun each(now: Float, f: (Poke, Float) -> Unit) { for (p in ring) { val age = now - p.at; if (age < 1.6f) f(p, age) } }

    /** Whether drop [i], on its [turn] (its pace [base]), was on the number at a poke that knocked it off. */
    fun shook(i: Int, turn: Int, base: Float): Boolean {
        for (p in ring) if (p.falls(i)) { val v = dropTurn(i, p.clockAt, base); if (!v.isNaN() && v.toInt() == turn) return true }
        return false
    }

    companion object { const val ICICLES = 48; const val DRIPS = 16; const val BEADS = 16; /** How long a bead takes to run off. */ const val RUN_S = 0.9f }
}

/**
 * Poked in the rain: the very drops that were on it at the poke (those hanging off its edges, wherever they'd got to,
 * and those running down it) thrown off the way it was going, each a little its own way, and falling. Only what was
 * there: nothing is made up to fly (with the beads gathered all over it, [flungBeads]). [age] seconds on. (The drops themselves are left out of [drippers] and
 * [runners] until their next turn: [Pokes.shook].)
 */
private fun DrawScope.thrown(path: Path, s: DigitShape, unit: Float, l: TempLook, p: Poke, age: Float, a: Float, r: Float, floor: FloatArray) {
    if (age >= 1f) return
    val fade = (1f - age * age) * a
    val slots = s.slots(maxOf(1, (r * 3f / s.step).toInt()))
    val live = minOf(l.drips, slots.size)
    for (i in 0 until live) {
        if (!p.falls(i)) continue
        val v = dropTurn(i, p.clockAt, 3.9f); if (v.isNaN()) continue
        val turn = v.toInt(); val phase = v - turn
        val c = slots[i + live * (mix(i, turn) % ((slots.size - 1 - i) / live + 1))]
        val b = s.bottom[c].toFloat()
        // (where it was, as [drippers] had it: swelling, pulling away, or already falling)
        var rr = r; var alpha = 1f
        val y = when {
            phase < 0.6f -> { rr = r * (0.35f + 0.65f * phase / 0.6f); b + rr * 1.3f }
            phase < 0.7f -> b + r * (1.3f + 1.6f * (phase - 0.6f) / 0.1f)
            else -> { val q = (phase - 0.7f) / 0.3f; alpha = 1f - q; b + r * 2.9f + unit * 0.35f * q * q }
        }
        fling(path, p, i, (c * s.step).toFloat(), y, rr, alpha * fade, unit, age, floor)
    }
    val runs = s.runs
    if (runs.isNotEmpty()) for (i in 0 until if (l.small) 1 else 2) {
        if (!p.falls(100 + i)) continue
        val v = dropTurn(100 + i, p.clockAt, 4.4f); if (v.isNaN()) continue
        val turn = v.toInt(); val phase = v - turn
        val k = runs[mix(100 + i, turn) % runs.size]
        val from = s.strokeTop(k) + r; val to = s.strokeBottom(k) - r
        fling(path, p, 100 + i, (s.strokeCol(k) * s.step).toFloat(), from + (to - from) * phase * phase * (3 - 2 * phase), r, fade, unit, age, floor)
    }
}

/** Drop [i] of poke [p], from ([x], [y]): thrown the poke's way and a little its own, a moment after the others, falling. */
private fun DrawScope.fling(path: Path, p: Poke, i: Int, x: Float, y: Float, r: Float, alpha: Float, unit: Float, age: Float, floor: FloatArray) {
    val t = (age - p.rnd(i, 5) * 0.09f).coerceAtLeast(0f)
    val vx = p.dx * unit * 2.4f * p.hard + (p.rnd(i, 1) - 0.5f) * unit * 0.9f
    val vy = p.dy * unit * 2.4f * p.hard - p.rnd(i, 2) * unit * 0.5f
    p.pose.place(x, y)
    val fy = p.pose.outY + vy * t + unit * 6f * t * t / 2
    teardrop(path, p.pose.outX + vx * t, fy, r, alpha * above(fy, floor), stretch = 1f + minOf(0.6f, t * 1.5f))
}

/** Poked in hard frost: its frost knocked off as fine sparks, up and out off its tops, [age] seconds on. */
private fun DrawScope.sparks(s: DigitShape, unit: Float, p: Poke, age: Float, a: Float) {
    val tops = s.tops; if (tops.isEmpty() || age >= 0.7f) return
    val fade = (1f - age / 0.7f) * a
    for (k in 0 until (4 + 8 * p.hard).toInt()) {
        val c = tops[(p.rnd(k, 1) * tops.size).toInt().coerceIn(0, tops.lastIndex)]
        val vx = p.dx * unit * p.hard + (p.rnd(k, 2) - 0.5f) * unit * 1.2f; val vy = p.dy * unit * p.hard - (0.3f + p.rnd(k, 3)) * unit * 0.9f
        p.pose.place((c * s.step).toFloat(), s.top[c].toFloat())
        drawCircle(Color.White.copy(alpha = 0.9f * fade), unit * (0.006f + 0.008f * p.rnd(k, 4)), Offset(p.pose.outX + vx * age, p.pose.outY + vy * age + unit * 3f * age * age / 2))
    }
}

/**
 * Poked in the sun or under a clear night: light catching on its edges, a few four-pointed glints (long thin points, a
 * bright heart) opening and closing one after another.
 */
private fun DrawScope.glints(path: Path, s: DigitShape, unit: Float, p: Poke, age: Float, a: Float, light: Color) {
    val tops = s.tops; if (tops.isEmpty()) return
    for (k in 0 until (2 + 3 * p.hard).toInt()) {
        val g = (age - 0.45f * p.rnd(k, 6)) / 0.6f; if (g <= 0f || g >= 1f) continue
        val c = tops[(p.rnd(k, 1) * tops.size).toInt().coerceIn(0, tops.lastIndex)]
        val x = (c * s.step).toFloat(); val y = s.top[c] + unit * 0.02f
        val open = sin(g * PI).toFloat(); val len = unit * (0.1f + 0.1f * p.rnd(k, 3)) * open; val w = len * 0.12f
        withTransform({ translate(x, y); rotate(18f * (p.rnd(k, 2) - 0.5f) + 40f * g, Offset.Zero) }) {
            path.reset()
            path.moveTo(0f, -len); path.lineTo(w, -w); path.lineTo(len, 0f); path.lineTo(w, w)
            path.lineTo(0f, len); path.lineTo(-w, w); path.lineTo(-len, 0f); path.lineTo(-w, -w); path.close()
            drawPath(path, light, alpha = 0.95f * open * a)
            drawCircle(Color.White, w * 1.3f, Offset.Zero, alpha = open * a)
        }
    }
}

/** A soft round of fog, radius 1 at the origin: placed and stretched by moving the canvas ([puff]). */
private val WISP = Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), Offset.Zero, 1f)

/** Poked in fog: the fog round its base pushed off either side in soft wisps, spreading and thinning as they go. */
private fun DrawScope.puff(s: DigitShape, unit: Float, p: Poke, age: Float, a: Float) {
    val g = age / 1.5f; if (g >= 1f) return
    for (k in 0 until 6) {
        val side = if (k % 2 == 0) 1f else -1f
        val w = unit * (0.5f + 0.4f * p.rnd(k, 1)) * (1f + 0.8f * g)
        val x = center.x + side * (size.width * 0.1f * (k / 2) + unit * (0.5f + 0.7f * p.rnd(k, 2)) * ease(g)) + p.dx * unit * 0.4f * g
        val y = s.inkBottom - unit * (0.02f + 0.3f * p.rnd(k, 3)) - unit * 0.12f * g
        withTransform({ translate(x, y); scale(w, w * 0.36f, Offset.Zero) }) { drawCircle(WISP, 1f, Offset.Zero, alpha = 0.2f * p.hard * sin(g * PI).toFloat() * a) }
    }
}

/** The most it stretches or squashes. */
private const val SQUISH = 0.12f

// Play's clock (Look & Feel › Weather Effects › Playful Temperature; plans/fidget-home.md, the user's ask, 2026-12-08):
// the temperature can be pulled about and shaken, throwing off what it wears (HeroTemperature, above). Nothing is saved,
// and nothing runs unless it's touched. (Touching the sky and scrubbing the day were built too and removed, the user's
// calls, 2026-12-08: a touch off the number does nothing to the page behind it.)
private val BASE = android.os.SystemClock.uptimeMillis()

/**
 * Seconds on play's own clock, since the app started. ponytail: a Float, so its steps grow with the clock (about 8 ms
 * after a day, 16 after three); [android.os.SystemClock.uptimeMillis] stops while the phone sleeps, so that's days
 * awake in one process, which doesn't happen. Keep milliseconds as a Long if it ever does.
 */
fun playNow(): Float = (android.os.SystemClock.uptimeMillis() - BASE) / 1000f
