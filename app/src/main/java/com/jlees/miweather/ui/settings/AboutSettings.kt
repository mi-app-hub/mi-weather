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
private class MiApp(val name: String, val line: String, val pkg: String, val slug: String, val icon: Int) {
    val site get() = "https://mi-app-hub.github.io/mi-$slug/"
}

private val MORE_APPS = listOf(
    MiApp("mi. Browser", "A simple, private browser built around one Pill", "com.jlees.mibrowser", "browser", R.drawable.ic_family_browser),
    MiApp("mi. Notes", "Notes in folders on one calm page", "com.jlees.minotes", "notes", R.drawable.ic_family_notes),
    MiApp("mi. Budget", "Your purchases, budgets and subscriptions, private on your phone", "com.jlees.mibudget", "budget", R.drawable.ic_family_budget),
    MiApp("mi. Edits", "A simple, private video and audio editor", "com.jlees.miedits", "edits", R.drawable.ic_family_edits),
    MiApp("mi. Sports", "Live scores for the teams, players and leagues you follow", "com.jlees.misports", "sports", R.drawable.ic_family_sports),
)

fun aboutSection(vm: WeatherViewModel) = SettingsSection("about", "About", "info", "Updates, help, feedback, credits", listOf(
    SettingsHeading("mi. Weather"),
    SettingsRow("Check for Updates", "version update") {
        Item("restart_alt", "Check for Updates", "mi. Weather ${BuildConfig.VERSION_NAME}", onClick = { vm.updater.checkNow() })
    },
    SettingsHeading("Help & Feedback"),
    SettingsRow("Gesture Walkthrough", "help gestures intro tutorial tour guide") {
        Item("toolbar", "Gesture Walkthrough", "Try every swipe, step by step", onClick = { vm.sheet = Sheet.NONE; vm.updateSettings { copy(walkthroughSeen = false) } })
    },
    SettingsRow("User Guide", "help how to") { LinkItem("help", "User Guide", "Every gesture, page and setting", GUIDE_URL) },
    // GitHub issue forms with the version filled in (mi-brand §10 Feedback); nothing is sent until it's submitted there
    SettingsRow("Report a Bug", "feedback issue bug report problem crash broken github") {
        LinkItem("bug_report", "Report a Bug", "Tell us what isn't working, on GitHub", Feedback.bugReport(BuildConfig.VERSION_NAME))
    },
    SettingsRow("Suggest a Feature", "feedback feature request idea suggestion github") {
        LinkItem("star", "Suggest a Feature", "Share an idea for mi. Weather, on GitHub", Feedback.featureRequest(BuildConfig.VERSION_NAME))
    },
    // the rest of the family (mi-brand: More mi. Apps), folded into one row: each opened if it's installed, else its website
    SettingsRow("More mi. Apps", "other more apps family mi " + MORE_APPS.joinToString(" ") { it.slug + " " + it.line.lowercase() }) { MoreMiAppsItem() },
    SettingsHeading("Legal & Credits"),
    SettingsRow("Privacy Policy", "privacy data collection policy network location") { LinkItem("shield", "Privacy Policy", "mi. Weather collects no personal data", PRIVACY_URL) },
    SettingsRow("Source Code", "github open source") { LinkItem("code", "Source Code", "github.com/$REPO", SOURCE_URL) },
    SettingsRow("Data Sources", "open-meteo iowa environmental mesonet iem nexrad hrrr noaa natural earth offline map met norway yr met.no nws national weather service rainviewer copernicus gfs models gemini nano data source terms") { SourcesItem() },
    SettingsRow("Credits", "licenses open source attribution") { CreditsItem() },
))

/** A row that opens a page in the phone's browser. */
@Composable
private fun LinkItem(icon: String, title: String, subtitle: String, url: String) {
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
    ExpandItem("apps", "More mi. Apps", names.dropLast(1).joinToString(", ") + " and " + names.last(), null) { _ ->
        MORE_APPS.forEach { a ->
            OptionRow(a.name, selected = false, leading = { AppIconPreview(a.icon, Color(0xFF0D0D0F), 36.dp) }, detail = a.line) {
                val open = ctx.packageManager.getLaunchIntentForPackage(a.pkg)
                runCatching { ctx.startActivity(open ?: Intent(Intent.ACTION_VIEW, Uri.parse(a.site))) }
            }
        }
    }
}

@Composable
private fun CreditsItem() = Lines("info", "Credits", "Open-source projects mi. Weather is built with", listOf(
    "Font" to "Google Sans Flex, SIL Open Font License",
    "Icons" to "Material Symbols, Apache License 2.0",
    "UI" to "Jetpack Compose & Material 3, Apache License 2.0",
    "Colors" to "MaterialKolor, MIT License",
    "Data" to "kotlinx.serialization, Apache License 2.0",
    "Summary" to "ML Kit GenAI Prompt API, ML Kit Terms of Service",
))

/** Where the weather comes from: each source, what it gives, and on whose terms (mi-brand: credit every source). */
@Composable
private fun SourcesItem() = Lines("public", "Data Sources", "Where forecasts and radar come from", listOf(
    "Open-Meteo" to "Forecasts, air quality, pollen and place search (sent the name and your phone's language), from open-meteo.com (CC BY 4.0), its best match of national weather services' models for each place.",
    "MET Norway" to "The Norwegian Meteorological Institute's forecast (api.met.no, the one behind yr.no; CC BY 4.0), averaged into the forecast with Blend, and standing in when Open-Meteo can't be had.",
    "National Weather Service" to "Warnings, watches and advisories for US places and as outlines on the radar, and in the US its hourly forecast, averaged in with Blend and standing in when Open-Meteo can't be had (api.weather.gov, public domain).",
    "Copernicus" to "Air quality and pollen from the Copernicus Atmosphere Monitoring Service, via Open-Meteo.",
    "RainViewer" to "With Settings › Radar › Source › RainViewer, radar images of the last two hours, from rainviewer.com: the rain and snow on the radar, everywhere.",
    "Gemini Nano" to "Summary: written on your phone by Google's Gemini Nano (Android's AICore). Nothing is sent anywhere.",
    "Iowa Environmental Mesonet" to "The radar (Settings › Radar › Source › NOAA, the default) in the lower 48 states: NOAA's NEXRAD every 5 minutes and HRRR forecast radar, from Iowa State University's Iowa Environmental Mesonet (public domain).",
    "NOAA GFS" to "The radar's wind, temperature and pressure maps: NOAA's Global Forecast System, from NOAA's open data on Amazon (public domain).",
    "Natural Earth" to "The radar's map, on your phone: coasts, borders, lakes, rivers and cities from naturalearthdata.com (public domain); the detailed one downloaded when you ask for it.",
    "GitHub" to "Checking for a newer version of the app, and the detailed offline map when it's downloaded (Settings › Radar › Map), from mi. Weather's releases on github.com.",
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
