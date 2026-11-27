// The user's settings (saved as settings.json) and the choices they offer. Each choice is an enum saved under a fixed
// text value (@SerialName), so settings load unchanged across versions; an unknown value falls back to the default
// (Store's Json has coerceInputValues).
package com.jlees.miweather.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A choice shown in Settings: its label there. */
interface Choice { val label: String }

@Serializable enum class ThemeMode(override val label: String) : Choice {
    @SerialName("light") LIGHT("Light"), @SerialName("dark") DARK("Dark"), @SerialName("system") SYSTEM("System")
}

/** Look & Feel › List Style: each place and row its own rounded card, or one table of rows. */
@Serializable enum class ListStyle(override val label: String) : Choice { @SerialName("cards") CARDS("Cards"), @SerialName("table") TABLE("Table") }

@Serializable enum class Spacing(override val label: String) : Choice {
    @SerialName("compact") COMPACT("Compact"), @SerialName("normal") NORMAL("Normal"), @SerialName("airy") AIRY("Airy")
}

/** The typeface for mi's own text: Google Sans Flex, its rounded variant, or the phone's own font. */
@Serializable enum class AppFont(override val label: String) : Choice {
    @SerialName("sans_flex") STANDARD("Standard"), @SerialName("rounded") ROUNDED("Rounded"), @SerialName("system") SYSTEM("System")
}

// ---- units (Weather › Units). Each is null for Auto: the phone's region decides (Units.resolve).

@Serializable enum class TempUnit(override val label: String) : Choice { @SerialName("c") C("°C"), @SerialName("f") F("°F") }
@Serializable enum class WindUnit(override val label: String) : Choice {
    @SerialName("kmh") KMH("km/h"), @SerialName("mph") MPH("mph"), @SerialName("ms") MS("m/s"), @SerialName("kn") KN("kn")
}
@Serializable enum class RainUnit(override val label: String) : Choice { @SerialName("mm") MM("mm"), @SerialName("in") IN("in") }
@Serializable enum class PressureUnit(override val label: String) : Choice {
    @SerialName("hpa") HPA("hPa"), @SerialName("inhg") INHG("inHg"), @SerialName("mmhg") MMHG("mmHg")
}
@Serializable enum class DistanceUnit(override val label: String) : Choice { @SerialName("km") KM("km"), @SerialName("mi") MI("mi") }

/** Where long text pans (Look & Feel › Pan Overflowed Text); everywhere else it ends in "…". */
@Serializable enum class PanArea(override val label: String, val icon: String) : Choice {
    @SerialName("settings") SETTINGS("Settings", "settings"),
    @SerialName("menu") MENU("Menu", "more_vert"),
    @SerialName("weather") WEATHER("Forecast", "partly_cloudy_day"),
    @SerialName("places") PLACES("Places", "location_on"),
}

@Serializable
data class Settings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    /** Dark theme on true black (OLED screens): backgrounds black, cards a hair lighter. */
    val pureBlack: Boolean = false,
    /** mi. Weather's Ice by default, its icon's colour. */
    val accentColor: String = com.jlees.miweather.logic.APP_COLOR,
    val hapticFeedback: Boolean = true,
    val cornerRadius: Int = 28, // 0 | 12 | 28
    val uiPadding: Spacing = Spacing.NORMAL,
    val listStyle: ListStyle = ListStyle.TABLE,
    /** Look & Feel › Pan Overflowed Text, and where: Settings and the menu to begin with. */
    val panLongText: Boolean = false,
    val panAreas: Set<PanArea> = setOf(PanArea.SETTINGS, PanArea.MENU),
    val fontScale: Float = 1f,
    val font: AppFont = AppFont.STANDARD,
    val showStatusBar: Boolean = true,
    val rotateScreen: Boolean = true,
    // ---- Weather › Units (null: Auto)
    val tempUnit: TempUnit? = null,
    val windUnit: WindUnit? = null,
    val rainUnit: RainUnit? = null,
    val pressureUnit: PressureUnit? = null,
    val distanceUnit: DistanceUnit? = null,
    // ---- Weather › Alerts (each off until switched on, and asked for permission then)
    /** NWS warnings and watches for your US places, as notifications. */
    val severeAlerts: Boolean = false,
    /** A notification each morning with the day ahead for your first place. */
    val dailyForecast: Boolean = false,
    /** When it comes, in minutes after midnight (7:00). */
    val dailyAt: Int = 7 * 60,
    /** Checking your places about hourly while mi. Weather is closed (for alerts and the widget). */
    val backgroundUpdates: Boolean = true,
    val wifiOnly: Boolean = false,
    // ---- Gestures
    /** Holding the home Pill opens place search. */
    val longPressSearch: Boolean = true,
    /** Pulling down at the top of the forecast refreshes it. */
    val pullToRefresh: Boolean = true,
    /** The walkthrough was shown (or skipped). */
    val walkthroughSeen: Boolean = false,
    /** Not a setting you see: the place the home page last showed. */
    val lastPlace: String? = null,
    /** Not a setting you see: when the automatic update check last found nothing new (ms); see update/Updates. */
    val lastUpdateCheck: Long = 0,
    /** Not a setting you see: the version code whose What's New was last shown (0: none yet). */
    val lastSeenVersion: Int = 0,
    /** Bumped when a default changes for existing installs; see [migrated]. */
    val settingsVersion: Int = SETTINGS_VERSION,
) {
    /** Load-time repair of values no screen could set (a hand-edited or damaged backup). */
    fun sanitized() = copy(
        cornerRadius = cornerRadius.takeIf { it in listOf(0, 12, 28) } ?: 28,
        fontScale = fontScale.coerceIn(0.8f, 1.2f),
        dailyAt = dailyAt.coerceIn(0, 24 * 60 - 1),
    )
}

/**
 * A backup's settings, in place of [current], except what belongs to this phone: the place it was showing, when it last
 * checked for updates and the last What's New it showed.
 */
fun Settings.importedOver(current: Settings) =
    copy(lastPlace = current.lastPlace, lastUpdateCheck = current.lastUpdateCheck, lastSeenVersion = current.lastSeenVersion).sanitized().migrated()

/** Whether long text pans in [area] (Pan Overflowed Text on, and that place picked). */
fun Settings.pans(area: PanArea) = panLongText && area in panAreas

/** The settings' version now; saved settings below it go through [migrated]. */
const val SETTINGS_VERSION = 1

/** Defaults changed for existing installs, one step per version (none yet). */
fun Settings.migrated(): Settings = this
