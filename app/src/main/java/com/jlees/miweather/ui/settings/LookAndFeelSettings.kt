// Settings › Look & Feel: colours, text, layout and haptics.
package com.jlees.miweather.ui.settings

import com.jlees.miweather.R

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import com.jlees.miweather.AppIconPreview
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.appIconLook
import com.jlees.miweather.data.AppIconStyle
import com.jlees.miweather.data.PanArea
import com.jlees.miweather.data.Settings
import com.jlees.miweather.data.ThemeMode
import com.jlees.miweather.logic.ACCENT_COLORS
import com.jlees.miweather.logic.DYNAMIC_ACCENT
import com.jlees.miweather.logic.hexColor
import com.jlees.miweather.ui.common.*
import androidx.compose.ui.graphics.luminance

fun lookAndFeelSection(vm: WeatherViewModel): SettingsSection {
    val s = vm.settings
    fun set(f: Settings.() -> Settings) = vm.updateSettings(f)
    val weather = s.colorStyle == com.jlees.miweather.data.ColorStyle.WEATHER
    return SettingsSection("look", str(R.string.look_feel), "palette", str(R.string.colors_ui_and_haptics), listOfNotNull(
        SettingsHeading(str(R.string.colors)),
        SettingsRow(str(R.string.theme), str(R.string.light_dark_system_mode)) {
            ChoiceItem("routine", str(R.string.theme), null, s.themeMode) { set { copy(themeMode = it) } }
        },
        // its keywords hold the rows Weather hides, so searching for them finds the setting that brings them back
        SettingsRow(str(R.string.color_style), str(R.string.colour_color_style_weather_sky_mi)) {
            ChoiceItem("partly_cloudy_day", str(R.string.color_style), if (weather) str(R.string.the_home_page_takes_the_colors) else str(R.string.mi_s_own_colors_as_in), s.colorStyle) { set { copy(colorStyle = it) } }
        },
        // only matters in dark, and with mi.'s colours (the sky needs a surface to tint): hidden otherwise
        if (s.themeMode == ThemeMode.LIGHT || weather) null else SettingsRow(str(R.string.pure_black), str(R.string.oled_amoled_black_dark_battery)) {
            SwitchItem("contrast", str(R.string.pure_black), str(R.string.true_black_backgrounds_in_dark_mode), s.pureBlack) { set { copy(pureBlack = it) } }
        },
        if (weather) null else SettingsRow(str(R.string.accent_color), str(R.string.color_colour_wallpaper_material_you_dynamic)) { AccentItem(vm) },
        SettingsRow(str(R.string.app_icon), str(R.string.launcher_home_screen_icon_light_dark)) { AppIconItem(vm) },
        SettingsHeading(str(R.string.weather_effects)),
        // (the living sky is the sky's: only with Color Style › Weather, which colours the home page from it)
        if (!weather) null else SettingsRow(str(R.string.living_sky), str(R.string.living_sky_animated_background_clouds_rain)) {
            SwitchItem("auto_awesome", str(R.string.living_sky), str(R.string.clouds_rain_snow_fog_stars_and), s.livingSky) { set { copy(livingSky = it) } }
        },
        SettingsRow(str(R.string.temperature_effects), str(R.string.temperature_effects_icicles_frost_snow_rain)) {
            SwitchItem("thermostat", str(R.string.temperature_effects), str(R.string.rain_running_off_the_number_snow), s.temperatureEffects) { set { copy(temperatureEffects = it) } }
        },
        SettingsRow(str(R.string.play), str(R.string.play_fidget_touch_squish_scrub_sky)) {
            SwitchItem("star", str(R.string.play), str(R.string.squish_the_temperature_touch_the_sky), s.playfulHome) { set { copy(playfulHome = it) } }
        },
        SettingsHeading(str(R.string.text)),
        SettingsRow(str(R.string.font_size), str(R.string.text_scale_app)) {
            SliderItem("format_size", str(R.string.font_size), str(R.string.ui_font_size_throughout_mi_weather), s.fontScale, 0.8f, 1.2f) { set { copy(fontScale = it) } }
        },
        SettingsRow(str(R.string.font), str(R.string.typeface_rounded_system_font)) { ChoiceItem("font_download", str(R.string.font), null, s.font) { set { copy(font = it) } } },
        SettingsHeading(str(R.string.overflowed_text)),
        SettingsRow(str(R.string.pan_overflowed_text), str(R.string.pan_long_text_scroll_marquee_overflow)) {
            SwitchItem("arrow_forward", str(R.string.pan_overflowed_text), str(R.string.text_that_doesn_t_fit_slides), s.panLongText) { set { copy(panLongText = it) } }
        },
    ) + (if (!s.panLongText) emptyList() else PanArea.entries.map { area ->
        // where it pans: only shown with Pan Overflowed Text on
        SettingsRow(area.label, str(R.string.pan_overflowed_long_text_scroll_marquee, area.label.lowercase())) {
            SwitchItem(area.icon, area.label, null, area in s.panAreas) { on -> set { copy(panAreas = if (on) panAreas + area else panAreas - area) } }
        }
    }) + listOf(
        SettingsHeading(str(R.string.layout)),
        SettingsRow(str(R.string.corners), str(R.string.radius_shape_round_square)) {
            ChoiceItem("rounded_corner", str(R.string.corners), null, listOf("0" to str(R.string.square), "12" to str(R.string.soft), "28" to str(R.string.round)), s.cornerRadius.toString()) { set { copy(cornerRadius = it.toInt()) } }
        },
        SettingsRow(str(R.string.list_spacing), str(R.string.spacing_density_padding_compact_airy)) {
            ChoiceItem("density_medium", str(R.string.list_spacing), str(R.string.how_much_space_between_list_items), s.uiPadding) { set { copy(uiPadding = it) } }
        },
        SettingsRow(str(R.string.list_style), str(R.string.table_cards_rows_plain_flat)) {
            ChoiceItem("list", str(R.string.list_style), str(R.string.how_your_places_and_lists_look), s.listStyle) { set { copy(listStyle = it) } }
        },
        SettingsRow(str(R.string.status_bar), str(R.string.clock_battery_immersive)) { SwitchItem("battery_charging_full", str(R.string.status_bar), null, s.showStatusBar) { set { copy(showStatusBar = it) } } },
        SettingsRow(str(R.string.rotate_screen), str(R.string.landscape_portrait_orientation_sideways_auto_rotate)) {
            SwitchItem("screen_rotation", str(R.string.rotate_screen), str(R.string.turn_mi_weather_sideways_with_your), s.rotateScreen) { set { copy(rotateScreen = it) } }
        },
        SettingsHeading(str(R.string.feedback)),
        SettingsRow(str(R.string.gesture_haptics), str(R.string.haptic_feedback_vibration_vibrate_haptics_touch)) {
            SwitchItem("vibration", str(R.string.gesture_haptics), str(R.string.haptic_feedback_when_gestures_are_performed), s.hapticFeedback) { set { copy(hapticFeedback = it) } }
        },
    ))
}

/** What TalkBack calls each accent swatch. */
private val ACCENT_NAMES = mapOf(
    "#8E8E93" to R.string.gray, "#3D9BFF" to R.string.blue, "#34C759" to R.string.green, "#FF3B30" to R.string.red, "#FF9500" to R.string.orange,
    "#FFCC00" to R.string.yellow, "#AF52DE" to R.string.purple, "#A8DCFF" to R.string.ice,
)

/** Accent Color: the wallpaper's colours (Android 12+) or one of mi.'s, as a row of swatches. */
@Composable
private fun AccentItem(vm: WeatherViewModel) {
    val ui = LocalUi.current
    val dynamicOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val list = (if (dynamicOk) listOf(DYNAMIC_ACCENT) else emptyList()) + ACCENT_COLORS
    Item("palette", str(R.string.accent_color), if (dynamicOk) str(R.string.based_on_your_wallpaper_or_choose) else null, below = {
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list) { hex ->
                val selected = vm.settings.accentColor == hex
                val scale by animateFloatAsState(if (selected) 0.86f else 1f, Motion.fastSpatial(), label = "swatch")
                val isDyn = hex == DYNAMIC_ACCENT
                Box(
                    Modifier.size(48.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                        .clip(if (selected) RoundedCornerShape(30) else CircleShape)
                        .background(if (isDyn) ui.cs.tertiaryContainer else Color(hexColor(hex)))
                        .semantics { contentDescription = if (isDyn) str(R.string.wallpaper_colors) else ACCENT_NAMES[hex]?.let { str(it) } ?: hex; this.selected = selected }
                        .touchable { vm.updateSettings { copy(accentColor = hex) } },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isDyn) Sym("wallpaper", 22f, ui.cs.onTertiaryContainer)
                    if (selected && !isDyn) Sym("check", 22f, if (Color(hexColor(hex)).luminance() > 0.6f) Color.Black else Color.White) // (black on a light swatch, Ice or Yellow: white read at 1.5:1)
                }
            }
        }
    })
}

/** The home-screen icon's look: each one previewed as the home screen shows it, the picked one ringed in the accent. */
@Composable
private fun AppIconItem(vm: WeatherViewModel) {
    val ui = LocalUi.current
    Item("apps", str(R.string.app_icon), str(R.string.how_mi_weather_looks_on_your), below = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            AppIconStyle.entries.forEach { style ->
                val selected = vm.settings.appIcon == style
                val (bg, fg) = appIconLook(style)
                Column(
                    Modifier.clip(RoundedCornerShape(16.dp)).touchable {
                        if (!selected) { vm.updateSettings { copy(appIcon = style) }; Notices.show(str(R.string.icon_changed_restart_if_it_doesn)) }
                    }.padding(8.dp)
                        .semantics(mergeDescendants = true) { contentDescription = str(R.string.x_app_icon, style.label); this.selected = selected },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // a ring in the accent round the one picked (a gap of the row's own colour between)
                    Box(Modifier.size(68.dp).border(3.dp, if (selected) ui.cs.primary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                        AppIconPreview(fg, bg, 56.dp)
                    }
                    Txt(style.label, 13f, if (selected) ui.cs.primary else ui.cs.onSurfaceVariant, if (selected) ui.bold else ui.semibold, Modifier.padding(top = 6.dp))
                }
            }
        }
    })
}
