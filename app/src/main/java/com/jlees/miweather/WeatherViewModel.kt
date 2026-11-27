// Holds the stores and the app-wide UI state (the place showing, which sheet and page is open, which dialog), and
// coordinates between them: keeping the forecast on screen fresh while it's shown (with a back-off when a source fails),
// adding and removing places (with Undo), My Location, place search, backup and reset.
package com.jlees.miweather

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jlees.miweather.data.Backup
import com.jlees.miweather.data.Saver
import com.jlees.miweather.data.Settings
import com.jlees.miweather.data.importedOver
import com.jlees.miweather.data.migrated
import com.jlees.miweather.live.Background
import com.jlees.miweather.location.Locate
import com.jlees.miweather.ui.common.Notices
import com.jlees.miweather.ui.common.Undo
import com.jlees.miweather.weather.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The full-screen sheets over the forecast: Settings (from the right) and the pages (places, radar, details). */
enum class Sheet { NONE, SETTINGS, PAGES }

/** The details a place's numbers open: each with a chart of what's coming and what the number means. */
enum class Metric(val title: String, val icon: String) {
    FEELS("Feels Like", "thermostat"), WIND("Wind", "air"), HUMIDITY("Humidity", "humidity_percentage"), UV("UV Index", "clear_day"),
    PRECIP("Precipitation", "water_drop"), PRESSURE("Pressure", "compress"), VISIBILITY("Visibility", "visibility"),
    SUN("Sunrise & Sunset", "wb_twilight"), MOON("Moon", "dark_mode"),
}

/** A page in the pages sheet; they stack, and Back (or the back arrow) goes down a level. */
sealed interface Page {
    /** Your places (the left edge button). */
    data object Places : Page
    /** Finding a place to add (the +). */
    data object AddPlace : Page
    /** The rain radar (the Pill's left button, a swipe up). */
    data object Radar : Page
    data class Hourly(val place: String) : Page
    data class DayPage(val place: String, val date: String) : Page
    data class Detail(val place: String, val metric: Metric) : Page
    data class AirPage(val place: String) : Page
    data class AlertsPage(val place: String) : Page
    data class AlertPage(val place: String, val id: String) : Page
    data class History(val place: String) : Page
}

/** A dialog mi. Weather asks with: a message, or a question with [confirm] (and [cancel]) as its answers. */
data class Ask(
    val title: String, val message: String, val confirm: String? = null, val destructive: Boolean = false,
    val cancel: String = "Cancel", val onConfirm: () -> Unit = {},
)

class WeatherViewModel(app: Application) : AndroidViewModel(app) {
    private lateinit var data: WeatherData.Loaded
    val places get() = data.places
    val store get() = data.data

    var settings by mutableStateOf(Settings()); private set
    private var settingsSaver: Saver<Settings>? = null
    var ready by mutableStateOf(false); private set

    // ---- what the home page shows
    /** The place on the home page, by id (the first place when it's gone). */
    var placeId by mutableStateOf<String?>(null); private set
    var refreshing by mutableStateOf(false); private set
    /** Bumped so the home page can step to [placeId] (a place opened from the list). */
    var placeJumps by mutableStateOf(0); private set
    /** Finding My Location (its row shows a spinner). */
    var locating by mutableStateOf(false); private set

    // ---- sheets, pages, dialogs, search
    var sheet by mutableStateOf(Sheet.NONE)
    var pages by mutableStateOf<List<Page>>(emptyList()); private set
    /** The pages came up from the bottom (the + and the radar sit there). */
    var pagesUp by mutableStateOf(false); private set
    var settingsSearch by mutableStateOf("")
    /** The place search (the + page's Pill, and holding the home Pill). */
    var query by mutableStateOf("")
    var found by mutableStateOf<List<Place>>(emptyList()); private set
    var searching by mutableStateOf(false); private set
    /** The Places sheet's own filter. */
    var placeFilter by mutableStateOf("")
    /** The home Pill has been held to search (the walkthrough's last step). */
    var searchOpened by mutableStateOf(false)
    var ask by mutableStateOf<Ask?>(null)
    val updater = com.jlees.miweather.update.Updater(this)
    val whatsNew = com.jlees.miweather.update.WhatsNew(this)
    /** Where the home bar's Pill is (window px): the sheets' search Pills grow out of it. */
    var barPill: Rect? = null

    /** The units things show in: each as set, or the phone's region's. */
    val units: Units get() = settings.units()

    /** Whether the app is on screen: forecasts refresh only then (MainActivity's onStart/onStop). */
    var visible = false
        set(v) {
            field = v
            if (v && ready) startRefreshing() else refreshJob?.cancel()
        }

    private var started = false

    fun start() {
        if (started) return
        started = true
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                data = WeatherData.get(getApplication())
                settings = data.settings.migrated()
            }
            placeId = places[settings.lastPlace]?.id ?: places.places.firstOrNull()?.id
            settingsSaver = Saver(300, { settings }) { data.store.write("settings", Settings.serializer(), it) }
            (listOf(settingsSaver!!, places.saver) + store.savers).forEach { it.launchIn(viewModelScope) }
            ready = true
            waiting.forEach { it() }; waiting.clear()
            if (data.store.keptAside) Notices.show("Couldn't read some saved data. It was kept aside", long = true)
            if (visible) startRefreshing()
            whatsNew.checkAtLaunch()
            updater.checkQuietly()
            Background.schedule(getApplication(), settings, places.places)
            withContext(Dispatchers.IO) { File(getApplication<Application>().cacheDir, "updates").deleteRecursively() }
        }
    }

    private val waiting = ArrayList<() -> Unit>()
    /** Runs [f] once the stores are loaded (a notification or shortcut can open the app before they are). */
    fun whenReady(f: () -> Unit) { if (ready) f() else waiting += f }

    fun updateSettings(f: Settings.() -> Settings) {
        val before = settings
        settings = settings.f()
        val s = settings
        if (s.backgroundUpdates != before.backgroundUpdates || s.wifiOnly != before.wifiOnly || s.severeAlerts != before.severeAlerts ||
            s.dailyForecast != before.dailyForecast || s.dailyAt != before.dailyAt) Background.schedule(getApplication(), s, places.places)
        if (s.tempUnit != before.tempUnit) com.jlees.miweather.widgets.Widgets.updateAll(getApplication())
    }

    // ---- the place showing

    val place: Place? get() = places[placeId] ?: places.places.firstOrNull()

    /** The home page settled on another place (a swipe): remembered for next time, and fetched if it's due. */
    fun show(id: String) {
        if (placeId == id) return
        placeId = id
        if (settings.lastPlace != id) updateSettings { copy(lastPlace = id) }
        refreshSoon()
    }

    /** Opens [id] on the home page (from the places list or search), closing the sheet. */
    fun open(id: String) { show(id); placeJumps++; sheet = Sheet.NONE }

    // ---- keeping it fresh

    private var refreshJob: Job? = null
    /**
     * Per place: how many fetches in a row failed, and not to try again before when (ms). State, so a page waiting on a
     * place's first forecast shows "Couldn't reach" the moment it fails.
     */
    private val failed = androidx.compose.runtime.mutableStateMapOf<String, Pair<Int, Long>>()
    private var hereFixedAt = 0L

    /**
     * While the app is on screen: the place showing (and its neighbours, for a swipe) is fetched again when its forecast
     * is 15 minutes old; air quality, alerts and climate on their own clocks. My Location takes a new fix every 15 minutes.
     */
    private fun startRefreshing() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            while (isActive) {
                val ps = places.places
                val i = ps.indexOfFirst { it.id == place?.id }
                if (i >= 0) {
                    if (ps[i].here && System.currentTimeMillis() - hereFixedAt > 15 * 60_000 && Locate.allowed(getApplication())) relocate(quiet = true)
                    listOfNotNull(ps.getOrNull(i), ps.getOrNull(i - 1), ps.getOrNull(i + 1)).forEach { fetch(it, force = false) }
                }
                delay(30_000L)
            }
        }
    }

    private fun refreshSoon() { if (visible && ready) startRefreshing() }

    /** Fetches what's due for [p]; false when the forecast couldn't be had. */
    private suspend fun fetch(p: Place, force: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (!force && (failed[p.id]?.second ?: 0L) > now) return false
        val r = withContext(Dispatchers.IO) { runCatching { fetchForecast(p, store, force) } }
        // removed while it was fetched: nothing is kept for it (every file has an owner)
        if (places[p.id] == null) return r.isSuccess
        r.onSuccess { f -> f?.let { store.forecasts[p.id] = it }; failed.remove(p.id) }
            .onFailure {
                val n = (failed[p.id]?.first ?: 0) + 1
                failed[p.id] = n to now + backoffMs(n)
                // said once per run of failures, when the forecast on screen is this place's
                if (n == 1 && p.id == place?.id && store.forecasts[p.id] != null)
                    Notices.current = Undo("Couldn't reach Open-Meteo", action = "Try Again", ok = false, ms = 6000) { pullRefresh() }
            }
        if (r.isSuccess) {
            val extras = withContext(Dispatchers.IO) { fetchExtras(p, store, force) }
            if (places[p.id] != null) store.put(p.id, extras)
            if (r.getOrNull() != null) com.jlees.miweather.widgets.Widgets.updateAll(getApplication())
        }
        return r.isSuccess
    }

    /** Nothing could be fetched for the place showing and nothing's saved: the page says so, with Try Again. */
    fun offline(p: Place) = store.forecasts[p.id] == null && failed.containsKey(p.id)

    /** Pull to refresh (and Try Again): the place showing, now. */
    fun pullRefresh() = viewModelScope.launch {
        val p = place ?: return@launch
        refreshing = true
        failed.remove(p.id)
        if (p.here && Locate.allowed(getApplication())) relocate(quiet = true)
        fetch(places[p.id] ?: p, force = true)
        refreshing = false
    }

    // ---- places

    /** Adds [p] (from search), fetches it and shows it on the home page; already saved, it's just shown. */
    fun add(p: Place) {
        val added = places.add(p)
        if (added) Notices.show("Added ${p.name}", done = true)
        query = ""; found = emptyList()
        open(p.id)
        viewModelScope.launch { fetch(p, force = true) }
        if (added) placesChanged()
    }

    /** Removes a place, with Undo (what was fetched for it stays until the notice goes, then it's let go). */
    fun remove(p: Place) {
        val at = places.remove(p.id)
        if (at < 0) return
        if (placeId == p.id) placeId = places.places.getOrNull(maxOf(0, at - 1))?.id
        placeJumps++ // the pages shift: the home page goes to the place showing
        Notices.current = Undo("Removed ${p.name}") { places.put(p, at); placeJumps++; placesChanged() }
        placesChanged()
    }

    /** [p] to the top of your places: the one the widget and the Daily Forecast show. */
    fun moveToTop(p: Place) {
        val i = places.places.indexOfFirst { it.id == p.id }
        if (i <= 0) return
        places.move(i, 0)
        placeJumps++ // the pages reorder: the home page stays on the place showing
        Notices.show("Moved ${p.name} to the top")
        placesChanged()
    }

    private fun placesChanged() {
        Background.schedule(getApplication(), settings, places.places)
        com.jlees.miweather.widgets.Widgets.updateAll(getApplication())
        // what was fetched for places that are gone, once the Undo has had its time
        viewModelScope.launch { delay(6_000); store.forget(places.places.map { it.id }.toSet()) }
    }

    /**
     * My Location (permission already granted): a fix, added first if it isn't saved, else moved to where you are.
     * [quiet]: a background refresh, which says nothing when it can't get a fix.
     */
    fun relocate(quiet: Boolean = false) = viewModelScope.launch {
        if (locating) return@launch
        locating = true
        val p = withContext(Dispatchers.IO) { Locate.here(getApplication()) }
        locating = false
        if (p == null) { if (!quiet) Notices.show("Couldn't find your location"); return@launch }
        hereFixedAt = System.currentTimeMillis()
        val had = places[Locate.ID]
        if (had == null) add(p)
        else if (had.lat != p.lat || had.lon != p.lon || had.name != p.name) {
            places.moveHere(p)
            store.forecasts.remove(p.id); store.air.remove(p.id); store.alerts.remove(p.id)
            if (had.lat != p.lat || had.lon != p.lon) store.climate.remove(p.id)
            fetch(p, force = true)
        }
    }

    // ---- search

    private var searchJob: Job? = null
    /** Open-Meteo's places for [q], after a pause in typing. */
    fun search(q: String) {
        query = q
        searchJob?.cancel()
        if (q.trim().length < 2) { found = emptyList(); searching = false; return }
        searching = true
        searchJob = viewModelScope.launch {
            delay(300)
            found = withContext(Dispatchers.IO) { runCatching { OpenMeteo.search(q.trim()) }.getOrDefault(emptyList()) }
            searching = false
        }
    }

    // ---- pages

    /** Opens [p] on top of the pages showing (or opens the sheet with it; [up]: it comes up from the bottom). */
    fun open(p: Page, up: Boolean = false) {
        if (sheet == Sheet.PAGES) pages = pages + p
        else { pages = listOf(p); pagesUp = up }
        sheet = Sheet.PAGES
    }

    /** Down a level; from the first page, the sheet closes (App slides it away). */
    fun back() { if (pages.size > 1) pages = pages.dropLast(1) else sheet = Sheet.NONE }

    /** The sheet has slid away: its pages go. */
    fun sheetClosed() { pages = emptyList(); placeFilter = ""; if (!searchOpenedOnHome) { query = ""; found = emptyList() } }
    /** The home Pill's search holds the query while it's open. */
    var searchOpenedOnHome = false

    // ---- backup

    fun backup() = Backup(settings, places.places)

    /** A backup read back: its places join yours; its settings replace yours. */
    fun restore(b: Backup) {
        val before = places.places.size
        places.addAll(b.places)
        settings = b.settings.importedOver(settings)
        val n = places.places.size - before
        Notices.show(if (n == 1) "Restored 1 place" else "Restored $n places", done = true)
        if (placeId == null) placeId = places.places.firstOrNull()?.id
        placesChanged()
        refreshSoon()
    }

    /** Back to the defaults; the hidden state (the walkthrough seen, this phone's marks) stays. */
    fun resetSettings() {
        val s = settings
        settings = Settings(walkthroughSeen = s.walkthroughSeen, lastPlace = s.lastPlace, lastUpdateCheck = s.lastUpdateCheck, lastSeenVersion = s.lastSeenVersion)
        Background.schedule(getApplication(), settings, places.places)
        Notices.show("Settings reset", done = true)
    }

    /** Wipe All Data: places, saved forecasts and settings are deleted, and the app starts again fresh. */
    fun wipeAll(activity: android.app.Activity) {
        val app = getApplication<Application>()
        Background.cancelAll(app)
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
            activity.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
        Runtime.getRuntime().exit(0)
    }

    /** Leaving the app: whatever changed since it was last on disk. */
    fun saveNow() { if (ready) { listOfNotNull(settingsSaver, places.saver).forEach { it.writeNow() }; store.writeNow() } }
}
