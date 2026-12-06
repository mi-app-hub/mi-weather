// Settings › Look & Feel: colours, text, layout and haptics.
package com.jlees.miweather.ui.settings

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
    return SettingsSection("look", "Look & Feel", "palette", "Colors, UI and haptics", listOfNotNull(
        SettingsHeading("Colors"),
        SettingsRow("Theme", "light dark system mode") {
            ChoiceItem("routine", "Theme", null, s.themeMode) { set { copy(themeMode = it) } }
        },
        // its keywords hold the rows Weather hides, so searching for them finds the setting that brings them back
        SettingsRow("Color Style", "colour color style weather sky mi theme look accent pure black oled living sky animated background") {
            ChoiceItem("partly_cloudy_day", "Color Style", if (weather) "The home page takes the colors of the sky" else "mi.'s own colors, as in every mi. app", s.colorStyle) { set { copy(colorStyle = it) } }
        },
        // only matters in dark, and with mi.'s colours (the sky needs a surface to tint): hidden otherwise
        if (s.themeMode == ThemeMode.LIGHT || weather) null else SettingsRow("Pure Black", "oled amoled black dark battery") {
            SwitchItem("contrast", "Pure Black", "True black backgrounds in dark mode", s.pureBlack) { set { copy(pureBlack = it) } }
        },
        if (weather) null else SettingsRow("Accent Color", "color colour wallpaper material you dynamic") { AccentItem(vm) },
        SettingsRow("App Icon", "launcher home screen icon light dark logo") { AppIconItem(vm) },
        SettingsHeading("Weather Effects"),
        // (the living sky is the sky's: only with Color Style › Weather, which colours the home page from it)
        if (!weather) null else SettingsRow("Living Sky", "living sky animated background clouds rain snow fog stars weather effects animation") {
            SwitchItem("auto_awesome", "Living Sky", "Clouds, rain, snow, fog, stars and the sun's light behind the home page", s.livingSky) { set { copy(livingSky = it) } }
        },
        SettingsRow("Temperature Effects", "temperature effects icicles frost snow rain drips heat warmth mist weather effects animation") {
            SwitchItem("thermostat", "Temperature Effects", "Rain running off the number, snow on it, ice, mist, warmth in great heat", s.temperatureEffects) { set { copy(temperatureEffects = it) } }
        },
        SettingsHeading("Text"),
        SettingsRow("Font Size", "text scale app") {
            SliderItem("format_size", "Font Size", "UI font size throughout mi. Weather", s.fontScale, 0.8f, 1.2f) { set { copy(fontScale = it) } }
        },
        SettingsRow("Font", "typeface rounded system font") { ChoiceItem("font_download", "Font", null, s.font) { set { copy(font = it) } } },
        SettingsHeading("Overflowed Text"),
        SettingsRow("Pan Overflowed Text", "pan long text scroll marquee overflow cut off ellipsis slide names settings menu forecast places") {
            SwitchItem("arrow_forward", "Pan Overflowed Text", "Text that doesn't fit slides to show the rest", s.panLongText) { set { copy(panLongText = it) } }
        },
    ) + (if (!s.panLongText) emptyList() else PanArea.entries.map { area ->
        // where it pans: only shown with Pan Overflowed Text on
        SettingsRow(area.label, "pan overflowed long text scroll marquee ${area.label.lowercase()}") {
            SwitchItem(area.icon, area.label, null, area in s.panAreas) { on -> set { copy(panAreas = if (on) panAreas + area else panAreas - area) } }
        }
    }) + listOf(
        SettingsHeading("Layout"),
        SettingsRow("Corners", "radius shape round square") {
            ChoiceItem("rounded_corner", "Corners", null, listOf("0" to "Square", "12" to "Soft", "28" to "Round"), s.cornerRadius.toString()) { set { copy(cornerRadius = it.toInt()) } }
        },
        SettingsRow("List Spacing", "spacing density padding compact airy") {
            ChoiceItem("density_medium", "List Spacing", "How much space between list items", s.uiPadding) { set { copy(uiPadding = it) } }
        },
        SettingsRow("List Style", "table cards rows plain flat") {
            ChoiceItem("list", "List Style", "How your places and lists look", s.listStyle) { set { copy(listStyle = it) } }
        },
        SettingsRow("Status Bar", "clock battery immersive") { SwitchItem("battery_charging_full", "Status Bar", null, s.showStatusBar) { set { copy(showStatusBar = it) } } },
        SettingsRow("Rotate Screen", "landscape portrait orientation sideways auto rotate lock") {
            SwitchItem("screen_rotation", "Rotate Screen", "Turn mi. Weather sideways with your phone", s.rotateScreen) { set { copy(rotateScreen = it) } }
        },
        SettingsHeading("Feedback"),
        SettingsRow("Gesture Haptics", "haptic feedback vibration vibrate haptics touch feel") {
            SwitchItem("vibration", "Gesture Haptics", "Haptic feedback when gestures are performed", s.hapticFeedback) { set { copy(hapticFeedback = it) } }
        },
    ))
}

/** What TalkBack calls each accent swatch. */
private val ACCENT_NAMES = mapOf(
    "#8E8E93" to "Gray", "#3D9BFF" to "Blue", "#34C759" to "Green", "#FF3B30" to "Red", "#FF9500" to "Orange",
    "#FFCC00" to "Yellow", "#AF52DE" to "Purple", "#A8DCFF" to "Ice",
)

/** Accent Color: the wallpaper's colours (Android 12+) or one of mi.'s, as a row of swatches. */
@Composable
private fun AccentItem(vm: WeatherViewModel) {
    val ui = LocalUi.current
    val dynamicOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val list = (if (dynamicOk) listOf(DYNAMIC_ACCENT) else emptyList()) + ACCENT_COLORS
    Item("palette", "Accent Color", if (dynamicOk) "Based on your wallpaper, or choose your own" else null, below = {
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list) { hex ->
                val selected = vm.settings.accentColor == hex
                val scale by animateFloatAsState(if (selected) 0.86f else 1f, Motion.fastSpatial(), label = "swatch")
                val isDyn = hex == DYNAMIC_ACCENT
                Box(
                    Modifier.size(48.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                        .clip(if (selected) RoundedCornerShape(30) else CircleShape)
                        .background(if (isDyn) ui.cs.tertiaryContainer else Color(hexColor(hex)))
                        .semantics { contentDescription = if (isDyn) "Wallpaper colors" else ACCENT_NAMES[hex] ?: hex; this.selected = selected }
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
    Item("apps", "App Icon", "How mi. Weather looks on your home screen", below = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            AppIconStyle.entries.forEach { style ->
                val selected = vm.settings.appIcon == style
                val (bg, fg) = appIconLook(style)
                Column(
                    Modifier.clip(RoundedCornerShape(16.dp)).touchable {
                        if (!selected) { vm.updateSettings { copy(appIcon = style) }; Notices.show("Icon changed. Restart if it doesn't show") }
                    }.padding(8.dp)
                        .semantics(mergeDescendants = true) { contentDescription = "${style.label} app icon"; this.selected = selected },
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
