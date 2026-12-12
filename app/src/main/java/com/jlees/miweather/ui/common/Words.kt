// The app's words, from its string resources (res/values/strings.xml) or a downloaded language pack, for code that
// isn't a composable as well as code that is: the rules (Rules.kt and the like), notifications, widgets, the background
// check. Looked up when they're used, never kept: a string made once at start-up would stay in the language it started
// in. A pack ([Pack]) holds a language's words by the same names as strings.xml; anything it lacks is English. Kit
// file (mi-brand §6 "Languages").
package com.jlees.miweather.ui.common

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.annotation.StringRes
import kotlinx.serialization.Serializable
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** A language pack as it's stored: its language tag ("es"), and its words and counts by strings.xml's names. */
@Serializable
class PackFile(val lang: String, val version: Int = 1, val strings: Map<String, String> = emptyMap(), val plurals: Map<String, Map<String, String>> = emptyMap(), val nounCapitals: Boolean = false)

/** A language pack in use: [locale] formats its numbers and picks its plural forms. */
class Pack(val locale: Locale, val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>, val nounCapitals: Boolean = false) {
    companion object {
        fun of(file: PackFile) = Pack(Locale.forLanguageTag(file.lang), file.strings, file.plurals, file.nounCapitals)
    }
}

// (the application's context only, which lives as long as the process: not a screen's, which would leak)
@android.annotation.SuppressLint("StaticFieldLeak")
object Words {
    @Volatile private var app: Context? = null
    /**
     * The language pack in use, or null: the app's own (English, or a translation built in). Compose state, so a change
     * redraws every word on screen where it is (each composable that read one reads it again), with no restart.
     */
    var pack: Pack? by androidx.compose.runtime.mutableStateOf<Pack?>(null)
    /** The app's language, for dates, times and numbers written outside str(): the pack's, else the phone's. (Not
     *  Locale.setDefault: Android puts the phone's back whenever the configuration's applied.) */
    val locale: Locale get() = pack?.locale ?: Locale.getDefault()
    private val names = ConcurrentHashMap<Int, String>()

    /** Set once, from the Application (WeatherApp), before anything asks for words. */
    fun init(ctx: Context) { app = ctx.applicationContext }

    internal fun res() = (app ?: error("Words.init wasn't called")).resources
    /** A resource's name ("rain_until_about_x"), as a pack keys it. */
    internal fun name(id: Int): String = names.getOrPut(id) { res().getResourceEntryName(id) }
}

/** A word that isn't a noun (a level, a strength, "tomorrow") set into the middle of a sentence: lowercased, in the app's language. */
fun lower(word: String): String = word.lowercase(Words.locale)

/**
 * A noun (a weather word, a pollen, a condition) set into the middle of a sentence: lowercased, or kept as it is in a
 * language that capitalises its nouns (German: "Regen", never "regen"; a pack's `nounCapitals`). Its adjectives still
 * go lowercase ([lower]): "UV heute hoch", not "Hoch".
 */
fun lowerNoun(word: String): String = if (Words.pack?.nounCapitals == true) word else word.lowercase(Words.locale)

/** The words [id], with [args] put in their places (%1$s, %2$d …): the pack's when it has them, else the app's. */
fun str(@StringRes id: Int, vararg args: Any): String {
    val p = Words.pack
    // (a pack's words that don't fit the arguments, a stale or broken pack, are English instead, never a crash)
    p?.strings?.get(Words.name(id))?.let { w -> (if (args.isEmpty()) w else runCatching { String.format(p.locale, w, *args) }.getOrNull())?.let { return it } }
    return Words.res().getString(id, *args)
}

/** The words [id] for a count of [n] ("1 place", "3 places"), [n] and [args] put in their places, in the language's own forms. */
fun plural(@PluralsRes id: Int, n: Int, vararg args: Any): String {
    val p = Words.pack
    p?.plurals?.get(Words.name(id))?.let { forms ->
        // (the language's own rule picks the form: "one" and "other" in English; "few" and "many" too in some)
        val form = forms[android.icu.text.PluralRules.forLocale(p.locale).select(n.toDouble())] ?: forms["other"]
        if (form != null) runCatching { String.format(p.locale, form, n, *args) }.getOrNull()?.let { return it }
    }
    return Words.res().getQuantityString(id, n, n, *args)
}
