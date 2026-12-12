// App updates from GitHub releases: a quiet check at launch (at most every 12 hours), a manual check from
// Settings › About, and the offer to install a new version. An update replaces the app only: Android keeps its data
// (places, saved forecasts, settings), since it's the same app signed with the same key.
package com.jlees.miweather.update

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.jlees.miweather.Ask
import com.jlees.miweather.BuildConfig
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.common.Notices
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class Updater(private val vm: WeatherViewModel) {
    /** At launch: ask GitHub for a newer release and offer to install it. */
    fun checkQuietly() = vm.viewModelScope.launch {
        if (BuildConfig.DEBUG) return@launch // dev builds are a separate app; releases can't update them
        val now = System.currentTimeMillis()
        if (!Updates.dueForCheck(now, vm.settings.lastUpdateCheck)) return@launch
        val result = Updates.check(BuildConfig.VERSION_NAME)
        val release = result.getOrNull()
        if (release == null) {
            if (result.isSuccess) vm.updateSettings { copy(lastUpdateCheck = now) }
            return@launch
        }
        // never over a dialog that's open (a name being typed) or What's New: after them, one at a time
        snapshotFlow { vm.ask == null && vm.whatsNew.notes == null && !vm.whatsNew.loading }.first { it }
        offer(release)
    }

    /** A check from Settings › About under way: its row says so, and taps wait for it. */
    var checking by mutableStateOf(false)
        private set

    /** Settings › About: check now, and say so when there's nothing new. */
    fun checkNow() {
        if (checking) return
        checking = true
        vm.viewModelScope.launch {
            try {
                val current = BuildConfig.VERSION_NAME
                if (BuildConfig.DEBUG) {
                    vm.ask = Ask(str(R.string.development_build), str(R.string.mi_weather_dev_x_is_a, current))
                    return@launch
                }
                Updates.check(current)
                    .onSuccess { release -> if (release != null) offer(release) else vm.ask = Ask(str(R.string.up_to_date), str(R.string.mi_weather_x_is_the_latest, current)) }
                    .onFailure { vm.ask = Ask(str(R.string.couldn_t_check_for_updates), str(R.string.github_couldn_t_be_reached_check)) }
            } finally { checking = false }
        }
    }

    private fun offer(release: Release) {
        vm.ask = Ask(
            str(R.string.update_available),
            str(R.string.mi_weather_x_is_available_you, release.version, BuildConfig.VERSION_NAME),
            confirm = str(R.string.install),
        ) { install(release) }
    }

    private fun install(release: Release) = vm.viewModelScope.launch {
        Notices.show(str(R.string.downloading_update))
        runCatching { Updates.downloadAndInstall(vm.getApplication<Application>(), release) }
            .onFailure { vm.ask = Ask(str(R.string.couldn_t_update), str(R.string.the_update_couldn_t_be_downloaded)) }
    }
}
