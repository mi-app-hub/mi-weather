// Settings › Language: English, built in, and the languages offered as packs (data/Languages.kt): tapped, a pack is
// downloaded if it isn't on the phone and put to use, every word on screen changing where it is (Words.pack is Compose
// state: no restart, no flash). A downloaded pack not in use can be removed. Request a Language opens a GitHub issue
// form (.github/ISSUE_TEMPLATE/language_request.yml), as Report a Bug does.
package com.jlees.miweather.ui.settings

import androidx.compose.runtime.*
import com.jlees.miweather.BuildConfig
import com.jlees.miweather.R
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.data.Languages
import com.jlees.miweather.logic.Feedback
import com.jlees.miweather.ui.common.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun languageSection(vm: WeatherViewModel) = SettingsSection("language", str(R.string.language), "translate", str(R.string.which_language_mi_weather_uses), listOf(
    SettingsRow(Languages.ENGLISH, "language english translate translation idioma langue sprache") { LanguageItem(vm, null, Languages.ENGLISH) },
) + Languages.ALL.map { l ->
    SettingsRow(l.name, "language translate translation download pack ${l.code} ${l.name.lowercase()} ${l.english.lowercase()}") { LanguageItem(vm, l, l.name) }
} + listOf(
    SettingsRow(str(R.string.request_a_language), str(R.string.request_language_keywords)) {
        LinkItem("add", str(R.string.request_a_language), str(R.string.ask_for_mi_weather_in_your_language), Feedback.languageRequest(BuildConfig.VERSION_NAME))
    },
), searchInside = str(R.string.search_languages)) // (the search Pill looks through the languages here, not every setting: SettingsView)

/** Which pack is in use or on the phone changed (a choice or a removal): every row reads it again. */
private var languagesChanged by mutableIntStateOf(0)

@Composable
private fun LanguageItem(vm: WeatherViewModel, lang: Languages.Lang?, name: String) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val code = lang?.code
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // (read from the phone once per change, not on every redraw: a choice or removal on any row moves languagesChanged)
    val inUse = remember(languagesChanged) { Languages.current(ctx) } == code
    val here = remember(languagesChanged, code) { code == null || Languages.downloaded(ctx, code) }
    val subtitle = when {
        busy -> str(R.string.downloading)
        failed -> str(R.string.couldnt_download_it_try_again)
        inUse -> str(R.string.in_use)
        code == null -> str(R.string.built_in)
        here -> str(R.string.downloaded)
        else -> str(R.string.download_x_kb, lang!!.kb)
    }
    // (a pack on the phone, not in use: Remove)
    val removeButton: (@Composable () -> Unit)? = if (here && !inUse && code != null) ({
        androidx.compose.material3.TextButton(onClick = {
            scope.launch { withContext(Dispatchers.IO) { Languages.remove(ctx, code) }; languagesChanged++ }
        }) { Txt(str(R.string.remove), 14f, LocalUi.current.cs.primary, LocalUi.current.semibold) }
    }) else null
    Item(if (inUse) "check" else "translate", name, subtitle, trailing = removeButton, onClick = {
        if (busy || inUse) return@Item
        busy = true; failed = false
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { Languages.choose(ctx, code) }.isSuccess }
            busy = false; failed = !ok
            if (ok) {
                languagesChanged++
                // (the screen's words change by themselves; outside it, the widgets and the notification are drawn again,
                // and the day's summaries are written again in the new language)
                vm.summaries.clear()
                com.jlees.miweather.widgets.Widgets.updateAll(ctx); com.jlees.miweather.live.Notify.refreshCurrent(ctx)
            }
        }
    })
}
