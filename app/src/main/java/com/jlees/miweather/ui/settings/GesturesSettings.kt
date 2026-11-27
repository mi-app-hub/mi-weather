// Settings › Gestures: what holding the Pill and pulling the forecast do.
package com.jlees.miweather.ui.settings

import com.jlees.miweather.WeatherViewModel

fun gesturesSection(vm: WeatherViewModel) = SettingsSection("gestures", "Gestures", "vibration", "How gestures work throughout mi. Weather", listOf(
    SettingsHeading("Home Pill"),
    SettingsRow("Long Press to Search", "pill hold long press search find") {
        SwitchItem("search", "Long Press to Search", "Hold the Pill to search places", vm.settings.longPressSearch) { vm.updateSettings { copy(longPressSearch = it) } }
    },
    SettingsHeading("Forecast"),
    SettingsRow("Pull to Refresh", "pull down refresh reload update") {
        SwitchItem("refresh", "Pull to Refresh", "Pull down at the top of the forecast to update it", vm.settings.pullToRefresh) { vm.updateSettings { copy(pullToRefresh = it) } }
    },
))
