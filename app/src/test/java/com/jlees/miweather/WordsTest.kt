package com.jlees.miweather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import com.jlees.miweather.data.Languages
import com.jlees.miweather.ui.common.Pack
import com.jlees.miweather.ui.common.PackFile
import com.jlees.miweather.ui.common.Words
import com.jlees.miweather.ui.common.plural
import com.jlees.miweather.ui.common.str
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

/**
 * Every word the app shows comes from its string resources (res/values/strings.xml), so each language is a translation
 * of that file and nothing else (mi-brand §4a Languages). This holds the line: English written straight into a UI call
 * fails here, with the file and line to move it from.
 */
@RunWith(RobolectricTestRunner::class)
class WordsTest {
    // the calls that put words on screen or say them (TalkBack), followed by a written-out string with letters in it
    private val shown = Regex(
        """(\bTxt\(|\bNote\(|\bValue\(|\bExplain\(|\bHeading\(|Notices\.show\(|\bUndo\(|EmptyState\("[a-z_]+", |""" +
            """\b(?:Switch|Choice)?Item\("[a-z_]+", |label = |contentDescription = |stateDescription = |SettingsRow\(|SettingsHeading\()"((?:[^"\\]|\\.)*)""""
    )
    /** Whether [literal] has words in it once its \${…} and \$name values are taken out ("\${n}%" has none). */
    private fun wordy(literal: String) = Regex("[A-Za-z]{2}").containsMatchIn(literal.replace(Regex("""\$\{[^}]*\}|\$[A-Za-z_]\w*"""), ""))

    @Test fun noWordsAreWrittenIntoTheCode() {
        val src = File("src/main/java").takeIf { it.isDirectory } ?: File("app/src/main/java")
        val found = src.walk().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, line ->
                // (an animation's label names it for the tools, it isn't shown: one lowercase word)
                val words = shown.findAll(line).any { wordy(it.groupValues[2]) && !(it.groupValues[1] == "label = " && (Regex("""(AsState|Transition|animate\w*)\(""").containsMatchIn(line) || Regex("[a-z]+").matches(it.groupValues[2]))) }
                if (!line.trimStart().startsWith("//") && words) "${f.name}:${i + 1}: ${line.trim().take(100)}" else null
            }
        }.toList()
        assertTrue("words written into the code (move each to res/values/strings.xml, and read it with str()):\n" + found.joinToString("\n"), found.isEmpty())
    }

    @Test fun wordsAreReadInTheAppsLanguageWhenAskedFor() {
        // (looked up when used, never kept: the app's language changing changes what's read next, numbers included)
        assertEquals("Couldn't reach Open-Meteo", com.jlees.miweather.ui.common.str(R.string.couldnt_reach_x, "Open-Meteo"))
        assertEquals("3 places", com.jlees.miweather.ui.common.plural(R.plurals.places, 3))
        assertEquals("1 place", com.jlees.miweather.ui.common.plural(R.plurals.places, 1))
        RuntimeEnvironment.setQualifiers("de-rDE")
        try { assertEquals("Updated 2 days ago", com.jlees.miweather.ui.common.plural(R.plurals.updated_days_ago, 2)) } finally { RuntimeEnvironment.setQualifiers("en-rUS") }
    }

    @Test fun aPacksWordsComeFirstAndEnglishFillsIn() {
        Words.pack = Pack(Locale.forLanguageTag("es"),
            mapOf("couldnt_reach_x" to "No se pudo conectar con %1\$s", "x_min" to "%1\$s min %2\$s", "eeee_mmmm_d" to "EEEE, d 'de' MMMM"),
            mapOf("places" to mapOf("one" to "1 lugar", "other" to "%1\$d lugares")))
        try {
            assertEquals("No se pudo conectar con Open-Meteo", str(R.string.couldnt_reach_x, "Open-Meteo"))
            assertEquals("Back", str(R.string.back)) // (not in the pack: English)
            assertEquals("1 lugar", plural(R.plurals.places, 1))
            assertEquals("3 lugares", plural(R.plurals.places, 3))
            assertEquals("Restored 2 places", plural(R.plurals.restored_places, 2))
            assertEquals("5 min", str(R.string.x_min, 5)) // (a translation wanting more than it's given: English, not a crash)
            // (dates in the pack's language, whatever the process's default locale: Android resets that)
            assertEquals("martes, 8 de diciembre", com.jlees.miweather.weather.longDay(java.time.LocalDate.of(2026, 12, 8)))
        } finally { Words.pack = null }
    }

    @Test fun aPackOnThePhoneIsReplacedOnlyWhenTheReleasesCopyDiffers() {
        val onPhone = "{\"lang\":\"es\"}".toByteArray()
        fun listing(digest: String?) = """{"assets":[{"name":"fr.json","digest":"sha256:00"},{"name":"es.json"${digest?.let { ",\"digest\":\"$it\"" } ?: ""}}]}"""
        assertFalse(Languages.changed(listing("sha256:" + Languages.sha256(onPhone)), "es", onPhone)) // (the same: nothing to do)
        assertTrue(Languages.changed(listing("sha256:" + Languages.sha256("{}".toByteArray())), "es", onPhone)) // (fixed on GitHub)
        assertFalse(Languages.changed(listing(null), "es", onPhone)) // (no SHA listed: nothing downloaded on a guess)
        assertFalse(Languages.changed(listing("sha256:x"), "de", onPhone)) // (not in the release)
        assertFalse(Languages.changed("not json", "es", onPhone))
    }

    @Test fun aPacksBrokenDatePatternIsEnglishNotACrash() {
        // a downloaded pack's pattern that won't parse falls back to English's, in any language (it crashed every screen
        // and background check that shows a time, 2026-12-10)
        Words.pack = Pack(Locale.forLanguageTag("xx"), mapOf("h_mm_a" to "h:mm 'a", "mmm_d" to "q MMM", "mmm_d_yyyy" to "''z", "eeee_mmmm_d" to "EEEE '"), emptyMap())
        try {
            val zone = java.time.ZoneOffset.UTC
            val sec = java.time.LocalDateTime.of(2026, 12, 8, 15, 45).toEpochSecond(zone)
            assertTrue(com.jlees.miweather.weather.clock(sec, zone, false).contains("45"))
            val today = java.time.LocalDate.of(2026, 12, 8)
            assertTrue(com.jlees.miweather.weather.dayLabel(today.plusDays(20), today).isNotEmpty())
            assertTrue(com.jlees.miweather.weather.dayLabel(today.plusYears(1), today).isNotEmpty())
            assertTrue(com.jlees.miweather.weather.longDay(today).isNotEmpty())
        } finally { Words.pack = null }
    }

    @Test fun nounsKeepTheirCapitalsOnlyWhereTheLanguageDoes() {
        // German capitalises nouns, never adjectives: "Regen" stays, "Hoch" goes lowercase ("UV heute hoch"; it read
        // "UV heute Hoch", 2026-12-12); elsewhere both go lowercase, in the app's language
        Words.pack = Pack(Locale.GERMAN, emptyMap(), emptyMap(), nounCapitals = true)
        try {
            assertEquals("Regen", com.jlees.miweather.ui.common.lowerNoun("Regen"))
            assertEquals("hoch", com.jlees.miweather.ui.common.lower("Hoch"))
        } finally { Words.pack = null }
        assertEquals("rain", com.jlees.miweather.ui.common.lowerNoun("Rain")); assertEquals("high", com.jlees.miweather.ui.common.lower("High"))
    }

    @Test fun aDamagedPackIsForgottenButOneThatCantBeReadIsKept() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val dir = File(ctx.filesDir, "languages").apply { mkdirs() }
        try {
            // (reads, but isn't a pack: forgotten, English in use)
            File(dir, "es.json").writeText("not a pack"); File(dir, "current").writeText("es")
            Languages.apply(ctx)
            assertTrue(Words.pack == null); assertFalse(File(dir, "es.json").exists()); assertTrue(Languages.current(ctx) == null)
            // (can't be read just now, here a folder in its place: kept for next time)
            File(dir, "es.json").mkdirs(); File(dir, "current").writeText("es")
            Languages.apply(ctx)
            assertTrue(File(dir, "es.json").exists()); assertEquals("es", Languages.current(ctx))
        } finally { Words.pack = null; dir.deleteRecursively() }
    }

    @Test fun everyPackIsOfferedAndReadsAsAPack() {
        // (each translations/<lang>.json parses as the app reads it, in its own language, and is in Languages.ALL)
        val dir = File("../translations").takeIf { it.isDirectory } ?: File("translations")
        val json = Json { ignoreUnknownKeys = true }
        val packs = dir.listFiles { f -> f.extension == "json" }!!.map { f -> f.nameWithoutExtension to json.decodeFromString(PackFile.serializer(), f.readText()) }
        packs.forEach { (name, p) -> assertEquals(name, p.lang); assertTrue(p.strings.isNotEmpty()) }
        // (and every date pattern a pack gives parses and writes what the app hands it, a time of day or a date, in its language)
        val time = java.time.LocalTime.of(15, 45); val date = java.time.LocalDate.of(2026, 12, 8)
        packs.forEach { (name, p) -> mapOf("h_mm_a" to time, "mmm_d" to date, "mmm_d_yyyy" to date, "eeee_mmmm_d" to date).forEach { (k, t) ->
            p.strings[k]?.let { pat -> assertTrue("$name $k: $pat", runCatching { java.time.format.DateTimeFormatter.ofPattern(pat, Locale.forLanguageTag(name)).format(t) }.isSuccess) }
        } }
        assertEquals(packs.map { it.first }.sorted(), Languages.ALL.map { it.code }.sorted())
    }
}
