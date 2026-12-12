// The languages mi. Weather speaks beyond English (Settings › Language): each a pack of its words (ui/common/Words.kt's
// PackFile), downloaded when it's chosen from the app's GitHub release `languages` (one release for every language; a
// fix replaces that language's file there, so every version of the app gets it: no fingerprint pinned here), checked to
// be a whole pack in that language (translations/<lang>.json, scripts/build_language_packs.py), and kept in
// files/languages/. A pack in use is kept up to date: at launch, at most every 12 hours, the release's list of files is
// asked for (one small request to GitHub, only with a pack in use), and when that language's file there isn't the one
// on the phone (its SHA-256, which GitHub lists), the new one is downloaded and put to use (the user's ask, 2026-12-08). Which one is in
// use is kept there too (current), read as the app starts, so every screen, notification and widget has it.
package com.jlees.miweather.data

import android.content.Context
import com.jlees.miweather.radar.writeWhole
import com.jlees.miweather.ui.common.Pack
import com.jlees.miweather.ui.common.PackFile
import com.jlees.miweather.ui.common.Words
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

object Languages {
    /** A language on offer: its tag ("es"), its name in itself ("Español") and its pack's size (KB, about). */
    class Lang(val code: String, val name: String, val english: String, val kb: Int)

    /** Where the packs are served: the app's own GitHub release, as the detailed offline map is. */
    private const val BASE = "https://github.com/mi-app-hub/mi-weather/releases/download/languages/"
    /** The release's list of files, each with its SHA-256 (GitHub's API): whether a pack on the phone is still current. */
    private const val LISTING = "https://api.github.com/repos/mi-app-hub/mi-weather/releases/tags/languages"
    private const val CHECK_EVERY_MS = 12 * 3_600_000L

    /** English's name: each language is named in itself, in every language (so not in strings.xml). */
    const val ENGLISH = "English"

    /** The packs on offer (scripts/build_language_packs.py keeps their sizes). */
    val ALL = listOf(
        Lang("es", "Español", "Spanish", 65),
        Lang("fr", "Français", "French", 67),
        Lang("de", "Deutsch", "German", 65),
        Lang("it", "Italiano", "Italian", 65),
        Lang("pt-BR", "Português (Brasil)", "Portuguese (Brazil)", 65),
        Lang("ja", "日本語", "Japanese", 69),
        Lang("zh-Hans", "简体中文", "Chinese (Simplified)", 59),
        Lang("ko", "한국어", "Korean", 65),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private fun dir(ctx: Context) = File(ctx.filesDir, "languages")
    private fun file(ctx: Context, code: String) = File(dir(ctx), "$code.json")
    private fun currentFile(ctx: Context) = File(dir(ctx), "current")
    private fun checkedFile(ctx: Context) = File(dir(ctx), "checked")

    /** The language in use (null: English, the app's own). */
    fun current(ctx: Context): String? = runCatching { currentFile(ctx).readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() && downloaded(ctx, it) }

    fun downloaded(ctx: Context, code: String) = file(ctx, code).exists()

    /**
     * The pack chosen put to use: its words and its language (dates, times, numbers: Words.locale) for Words, so
     * everything after this speaks it. Called as the app starts (WeatherApp) and on a change.
     */
    fun apply(ctx: Context) {
        val code = current(ctx)
        // (read, then parsed: a read that fails once (the phone busy at start-up) keeps the pack for next time; only one
        // that reads but won't parse, damaged, is forgotten, so Settings shows English in use and it can be downloaded
        // again, not "In use" while English shows)
        val text = code?.let { c -> runCatching { file(ctx, c).readText() }.getOrNull() }
        val pack = text?.let { t -> runCatching { Pack.of(json.decodeFromString(PackFile.serializer(), t)) }.getOrNull() }
        Words.pack = pack
        if (code != null && text != null && pack == null) { file(ctx, code).delete(); currentFile(ctx).delete() }
    }

    /** [code] chosen (null: English): kept, and put to use. Downloaded first if it isn't here (off the main thread). */
    fun choose(ctx: Context, code: String?) {
        if (code != null && !downloaded(ctx, code)) download(ctx, ALL.first { it.code == code })
        dir(ctx).mkdirs()
        writeWhole(currentFile(ctx), (code ?: "").toByteArray())
        apply(ctx)
    }

    /** Downloads [lang]'s pack and keeps it if it's whole and in that language. Throws when it can't be had or isn't right. */
    fun download(ctx: Context, lang: Lang) {
        val bytes = com.jlees.miweather.weather.Http.bytes(BASE + "${lang.code}.json", "application/json", limit = 2 shl 20) // (a pack is under 100 KB)
        // (cut short or not a pack: it doesn't parse; another language's: refused)
        val pack = runCatching { json.decodeFromString(PackFile.serializer(), bytes.decodeToString()) }.getOrNull()
        if (pack?.lang != lang.code || pack.strings.isEmpty()) throw java.io.IOException("not the ${lang.code} pack")
        dir(ctx).mkdirs()
        writeWhole(file(ctx, lang.code), bytes)
    }

    /**
     * The pack in use brought up to date, when it's been 12 hours since the last look: the language put to use again if
     * its file on GitHub changed. The language updated, or null (none in use, not due, unchanged, or it couldn't be had:
     * the pack on the phone stays as it is). Off the main thread.
     */
    fun refresh(ctx: Context, now: Long = System.currentTimeMillis()): Lang? = runCatching {
        // (any failure, a full phone's write among them, is no update: never a crash at launch)
        val lang = current(ctx)?.let { c -> ALL.firstOrNull { it.code == c } } ?: return null
        val checked = runCatching { checkedFile(ctx).readText().trim().toLong() }.getOrDefault(0L)
        if (now - checked < CHECK_EVERY_MS) return null
        val listing = runCatching { com.jlees.miweather.weather.Http.get(LISTING, "application/vnd.github+json", limit = 1 shl 20) }.getOrNull() ?: return null
        writeWhole(checkedFile(ctx), now.toString().toByteArray())
        if (!changed(listing, lang.code, file(ctx, lang.code).readBytes())) return null
        runCatching { download(ctx, lang) }.getOrElse { return null }
        apply(ctx)
        lang
    }.getOrNull()

    /**
     * Whether [code]'s file in the release ([listing], GitHub's answer) isn't [onPhone]: its SHA-256 differs. Not when the
     * listing doesn't have it or says no SHA (an older upload): nothing's downloaded on a guess.
     */
    internal fun changed(listing: String, code: String, onPhone: ByteArray): Boolean {
        val assets = runCatching { org.json.JSONObject(listing).getJSONArray("assets") }.getOrNull() ?: return false
        val digest = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name") == "$code.json" }
            ?.optString("digest").orEmpty()
        if (!digest.startsWith("sha256:")) return false
        return digest.removePrefix("sha256:").lowercase() != sha256(onPhone)
    }

    internal fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).toHexString()

    /** [code]'s pack removed from the phone; in use, back to English. */
    fun remove(ctx: Context, code: String) {
        if (current(ctx) == code) choose(ctx, null)
        file(ctx, code).delete()
    }
}
