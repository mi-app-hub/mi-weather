// Settings › Units (what temperatures, wind, rain, pressure and distance are shown in), Settings › Forecast (where the
// forecast comes from, and its summary) and Settings › Notifications
// (every notification, all about where you are, and the background check they and the widget need).
package com.jlees.miweather.ui.settings

import com.jlees.miweather.R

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
    listOf("auto" to str(R.string.auto)) + enumValues<E>().map { it.name to it.label }

fun unitsSection(vm: WeatherViewModel): SettingsSection {
    val s = vm.settings
    val auto = com.jlees.miweather.weather.Units.resolve(Locale.getDefault().country, null, null, null, null, null)
    fun set(f: Settings.() -> Settings) = vm.updateSettings(f)
    return SettingsSection("units", str(R.string.units), "straighten", str(R.string.how_temperatures_and_measures_appear), listOf(
        SettingsRow(str(R.string.temperature), str(R.string.celsius_fahrenheit_degrees_units)) {
            ChoiceItem("thermostat", str(R.string.temperature), str(R.string.auto_uses_x, auto.temp.label), unitOptions<TempUnit>(), s.tempUnit?.name ?: "auto") { v ->
                set { copy(tempUnit = TempUnit.entries.firstOrNull { it.name == v }) }
            }
        },
        // (knots by name here, where "kn" alone puzzled; its readings keep the symbol)
        SettingsRow(str(R.string.wind), str(R.string.wind_speed_mph_kmh_km_h)) {
            ChoiceItem("air", str(R.string.wind), str(R.string.auto_uses_x, auto.wind.label), unitOptions<WindUnit>().map { (k, l) -> k to (if (k == WindUnit.KN.name) str(R.string.knots_choice) else l) }, s.windUnit?.name ?: "auto") { v -> set { copy(windUnit = WindUnit.entries.firstOrNull { it.name == v }) } }
        },
        SettingsRow(str(R.string.rain), str(R.string.rain_precipitation_millimeters_millimetres_inches_mm)) {
            ChoiceItem("water_drop", str(R.string.rain), str(R.string.auto_uses_x, auto.rain.label), unitOptions<RainUnit>(), s.rainUnit?.name ?: "auto") { v -> set { copy(rainUnit = RainUnit.entries.firstOrNull { it.name == v }) } }
        },
        SettingsRow(str(R.string.pressure), str(R.string.pressure_hpa_millibars_inhg_mmhg_barometer)) {
            ChoiceItem("compress", str(R.string.pressure), str(R.string.auto_uses_x, auto.pressure.label), unitOptions<PressureUnit>(), s.pressureUnit?.name ?: "auto") { v -> set { copy(pressureUnit = PressureUnit.entries.firstOrNull { it.name == v }) } }
        },
        SettingsRow(str(R.string.distance), str(R.string.distance_visibility_kilometers_kilometres_miles_km)) {
            ChoiceItem("visibility", str(R.string.distance), str(R.string.auto_uses_x, auto.distance.label), unitOptions<DistanceUnit>(), s.distanceUnit?.name ?: "auto") { v -> set { copy(distanceUnit = DistanceUnit.entries.firstOrNull { it.name == v }) } }
        },
    ))
}

/** Settings › Forecast: where the forecast comes from, and its summary. */
fun forecastSection(vm: WeatherViewModel) = SettingsSection("forecast", str(R.string.forecast), "cloud", str(R.string.where_the_forecast_comes_from_and), listOf(
    SettingsRow(str(R.string.model), str(R.string.forecast_model_blend_best_match_met)) {
        ChoiceItem("public", str(R.string.model), str(R.string.open_meteo_averaged_with_met_norway), vm.settings.forecastModel) {
            vm.updateSettings { copy(forecastModel = it) }
        }
    },
    SettingsRow(str(R.string.summary), str(R.string.summary_gemini_nano_ai_on_device)) { SummaryItem(vm) },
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
        null -> str(R.string.checking_this_phone_for_gemini_nano)
        com.jlees.miweather.summary.NanoStatus.READY -> str(R.string.a_short_summary_of_the_day)
        com.jlees.miweather.summary.NanoStatus.NEEDS_DOWNLOAD -> str(R.string.written_on_your_phone_by_gemini)
        com.jlees.miweather.summary.NanoStatus.DOWNLOADING -> str(R.string.android_is_setting_up_gemini_nano) + (vm.nanoProgress?.takeIf { it != "done" && it != "failed" }?.let { " · $it" } ?: "…")
        com.jlees.miweather.summary.NanoStatus.UNSUPPORTED -> str(R.string.needs_a_phone_with_gemini_nano)
        com.jlees.miweather.summary.NanoStatus.UNKNOWN -> str(R.string.couldn_t_check_for_gemini_nano)
    }
    SwitchItem("auto_awesome", str(R.string.summary), subtitle, vm.settings.weatherSummary) { on ->
        when {
            !on -> vm.updateSettings { copy(weatherSummary = false) }
            s == com.jlees.miweather.summary.NanoStatus.UNSUPPORTED -> Notices.show(str(R.string.gemini_nano_isn_t_available_on))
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
fun alertsSection(vm: WeatherViewModel) = SettingsSection("alerts", str(R.string.notifications), "notifications", str(R.string.how_mi_weather_tells_you_about), listOfNotNull(
    SettingsHeading(str(R.string.ongoing)),
    SettingsRow(str(R.string.current_conditions_2), str(R.string.persistent_ongoing_notification_status_bar_temperature)) {
        NotifySwitch(vm, "thermostat", str(R.string.current_conditions_2), str(R.string.the_weather_where_you_are_kept), { currentConditions }) { copy(currentConditions = it) }
    },
    SettingsHeading(str(R.string.warnings)),
    SettingsRow(str(R.string.severe_weather_2), str(R.string.alerts_warnings_watches_advisories_nws_storm)) {
        NotifySwitch(vm, "warning", str(R.string.severe_weather_2), str(R.string.warnings_and_watches_where_you_are), { severeAlerts }) { copy(severeAlerts = it) }
    },
    SettingsRow(str(R.string.rain_soon_2), str(R.string.rain_soon_coming_starting_snow_precipitation)) {
        NotifySwitch(vm, "rainy", str(R.string.rain_soon_2), str(R.string.when_rain_or_snow_is_about), { rainSoon }) { copy(rainSoon = it) }
    },
    SettingsHeading(str(R.string.each_day)),
    SettingsRow(str(R.string.daily_forecast_2), str(R.string.morning_daily_forecast_notification_summary_time)) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        // on time needs exact alarms (Android 12+): offered once it's on
        NotifySwitch(vm, "partly_cloudy_day", str(R.string.daily_forecast_2), str(R.string.the_day_ahead_where_you_are), { dailyForecast }, onOn = { offerExactAlarms(ctx, vm) }) { copy(dailyForecast = it) }
    },
    if (!vm.settings.dailyForecast) null else SettingsRow(str(R.string.time), str(R.string.daily_forecast_time_morning_when)) { DailyTime(vm) },
    SettingsRow(str(R.string.air_quality), str(R.string.air_quality_aqi_pollution_smoke_unhealthy)) {
        NotifySwitch(vm, "masks", str(R.string.air_quality), str(R.string.a_morning_heads_up_when_the), { airNotice }) { copy(airNotice = it) }
    },
    SettingsRow(str(R.string.uv_index), str(R.string.uv_index_sun_burn_sunscreen_very)) {
        NotifySwitch(vm, "clear_day", str(R.string.uv_index), str(R.string.a_morning_heads_up_when_uv), { uvNotice }) { copy(uvNotice = it) }
    },
    SettingsRow(str(R.string.pollen), str(R.string.pollen_allergy_hay_fever_grass_tree)) {
        NotifySwitch(vm, "local_florist", str(R.string.pollen), str(R.string.a_morning_heads_up_when_pollen), { pollenNotice }) { copy(pollenNotice = it) }
    },
    SettingsHeading(str(R.string.background)),
    SettingsRow(str(R.string.background_updates), str(R.string.background_refresh_widget_job_battery)) {
        SwitchItem("sync", str(R.string.background_updates), str(R.string.keep_widgets_up_to_date_while), vm.settings.backgroundUpdates) { vm.updateSettings { copy(backgroundUpdates = it) } }
    },
    SettingsRow(str(R.string.update_my_location), str(R.string.background_location_follow_me_gps_all)) {
        val ask = com.jlees.miweather.location.rememberBackgroundLocationAsk(vm)
        SwitchItem("my_location", str(R.string.update_my_location), str(R.string.follow_you_while_mi_weather_is), vm.settings.backgroundLocation) { on ->
            // (switched by hand, it's yours: no longer turned off with the last notification)
            if (!on) vm.updateSettings { copy(backgroundLocation = false, locationForNotices = false) } else ask { ok -> if (ok) vm.updateSettings { copy(backgroundLocation = true, locationForNotices = false) } }
        }
    },
    SettingsRow(str(R.string.wi_fi_only), str(R.string.wifi_wi_fi_mobile_data_cellular)) {
        SwitchItem("wifi", str(R.string.wi_fi_only), str(R.string.widgets_and_notifications_wait_for_wi), vm.settings.wifiOnly) { vm.updateSettings { copy(wifiOnly = it) } }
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
            if (!com.jlees.miweather.location.Locate.allowed(ctx)) { com.jlees.miweather.ui.common.Notices.show(str(R.string.turn_on_location_notifications_are_about)); return@askWhere }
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
    Item("schedule", str(R.string.time), null, onClick = {
        vm.ask = com.jlees.miweather.Ask(str(R.string.daily_forecast_time), "", str(R.string.set), below = {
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
