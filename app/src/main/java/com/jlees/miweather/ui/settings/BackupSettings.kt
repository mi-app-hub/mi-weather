// Settings › Backup & Reset: your places and settings to one .miweatherdata file and back; resetting and wiping.
package com.jlees.miweather.ui.settings

import com.jlees.miweather.R

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jlees.miweather.Ask
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.data.DataTransfer
import com.jlees.miweather.data.ImportError
import com.jlees.miweather.data.newPlaces
import com.jlees.miweather.ui.common.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

fun backupSection(vm: WeatherViewModel) = SettingsSection("data", str(R.string.backup_reset), "save", str(R.string.back_up_restore_reset), listOf(
    SettingsHeading(str(R.string.backup)),
    SettingsRow(str(R.string.back_up), str(R.string.backup_export_save_file_places_locations)) { BackupItem(vm) },
    SettingsRow(str(R.string.restore), str(R.string.restore_import_load_backup_file)) { RestoreItem(vm) },
    SettingsHeading(str(R.string.reset)),
    SettingsRow(str(R.string.reset_all_settings), str(R.string.defaults_reset_settings)) {
        Item("restart_alt", str(R.string.reset_all_settings), str(R.string.back_to_defaults_your_places_are), danger = true, onClick = {
            vm.ask = Ask(str(R.string.reset_all_settings_2), str(R.string.every_setting_goes_back_to_its), str(R.string.reset), destructive = true) { vm.resetSettings() }
        })
    },
    SettingsRow(str(R.string.wipe_all_data), str(R.string.erase_delete_everything_wipe)) { WipeItem(vm) },
))

@Composable
private fun WipeItem(vm: WeatherViewModel) {
    val activity = androidx.activity.compose.LocalActivity.current
    val ask = com.jlees.miweather.rememberScreenAsk(vm) // (it acts through this screen: gone with it)
    Item("delete", str(R.string.wipe_all_data), str(R.string.delete_your_places_saved_forecasts_and), danger = true, onClick = {
        // (one name, row, question and button alike: it had three)
        ask(Ask(str(R.string.wipe_mi_weather), str(R.string.every_place_saved_forecast_and_setting), str(R.string.wipe_all_data), destructive = true) { activity?.let { vm.wipeAll(it) } })
    })
}

@Composable
private fun BackupItem(vm: WeatherViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val b = vm.backup()
        scope.launch {
            val err = withContext(Dispatchers.IO) { runCatching { DataTransfer.exportTo(ctx, uri, b) }.exceptionOrNull() }
            Notices.show(if (err == null) str(R.string.saved_backup) else str(R.string.couldn_t_save_the_backup), done = err == null)
        }
    }
    Item("upload", str(R.string.back_up), str(R.string.save_your_places_and_settings_to), onClick = { saver.launch("mi-weather-${LocalDate.now()}.miweatherdata") })
}

@Composable
private fun RestoreItem(vm: WeatherViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { DataTransfer.import(ctx, uri) } }
                .onSuccess { b ->
                    val n = b.newPlaces(vm.places.places).size
                    val adds = when (n) { 0 -> ""; else -> plural(R.plurals.adds_places, n) }
                    vm.ask = Ask(str(R.string.restore_backup), str(R.string.this_replaces_your_settings_x_your, adds), str(R.string.restore)) { vm.restore(b) }
                }
                .onFailure { e -> vm.ask = Ask((e as? ImportError)?.title ?: str(R.string.couldn_t_restore), (e as? ImportError)?.message ?: str(R.string.this_file_couldn_t_be_read)) }
        }
    }
    Item("download", str(R.string.restore), str(R.string.bring_back_everything_from_a_backup), onClick = { opener.launch(arrayOf("*/*")) })
}

