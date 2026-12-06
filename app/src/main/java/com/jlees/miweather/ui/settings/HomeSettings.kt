// Settings › Home Page: how the forecast page looks (mi-brand §4a: the start screen's section, here with the home
// page's own choices), and a switch for each panel under the 16 days (the user's ask, 2026-12-05).
package com.jlees.miweather.ui.settings

import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.weather.orderCards
import com.jlees.miweather.weather.CARD_NAMES

fun homeSection(vm: WeatherViewModel) = SettingsSection("home", "Home Page", "home", "How the forecast appears", listOf(
    SettingsRow("Current Temperature", "hero big large small centred centered left layout temperature now") {
        ChoiceItem("thermostat", "Current Temperature", "Small beside its symbol, or large and centered", vm.settings.heroLayout) { vm.updateSettings { copy(heroLayout = it) } }
    },
    SettingsRow("Rain Arrival", "rain arrival radar minutes coming soon nowcast storm when start stop") {
        SwitchItem("rainy", "Rain Arrival", "When rain or snow the radar sees will start or stop", vm.settings.rainArrival) { vm.updateSettings { copy(rainArrival = it) } }
    },
    SettingsRow("Next 24 Hours", "hourly hours strip graph chart line cards temperature rain bars") {
        ChoiceItem("schedule", "Next 24 Hours", "A card for each hour, or a graph of the temperature with rain", vm.settings.hourStyle) { vm.updateSettings { copy(hourStyle = it) } }
    },
    SettingsHeading("Panels"),
) + orderCards(vm.settings.cardOrder).map { key ->
    // (in the order they're in on the home page, as you've dragged them)
    // each panel under the 16 days: on (as they all start), shown; off, gone from the home page
    val (name, icon) = CARD_NAMES.getValue(key)
    SettingsRow(name, "panel card show hide home page ${name.lowercase()}") {
        SwitchItem(icon, name, null, key !in vm.settings.hiddenCards) { on -> vm.updateSettings { copy(hiddenCards = if (on) hiddenCards - key else hiddenCards + key) } }
    }
})
