// Settings › Developer: debug installs only (it's not in the release app's list at all).
package com.jlees.miweather.ui.settings

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import com.jlees.miweather.WeatherViewModel

fun developerSection(vm: WeatherViewModel) = SettingsSection("developer", str(R.string.developer), "code", str(R.string.debug_installs_only), listOf(
    SettingsRow(str(R.string.live_weather_data), str(R.string.debug_developer_sample_samples_live_real)) {
        SwitchItem("cloud", str(R.string.live_weather_data), str(R.string.ask_the_weather_services_for_real), vm.settings.liveData) {
            vm.updateSettings { copy(liveData = it) }
        }
    },
    // the home page's weather now dressed as any one of these (one at a time; all off: as it is), to see every look
    SettingsHeading(str(R.string.preview_weather)),
) + com.jlees.miweather.weather.PREVIEWS.map { p ->
    SettingsRow(str(p.label), str(R.string.preview_weather_debug_developer_look)) {
        SwitchItem("partly_cloudy_day", str(p.label), null, vm.settings.previewWeather == p.key) { on -> vm.updateSettings { copy(previewWeather = if (on) p.key else "") } }
    }
})
