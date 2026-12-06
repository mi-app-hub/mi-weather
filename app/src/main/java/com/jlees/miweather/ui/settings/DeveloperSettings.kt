// Settings › Developer: debug installs only (it's not in the release app's list at all).
package com.jlees.miweather.ui.settings

import com.jlees.miweather.WeatherViewModel

fun developerSection(vm: WeatherViewModel) = SettingsSection("developer", "Developer", "code", "Debug installs only", listOf(
    SettingsRow("Live Weather Data", "debug developer sample samples live real data api open-meteo met norway nws offline test") {
        SwitchItem("cloud", "Live Weather Data", "Ask the weather services for real. Off, the app shows saved samples, so testing never uses up their limits", vm.settings.liveData) {
            vm.updateSettings { copy(liveData = it) }
        }
    },
))
