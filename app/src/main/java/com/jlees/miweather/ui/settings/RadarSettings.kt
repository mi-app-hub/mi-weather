// Settings › Radar: how the radar looks, where it comes from, its storm warnings, and what it keeps on the phone.
package com.jlees.miweather.ui.settings

import com.jlees.miweather.ui.common.Txt
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.border
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.data.RadarColors
import com.jlees.miweather.radar.paletteOf
import com.jlees.miweather.ui.common.LocalUi
import com.jlees.miweather.ui.common.Motion
import com.jlees.miweather.ui.common.Sym
import com.jlees.miweather.ui.common.touchable
import kotlinx.coroutines.launch

fun radarSection(vm: WeatherViewModel) = SettingsSection("radar", "Radar", "radar", "How the radar looks, where it comes from and what it keeps", listOfNotNull(
    // (each part under its heading: with no headings, everything after Warning Types, Keep Radar, Storage and Map, sat in
    // its card and was found in search as a warning type; found 2026-12-06)
    SettingsHeading("Look"),
    SettingsRow("Style", "radar style rain snow overlay original smooth shapes blobs morph look pictures") {
        ChoiceItem("radar", "Style", "The radar's own pictures, or shapes that morph between frames", vm.settings.radarStyle) { vm.updateSettings { copy(radarStyle = it) } }
    },
    SettingsRow("GPU Acceleration", "radar gpu graphics chip acceleration hardware smooth fast speed playback battery shader") { GpuItem(vm) },
    SettingsRow("Colors", "radar colours colors palette pack theme classic ocean sunset aurora heat vivid neon colorblind color blind accessible rain snow temperature wind key") {
        RadarColorsItem(vm)
    },
    SettingsHeading("Source"),
    SettingsRow("Source", "radar source rainviewer noaa nexrad hrrr iowa state mesonet us united states forecast radar") {
        ChoiceItem("public", "Source", "NOAA's US radar with forecast radar, or RainViewer's worldwide", vm.settings.radarSource) {
            // (what's kept from the other source goes in updateSettings, however the source changes)
            vm.updateSettings { copy(radarSource = it) }
        }
    },
    SettingsHeading("Warnings"),
    // (its keywords take its hidden rows' words too, so they're found while it's off)
    SettingsRow("Warnings", "radar warnings alerts tornado severe thunderstorm flood flash outline polygon nws national weather service where near me my area types kinds squall marine dust extreme wind storm") { RadarWarningsItem(vm) },
    // (which and where, while they're on: the user's ask, 2026-12-06)
    if (!vm.settings.radarWarnings) null else SettingsRow("Where", "radar warnings where near me my area united states us everywhere local show") {
        ChoiceItem("my_location", "Where", "Across the US, or only within about 80 km of you", vm.settings.radarWarningsWhere) { vm.updateSettings { copy(radarWarningsWhere = it) } }
    },
    if (!vm.settings.radarWarnings) null else SettingsHeading("Warning Types"),
    *(if (!vm.settings.radarWarnings) emptyArray() else WARNING_KINDS.map { (event, icon) ->
        // (named without "Warning", which the heading says; kept by NWS's full name, the saved value)
        val name = event.removeSuffix(" Warning")
        SettingsRow(name, "radar warning type kind show hide ${event.lowercase()}") {
            SwitchItem(icon, name, null, event !in vm.settings.radarWarningsHidden) { on ->
                vm.updateSettings { copy(radarWarningsHidden = if (on) radarWarningsHidden - event else radarWarningsHidden + event) }
            }
        }
    }.toTypedArray()),
    SettingsHeading("On Your Phone"),
    SettingsRow("Keep Radar", "radar keep cache save store storage offline phone kept") {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        SwitchItem("download", "Keep Radar", "What you've looked at stays on your phone, so it comes back at once", vm.settings.radarCache) { on ->
            vm.updateSettings { copy(radarCache = on) }
            // off: what's kept goes too
            if (!on) scope.launch { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.jlees.miweather.radar.clearRadarCache(ctx) } }
        }
    },
    SettingsRow("Storage", "radar storage cache space size clear delete free tiles map memory kept saved") { RadarStorageItem(vm.settings.radarCache) },
    SettingsRow("Map", "radar map offline world download detailed natural earth no connection countries states cities coast towns rivers") { OfflineMapItem() },
))

/** NWS's outlined warnings, as the radar can show them, each with its symbol (Settings › Radar › Warning Types). */
private val WARNING_KINDS = com.jlees.miweather.weather.Nws.MAP_EVENTS.map { e ->
    e to when (e) {
        "Tornado Warning", "Extreme Wind Warning" -> "air"; "Severe Thunderstorm Warning" -> "thunderstorm"; "Flash Flood Warning" -> "rainy_heavy"
        "Flood Warning" -> "water_drop"; "Flood Advisory" -> "rainy_light"; "Snow Squall Warning" -> "snowing_heavy"; "Dust Storm Warning" -> "foggy"
        "Special Marine Warning" -> "rainy"; else -> "info"
    }
}

/** GPU Acceleration: Smooth drawn on the graphics chip. Before Android 13 it can't be: shown off and grayed out. */
@Composable
private fun GpuItem(vm: WeatherViewModel) {
    if (com.jlees.miweather.radar.smooth.gpuMorph) SwitchItem("speed", "GPU Acceleration", "Smooth drawn by the graphics chip, so it scrubs and moves without stutter", vm.settings.radarGpu) { vm.updateSettings { copy(radarGpu = it) } }
    else Box(Modifier.alpha(0.38f)) { Item("speed", "GPU Acceleration", "Needs Android 13 or newer", trailing = { com.jlees.miweather.ui.common.MiSwitch(false, null) }, toggled = false) }
}

/**
 * Colors: each pack as a little radar (a squall line and showers over the map's grey, in its rain colours: the radar as
 * it would look, the user's ask, 2026-12-05), its name under it. Also the radar's colour key, tapped (the same setting,
 * so the two always agree).
 */
@Composable
fun RadarColorsItem(vm: WeatherViewModel) {
    val ui = LocalUi.current
    Item("palette", "Colors", vm.settings.radarColors.label, below = {
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(RadarColors.entries) { pack ->
                val selected = vm.settings.radarColors == pack
                val scale by animateFloatAsState(if (selected) 0.92f else 1f, Motion.fastSpatial(), label = "swatch")
                val ramp = paletteOf(pack, ui.cs).rain
                val land = if (ui.isDark) 0xFF47474A.toInt() else 0xFFE9E9E9.toInt()
                val picture = androidx.compose.runtime.remember(ramp, land) { radarPreview(ramp, land) }
                Column(
                    Modifier.width(88.dp).semantics(mergeDescendants = true) { contentDescription = pack.label; this.selected = pack == vm.settings.radarColors }
                        .touchable { vm.updateSettings { copy(radarColors = pack) } },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(88.dp, 58.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(12.dp))
                            .then(if (selected) Modifier.border(2.5.dp, ui.cs.primary, RoundedCornerShape(12.dp)) else Modifier),
                        contentAlignment = Alignment.TopEnd,
                    ) {
                        androidx.compose.foundation.Image(picture, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
                            filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
                        if (selected) Box(Modifier.padding(4.dp).size(20.dp).clip(CircleShape).background(ui.cs.primary), contentAlignment = Alignment.Center) {
                            Sym("check", 14f, ui.cs.onPrimary)
                        }
                    }
                    Txt(pack.label, 12f, if (selected) ui.cs.onSurface else ui.cs.onSurfaceVariant, if (selected) ui.bold else ui.semibold,
                        Modifier.padding(top = 4.dp), maxLines = 1, pan = false)
                }
            }
        }
    })
}

/** Warnings: NWS's storm warnings (tornado, severe thunderstorm, flood) outlined on the radar, in the US. Also on the radar's key menu. */
@Composable
fun RadarWarningsItem(vm: WeatherViewModel) =
    SwitchItem("warning", "Warnings", "Tornado, storm and flood warnings outlined on the radar, in the US", vm.settings.radarWarnings) { vm.updateSettings { copy(radarWarnings = it) } }

/** [ramp]'s rain over the map's [land] grey, as the radar draws it ([com.jlees.miweather.radar.smooth.blobArgb]): a pack's preview. */
private fun radarPreview(ramp: com.jlees.miweather.radar.Ramp, land: Int): androidx.compose.ui.graphics.ImageBitmap {
    val w = com.jlees.miweather.radar.PREVIEW_W; val h = com.jlees.miweather.radar.PREVIEW_H
    val px = IntArray(w * h) { k ->
        val c = com.jlees.miweather.radar.smooth.blobArgb(com.jlees.miweather.radar.PREVIEW_FIELD[k], ramp)
        val a = (c ushr 24) / 255f
        fun ch(s: Int) = (((land shr s) and 0xFF) * (1 - a) + ((c shr s) and 0xFF) * a).toInt()
        (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
    return android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * Map: the radar's own world map, on the phone (it works offline). The medium one comes with the app; the detailed one
 * (states and provinces, more coast, lakes and rivers, 7,000 cities, towns and roads) downloads on request, and can be
 * removed.
 */
@Composable
private fun OfflineMapItem() {
    val ui = LocalUi.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // (the download's state is the app's, Basemaps.changing: it goes on, and is shown, whether this page stays open or not)
    val busy = com.jlees.miweather.radar.Basemaps.changing
    val failed = com.jlees.miweather.radar.Basemaps.changeFailed
    val detailed = androidx.compose.runtime.remember(busy) { com.jlees.miweather.radar.Basemaps.fineFile(ctx).exists() }
    val mb = com.jlees.miweather.radar.Basemaps.FINE_MB
    val subtitle = when {
        busy -> if (detailed) "Removing the detailed map…" else "Downloading the detailed map…"
        failed -> if (detailed) "Couldn't remove it. Try again in a moment" else "Couldn't download it. Try again in a moment"
        detailed -> "Detailed, with every state, more rivers and 7,000 cities, towns and roads"
        else -> "Coasts and big cities; Detailed adds states, towns and roads ($mb MB)"
    }
    Item("public", "Map", subtitle, trailing = {
        androidx.compose.material3.TextButton(
            onClick = { com.jlees.miweather.radar.Basemaps.change(ctx) },
            enabled = !busy,
        ) { androidx.compose.material3.Text(if (detailed) "Remove" else "Download", color = if (busy) ui.cs.onSurfaceVariant else ui.cs.primary) }
    })
}

/** Storage: how much the radar keeps on the phone (so places looked at come back at once), and clearing it. */
@Composable
private fun RadarStorageItem(keeping: Boolean) {
    val ui = LocalUi.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var size by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Long?>(null) }
    // (measured again after each clear: Keep Radar turned off clears what's kept, and measuring at once raced it)
    androidx.compose.runtime.LaunchedEffect(keeping, com.jlees.miweather.radar.radarCacheCleared) {
        size = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.jlees.miweather.radar.radarCacheBytes(ctx) }
    }
    val shown = size?.let { android.text.format.Formatter.formatShortFileSize(ctx, it) }
    Item("delete", "Storage", when { size == null -> "Measuring…"; !keeping && size == 0L -> "Nothing kept: Keep Radar is off"; size == 0L -> "Nothing kept yet"; else -> "$shown of radar, so places you've looked at come back at once" }, trailing = {
        androidx.compose.material3.TextButton(
            onClick = {
                scope.launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.jlees.miweather.radar.clearRadarCache(ctx); size = com.jlees.miweather.radar.radarCacheBytes(ctx) }
                }
            },
            enabled = (size ?: 0L) > 0L,
        ) { androidx.compose.material3.Text("Clear", color = if ((size ?: 0L) > 0L) ui.cs.primary else ui.cs.onSurfaceVariant) }
    })
}
