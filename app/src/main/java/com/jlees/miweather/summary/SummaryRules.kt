// What Gemini Nano is asked for a place's summary, and how its answer is tidied: pure, so they're tested. Everything it
// says comes from the forecast it's handed (in the units you use); it's asked to add nothing else.
package com.jlees.miweather.summary

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import com.jlees.miweather.weather.*

/** The prompt for [p]'s day: today's numbers (in [u]), the outlook, tomorrow's in brief. */
fun summaryPrompt(p: Place, f: Forecast, now: Long, u: Units, clockOf: (Long) -> String): String {
    val ti = todayIndex(f, now)
    val d = f.days[ti]; val c = f.current
    val tomorrow = f.days.getOrNull(ti + 1)
    val facts = buildList {
        add(str(R.string.now_x_x_feels_like_x, u.t(c.temp), com.jlees.miweather.ui.common.lowerNoun(condition(c.code).label), u.t(c.feels)))
        add(str(R.string.today_high_x_low_x_x, u.t(d.hi), u.t(d.lo), d.pop) + if (d.snow > 0) str(R.string.snow_x, u.snowAmount(d.snow)) else "")
        add(str(R.string.coming_up) + outlook(f, now, u, clockOf))
        add(str(R.string.wind_now_x_gusts_x, u.windSpeed(c.wind), u.windSpeed(c.gusts)))
        if (uvLevel(d.uvMax).step >= 1) add(str(R.string.uv_peaks_at_x_x, uvShown(d.uvMax), com.jlees.miweather.ui.common.lower(uvLevel(d.uvMax).label)))
        tomorrow?.let { add(str(R.string.tomorrow_high_x_low_x_x, u.t(it.hi), u.t(it.lo), com.jlees.miweather.ui.common.lowerNoun(condition(it.code).label), it.pop)) }
    }
    return str(R.string.you_write_the_summary_at_the, p.name) +
        str(R.string.and_what_to_expect_using_only) +
        facts.joinToString("\n") { "- $it" }
}

/** Gemini Nano's answer as a line for the page: one paragraph, no markdown or quotes, at most three sentences; null if empty. */
fun cleanSummary(text: String?): String? {
    val t = text?.replace(Regex("[*_#`]"), "")?.replace(Regex("\\s+"), " ")?.trim()?.trim('"', '“', '”')?.trim() ?: return null
    if (t.isEmpty()) return null
    val sentences = Regex("(?<=[.!?])\\s+").split(t)
    return sentences.take(3).joinToString(" ")
}
