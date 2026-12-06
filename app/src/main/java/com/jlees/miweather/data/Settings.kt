// The user's settings (saved as settings.json) and the choices they offer. Each choice is an enum saved under a fixed
// text value (@SerialName), so settings load unchanged across versions; an unknown value falls back to the default
// (Store's Json has coerceInputValues).
package com.jlees.miweather.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer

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

// ---- the choices' types: units (Weather › Units; each null for Auto, the phone's region deciding, Units.resolve),
// then the looks and the radar's

/** Look & Feel › Color Style: the home page in the sky's colours (Light and Dark only), or mi.'s own look, as every mi. app. */
@Serializable enum class ColorStyle(override val label: String) : Choice { @SerialName("weather") WEATHER("Weather"), @SerialName("mi") MI("mi.") }
/** Home Page › Current Temperature: small beside its symbol on the left (as at first), or large and centred. */
@Serializable enum class HeroLayout(override val label: String) : Choice { @SerialName("small") SMALL("Small"), @SerialName("large") LARGE("Large") }
/** Home Page › Next 24 Hours: a card for each hour, or one line graph of the temperature with rain bars. */
@Serializable enum class HourStyle(override val label: String) : Choice { @SerialName("cards") CARDS("Cards"), @SerialName("graph") GRAPH("Graph") }
/**
 * Where the radar's rain and snow come from: NOAA's for the lower 48 states (via Iowa State; the default), or
 * RainViewer's, worldwide but with tighter limits. [snowApart]: whether the source tells snow from rain (RainViewer
 * colours them apart; NEXRAD sees only how much is falling): the radar offers Rain and Snow from one that does, and
 * one Precipitation layer from one that doesn't. A new source says what it can tell, and the radar follows.
 */
@Serializable enum class RadarSource(override val label: String, val snowApart: Boolean, val icon: String, val detail: String) : Choice {
    @SerialName("noaa") NOAA("NOAA", snowApart = false, "radar", "The lower 48 states every 5 minutes, with 16 hours of forecast radar. Rain and snow as one"),
    @SerialName("rainviewer") RAINVIEWER("RainViewer", snowApart = true, "public", "Worldwide, the last 2 hours, rain and snow apart. Tighter limits"),
}
/** Where the radar's storm warnings show: every one in the lower 48, or only those near you (My Location). */
@Serializable enum class WarningsWhere(override val label: String) : Choice { @SerialName("us") US("Across the US"), @SerialName("near") NEAR("Near Me") }
/** How the radar's rain and snow look: the source's own pictures, or mi.'s shapes morphing from frame to frame. */
@Serializable enum class RadarStyle(override val label: String) : Choice { @SerialName("original") ORIGINAL("Original"), @SerialName("smooth") SMOOTH("Smooth") }
/** The colours of the radar's layers mi. draws (radar/Palettes.kt): built-in packs, or the app's own colours. */
@Serializable enum class RadarColors(override val label: String) : Choice {
    @SerialName("classic") CLASSIC("Classic"), @SerialName("theme") THEME("Theme"), @SerialName("ocean") OCEAN("Ocean"),
    @SerialName("sunset") SUNSET("Sunset"), @SerialName("aurora") AURORA("Aurora"), @SerialName("heat") HEAT("Heat"),
    @SerialName("vivid") VIVID("Vivid"), @SerialName("colorblind") COLORBLIND("Colorblind Safe"),
}
/** Settings › Forecast › Model: the middle of several weather models, or Open-Meteo's best match for the place alone. */
@Serializable enum class ForecastModel(override val label: String) : Choice { @SerialName("blend") BLEND("Blend"), @SerialName("best") BEST("Best Match") }
@Serializable enum class AppIconStyle(override val label: String) : Choice { @SerialName("dark") DARK("Dark"), @SerialName("light") LIGHT("Light") }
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
    // (names it doesn't know dropped, not the whole file: a newer version's area, in a backup or after going back a
    // version, threw away every setting; coerceInputValues reaches a field, not the items in a set)
    @Serializable(with = PanAreas::class) val panAreas: Set<PanArea> = setOf(PanArea.SETTINGS, PanArea.MENU),
    val fontScale: Float = 1f,
    val font: AppFont = AppFont.STANDARD,
    val colorStyle: ColorStyle = ColorStyle.WEATHER,
    /** Look & Feel › App Icon. */
    val appIcon: AppIconStyle = AppIconStyle.DARK,
    val showStatusBar: Boolean = true,
    // ---- Look & Feel › Weather Effects (the user's asks, 2026-12-06): each its own switch, each on by default
    /** The sky behind the home page drawn alive (clouds, rain or snow, fog, stars), with Color Style › Weather. */
    val livingSky: Boolean = true,
    /**
     * The big temperature dressed for the weather (its type never changes: the user's rule, 2026-12-06): rain running
     * off it, snow on it, ice, mist, a storm's flash, the sun's glint, icicles in hard frost, warmth in great heat (no sweat: the user's call).
     */
    val temperatureEffects: Boolean = true,

    val rotateScreen: Boolean = true,
    // ---- Home Page
    /** Large by default (2026-12-06), so the temperature's weather effects show: the user's choice. */
    val heroLayout: HeroLayout = HeroLayout.LARGE,
    /** The radar's "Rain in about 25 minutes" on the home page (Home Page › Rain Arrival). */
    val rainArrival: Boolean = true,
    val hourStyle: HourStyle = HourStyle.CARDS,
    // ---- Radar
    /** The radar's rain and snow (also picked on the radar itself). */
    val radarStyle: RadarStyle = RadarStyle.SMOOTH,
    /** Where the radar's rain and snow come from (Settings › Radar › Source): NOAA's, the user's choice (2026-12-02). */
    val radarSource: RadarSource = RadarSource.NOAA,
    /** The colours of rain, snow, temperature and wind on the radar. */
    val radarColors: RadarColors = RadarColors.CLASSIC,
    /** The radar keeps what it's shown on the phone (its read tiles and the map's), so it comes back at once (on). */
    val radarCache: Boolean = true,
    /** Smooth drawn on the graphics chip (on; only Android 13 and up can: before it, always the processor). */
    val radarGpu: Boolean = true,
    /** NWS's storm warnings outlined on the radar in the US (Settings › Radar › Warnings, and the radar's key): off, not even fetched. */
    val radarWarnings: Boolean = true,
    /** Which warnings show on the radar: across the lower 48, or only near you (the user's ask, 2026-12-06). */
    val radarWarningsWhere: WarningsWhere = WarningsWhere.US,
    /** The kinds of warning (NWS's event names) switched off on the radar: every kind shows until it's switched off. */
    val radarWarningsHidden: Set<String> = emptySet(),
    // ---- Usage
    /** Rings showing how much of each outside service's limit is in use, under the forecast and on the radar (Settings › Usage). */
    val usageRings: Boolean = true,
    // ---- Developer
    /** Debug installs only (Settings › Developer): the weather services asked for real (off: saved samples, Samples.kt). */
    val liveData: Boolean = false,
    // ---- Home Page › Panels
    /** The cards under the 16 days, in the order you dragged them into (empty: as they come). */
    val cardOrder: List<String> = emptyList(),
    /** The cards under the 16 days switched off (Settings › Home Page › Panels): every one shows until it's switched off. */
    val hiddenCards: Set<String> = emptySet(),
    // ---- Weather › Forecast
    val forecastModel: ForecastModel = ForecastModel.BLEND,
    /** A short summary of the day at the top of the forecast, written on the phone by Gemini Nano (off until switched on). */
    val weatherSummary: Boolean = false,
    // ---- Weather › Units (null: Auto)
    val tempUnit: TempUnit? = null,
    val windUnit: WindUnit? = null,
    val rainUnit: RainUnit? = null,
    val pressureUnit: PressureUnit? = null,
    val distanceUnit: DistanceUnit? = null,
    // ---- Weather › Notifications (each off until switched on, and asked for permission then)
    /** NWS warnings and watches where you are (My Location, in the US), as notifications. */
    val severeAlerts: Boolean = false,
    /** A notification each morning with the day ahead where you are (My Location). */
    val dailyForecast: Boolean = false,
    /** When it comes, in minutes after midnight (7:00). */
    val dailyAt: Int = 7 * 60,
    /** A quiet notification that stays, with My Location's weather now (kept up to date by the background check). */
    val currentConditions: Boolean = false,
    /** A notification when My Location's forecast has rain (or snow) starting within about an hour and a half. */
    val rainSoon: Boolean = false,
    /** A morning notification when My Location's air is unhealthy today (at most once a day). */
    val airNotice: Boolean = false,
    /** A morning notification when My Location's UV is very high today (at most once a day). */
    val uvNotice: Boolean = false,
    /** A morning notification when pollen is high at My Location today (at most once a day). */
    val pollenNotice: Boolean = false,
    /** Keeping the widgets up to date while mi. Weather is closed (the notifications have their own switches). */
    val backgroundUpdates: Boolean = true,
    val wifiOnly: Boolean = false,
    /** My Location kept current while mi. Weather is closed (asks for "Allow all the time" when switched on). */
    val backgroundLocation: Boolean = false,
    /** Not a setting you see: Update My Location was turned on by switching on a notification, so it goes with the last. */
    val locationForNotices: Boolean = false,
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

/** Whether any notification is on (every one is about My Location). */
val Settings.anyNotice get() = severeAlerts || dailyForecast || currentConditions || rainSoon || airNotice || uvNotice || pollenNotice

/**
 * After a notification is switched off: Update My Location goes too when a notification turned it on and none is left,
 * so location all the time isn't kept for nothing (still on when it was on before, or turned on by itself).
 */
fun Settings.afterNoticeOff(): Settings = if (locationForNotices && !anyNotice) copy(backgroundLocation = false, locationForNotices = false) else this

/**
 * Settings from a backup made on another phone, kept only as far as this one allows: the notifications off without
 * permission to send them ([notify]), Update My Location off without location all the time ([locationAlways]), so
 * nothing shows as on that can't work. Each is switched on again in Settings, which asks.
 */
fun Settings.allowedHere(notify: Boolean, locationAlways: Boolean): Settings {
    var s = this
    if (!notify) s = s.copy(severeAlerts = false, dailyForecast = false, currentConditions = false, rainSoon = false, airNotice = false, uvNotice = false, pollenNotice = false)
    if (!locationAlways) s = s.copy(backgroundLocation = false, locationForNotices = false)
    return s
}

/** Whether long text pans in [area] (Pan Overflowed Text on, and that place picked). */
fun Settings.pans(area: PanArea) = panLongText && area in panAreas

/** The settings' version now; saved settings below it go through [migrated]. */
const val SETTINGS_VERSION = 3

/** Defaults changed for existing installs, one step per version. */
fun Settings.migrated(): Settings {
    var s = this
    // 2 (2026-12-02): the radar's source NOAA by default (the user's choice); those on the old default, RainViewer,
    // move to it (it can't be told from a pick, and nothing's been released on version 1)
    if (s.settingsVersion < 2) s = s.copy(radarSource = RadarSource.NOAA, settingsVersion = 2)
    // 3 (2026-12-06): the current temperature large by default, so its weather effects show (the user's choice); those on
    // the old default, Small, move to it (nothing's been released on version 2 either)
    if (s.settingsVersion < 3) s = s.copy(heroLayout = HeroLayout.LARGE, settingsVersion = 3)
    return s
}

/** [Settings.panAreas] read leniently: each area by its @SerialName, the ones this version doesn't know left out. */
object PanAreas : kotlinx.serialization.KSerializer<Set<PanArea>> {
    private val names = kotlinx.serialization.builtins.SetSerializer(String.serializer())
    private val byName = PanArea.entries.associateBy { PanArea.serializer().descriptor.getElementName(it.ordinal) }
    override val descriptor = names.descriptor
    override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: Set<PanArea>) =
        names.serialize(encoder, value.map { PanArea.serializer().descriptor.getElementName(it.ordinal) }.toSet())
    override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): Set<PanArea> = names.deserialize(decoder).mapNotNull { byName[it] }.toSet()
}
