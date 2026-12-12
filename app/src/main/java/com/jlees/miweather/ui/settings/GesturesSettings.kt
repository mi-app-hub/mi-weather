// Settings › Gestures: what holding the Pill and pulling the forecast do.
package com.jlees.miweather.ui.settings

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import com.jlees.miweather.WeatherViewModel

fun gesturesSection(vm: WeatherViewModel) = SettingsSection("gestures", str(R.string.gestures), "vibration", str(R.string.how_gestures_work_throughout_mi_weather), listOf(
    SettingsHeading(str(R.string.home_pill)),
    SettingsRow(str(R.string.long_press_to_search), str(R.string.pill_hold_long_press_search_find)) {
        SwitchItem("search", str(R.string.long_press_to_search), str(R.string.hold_the_pill_to_search_places), vm.settings.longPressSearch) { vm.updateSettings { copy(longPressSearch = it) } }
    },
    SettingsHeading(str(R.string.forecast)),
    SettingsRow(str(R.string.pull_to_refresh), str(R.string.pull_down_refresh_reload_update)) {
        SwitchItem("refresh", str(R.string.pull_to_refresh), str(R.string.pull_down_at_the_top_of_2), vm.settings.pullToRefresh) { vm.updateSettings { copy(pullToRefresh = it) } }
    },
))
