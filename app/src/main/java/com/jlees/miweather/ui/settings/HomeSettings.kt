// Settings › Home Page: how the forecast page looks (mi-brand §4a: the start screen's section, here with the home
// page's own choices), and a switch for each panel under the 16 days (the user's ask, 2026-12-05).
package com.jlees.miweather.ui.settings

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.weather.orderCards
import com.jlees.miweather.weather.CARD_NAMES

fun homeSection(vm: WeatherViewModel) = SettingsSection("home", str(R.string.home_page), "home", str(R.string.how_the_forecast_appears), listOf(
    SettingsRow(str(R.string.current_temperature), str(R.string.hero_big_large_small_centred_centered)) {
        ChoiceItem("thermostat", str(R.string.current_temperature), str(R.string.small_beside_its_symbol_or_large), vm.settings.heroLayout) { vm.updateSettings { copy(heroLayout = it) } }
    },
    SettingsRow(str(R.string.rain_arrival), str(R.string.rain_arrival_radar_minutes_coming_soon)) {
        SwitchItem("rainy", str(R.string.rain_arrival), str(R.string.when_rain_or_snow_the_radar), vm.settings.rainArrival) { vm.updateSettings { copy(rainArrival = it) } }
    },
    SettingsRow(str(R.string.next_24_hours), str(R.string.hourly_hours_strip_graph_chart_line)) {
        ChoiceItem("schedule", str(R.string.next_24_hours), str(R.string.a_card_for_each_hour_or), vm.settings.hourStyle) { vm.updateSettings { copy(hourStyle = it) } }
    },
    SettingsHeading(str(R.string.panels)),
) + orderCards(vm.settings.cardOrder).map { key ->
    // (in the order they're in on the home page, as you've dragged them)
    // each panel under the 16 days: on (as they all start), shown; off, gone from the home page
    val (nameId, icon) = CARD_NAMES.getValue(key)
    val name = str(nameId)
    SettingsRow(name, str(R.string.panel_card_show_hide_home_page, name.lowercase())) {
        SwitchItem(icon, name, null, key !in vm.settings.hiddenCards) { on -> vm.updateSettings { copy(hiddenCards = if (on) hiddenCards - key else hiddenCards + key) } }
    }
})
