// Settings › Backup & Reset: your places and settings to one .miweatherdata file and back; resetting and wiping.
package com.jlees.miweather.ui.settings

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

fun backupSection(vm: WeatherViewModel) = SettingsSection("data", "Backup & Reset", "save", "Back up, restore, reset", listOf(
    SettingsHeading("Backup"),
    SettingsRow("Back Up", "backup export save file places locations settings") { BackupItem(vm) },
    SettingsRow("Restore", "restore import load backup file") { RestoreItem(vm) },
    SettingsHeading("Reset"),
    SettingsRow("Reset All Settings", "defaults reset settings") {
        Item("restart_alt", "Reset All Settings", "Back to defaults; your places are kept", danger = true, onClick = {
            vm.ask = Ask("Reset All Settings?", "Every setting goes back to its default. Your places stay as they are.", "Reset", destructive = true) { vm.resetSettings() }
        })
    },
    SettingsRow("Wipe All Data", "erase delete everything wipe") { WipeItem(vm) },
))

@Composable
private fun WipeItem(vm: WeatherViewModel) {
    val activity = androidx.activity.compose.LocalActivity.current
    val ask = com.jlees.miweather.rememberScreenAsk(vm) // (it acts through this screen: gone with it)
    Item("delete", "Wipe All Data", "Delete your places, saved forecasts and settings", danger = true, onClick = {
        ask(Ask("Wipe mi. Weather?", "Every place, saved forecast and setting will be deleted for good, and mi. Weather will start again as if just installed. This can't be undone.", "Wipe App", destructive = true) { activity?.let { vm.wipeAll(it) } })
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
            Notices.show(if (err == null) "Saved backup" else "Couldn't save the backup", done = err == null)
        }
    }
    Item("upload", "Back Up", "Save your places and settings to a file", onClick = { saver.launch("mi-weather-${LocalDate.now()}.miweatherdata") })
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
                    val adds = when (n) { 0 -> ""; 1 -> " and adds 1 place"; else -> " and adds $n places" }
                    vm.ask = Ask("Restore Backup?", "This replaces your settings$adds. Your places stay.", "Restore") { vm.restore(b) }
                }
                .onFailure { e -> vm.ask = Ask((e as? ImportError)?.title ?: "Couldn't Restore", (e as? ImportError)?.message ?: "This file couldn't be read.") }
        }
    }
    Item("download", "Restore", "Bring back everything from a backup file", onClick = { opener.launch(arrayOf("*/*")) })
}

