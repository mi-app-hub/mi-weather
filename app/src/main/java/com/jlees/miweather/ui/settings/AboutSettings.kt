// Settings › About: mi. Weather itself (its version and updates), then help (learning it, reaching out, the other mi.
// apps), then the fine print (privacy, source, where the weather comes from, credits).
package com.jlees.miweather.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jlees.miweather.BuildConfig
import com.jlees.miweather.R
import com.jlees.miweather.Sheet
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.logic.Feedback
import com.jlees.miweather.update.REPO
import com.jlees.miweather.AppIconPreview

private const val SOURCE_URL = Feedback.REPO
private const val GUIDE_URL = "https://mi-app-hub.github.io/mi-weather/user"
private const val PRIVACY_URL = "https://mi-app-hub.github.io/mi-weather/privacy"

/**
 * Every other mi. app (mi-brand's family table), released or not: its name, what it's for, its package and its docs
 * site (mi-app-hub.github.io/mi-<slug>/, which every app gets), and its launcher icon. Add a row when an app joins.
 */
private class MiApp(@androidx.annotation.StringRes private val nameId: Int, @androidx.annotation.StringRes private val lineId: Int, val pkg: String, val slug: String, val icon: Int) {
    // (looked up when shown, in the app's language: never kept)
    val name: String get() = str(nameId)
    val line: String get() = str(lineId)
    val site get() = "https://mi-app-hub.github.io/mi-$slug/"
}

private val MORE_APPS = listOf(
    MiApp(R.string.mi_browser, R.string.a_simple_private_browser_built_around, "com.jlees.mibrowser", "browser", R.drawable.ic_family_browser),
    MiApp(R.string.mi_notes, R.string.notes_in_folders_on_one_calm, "com.jlees.minotes", "notes", R.drawable.ic_family_notes),
    MiApp(R.string.mi_budget, R.string.your_purchases_budgets_and_subscriptions_private, "com.jlees.mibudget", "budget", R.drawable.ic_family_budget),
    MiApp(R.string.mi_edits, R.string.a_simple_private_video_and_audio, "com.jlees.miedits", "edits", R.drawable.ic_family_edits),
    MiApp(R.string.mi_sports, R.string.live_scores_for_the_teams_players, "com.jlees.misports", "sports", R.drawable.ic_family_sports),
)

fun aboutSection(vm: WeatherViewModel) = SettingsSection("about", str(R.string.about), "info", str(R.string.updates_help_feedback_credits), listOf(
    SettingsHeading(str(R.string.mi_weather)),
    SettingsRow(str(R.string.check_for_updates), str(R.string.version_update)) {
        // (asking GitHub can take a moment: the row says so meanwhile, and a second tap waits for the first)
        val checking = vm.updater.checking
        Item("restart_alt", str(R.string.check_for_updates), if (checking) str(R.string.checking_for_updates_now) else str(R.string.mi_weather_x, BuildConfig.VERSION_NAME),
            onClick = { vm.updater.checkNow() },
            trailing = if (checking) { { androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) } } else null)
    },
    SettingsHeading(str(R.string.help_feedback)),
    SettingsRow(str(R.string.gesture_walkthrough), str(R.string.help_gestures_intro_tutorial_tour_guide)) {
        Item("toolbar", str(R.string.gesture_walkthrough), str(R.string.try_every_swipe_step_by_step), onClick = { vm.sheet = Sheet.NONE; vm.updateSettings { copy(walkthroughSeen = false) } })
    },
    SettingsRow(str(R.string.user_guide), str(R.string.help_how_to)) { LinkItem("help", str(R.string.user_guide), str(R.string.every_gesture_page_and_setting), GUIDE_URL) },
    // GitHub issue forms with the version filled in (mi-brand §10 Feedback); nothing is sent until it's submitted there
    SettingsRow(str(R.string.report_a_bug), str(R.string.feedback_issue_bug_report_problem_crash)) {
        LinkItem("bug_report", str(R.string.report_a_bug), str(R.string.tell_us_what_isn_t_working), Feedback.bugReport(BuildConfig.VERSION_NAME))
    },
    SettingsRow(str(R.string.suggest_a_feature), str(R.string.feedback_feature_request_idea_suggestion_github)) {
        LinkItem("star", str(R.string.suggest_a_feature), str(R.string.share_an_idea_for_mi_weather), Feedback.featureRequest(BuildConfig.VERSION_NAME))
    },
    // the rest of the family (mi-brand: More mi. Apps), folded into one row: each opened if it's installed, else its website
    SettingsRow(str(R.string.more_mi_apps), str(R.string.other_more_apps_family_mi) + MORE_APPS.joinToString(" ") { it.slug + " " + it.line.lowercase() }) { MoreMiAppsItem() },
    SettingsHeading(str(R.string.legal_credits)),
    SettingsRow(str(R.string.privacy_policy), str(R.string.privacy_data_collection_policy_network_location)) { LinkItem("shield", str(R.string.privacy_policy), str(R.string.mi_weather_collects_no_personal_data), PRIVACY_URL) },
    SettingsRow(str(R.string.source_code), str(R.string.github_open_source)) { LinkItem("code", str(R.string.source_code), "github.com/$REPO", SOURCE_URL) },
    SettingsRow(str(R.string.data_sources), str(R.string.open_meteo_iowa_environmental_mesonet_iem)) { SourcesItem() },
    SettingsRow(str(R.string.credits), str(R.string.licenses_open_source_attribution)) { CreditsItem() },
))

/** A row that opens a page in the phone's browser. */
@Composable
internal fun LinkItem(icon: String, title: String, subtitle: String, url: String) {
    val ctx = LocalContext.current
    Item(icon, title, subtitle, onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
        trailing = { Sym("open_in_new", 20f, LocalUi.current.cs.onSurfaceVariant) })
}

/** The other mi. apps, one row that opens to each: its own launcher icon (the one place another app's colour shows
 *  here: it's how people know it), name and line. Opens it when it's installed, else its website, where its download is. */
@Composable
private fun MoreMiAppsItem() {
    val ctx = LocalContext.current
    val names = MORE_APPS.map { it.name.removePrefix("mi. ") }
    ExpandItem("apps", str(R.string.more_mi_apps), names.dropLast(1).joinToString(str(R.string.list_separator)) + str(R.string.and) + names.last(), null) { _ ->
        MORE_APPS.forEach { a ->
            OptionRow(a.name, selected = false, leading = { AppIconPreview(a.icon, Color(0xFF0D0D0F), 36.dp) }, detail = a.line) {
                val open = ctx.packageManager.getLaunchIntentForPackage(a.pkg)
                runCatching { ctx.startActivity(open ?: Intent(Intent.ACTION_VIEW, Uri.parse(a.site))) }
            }
        }
    }
}

@Composable
private fun CreditsItem() = Lines("info", str(R.string.credits), str(R.string.open_source_projects_mi_weather_is), listOf(
    str(R.string.credit_font) to "Google Sans Flex, SIL Open Font License",
    str(R.string.credit_icons) to "Material Symbols, Apache License 2.0",
    str(R.string.credit_ui) to "Jetpack Compose & Material 3, Apache License 2.0",
    str(R.string.credit_colors) to "MaterialKolor, MIT License",
    str(R.string.credit_data) to "kotlinx.serialization, Apache License 2.0",
    str(R.string.credit_summary) to "ML Kit GenAI Prompt API, ML Kit Terms of Service",
))

/** Where the weather comes from: each source, what it gives, and on whose terms (mi-brand: credit every source). */
@Composable
private fun SourcesItem() = Lines("public", str(R.string.data_sources), str(R.string.where_forecasts_and_radar_come_from), listOf(
    "Open-Meteo" to str(R.string.source_open_meteo),
    "MET Norway" to str(R.string.source_met_norway),
    "National Weather Service" to str(R.string.source_national_weather_service),
    "Copernicus" to str(R.string.source_copernicus),
    "RainViewer" to str(R.string.source_rainviewer),
    "Gemini Nano" to str(R.string.source_gemini_nano),
    "Iowa Environmental Mesonet" to str(R.string.source_iowa_environmental_mesonet),
    "NOAA GFS" to str(R.string.source_noaa_gfs),
    "Natural Earth" to str(R.string.source_natural_earth),
    "GitHub" to str(R.string.source_github),
))

@Composable
private fun Lines(icon: String, title: String, subtitle: String, lines: List<Pair<String, String>>) {
    val ui = LocalUi.current
    ExpandItem(icon, title, subtitle, null) { _ ->
        lines.forEach { (what, who) ->
            Column(Modifier.fillMaxWidth().padding(start = 72.dp, end = 20.dp, top = 6.dp, bottom = 6.dp)) {
                Txt(what, 14f, ui.cs.onSurface, ui.semibold)
                Txt(who, 13f, ui.cs.onSurfaceVariant, ui.regular)
            }
        }
    }
}
