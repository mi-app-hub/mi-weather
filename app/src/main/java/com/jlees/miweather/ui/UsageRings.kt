// The usage rings: how much of each outside service's limit this phone is using (weather/ApiUse.kt), live, as small
// rings: on the radar (RainViewer, and Iowa State when NOAA is the source), under the forecast (its sources) and in
// Settings › Usage, which lists them all and turns the rings on and off (Settings.usageRings). Tapping one says what it is.
package com.jlees.miweather.ui

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jlees.miweather.Ask
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.common.LocalUi
import com.jlees.miweather.ui.common.Txt
import com.jlees.miweather.weather.ApiUse
import kotlinx.coroutines.delay

/**
 * [use] now, looked at again every 5 seconds while the app is in front (a count over a few hundred times at most; nothing
 * at all in the background), redrawing only when it's changed.
 */
@Composable
fun liveUse(use: () -> ApiUse): ApiUse {
    val latest by rememberUpdatedState(use)
    // (another service, the radar's layer or source changed: shown at once, not up to 5 seconds on)
    val service = use().name
    var now by remember(service) { mutableStateOf(use()) }
    val visible = com.jlees.miweather.ui.common.onScreen()
    // (every 5 seconds: counts change slowly, and the home page shows up to three rings)
    LaunchedEffect(visible, service) { while (visible) { now = latest(); delay(5_000) } }
    return now
}

/**
 * A service's use as a ring [ring] across: its share of the limit with the percentage in it ([text] sp), red when it's
 * full; a service without a set limit, a quiet ring with its count. Tapped: what it is, in a box (or [onTap]'s own: the
 * radar's says which source it is and offers the other).
 */
@Composable
fun UsageRing(vm: WeatherViewModel, use: () -> ApiUse, modifier: Modifier = Modifier, ring: Dp = 44.dp, text: Float = 12f, onTap: ((ApiUse) -> Unit)? = null) {
    val ui = LocalUi.current
    val u = liveUse(use)
    val share = u.share
    // (tapped anywhere in a 48dp square around it, however small it's drawn; [modifier], a backing disc and its shadow,
    // drawn around the ring before the ring's own clip, so they stay whole and round: it's for what's drawn, not placing)
    Box(
        Modifier.minimumInteractiveComponentSize().then(modifier).clip(CircleShape).clickable(onClickLabel = str(R.string.what_this_is)) { if (onTap != null) onTap(u) else vm.ask = Ask(str(R.string.x_use, u.name), "${u.meaning}\n\n${u.about}") }
            .semantics { contentDescription = "${u.name}: ${u.used}" }.size(ring),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { share ?: 0f }, modifier = Modifier.size(ring), strokeWidth = ring / 11,
            color = if ((share ?: 0f) >= 1f) ui.cs.error else ui.cs.primary, trackColor = ui.cs.onSurfaceVariant.copy(alpha = 0.25f),
        )
        // (grown with the font size only as far as the disc holds it: at the largest sizes "100%" ran out over the ring)
        val fit = minOf(text * ui.fontScale, ring.value * 0.3f / androidx.compose.ui.platform.LocalDensity.current.fontScale)
        if (share != null) Txt("${(share * 100).toInt()}%", fit, ui.cs.onSurface, ui.bold, maxLines = 1, scaled = false, pan = false)
        else Txt(u.used.substringBefore(' '), fit, ui.cs.onSurfaceVariant, ui.bold, maxLines = 1, scaled = false, pan = false)
    }
}
