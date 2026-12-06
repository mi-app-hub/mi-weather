// Settings › Usage: how much of each outside service's limit this phone is using (Open-Meteo, RainViewer, MET Norway,
// the NWS, Iowa State, NOAA GFS, GitHub), live, and whether the rings show under the forecast and on the radar.
package com.jlees.miweather.ui.settings

import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.UsageRing
import com.jlees.miweather.ui.liveUse
import com.jlees.miweather.weather.ApiUse
import com.jlees.miweather.weather.ApiUses

fun usageSection(vm: WeatherViewModel) = SettingsSection("usage", "Usage", "speed", "How much of each service's limit is in use", listOf(
    SettingsRow("Usage Rings", "usage rings limit api calls requests show hide monitor open-meteo rainviewer") {
        SwitchItem("speed", "Usage Rings", "Under the forecast and on the radar: how much of each service's limit is in use", vm.settings.usageRings) {
            vm.updateSettings { copy(usageRings = it) }
        }
    },
    SettingsRow("Open-Meteo", "usage open-meteo forecast limit calls day") { UseItem(vm, "cloud") { ApiUses.openMeteo() } },
    SettingsRow("RainViewer", "usage rainviewer radar limit minute pictures") { UseItem(vm, "radar") { ApiUses.rainViewer() } },
    SettingsRow("MET Norway", "usage met norway yr forecast blend") { UseItem(vm, "partly_cloudy_day") { ApiUses.metNorway() } },
    SettingsRow("National Weather Service", "usage nws national weather service alerts us") { UseItem(vm, "warning") { ApiUses.nws() } },
    SettingsRow("Iowa State (NOAA)", "usage iowa state mesonet noaa nexrad hrrr radar") { UseItem(vm, "rainy") { ApiUses.iowaState() } },
    SettingsRow("NOAA GFS", "usage noaa gfs wind map forecast amazon open data") { UseItem(vm, "air") { ApiUses.noaaGfs() } },
    SettingsRow("GitHub", "usage github updates limit hour") { UseItem(vm, "code") { ApiUses.gitHub() } },
))

/** One service: its name, how much it's used in words, and its ring (tapped: what it is). */
@androidx.compose.runtime.Composable
private fun UseItem(vm: WeatherViewModel, icon: String, use: () -> ApiUse) {
    val u = liveUse(use)
    Item(icon, u.name, u.used, trailing = { UsageRing(vm, use) }) // (each its own symbol: all were the section's)
}
