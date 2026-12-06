// Settings › Units (what temperatures, wind, rain, pressure and distance are shown in), Settings › Forecast (where the
// forecast comes from, and its summary) and Settings › Notifications
// (every notification, all about where you are, and the background check they and the widget need).
package com.jlees.miweather.ui.settings

import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.data.*
import com.jlees.miweather.live.offerExactAlarms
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
            ChoiceItem("thermostat", "Temperature", "Auto uses ${auto.temp.label}", unitOptions<TempUnit>(), s.tempUnit?.name ?: "auto") { v ->
                set { copy(tempUnit = TempUnit.entries.firstOrNull { it.name == v }) }
            }
        },
        SettingsRow("Wind", "wind speed mph kmh km/h knots m/s units") {
            ChoiceItem("air", "Wind", "Auto uses ${auto.wind.label}", unitOptions<WindUnit>(), s.windUnit?.name ?: "auto") { v -> set { copy(windUnit = WindUnit.entries.firstOrNull { it.name == v }) } }
        },
        SettingsRow("Rain", "rain precipitation millimeters millimetres inches mm in units") {
            ChoiceItem("water_drop", "Rain", "Auto uses ${auto.rain.label}", unitOptions<RainUnit>(), s.rainUnit?.name ?: "auto") { v -> set { copy(rainUnit = RainUnit.entries.firstOrNull { it.name == v }) } }
        },
        SettingsRow("Pressure", "pressure hpa millibars inhg mmhg barometer units") {
            ChoiceItem("compress", "Pressure", "Auto uses ${auto.pressure.label}", unitOptions<PressureUnit>(), s.pressureUnit?.name ?: "auto") { v -> set { copy(pressureUnit = PressureUnit.entries.firstOrNull { it.name == v }) } }
        },
        SettingsRow("Distance", "distance visibility kilometers kilometres miles km mi units") {
            ChoiceItem("visibility", "Distance", "Auto uses ${auto.distance.label}", unitOptions<DistanceUnit>(), s.distanceUnit?.name ?: "auto") { v -> set { copy(distanceUnit = DistanceUnit.entries.firstOrNull { it.name == v }) } }
        },
    ))
}

/** Settings › Forecast: where the forecast comes from, and its summary. */
fun forecastSection(vm: WeatherViewModel) = SettingsSection("forecast", "Forecast", "cloud", "Where the forecast comes from and how it's summed up", listOf(
    SettingsRow("Model", "forecast model blend best match met norway yr national weather service nws open-meteo accuracy accurate source median providers") {
        ChoiceItem("public", "Model", "Open-Meteo averaged with MET Norway and the NWS, or Open-Meteo alone", vm.settings.forecastModel) {
            vm.updateSettings { copy(forecastModel = it) }
        }
    },
    SettingsRow("Summary", "summary gemini nano ai on device written words sentence describe") { SummaryItem(vm) },
))

/**
 * Settings › Forecast › Summary: a short summary of the day at the top of the forecast, written on the phone by Gemini
 * Nano. What it says follows whether this phone has it: ready, Android still setting it up (switching it on asks Android
 * to), or not available here (then it can't be switched on).
 */
@Composable
private fun SummaryItem(vm: WeatherViewModel) {
    LaunchedEffect(Unit) { if (vm.nanoStatus == null || vm.nanoStatus == com.jlees.miweather.summary.NanoStatus.UNKNOWN) vm.checkNano() }
    val s = vm.nanoStatus
    val subtitle = when (s) {
        null -> "Checking this phone for Gemini Nano…"
        com.jlees.miweather.summary.NanoStatus.READY -> "A short summary of the day, written on your phone by Gemini Nano"
        com.jlees.miweather.summary.NanoStatus.NEEDS_DOWNLOAD -> "Written on your phone by Gemini Nano, which Android sets up when you turn this on"
        com.jlees.miweather.summary.NanoStatus.DOWNLOADING -> "Android is setting up Gemini Nano" + (vm.nanoProgress?.takeIf { it != "done" && it != "failed" }?.let { " · $it" } ?: "…")
        com.jlees.miweather.summary.NanoStatus.UNSUPPORTED -> "Needs a phone with Gemini Nano"
        com.jlees.miweather.summary.NanoStatus.UNKNOWN -> "Couldn't check for Gemini Nano · tap to check again"
    }
    SwitchItem("auto_awesome", "Summary", subtitle, vm.settings.weatherSummary) { on ->
        when {
            !on -> vm.updateSettings { copy(weatherSummary = false) }
            s == com.jlees.miweather.summary.NanoStatus.UNSUPPORTED -> Notices.show("Gemini Nano isn't available on this phone")
            s == com.jlees.miweather.summary.NanoStatus.UNKNOWN || s == null -> vm.checkNano()
            else -> {
                vm.updateSettings { copy(weatherSummary = true) }
                if (s == com.jlees.miweather.summary.NanoStatus.NEEDS_DOWNLOAD) vm.setUpNano()
            }
        }
    }
}

// Settings › Notifications: every notification mi. Weather can send, each its own switch (and its own Android channel,
// Notify.kt), all off until switched on (asking for permission then), all about My Location (notifyPlace: the user's
// rule, 2026-12-05), and the background check that keeps them coming.
fun alertsSection(vm: WeatherViewModel) = SettingsSection("alerts", "Notifications", "notifications", "How mi. Weather tells you about the weather", listOfNotNull(
    SettingsHeading("Ongoing"),
    SettingsRow("Current Conditions", "persistent ongoing notification status bar temperature now current conditions always") {
        NotifySwitch(vm, "thermostat", "Current Conditions", "The weather where you are, kept in your notifications", { currentConditions }) { copy(currentConditions = it) }
    },
    SettingsHeading("Warnings"),
    SettingsRow("Severe Weather", "alerts warnings watches advisories nws storm tornado flood notifications") {
        NotifySwitch(vm, "warning", "Severe Weather", "Warnings and watches where you are, in the US", { severeAlerts }) { copy(severeAlerts = it) }
    },
    SettingsRow("Rain Soon", "rain soon coming starting snow precipitation umbrella notification heads up") {
        NotifySwitch(vm, "rainy", "Rain Soon", "When rain or snow is about to start where you are", { rainSoon }) { copy(rainSoon = it) }
    },
    SettingsHeading("Each Day"),
    SettingsRow("Daily Forecast", "morning daily forecast notification summary time when") {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        // on time needs exact alarms (Android 12+): offered once it's on
        NotifySwitch(vm, "partly_cloudy_day", "Daily Forecast", "The day ahead where you are, each morning", { dailyForecast }, onOn = { offerExactAlarms(ctx, vm) }) { copy(dailyForecast = it) }
    },
    if (!vm.settings.dailyForecast) null else SettingsRow("Time", "daily forecast time morning when") { DailyTime(vm) },
    SettingsRow("Air Quality", "air quality aqi pollution smoke unhealthy notification") {
        NotifySwitch(vm, "masks", "Air Quality", "A morning heads-up when the air is unhealthy where you are", { airNotice }) { copy(airNotice = it) }
    },
    SettingsRow("UV Index", "uv index sun burn sunscreen very high notification") {
        NotifySwitch(vm, "clear_day", "UV Index", "A morning heads-up when UV is very high where you are", { uvNotice }) { copy(uvNotice = it) }
    },
    SettingsRow("Pollen", "pollen allergy hay fever grass tree birch ragweed notification") {
        NotifySwitch(vm, "local_florist", "Pollen", "A morning heads-up when pollen is high where you are, in Europe", { pollenNotice }) { copy(pollenNotice = it) }
    },
    SettingsHeading("Background"),
    SettingsRow("Background Updates", "background refresh widget job battery") {
        SwitchItem("sync", "Background Updates", "Keep widgets up to date while mi. Weather is closed", vm.settings.backgroundUpdates) { vm.updateSettings { copy(backgroundUpdates = it) } }
    },
    SettingsRow("Update My Location", "background location follow me gps all the time where i am") {
        val ask = com.jlees.miweather.location.rememberBackgroundLocationAsk(vm)
        SwitchItem("my_location", "Update My Location", "Follow you while mi. Weather is closed, for the widget and notifications", vm.settings.backgroundLocation) { on ->
            // (switched by hand, it's yours: no longer turned off with the last notification)
            if (!on) vm.updateSettings { copy(backgroundLocation = false, locationForNotices = false) } else ask { ok -> if (ok) vm.updateSettings { copy(backgroundLocation = true, locationForNotices = false) } }
        }
    },
    SettingsRow("Wi-Fi Only", "wifi wi-fi mobile data cellular metered") {
        SwitchItem("wifi", "Wi-Fi Only", "Widgets and notifications wait for Wi-Fi", vm.settings.wifiOnly) { vm.updateSettings { copy(wifiOnly = it) } }
    },
))

/**
 * A notification's switch. Every notification is about where you are, so turning one on asks for notifications, then for
 * location all the time (Update My Location goes on with it, so it follows you while the app is closed), adding My
 * Location if it isn't saved. It stays off without notifications or any location; with location only while the app's
 * open, it goes by My Location's last fix.
 */
@Composable
private fun NotifySwitch(
    vm: WeatherViewModel, icon: String, title: String, subtitle: String, value: Settings.() -> Boolean,
    onOn: () -> Unit = {}, set: Settings.(Boolean) -> Settings,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ask = rememberNotifyAsk(vm)
    val askWhere = com.jlees.miweather.location.rememberBackgroundLocationAsk(vm)
    SwitchItem(icon, title, subtitle, vm.settings.value()) { on ->
        if (!on) vm.updateSettings { set(false).afterNoticeOff() }
        else ask { granted -> if (granted) askWhere { always ->
            if (!com.jlees.miweather.location.Locate.allowed(ctx)) { com.jlees.miweather.ui.common.Notices.show("Turn on location: notifications are about where you are"); return@askWhere }
            vm.updateSettings { set(true).let { if (always && !it.backgroundLocation) it.copy(backgroundLocation = true, locationForNotices = true) else it } }
            if (vm.places[com.jlees.miweather.location.Locate.ID] == null) vm.relocate()
            onOn()
        } }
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
    val label = com.jlees.miweather.weather.timeOfDay(m, h24)
    // (the picker's state, read when Set is tapped)
    val picked = remember { arrayOfNulls<androidx.compose.material3.TimePickerState>(1) }
    // in the app's own dialog, over everything (a dialog made inside the row was clipped to it: the clock face cut off and
    // only the row dimmed, found 2026-12-05)
    Item("schedule", "Time", null, onClick = {
        vm.ask = com.jlees.miweather.Ask("Daily Forecast Time", "", "Set", below = {
            val state = androidx.compose.material3.rememberTimePickerState(m / 60, m % 60, h24)
            picked[0] = state
            // a tick each step the hand or a field moves (the user's ask, 2026-12-06), as a clock's
            val haptics = com.jlees.miweather.ui.common.LocalHaptics.current
            androidx.compose.runtime.LaunchedEffect(state) {
                androidx.compose.runtime.snapshotFlow { state.hour * 60 + state.minute }.drop(1).collect { haptics?.tick() }
            }
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { androidx.compose.material3.TimePicker(state) }
        }) { picked[0]?.let { s -> vm.updateSettings { copy(dailyAt = s.hour * 60 + s.minute) } } }
    }, trailing = { Txt(label, 14f, ui.cs.onSurfaceVariant, ui.semibold) })
}
