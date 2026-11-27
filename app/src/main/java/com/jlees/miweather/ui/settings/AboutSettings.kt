// Settings › About: mi. Weather itself (its version and updates), then help (learning it, then reaching out), the
// other mi. apps, then the fine print (privacy, source, where the weather comes from, credits).
package com.jlees.miweather.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.jlees.miweather.BuildConfig
import com.jlees.miweather.R
import com.jlees.miweather.Sheet
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.update.REPO

private const val SOURCE_URL = "https://github.com/$REPO"
private const val GUIDE_URL = "https://mi-app-hub.github.io/mi-weather/user"
private const val NEW_ISSUE_URL = "$SOURCE_URL/issues/new"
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
    SettingsRow("Report a Bug or Suggest a Feature", "feedback issue bug report feature request idea github problem") {
        LinkItem("bug_report", "Report a Bug or Suggest a Feature", "Open a new issue on GitHub", NEW_ISSUE_URL)
    },
    SettingsHeading("More mi. Apps"),
) + MORE_APPS.map { a ->
    SettingsRow(a.name, "more apps family other mi ${a.line.lowercase()}") { MoreAppItem(a) }
} + listOf(
    SettingsHeading("Legal & Credits"),
    SettingsRow("Privacy Policy", "privacy data collection policy network location") { LinkItem("shield", "Privacy Policy", "mi. Weather collects no personal data", PRIVACY_URL) },
    SettingsRow("Source Code", "github open source") { LinkItem("code", "Source Code", "github.com/$REPO", SOURCE_URL) },
    SettingsRow("Data Sources", "open-meteo nws national weather service rainviewer esri openstreetmap copernicus era5 data source terms") { SourcesItem() },
    SettingsRow("Credits", "licenses open source attribution") { CreditsItem() },
))

/** A row that opens a page in the phone's browser. */
@Composable
private fun LinkItem(icon: String, title: String, subtitle: String, url: String) {
    val ctx = LocalContext.current
    Item(icon, title, subtitle, onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
        trailing = { Sym("open_in_new", 20f, LocalUi.current.cs.onSurfaceVariant) })
}

/**
 * Another mi. app: its own launcher icon in the row's circle (the one place another app's colour shows here: it's how
 * people know it), its name and line. Opens it when it's installed, else its website, where its download is.
 */
@Composable
private fun MoreAppItem(a: MiApp) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().touchable {
            val open = ctx.packageManager.getLaunchIntentForPackage(a.pkg)
            runCatching { ctx.startActivity(open ?: Intent(Intent.ACTION_VIEW, Uri.parse(a.site))) }
        }.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF0D0D0F)), contentAlignment = Alignment.Center) {
            Image(painterResource(a.icon), null, Modifier.size(60.dp)) // the 108dp canvas: its art fills the circle as the launcher's does
        }
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
            Txt(a.name, 16f, ui.cs.onSurface, ui.semibold)
            Txt(a.line, 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 2.dp), lineHeight = 18f)
        }
        Sym("open_in_new", 22f, ui.cs.onSurfaceVariant)
    }
}

@Composable
private fun CreditsItem() = Lines("info", "Credits", "Open-source projects mi. Weather is built with", listOf(
    "Font" to "Google Sans Flex, SIL Open Font License",
    "Icons" to "Material Symbols, Apache License 2.0",
    "UI" to "Jetpack Compose & Material 3, Apache License 2.0",
    "Colors" to "MaterialKolor, MIT License",
))

/** Where the weather comes from: each source, what it gives, and on whose terms (mi-brand: credit every source). */
@Composable
private fun SourcesItem() = Lines("public", "Data Sources", "Where forecasts, radar and history come from", listOf(
    "Open-Meteo" to "Forecasts, air quality, pollen, place search and history, from open-meteo.com (CC BY 4.0), built on national weather services' models.",
    "National Weather Service" to "Warnings, watches and advisories for US places, from api.weather.gov (public domain).",
    "Copernicus" to "Air quality and pollen from the Copernicus Atmosphere Monitoring Service, and history from ERA5 (Copernicus Climate Change Service), via Open-Meteo.",
    "RainViewer" to "Radar images of the last two hours, from rainviewer.com.",
    "Esri" to "The radar's map: Esri's Light and Dark Gray Canvas, with data from Esri, HERE, Garmin and © OpenStreetMap contributors.",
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
