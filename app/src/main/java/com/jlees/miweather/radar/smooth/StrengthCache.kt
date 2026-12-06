// The radar's pictures, kept as what Smooth reads from them: each tile's rain (or snow) strength, a byte a pixel, already
// decoded and read from its colours. In memory (up to 24 MB, by the phone's heap: heapShare) and on the phone, compressed (mostly clear sky: a 64 KB tile is a
// few KB), in cacheDir/radar, capped at about 50 MB, the longest unused going first. Every tile's address names its time
// so what's kept never goes out of date: a window looked at before is assembled again from here,
// without fetching or decoding anything, and as time moves on only the new frames' tiles are read.
package com.jlees.miweather.radar.smooth

import com.jlees.miweather.radar.*

import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

private const val DISK_CAP = 50L shl 20
private const val DISK_TRIM_TO = 40L shl 20

object StrengthCache {
    @Volatile private var dir: File? = null
    /** Whether the radar keeps anything on the phone (Settings › Radar › Keep Radar): off, memory only, for the session. */
    @Volatile var keep = true
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val written = java.util.concurrent.atomic.AtomicInteger()
    /** Bumped when everything's cleared: writes queued before it are dropped, not left on the phone after. */
    @Volatile private var generation = 0
    private val memory = object : LruCache<String, ByteArray>(com.jlees.miweather.radar.heapShare(0.08, 24L shl 20)) {
        // (the one shared clear tile counted as next to nothing: it filled the cache with nothing on clear days)
        override fun sizeOf(key: String, value: ByteArray) = if (isClearTile(value)) key.length * 2 + 64 else value.size // (its key and entry, so the cap still bounds them)
    }

    /** Where it's kept on the phone (set once, from the app's cache folder). */
    fun at(folder: File) { if (dir == null) dir = folder }

    /** A tile's strengths, by [key] (what read it and its address; [size] pixels a side), or null when it's never been read. */
    suspend fun get(key: String, size: Int): ByteArray? {
        memory.get(key)?.let { return it }
        if (!keep) return null
        val f = dir?.let { File(it, cacheName(key)) }?.takeIf { it.exists() } ?: return null
        // (one that won't read, cut short by the app stopping mid-write, is thrown away: read again from its picture)
        return withContext(Dispatchers.IO) {
            runCatching { (if (f.length() == 0L) clearTile(size) else inflate(f.readBytes())).also { f.setLastModified(System.currentTimeMillis()) } }.onFailure { f.delete() }.getOrNull()
        }?.also { memory.put(key, it) }
    }

    /** Keeps a tile's strengths: in memory now, on the phone shortly (compressed, off the main thread). */
    fun put(key: String, bytes: ByteArray) {
        memory.put(key, bytes)
        if (!keep) return
        val d = dir ?: return
        val g = generation
        writes.launch {
            if (!keep || g != generation) return@launch
            runCatching {
                // (a clear tile: an empty file, which says so; one of them per tile was most of the folder on a clear day)
                val f = File(d, cacheName(key))
                d.mkdirs(); writeWhole(f, if (isClearTile(bytes)) ByteArray(0) else deflate(bytes))
                // (cleared, or Keep Radar switched off, while it was being written: not left behind, where nothing trims it)
                if (!keep || g != generation) { f.delete(); return@runCatching }
                if (written.incrementAndGet() % 50 == 1) trimFolder(d, DISK_CAP, DISK_TRIM_TO)
            }
        }
    }

    /** What's in memory let go (the phone's copies stay: read back as they're needed). */
    fun trimMemory() = memory.evictAll()

    /** Everything kept, gone (Settings › Radar › Storage). */
    fun clear() { generation++; memory.evictAll(); dir?.listFiles()?.forEach { it.delete() } }

}

/** [bytes] compressed (quickly: mostly runs of zeros, which shrink to almost nothing at any level). */
fun deflate(bytes: ByteArray): ByteArray {
    // (ended here: a stream handed its own Deflater doesn't end it, and each one's native memory waited for a GC)
    val d = Deflater(Deflater.BEST_SPEED)
    try { return ByteArrayOutputStream().also { out -> DeflaterOutputStream(out, d).use { it.write(bytes) } }.toByteArray() } finally { d.end() }
}

/** [bytes] as they were before [deflate]. */
fun inflate(bytes: ByteArray): ByteArray = InflaterInputStream(bytes.inputStream()).use { it.readBytes() }
