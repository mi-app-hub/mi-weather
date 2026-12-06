// Backup and restore: one .miweatherdata file, a zip holding data.json ({settings, places}). No cloud, no account: the
// user puts the file wherever they like. Unknown keys are ignored, so an older app reads a newer backup. Forecasts
// aren't in it: they're fetched again.
package com.jlees.miweather.data

import android.content.Context
import android.net.Uri
import com.jlees.miweather.weather.Place
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ImportError(val title: String, message: String) : Exception(message)

@Serializable
class Backup(
    val settings: Settings = Settings(),
    val places: List<Place> = emptyList(),
)

object DataTransfer {
    fun exportTo(ctx: Context, uri: Uri, backup: Backup) {
        ctx.contentResolver.openOutputStream(uri)?.use { out ->
            ZipOutputStream(out).use { zip -> zip.putNextEntry(ZipEntry("data.json")); zip.write(encode(backup).toByteArray()); zip.closeEntry() }
        } ?: throw ImportError("Couldn't Save", "The file couldn't be opened.")
    }

    fun import(ctx: Context, uri: Uri): Backup {
        var raw: ByteArray? = null
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name == "data.json") raw = java.io.ByteArrayOutputStream().also { zip.copyCapped(it, MAX_DATA) }.toByteArray()
                }
            }
        }
        return decode(String(raw ?: throw ImportError("Not a Backup", "Choose a file exported from mi. Weather.")))
    }

    fun encode(b: Backup): String = json.encodeToJsonElement(b).toString()

    /** data.json read back, repaired and brought up to date. */
    fun decode(text: String): Backup {
        val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: throw ImportError("Not a Backup", "This file doesn't hold mi. Weather data.")
        val b = runCatching { json.decodeFromJsonElement<Backup>(obj) }.getOrNull() ?: throw ImportError("Not a Backup", "This file doesn't hold mi. Weather data.")
        val places = b.places.filter { it.id.isNotBlank() && it.lat in -90.0..90.0 && it.lon in -180.0..180.0 }.distinctBy { it.id }
        return Backup(b.settings.sanitized().migrated(), places)
    }

    // a backup is a file from anywhere: what's in it is read only up to a size no real one comes near
    private const val MAX_DATA = 8L shl 20

    private fun java.io.InputStream.copyCapped(out: java.io.OutputStream, max: Long) {
        val buf = ByteArray(64 * 1024); var total = 0L
        while (true) {
            val n = read(buf); if (n < 0) break
            total += n
            if (total > max) throw ImportError("Not a Backup", "This file is too big to be an mi. Weather backup.")
            out.write(buf, 0, n)
        }
    }
}

/**
 * The places restoring [this] would add beside [have]: those not here already, never the other phone's My Location (it'd
 * stand here as where you are). "Adds 3 places" was said of a backup of the very places already here.
 */
fun Backup.newPlaces(have: List<com.jlees.miweather.weather.Place>): List<com.jlees.miweather.weather.Place> =
    places.filter { p -> p.id != com.jlees.miweather.location.Locate.ID && have.none { it.id == p.id } }
