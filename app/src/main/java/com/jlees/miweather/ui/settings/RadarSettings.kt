// Settings › Radar: how the radar looks, where it comes from, its storm warnings, and what it keeps on the phone.
package com.jlees.miweather.ui.settings

import com.jlees.miweather.R
import com.jlees.miweather.radar.warningTypeName

import com.jlees.miweather.ui.common.str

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

fun radarSection(vm: WeatherViewModel) = SettingsSection("radar", str(R.string.radar), "radar", str(R.string.how_the_radar_looks_where_it), listOfNotNull(
    // (each part under its heading: with no headings, everything after Warning Types, Keep Radar, Storage and Map, sat in
    // its card and was found in search as a warning type; found 2026-12-06)
    SettingsHeading(str(R.string.look)),
    SettingsRow(str(R.string.style), str(R.string.radar_style_rain_snow_overlay_original)) {
        ChoiceItem("radar", str(R.string.style), str(R.string.the_radar_s_own_pictures_or), vm.settings.radarStyle) { vm.updateSettings { copy(radarStyle = it) } }
    },
    // (only for Smooth: Original is the source's own pictures, nothing for the chip to draw)
    if (vm.settings.radarStyle == com.jlees.miweather.data.RadarStyle.ORIGINAL) null
    else SettingsRow(str(R.string.gpu_acceleration), str(R.string.radar_gpu_graphics_chip_acceleration_hardware)) { GpuItem(vm) },
    SettingsRow(str(R.string.colors), str(R.string.radar_colours_colors_palette_pack_theme)) {
        RadarColorsItem(vm)
    },
    SettingsHeading(str(R.string.source)),
    SettingsRow(str(R.string.source), str(R.string.radar_source_rainviewer_noaa_nexrad_hrrr)) {
        ChoiceItem("public", str(R.string.source), str(R.string.noaa_s_us_radar_with_forecast), vm.settings.radarSource) {
            // (what's kept from the other source goes in updateSettings, however the source changes)
            vm.updateSettings { copy(radarSource = it) }
        }
    },
    SettingsHeading(str(R.string.warnings)),
    // (its keywords take its hidden rows' words too, so they're found while it's off)
    SettingsRow(str(R.string.warnings), str(R.string.radar_warnings_alerts_tornado_severe_thunderstorm)) { RadarWarningsItem(vm) },
    // (which and where, while they're on: the user's ask, 2026-12-06)
    if (!vm.settings.radarWarnings) null else SettingsRow(str(R.string.where), str(R.string.radar_warnings_where_near_me_my)) {
        ChoiceItem("my_location", str(R.string.where), str(R.string.across_the_us_or_only_within), vm.settings.radarWarningsWhere) { vm.updateSettings { copy(radarWarningsWhere = it) } }
    },
    if (!vm.settings.radarWarnings) null else SettingsHeading(str(R.string.warning_types)),
    *(if (!vm.settings.radarWarnings) emptyArray() else WARNING_KINDS.map { (event, icon) ->
        // (named without "Warning", which the heading says; kept by NWS's full name, the saved value)
        val name = warningTypeName(event)
        SettingsRow(name, str(R.string.radar_warning_type_kind_show_hide, event.lowercase())) {
            SwitchItem(icon, name, null, event !in vm.settings.radarWarningsHidden) { on ->
                vm.updateSettings { copy(radarWarningsHidden = if (on) radarWarningsHidden - event else radarWarningsHidden + event) }
            }
        }
    }.toTypedArray()),
    SettingsHeading(str(R.string.on_your_phone)),
    SettingsRow(str(R.string.keep_radar), str(R.string.radar_keep_cache_save_store_storage)) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        SwitchItem("download", str(R.string.keep_radar), str(R.string.what_you_ve_looked_at_stays), vm.settings.radarCache) { on ->
            vm.updateSettings { copy(radarCache = on) }
            // off: what's kept goes too
            if (!on) scope.launch { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.jlees.miweather.radar.clearRadarCache(ctx) } }
        }
    },
    SettingsRow(str(R.string.storage), str(R.string.radar_storage_cache_space_size_clear)) { RadarStorageItem(vm.settings.radarCache) },
    SettingsRow(str(R.string.map), str(R.string.radar_map_offline_world_download_detailed)) { OfflineMapItem(vm) },
))

/** NWS's outlined warnings, as the radar can show them, each with its symbol (Settings › Radar › Warning Types). */
private val WARNING_KINDS = com.jlees.miweather.weather.Nws.MAP_EVENTS.map { e ->
    e to when (e) {
        "Tornado Warning", "Extreme Wind Warning" -> "air"; "Severe Thunderstorm Warning" -> "thunderstorm"; "Flash Flood Warning" -> "rainy_heavy"
        "Flood Warning" -> "water_drop"; "Flood Advisory" -> "rainy_light"; "Snow Squall Warning" -> "snowing_heavy"; "Dust Storm Warning" -> "foggy"
        "Special Marine Warning" -> "rainy"; else -> "info"
    }
}

/**
 * GPU Acceleration: Smooth drawn on the graphics chip. Before Android 13 it can't be: its icon and switch grayed out, the
 * reason left plain to read (the whole row faded, it was too faint).
 */
@Composable
private fun GpuItem(vm: WeatherViewModel) {
    val ui = LocalUi.current
    if (com.jlees.miweather.radar.smooth.gpuMorph) SwitchItem("speed", str(R.string.gpu_acceleration), str(R.string.smooth_drawn_by_the_graphics_chip), vm.settings.radarGpu) { vm.updateSettings { copy(radarGpu = it) } }
    else Item("speed", str(R.string.gpu_acceleration), str(R.string.needs_android_13_or_newer), toggled = false,
        leading = { Box(Modifier.size(40.dp).alpha(0.38f).clip(CircleShape).background(ui.cs.secondaryContainer), contentAlignment = Alignment.Center) { Sym("speed", 22f, ui.cs.onSecondaryContainer) } },
        trailing = { Box(Modifier.alpha(0.38f)) { com.jlees.miweather.ui.common.MiSwitch(false, null) } })
}

/**
 * Colors: each pack as a little radar (a squall line and showers over the map's grey, in its rain colours: the radar as
 * it would look, the user's ask, 2026-12-05), its name under it. Also the radar's colour key, tapped (the same setting,
 * so the two always agree).
 */
@Composable
fun RadarColorsItem(vm: WeatherViewModel) {
    val ui = LocalUi.current
    Item("palette", str(R.string.colors), vm.settings.radarColors.label, below = {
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
    SwitchItem("warning", str(R.string.warnings), str(R.string.tornado_storm_and_flood_warnings_outlined), vm.settings.radarWarnings) { vm.updateSettings { copy(radarWarnings = it) } }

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
private fun OfflineMapItem(vm: WeatherViewModel) {
    val ui = LocalUi.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // (the download's state is the app's, Basemaps.changing: it goes on, and is shown, whether this page stays open or not)
    val busy = com.jlees.miweather.radar.Basemaps.changing
    val failed = com.jlees.miweather.radar.Basemaps.changeFailed
    val detailed = androidx.compose.runtime.remember(busy) { com.jlees.miweather.radar.Basemaps.fineFile(ctx).exists() }
    val mb = com.jlees.miweather.radar.Basemaps.FINE_MB
    val subtitle = when {
        busy -> if (detailed) str(R.string.removing_the_detailed_map) else str(R.string.downloading_the_detailed_map)
        failed -> if (detailed) str(R.string.couldn_t_remove_it_try_again) else str(R.string.couldn_t_download_it_try_again)
        detailed -> str(R.string.detailed_with_every_state_more_rivers)
        else -> str(R.string.coasts_and_big_cities_detailed_adds, mb)
    }
    // downloading: a bar under the row, and Cancel; Remove asks first (it's a download to have it back)
    val downloading = busy && !detailed
    // (Cancel tapped: greyed until the download has stopped, so a new one never runs beside it)
    val cancelling = com.jlees.miweather.radar.Basemaps.cancelling
    Item("public", str(R.string.map), subtitle, trailing = {
        androidx.compose.material3.TextButton(
            onClick = {
                when {
                    downloading -> com.jlees.miweather.radar.Basemaps.cancel()
                    detailed -> vm.ask = com.jlees.miweather.Ask(str(R.string.remove_detailed_map_title), str(R.string.remove_detailed_map_message, mb), str(R.string.remove), destructive = true) {
                        com.jlees.miweather.radar.Basemaps.change(ctx)
                    }
                    else -> com.jlees.miweather.radar.Basemaps.change(ctx)
                }
            },
            enabled = !busy || (downloading && !cancelling),
        ) { androidx.compose.material3.Text(when { downloading -> str(R.string.cancel); detailed -> str(R.string.remove); else -> str(R.string.download) }, color = if (busy && !(downloading && !cancelling)) ui.cs.onSurfaceVariant else ui.cs.primary) }
    }, below = if (downloading) { { androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth()) } } else null)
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
    Item("delete", str(R.string.storage), when { size == null -> str(R.string.measuring); !keeping && size == 0L -> str(R.string.nothing_kept_keep_radar_is_off); size == 0L -> str(R.string.nothing_kept_yet); else -> str(R.string.x_of_radar_so_places_you, shown.toString()) }, trailing = {
        androidx.compose.material3.TextButton(
            onClick = {
                scope.launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.jlees.miweather.radar.clearRadarCache(ctx); size = com.jlees.miweather.radar.radarCacheBytes(ctx) }
                }
            },
            enabled = (size ?: 0L) > 0L,
        ) { androidx.compose.material3.Text(str(R.string.clear), color = if ((size ?: 0L) > 0L) ui.cs.primary else ui.cs.onSurfaceVariant) }
    })
}


