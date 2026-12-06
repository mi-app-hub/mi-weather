// JSON-file persistence (one file per key in app-private storage).
package com.jlees.miweather.data

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import kotlinx.serialization.json.encodeToStream

val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true; isLenient = true }

/** One JSON file per key in app-private storage, written atomically. */
class JsonStore(private val dir: File) {
    init { dir.mkdirs() }

    /** A file was there but couldn't be read, and was kept aside as "<key>.json.broken-<time>" (the app says so). */
    @Volatile var keptAside = false

    /**
     * The value saved under [key], or null when there's none. A file that's there but can't be read (damaged, or written
     * by something this version can't make sense of) is moved aside rather than left for the next save to overwrite: the
     * app starts without it, and the file stays in the data folder for a later version, or a person, to recover.
     */
    fun <T> read(key: String, s: KSerializer<T>): T? {
        val f = File(dir, "$key.json")
        if (!f.exists()) return null
        return try { json.decodeFromString(s, f.readText()) } catch (_: Exception) {
            f.renameTo(File(dir, "$key.json.broken-${System.currentTimeMillis()}"))
            keptAside = true
            null
        }
    }

    /** The file saved under [key] gone, if there is one. */
    fun delete(key: String) { File(dir, "$key.json").delete() }

    /**
     * A failed write (storage full) keeps the last good file, and says so (false), so the next try writes it again (a
     * failed rename was taken as saved, and the change waited for another to be written). Written as a stream, never as
     * one string, so big values (a place's forecasts) don't need twice their size in memory. A [key]
     * may have folders ("pictures/<name>").
     */
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @Synchronized
    fun <T> write(key: String, s: KSerializer<T>, value: T): Boolean {
        val tmp = File(dir, "$key.json.tmp")
        return try {
            tmp.parentFile?.mkdirs()
            tmp.writeSynced { json.encodeToStream(s, value, it) }
            tmp.renameTo(File(dir, "$key.json")).also { if (!it) tmp.delete() }
        } catch (_: IOException) { tmp.delete(); false }
    }

}

/**
 * One stored file, owned by the store whose state it saves: written [delayMs] after that state changes (off the main
 * thread) once [launchIn] runs, or right away by [writeNow] (the app is closing). The wait isn't restarted by further
 * changes: state that keeps changing (a download's progress) is still written every [delayMs], not only once it stops.
 */
class Saver<T>(private val delayMs: Long, private val read: () -> T, private val write: (T) -> Boolean) {
    /** The value on disk: the one loaded, then the last one written. Compared by value (the states are data classes, lists and maps). */
    @Volatile private var written: Any? = null
    /** One write at a time: [writeNow] runs off the main thread now, beside the delayed writer. */
    private val writing = Any()

    /** Writes the state now if it changed since it was last on disk (leaving the app does this every time). */
    // (compared by value: a store handing over a fresh copy each time, `toMap()`, was written and synced every time)
    fun writeNow() { synchronized(writing) { save() } }

    /** What was just loaded is what's on disk: nothing's written until it changes (the background check, with no [launchIn], rewrote every file each run). */
    fun loaded() { written = read() }

    // (only a change, and only counted as on disk once it is: a failed write is tried again)
    private fun save() { val v = read(); if (v != written && write(v)) written = v }

    // (what's on disk is known from [loaded]: taking the state now as written hid a failed earlier write from the retry)
    fun launchIn(scope: CoroutineScope) = scope.launch {
        // (read under the lock as it's written, so an older value never lands after a newer one)
        // (unchanged since it was last on disk, leaving the app in the meantime: not written again)
        snapshotFlow(read).drop(1).conflate().collect { delay(delayMs); withContext(Dispatchers.IO) { synchronized(writing) { save() } } }
    }
}

/**
 * Writes this file and waits until its bytes are on disk before returning: a phone switched off (or an app killed)
 * right after leaves the whole file or none of it, never an empty one that a rename then puts in place of good data.
 */
fun File.writeSynced(write: (java.io.OutputStream) -> Unit) = java.io.FileOutputStream(this).use { fos ->
    val out = fos.buffered()
    write(out)
    out.flush()
    fos.fd.sync()
}
