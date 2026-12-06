// What Gemini Nano is asked for a place's summary, and how its answer is tidied: pure, so they're tested. Everything it
// says comes from the forecast it's handed (in the units you use); it's asked to add nothing else.
package com.jlees.miweather.summary

import com.jlees.miweather.weather.*

/** The prompt for [p]'s day: today's numbers (in [u]), the outlook, tomorrow's in brief. */
fun summaryPrompt(p: Place, f: Forecast, now: Long, u: Units, clockOf: (Long) -> String): String {
    val ti = todayIndex(f, now)
    val d = f.days[ti]; val c = f.current
    val tomorrow = f.days.getOrNull(ti + 1)
    val facts = buildList {
        add("Now: ${u.t(c.temp)}, ${condition(c.code).label.lowercase()}, feels like ${u.t(c.feels)}")
        add("Today: high ${u.t(d.hi)}, low ${u.t(d.lo)}, ${d.pop}% chance of rain" + if (d.snow > 0) ", snow ${u.snowAmount(d.snow)}" else "")
        add("Coming up: " + outlook(f, now, u, clockOf))
        add("Wind now ${u.windSpeed(c.wind)}, gusts ${u.windSpeed(c.gusts)}")
        if (uvLevel(d.uvMax).step >= 1) add("UV peaks at ${uvShown(d.uvMax)} (${uvLevel(d.uvMax).label.lowercase()})")
        tomorrow?.let { add("Tomorrow: high ${u.t(it.hi)}, low ${u.t(it.lo)}, ${condition(it.code).label.lowercase()}, ${it.pop}% chance of rain") }
    }
    return "You write the summary at the top of a weather app. In two short, friendly sentences, say what today's weather in ${p.name} is like " +
        "and what to expect, using only these facts, in the same units. No greeting, no advice about clothes, no emoji, no headings.\n" +
        facts.joinToString("\n") { "- $it" }
}

/** Gemini Nano's answer as a line for the page: one paragraph, no markdown or quotes, at most three sentences; null if empty. */
fun cleanSummary(text: String?): String? {
    val t = text?.replace(Regex("[*_#`]"), "")?.replace(Regex("\\s+"), " ")?.trim()?.trim('"', '“', '”')?.trim() ?: return null
    if (t.isEmpty()) return null
    val sentences = Regex("(?<=[.!?])\\s+").split(t)
    return sentences.take(3).joinToString(" ")
}
