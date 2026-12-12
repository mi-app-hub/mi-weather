// Settings › Usage: how much of each outside service's limit this phone is using (Open-Meteo, RainViewer, MET Norway,
// the NWS, Iowa State, NOAA GFS, GitHub), live, and whether the rings show under the forecast and on the radar.
package com.jlees.miweather.ui.settings

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.UsageRing
import com.jlees.miweather.ui.liveUse
import com.jlees.miweather.weather.ApiUse
import com.jlees.miweather.weather.ApiUses

fun usageSection(vm: WeatherViewModel) = SettingsSection("usage", str(R.string.usage), "speed", str(R.string.how_much_of_each_service_s), listOf(
    SettingsRow(str(R.string.usage_rings), str(R.string.usage_rings_limit_api_calls_requests)) {
        SwitchItem("speed", str(R.string.usage_rings), str(R.string.under_the_forecast_and_on_the), vm.settings.usageRings) {
            vm.updateSettings { copy(usageRings = it) }
        }
    },
    SettingsRow(str(R.string.open_meteo), str(R.string.usage_open_meteo_forecast_limit_calls)) { UseItem(vm, "cloud") { ApiUses.openMeteo() } },
    SettingsRow(str(R.string.rainviewer), str(R.string.usage_rainviewer_radar_limit_minute_pictures)) { UseItem(vm, "radar") { ApiUses.rainViewer() } },
    SettingsRow(str(R.string.met_norway), str(R.string.usage_met_norway_yr_forecast_blend)) { UseItem(vm, "partly_cloudy_day") { ApiUses.metNorway() } },
    SettingsRow(str(R.string.national_weather_service), str(R.string.usage_nws_national_weather_service_alerts)) { UseItem(vm, "warning") { ApiUses.nws() } },
    SettingsRow(str(R.string.iowa_state_noaa), str(R.string.usage_iowa_state_mesonet_noaa_nexrad)) { UseItem(vm, "rainy") { ApiUses.iowaState() } },
    SettingsRow(str(R.string.noaa_gfs), str(R.string.usage_noaa_gfs_wind_map_forecast)) { UseItem(vm, "air") { ApiUses.noaaGfs() } },
    SettingsRow(str(R.string.github), str(R.string.usage_github_updates_limit_hour)) { UseItem(vm, "code") { ApiUses.gitHub() } },
))

/** One service: its name, how much it's used in words, and its ring (tapped: what it is). */
@androidx.compose.runtime.Composable
private fun UseItem(vm: WeatherViewModel, icon: String, use: () -> ApiUse) {
    val u = liveUse(use)
    Item(icon, u.name, u.used, trailing = { UsageRing(vm, use) }) // (each its own symbol: all were the section's)
}
