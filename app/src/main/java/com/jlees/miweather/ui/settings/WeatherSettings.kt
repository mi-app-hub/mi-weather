// Settings › Units (what temperatures, wind, rain, pressure and distance are shown in) and Settings › Alerts (severe
// weather, the daily forecast, and the background check they and the widget need).
package com.jlees.miweather.ui.settings

import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.data.*
import com.jlees.miweather.live.rememberNotifyAsk
import com.jlees.miweather.ui.common.*
import java.util.Locale

/** A unit row's choices: Auto (the phone's region) and each unit, saved as the unit's name or "auto". */
private inline fun <reified E> unitOptions(): List<Pair<String, String>> where E : Enum<E>, E : Choice =
    listOf("auto" to "Auto") + enumValues<E>().map { it.name to it.label }

fun unitsSection(vm: WeatherViewModel): SettingsSection {
    val s = vm.settings
    val auto = com.jlees.miweather.weather.Units.resolve(Locale.getDefault().country, null, null, null, null, null)
    fun set(f: Settings.() -> Settings) = vm.updateSettings(f)
    return SettingsSection("units", "Units", "straighten", "How temperatures and measures appear", listOf(
        SettingsRow("Temperature", "celsius fahrenheit degrees units") {
            ChoiceItem("thermostat", "Temperature", "Auto uses ${auto.temp.label}, your region's", unitOptions<TempUnit>(), s.tempUnit?.name ?: "auto") { v ->
                set { copy(tempUnit = TempUnit.entries.firstOrNull { it.name == v }) }
            }
        },
        SettingsRow("Wind", "wind speed mph kmh km/h knots m/s units") {
            ChoiceItem("air", "Wind", "Auto uses ${auto.wind.label}", unitOptions<WindUnit>(), s.windUnit?.name ?: "auto") { v -> set { copy(windUnit = WindUnit.entries.firstOrNull { it.name == v }) } }
        },
        SettingsRow("Rain", "rain precipitation millimetres inches mm in units") {
            ChoiceItem("water_drop", "Rain", "Auto uses ${auto.rain.label}", unitOptions<RainUnit>(), s.rainUnit?.name ?: "auto") { v -> set { copy(rainUnit = RainUnit.entries.firstOrNull { it.name == v }) } }
        },
        SettingsRow("Pressure", "pressure hpa millibars inhg mmhg barometer units") {
            ChoiceItem("compress", "Pressure", "Auto uses ${auto.pressure.label}", unitOptions<PressureUnit>(), s.pressureUnit?.name ?: "auto") { v -> set { copy(pressureUnit = PressureUnit.entries.firstOrNull { it.name == v }) } }
        },
        SettingsRow("Distance", "distance visibility kilometres miles km mi units") {
            ChoiceItem("visibility", "Distance", "Auto uses ${auto.distance.label}", unitOptions<DistanceUnit>(), s.distanceUnit?.name ?: "auto") { v -> set { copy(distanceUnit = DistanceUnit.entries.firstOrNull { it.name == v }) } }
        },
    ))
}

fun alertsSection(vm: WeatherViewModel) = SettingsSection("alerts", "Alerts", "notifications", "How mi. Weather tells you about the weather", listOfNotNull(
    SettingsHeading("Notifications"),
    SettingsRow("Severe Weather", "alerts warnings watches advisories nws storm tornado flood notifications") {
        NotifySwitch(vm, "warning", "Severe Weather", "Warnings and watches for your US places", { severeAlerts }) { copy(severeAlerts = it) }
    },
    SettingsRow("Daily Forecast", "morning daily forecast notification summary") {
        NotifySwitch(vm, "partly_cloudy_day", "Daily Forecast", "The day ahead for your top place, each morning", { dailyForecast }) { copy(dailyForecast = it) }
    },
    if (!vm.settings.dailyForecast) null else SettingsRow("Time", "daily forecast time morning when") { DailyTime(vm) },
    SettingsHeading("Background"),
    SettingsRow("Background Updates", "background refresh widget job battery") {
        SwitchItem("sync", "Background Updates", "Keep the widget up to date while mi. Weather is closed", vm.settings.backgroundUpdates) { vm.updateSettings { copy(backgroundUpdates = it) } }
    },
    SettingsRow("Wi-Fi Only", "wifi wi-fi mobile data cellular metered") {
        SwitchItem("wifi", "Wi-Fi Only", "Background updates wait for Wi-Fi", vm.settings.wifiOnly) { vm.updateSettings { copy(wifiOnly = it) } }
    },
))

/** A notification's switch: turning it on asks for notifications first, and stays off if refused. */
@Composable
private fun NotifySwitch(vm: WeatherViewModel, icon: String, title: String, subtitle: String, value: Settings.() -> Boolean, set: Settings.(Boolean) -> Settings) {
    val ask = rememberNotifyAsk(vm)
    SwitchItem(icon, title, subtitle, vm.settings.value()) { on ->
        if (!on) vm.updateSettings { set(false) } else ask { granted -> if (granted) vm.updateSettings { set(true) } }
    }
}

/**
 * When the daily forecast comes: the time, changed in mi.'s dialog with Material 3's time picker (in the phone's
 * 12/24-hour style). Cancel keeps the time it had.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun DailyTime(vm: WeatherViewModel) {
    val ui = LocalUi.current
    val h24 = android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)
    val m = vm.settings.dailyAt
    val label = java.time.LocalTime.of(m / 60, m % 60).format(java.time.format.DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", Locale.getDefault()))
    var open by remember { mutableStateOf(false) }
    Item("schedule", "Time", null, onClick = { open = true }, trailing = { Txt(label, 14f, ui.cs.onSurfaceVariant, ui.semibold) })
    com.jlees.miweather.ui.ModalFrame(open, onDismiss = { open = false }) {
        val state = androidx.compose.material3.rememberTimePickerState(m / 60, m % 60, h24)
        DialogCard("Daily Forecast Time", actions = {
            DialogAction("Cancel") { open = false }
            DialogAction("Set") { open = false; vm.updateSettings { copy(dailyAt = state.hour * 60 + state.minute) } }
        }) {
            androidx.compose.material3.TimePicker(state, Modifier.align(Alignment.CenterHorizontally))
        }
    }
}
