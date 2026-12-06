// Smooth's rain drawn on the graphics chip (Android 13 and up): a small shader morphs one frame into the next for every
// pixel on screen, every frame. Each frame's field goes up once as a picture (a byte a cell), the motion between two
// frames as a tiny one, the colours as a strip; then any moment is just the shader: where each pixel's rain comes from
// in the frame before (carried along the motion) and in the frame after (carried back), mixed, then coloured. Nothing
// is worked out on the processor as it plays or is scrubbed, and it's sharp at any zoom (Settings › Radar › GPU
// Acceleration; before Android 13, or with it off, the Morpher (Morpher.kt) draws on the processor instead).
// (Everything but the colours goes up as alpha-only pictures: alpha is never colour-managed, so a wide-gamut screen
// can't bend the amounts or the motion.)
package com.jlees.miweather.radar.smooth

import com.jlees.miweather.radar.*

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import kotlin.math.roundToInt

/** [w] × [h] amounts (a byte each, row after row) as an alpha-only picture (never colour-managed). */
fun alphaBitmap(w: Int, h: Int, bytes: ByteArray): android.graphics.Bitmap {
    val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ALPHA_8)
    val rows = if (b.rowBytes == w) bytes else ByteArray(b.rowBytes * h).also { p -> // (rows padded: copied row by row)
        for (r in 0 until h) System.arraycopy(bytes, r * w, p, r * b.rowBytes, w)
    }
    b.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(rows))
    return b
}

/** Whether this phone can draw Smooth on the graphics chip: Android 13 and up. */
@get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
val gpuMorph get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/**
 * The shader: frame a carried [t] of the way along the motion, frame b carried back the rest, mixed, coloured. While a
 * set with more detail takes over from one with less (the same area, the same moment), both are worked out and their
 * amounts mixed ([detail]: the new one's share), so the shapes sharpen in place, their edges moving, rather than jumping.
 */
private const val MORPH = """
uniform shader fieldA; uniform shader fieldB; uniform shader moveX; uniform shader moveY;
uniform shader oldA; uniform shader oldB; uniform shader oldX; uniform shader oldY;
uniform shader ramp;
uniform float2 origin; uniform float2 oldOrigin;
uniform float2 scale; uniform float2 cells; uniform float2 blocks; uniform float reach; uniform float t;
uniform float2 oldScale; uniform float2 oldCells; uniform float2 oldBlocks; uniform float oldReach; uniform float oldT;
uniform float detail;
uniform float grow;
half4 main(float2 p) {
    float2 c = (p - origin) * scale;
    float2 k = c / cells * blocks;
    float2 u = (float2(moveX.eval(k).a, moveY.eval(k).a) - 0.5) * 2.0 * reach;
    float v = float(fieldA.eval(c - t * u).a) * (1.0 - t) + float(fieldB.eval(c + (1.0 - t) * u).a) * t;
    if (detail < 1.0) {
        float2 oc = (p - oldOrigin) * oldScale;
        float2 ok = oc / oldCells * oldBlocks;
        float2 ou = (float2(oldX.eval(ok).a, oldY.eval(ok).a) - 0.5) * 2.0 * oldReach;
        float ov = float(oldA.eval(oc - oldT * ou).a) * (1.0 - oldT) + float(oldB.eval(oc + (1.0 - oldT) * ou).a) * oldT;
        v = mix(ov, v, detail);
    }
    v = clamp(v * grow, 0.0, 1.0);
    return ramp.eval(float2(v * 1023.0 + 0.5, 0.5));
}
"""

/**
 * Each field's picture on the graphics chip, by the field itself (arrays compare by identity): a set still filling in
 * hands over the very same frames each time it shows more (every few hundred milliseconds), and the finished set them
 * again, so each frame goes up to the chip once, not once a set. The dozen last drawn are kept: the frames around the
 * moment showing are all it needs at once. (Drawn on the main thread only.)
 */
private val fieldPictures = object : LinkedHashMap<ByteArray, BitmapShader>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ByteArray, BitmapShader>?) = size > 12
}

/**
 * The one shader every set draws with (and its paint), made when first needed (main thread only). Let go with the
 * pictures ([forgetFieldPictures]): a shader holds on to every input it was given, so the last frame's pictures stayed.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object SharedMorph {
    private var made: Pair<RuntimeShader, Paint>? = null
    fun get(): Pair<RuntimeShader, Paint> = made ?: RuntimeShader(MORPH).let { it to Paint().apply { shader = it } }.also { made = it }
    fun forget() { made = null }
}

/** The frame pictures let go, and the shader holding the last ones (the app gone to the background; on the main thread, as they're used). */
fun forgetFieldPictures() {
    fieldPictures.clear()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) SharedMorph.forget()
}

/** Draws [RainBlobs] moments with the shader. One per set; its pictures made as they're first needed. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class GpuMorph(val blobs: RainBlobs) {
    // (one shader for every set, compiled once: each draw sets all its inputs, and drawing is on the main thread only;
    // one per set compiled again on the main thread for each partial set a build handed over)
    private val shader get() = SharedMorph.get().first
    private val paint get() = SharedMorph.get().second
    // each frame's motion to the next as pictures, made once (its fields' pictures are kept by the fields themselves:
    // [fieldPictures])
    private val moves = HashMap<Int, Pair<BitmapShader, BitmapShader>>()
    private var rampFor: Ramp? = null
    private var rampShader: BitmapShader? = null
    private val area = RectF()
    /** How far the motion reaches (cells): the motion pictures' 0 … 1 span this either way. */
    private val reach = blobs.reach // (worked out where the set was made, off the main thread)

    private fun linear(b: Bitmap, mode: Shader.TileMode = Shader.TileMode.CLAMP) = BitmapShader(b, mode, mode).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }

    private fun alpha(w: Int, h: Int, bytes: ByteArray, mode: Shader.TileMode = Shader.TileMode.CLAMP) = linear(alphaBitmap(w, h, bytes), mode)

    // (past its edges, no rain: a set handing over to one for another area never smears its edge across the gap)
    private fun field(i: Int) = fieldPictures.getOrPut(blobs.fields[i]) { alpha(blobs.cols, blobs.rows, blobs.fields[i], Shader.TileMode.DECAL) }

    private fun move(i: Int) = moves.getOrPut(i) {
        val n = blobs.blocksX * blobs.blocksY
        fun enc(m: FloatArray) = ByteArray(n) { k -> ((m.getOrElse(k) { 0f } / reach * 0.5f + 0.5f) * 255).roundToInt().coerceIn(0, 255).toByte() }
        alpha(blobs.blocksX, blobs.blocksY, enc(blobs.moveX[i])) to alpha(blobs.blocksX, blobs.blocksY, enc(blobs.moveY[i]))
    }

    private fun ramp(r: Ramp): BitmapShader {
        if (rampFor !== r) { rampFor = r; rampShader = linear(Bitmap.createBitmap(IntArray(1024) { blobArgb(it / 1023f, r) }, 1024, 1, Bitmap.Config.ARGB_8888)) }
        return rampShader!!
    }

    /**
     * Draws frame [a] [t] of the way into [to] (along a's motion), its rain at [grow] of its strength, in [r]'s colours,
     * the set's area at [dst] on [canvas] (screen px), only where it meets [clip]. With [old] (a set with less detail over
     * the same area, being taken over), its frame [oa] [ot] of the way into [oto] too, this set's share [detail].
     */
    fun draw(
        canvas: Canvas, a: Int, to: Int, t: Float, grow: Float, r: Ramp, dst: RectF, clip: RectF,
        old: GpuMorph? = null, oa: Int = 0, oto: Int = 0, ot: Float = 0f, detail: Float = 1f, oldDst: RectF? = null,
    ) {
        val b = blobs
        shader.setInputShader("fieldA", field(a))
        shader.setInputShader("fieldB", field(to))
        val (mx, my) = move(a)
        shader.setInputShader("moveX", mx)
        shader.setInputShader("moveY", my)
        shader.setInputShader("ramp", ramp(r))
        shader.setFloatUniform("origin", dst.left, dst.top)
        shader.setFloatUniform("scale", b.cols / dst.width(), b.rows / dst.height())
        shader.setFloatUniform("cells", b.cols.toFloat(), b.rows.toFloat())
        shader.setFloatUniform("blocks", b.blocksX.toFloat(), b.blocksY.toFloat())
        shader.setFloatUniform("reach", reach)
        shader.setFloatUniform("t", if (a == to) 0f else t)
        shader.setFloatUniform("grow", grow)
        // the set taken over (or, without one, this one again: never read)
        val o = old ?: this
        val ob = o.blobs
        shader.setInputShader("oldA", o.field(if (old != null) oa else a))
        shader.setInputShader("oldB", o.field(if (old != null) oto else to))
        val (ox, oy) = o.move(if (old != null) oa else a)
        shader.setInputShader("oldX", ox)
        shader.setInputShader("oldY", oy)
        // (the set handed over from: its own place on screen, another area's or this one's)
        val od = if (old != null && oldDst != null) oldDst else dst
        shader.setFloatUniform("oldOrigin", od.left, od.top)
        shader.setFloatUniform("oldScale", ob.cols / od.width(), ob.rows / od.height())
        shader.setFloatUniform("oldCells", ob.cols.toFloat(), ob.rows.toFloat())
        shader.setFloatUniform("oldBlocks", ob.blocksX.toFloat(), ob.blocksY.toFloat())
        shader.setFloatUniform("oldReach", o.reach)
        shader.setFloatUniform("oldT", if (old == null || oa == oto) 0f else ot)
        shader.setFloatUniform("detail", if (old == null) 1f else detail.coerceIn(0f, 1f))
        area.set(dst); if (area.intersect(clip)) canvas.drawRect(area, paint)
    }
}
