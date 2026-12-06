// Smooth's reading of RainViewer's pictures done on the graphics chip (Android 13 and up, Settings › Radar › GPU
// Acceleration), where that's quicker (Quicker): each picture read back to how much rain or snow every pixel shows (its
// nearest colour in the two scales), a small shader drawn off screen and read back. Failing, it gives null: the processor
// does it. (Pictures still unpack from PNG on the processor: there's no way to hand that to the chip.)
package com.jlees.miweather.radar.smooth

import com.jlees.miweather.radar.*

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Build
import androidx.annotation.RequiresApi
import java.nio.ByteBuffer

/** [w] × [h] amounts (a byte each, row after row) as an alpha-only picture (never colour-managed). */
fun alphaBitmap(w: Int, h: Int, bytes: ByteArray): Bitmap {
    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
    val rows = if (b.rowBytes == w) bytes else ByteArray(b.rowBytes * h).also { p -> // (rows padded: copied row by row)
        for (r in 0 until h) System.arraycopy(bytes, r * w, p, r * b.rowBytes, w)
    }
    b.copyPixelsFromBuffer(ByteBuffer.wrap(rows))
    return b
}

/** A picture as a shader input, read exactly at its pixels ([linear]: smoothly between them). */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun input(b: Bitmap, linear: Boolean = false) =
    BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = if (linear) BitmapShader.FILTER_MODE_LINEAR else BitmapShader.FILTER_MODE_NEAREST }

// RainViewer's picture to strengths, three pixels to each pixel drawn (in its red, green and blue): each pixel's nearest
// colour of the two scales (compared premultiplied, as stored), and what that colour stands for in the layer asked for
private const val READ = """
uniform shader tile;
uniform float4 pal[170];
uniform float val[170];
uniform float width;
float one(float x, float y) {
    if (x >= width) return 0.0;
    float4 p = float4(tile.eval(float2(x + 0.5, y))) * 255.0;
    if (p.a < 6.0) return 0.0;
    float best = 1e9; float v = 0.0;
    for (int i = 0; i < 170; i++) {
        float4 d = p - pal[i];
        float e = dot(d, d);
        if (e < best) { best = e; v = val[i]; }
    }
    return v;
}
half4 main(float2 p) {
    float x = floor(p.x) * 3.0;
    return half4(one(x, p.y), one(x + 1.0, p.y), one(x + 2.0, p.y), 255.0) / 255.0;
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object GpuCompute {
    /** An off-screen picture of one size, drawn into by the chip and read back. A few kept (the sizes repeat). */
    private class Target(val w: Int, val h: Int) {
        val reader: ImageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2, HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_CPU_READ_OFTEN)
        val node = RenderNode("radar").apply { setPosition(0, 0, w, h) }
        val renderer = HardwareRenderer().apply { setContentRoot(node); setSurface(reader.surface) }
        fun close() { renderer.destroy(); reader.close() }
    }
    private val targets = LinkedHashMap<Long, Target>()
    private val paint = Paint().apply { blendMode = BlendMode.SRC }
    private val read by lazy { RuntimeShader(READ) }
    /** The two scales' colours (premultiplied, 0 … 255), and each one's strength for rain and for snow. */
    private val palette by lazy { paletteForChip() }

    /** [shader] drawn over [w] × [h] and read back: 4 bytes a pixel (red, green, blue, alpha), row after row. */
    private fun run(shader: Shader, w: Int, h: Int): ByteArray? {
        val key = (w.toLong() shl 32) or h.toLong()
        val t = targets.remove(key) ?: Target(w, h)
        targets[key] = t
        while (targets.size > 6) targets.remove(targets.keys.first())?.close()
        paint.shader = shader
        t.node.beginRecording().drawPaint(paint); t.node.endRecording()
        t.renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        var img = t.reader.acquireLatestImage()
        var tries = 0
        while (img == null && tries++ < 50) { Thread.sleep(2); img = t.reader.acquireLatestImage() }
        return img?.use { im ->
            val plane = im.planes[0]; val buf = plane.buffer; val stride = plane.rowStride
            val out = ByteArray(w * h * 4)
            for (y in 0 until h) { buf.position(y * stride); buf.get(out, y * w * 4, w * 4) }
            out
        }
    }

    /** Three values a pixel ([packed], from [run]) back as [n] values in a row of [w] pixels, [rows] rows. */
    private fun unpack(packed: ByteArray, w: Int, n: Int, rows: Int) = ByteArray(n * rows) { k ->
        val r = k / n; val c = k % n
        packed[(r * w + c / 3) * 4 + c % 3]
    }

    /** A RainViewer picture's strengths for [snow] or rain (as [strengths] reads them), or null. */
    @Synchronized fun strengths(tile: Bitmap, snow: Boolean): ByteArray? = runCatching {
        val w = (tile.width + 2) / 3
        read.setInputShader("tile", input(tile))
        read.setFloatUniform("pal", palette.first)
        read.setFloatUniform("val", if (snow) palette.third else palette.second)
        read.setFloatUniform("width", tile.width.toFloat())
        run(read, w, tile.height)?.let { unpack(it, w, tile.width, tile.height) }
    }.getOrNull()

}
