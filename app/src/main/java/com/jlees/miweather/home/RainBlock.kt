// The rain block above the next 24 hours (the user's ask, 2026-12-06): while it rains or snows, or when it's due within
// the next twelve hours, when it starts or stops (the radar's own minutes when it has them, Rain Arrival), how hard, how
// much and how likely, in words; tapped, the Precipitation page (every hour). Its words are Rules.kt's.
package com.jlees.miweather.home

import com.jlees.miweather.R

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jlees.miweather.radar.RainArrival
import com.jlees.miweather.radar.arrivalWords
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.weather.*

/** The block for [f] at [now] ([spell]: the forecast's, [arrival]: the radar's), or nothing when there's nothing to say. */
@Composable
internal fun RainBlock(f: Forecast, spell: RainSpell?, arrival: RainArrival?, u: Units, now: Long, h24: Boolean, onClick: () -> Unit) {
    val ui = LocalUi.current
    val said = arrival?.let { arrivalWords(it, now, f.zone, h24) }
    val (head, detail) = rainBlockLines(spell, said, arrival?.snow == true, now, u) { clock(it, f.zone, h24) } ?: return
    val snow = spell?.snow ?: (arrival?.snow == true)
    GlanceCard(if (snow) "weather_snowy" else "rainy", if (snow) str(R.string.snow) else str(R.string.rain), Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp).fillMaxWidth(), onClick,
        // (hugging its two lines: the cards' least height was kept for the bars, gone since, and left a gap under them)
        minHeight = 0.dp) { _ ->
        Txt(head, 20f, ui.cs.onSurface, ui.extrabold, Modifier.padding(top = 6.dp), maxLines = 2)
        // (words only: the next hours' bars were too short to read light rain by, and said less than the words; the user's
        // call, 2026-12-06. Every hour is a tap away, on the Precipitation page)
        Note(detail)
    }
}
