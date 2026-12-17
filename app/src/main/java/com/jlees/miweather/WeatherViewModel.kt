// Holds the stores and the app-wide UI state (the place showing, which sheet and page is open, which dialog), and
// coordinates between them: keeping the forecast on screen fresh while it's shown (with a back-off when a source fails),
// adding and removing places (with Undo), My Location, place search, backup and reset.
package com.jlees.miweather

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str
import com.jlees.miweather.ui.common.plural

import android.app.Application
import kotlinx.coroutines.ensureActive
import com.jlees.miweather.radar.search
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jlees.miweather.data.Backup
import com.jlees.miweather.data.Saver
import com.jlees.miweather.data.Settings
import com.jlees.miweather.data.allowedHere
import com.jlees.miweather.data.anyNotice
import com.jlees.miweather.data.ForecastModel
import com.jlees.miweather.data.importedOver
import com.jlees.miweather.data.migrated
import com.jlees.miweather.data.newPlaces
import com.jlees.miweather.live.Background
import com.jlees.miweather.location.Locate
import com.jlees.miweather.ui.common.Notices
import com.jlees.miweather.ui.common.Undo
import com.jlees.miweather.weather.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The full-screen sheets over the forecast: Settings (from the right) and the pages (places, radar, details). */
enum class Sheet { NONE, SETTINGS, PAGES }

/** The details a place's numbers open: each with a chart of what's coming and what the number means. */
enum class Metric(@androidx.annotation.StringRes private val titleId: Int, val icon: String) {
    FEELS(R.string.feels_like, "thermostat"), WIND(R.string.wind, "air"), HUMIDITY(R.string.humidity, "humidity_percentage"), UV(R.string.uv_index, "clear_day"),
    PRECIP(R.string.precipitation, "water_drop"), PRESSURE(R.string.pressure, "compress"), VISIBILITY(R.string.visibility, "visibility"),
    SUN(R.string.sunrise_sunset, "wb_twilight"), MOON(R.string.moon, "dark_mode"), BEST(R.string.best_time, "schedule");
    // (looked up when shown, so it's in the app's language as it is then)
    val title: String get() = str(titleId)
}

/** A page in the pages sheet; they stack, and Back (or the back arrow) goes down a level. */
sealed interface Page {
    /** Your places (the left edge button). */
    data object Places : Page
    /** Finding a place to add (the +). */
    data object AddPlace : Page
    /** The rain radar (the Pill's left button, a swipe up). */
    data object Radar : Page
    /** [at]: the hour tapped (unix seconds): the list opens at it. */
    data class Hourly(val place: String, val at: Long? = null) : Page
    data class DayPage(val place: String, val date: String) : Page
    data class Detail(val place: String, val metric: Metric) : Page
    /** [pollen]: opened at the pollen (the Pollen card). */
    data class AirPage(val place: String, val pollen: Boolean = false) : Page
    data class AlertsPage(val place: String) : Page
    data class AlertPage(val place: String, val id: String) : Page
}

/**
 * A dialog mi. Weather asks with: a message, or a question with [confirm] (and [cancel]) as its answers; [below], rows
 * under the message (given the dialog's close), such as choices to pick from.
 */
data class Ask(
    val title: String, val message: String, val confirm: String? = null, val destructive: Boolean = false,
    val cancel: String = str(R.string.cancel), val below: (@androidx.compose.runtime.Composable (close: () -> Unit) -> Unit)? = null,
    /** Cancel, the scrim or Back: a question waiting on the answer hears "no" (a permission ask's switch stays as it was). */
    val onCancel: () -> Unit = {},
    val onConfirm: () -> Unit = {},
)

/**
 * Asks whose answer acts through this screen (a permission prompt's launcher, the Activity itself): each goes with the
 * screen. The ask lives in the ViewModel and outlives a screen made again (a font size or language changed); answered
 * then, it launched a launcher the old screen had taken with it, and the app crashed (found 2026-12-05), and it kept the
 * old screen in memory meanwhile. Gone, the person taps again on the new one.
 */
@androidx.compose.runtime.Composable
fun rememberScreenAsk(vm: WeatherViewModel): (Ask) -> Unit {
    val mine = androidx.compose.runtime.remember { arrayOfNulls<Ask>(1) }
    androidx.compose.runtime.DisposableEffect(vm) { onDispose { if (mine[0] != null && vm.ask === mine[0]) vm.ask = null; mine[0] = null } }
    return androidx.compose.runtime.remember(vm) { { a -> mine[0] = a; vm.ask = a } }
}

/** How old My Location's fix must be for the app coming up to take a new one (only then: never on a timer). */
private const val HERE_EVERY_MS = 15 * 60_000L

class WeatherViewModel(app: Application) : AndroidViewModel(app) {
    private lateinit var data: WeatherData.Loaded
    val places get() = data.places
    val store get() = data.data

    private var settingsNow by mutableStateOf(Settings())
    /** The settings, each change handed to [WeatherData] at once (the widget and notifications go by them before they're saved). */
    var settings: Settings get() = settingsNow; private set(v) { settingsNow = v; WeatherData.live = v; com.jlees.miweather.radar.applyRadarSettings(v) }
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
    /** The last search couldn't reach Open-Meteo: what's found is the map's own cities (said, with Try Again). */
    var searchFailed by mutableStateOf(false); private set
    var ask by mutableStateOf<Ask?>(null)
    /** How open the place showing's header is (1 scrolled to the top … 0 folded): the living sky fades with it, moving on as it does. */
    var headerShown by androidx.compose.runtime.mutableFloatStateOf(1f)
    /** The home Pill's ⋮ panel is open (the page behind it is hidden from TalkBack meanwhile). */
    var homeMenu by mutableStateOf(false)
    val updater = com.jlees.miweather.update.Updater(this)
    val whatsNew = com.jlees.miweather.update.WhatsNew(this)
    /** Where the home bar's Pill is (window px): the sheets' search Pills grow out of it. */
    var barPill: Rect? = null

    /** The units things show in: each as set, or the phone's region's. */
    val units: Units get() = settings.units()

    /** Whether the app is on screen (MainActivity's onStart/onStop): each time it comes up, what's due is freshened. */
    var visible = false
        set(v) {
            val was = field
            field = v
            if (v && !was && ready) opened()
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
            settingsSaver!!.loaded() // (as the stores' are, at their load: what's on disk now)
            (listOf(settingsSaver!!, places.saver) + store.savers).forEach { it.launchIn(viewModelScope) }
            ready = true
            waiting.forEach { it() }; waiting.clear()
            if (data.store.keptAside) { Notices.show(str(R.string.couldn_t_read_some_saved_data), long = true); data.store.keptAside = false } // (said once a process)
            if (visible) opened()
            whatsNew.checkAtLaunch()
            updater.checkQuietly()
            // (the language in use brought up to date when its pack changed on GitHub: put to use where it is, and said)
            launch { withContext(Dispatchers.IO) { com.jlees.miweather.data.Languages.refresh(getApplication()) }?.let { lang ->
                Notices.show(str(R.string.x_was_updated, lang.name), done = true)
                com.jlees.miweather.widgets.Widgets.updateAll(getApplication()); com.jlees.miweather.live.Notify.refreshCurrent(getApplication())
            } }
            Background.schedule(getApplication(), settings, places.places)
            // (widgets never update on a timer: brought up to date with what's saved each time the app starts)
            com.jlees.miweather.widgets.Widgets.updateAll(getApplication())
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
            s.dailyForecast != before.dailyForecast || s.dailyAt != before.dailyAt || s.backgroundLocation != before.backgroundLocation ||
            s.currentConditions != before.currentConditions || s.rainSoon != before.rainSoon || s.airNotice != before.airNotice ||
            s.uvNotice != before.uvNotice || s.pollenNotice != before.pollenNotice) Background.schedule(getApplication(), s, places.places)
        // Current Conditions switched, or shown in other units: posted, taken away or brought up to date at once
        if (s.currentConditions != before.currentConditions || (s.currentConditions && s.units() != before.units())) com.jlees.miweather.live.Notify.refreshCurrent(getApplication())
        if (s.tempUnit != before.tempUnit) com.jlees.miweather.widgets.Widgets.updateAll(getApplication())
        // another radar source (here, Reset or a restore): what's kept from the other source goes, never shown with this one
        if (s.radarSource != before.radarSource) com.jlees.miweather.radar.smooth.Blobs.forget()
        // (switched to RainViewer: its frame list, fresh, before the arrival below asks for it)
        if (s.radarSource != before.radarSource && s.radarSource == com.jlees.miweather.data.RadarSource.RAINVIEWER)
            viewModelScope.launch { refreshRainViewerList(); place?.let { checkArrival(it) } }
        // Rain Arrival switched, or another source: what was read goes, and the place showing is asked afresh
        if (s.rainArrival != before.rainArrival || s.radarSource != before.radarSource) {
            arrivalJobs.values.forEach { it.cancel() }; arrivalJobs.clear(); arrivals.clear(); arrivalAsked.clear(); place?.let { checkArrival(it) }
        }
        // a notice switched on: a check soon, not at the first periodic run 20 to 40 minutes on
        val notices = listOf(Settings::severeAlerts, Settings::rainSoon, Settings::currentConditions, Settings::airNotice, Settings::uvNotice, Settings::pollenNotice)
        if (notices.any { it(s) && !it(before) }) Background.checkSoon(getApplication(), manual = false, wifiOnly = s.wifiOnly)
        // debug installs: samples or the real services; what the other way fetched goes, so this way's shows
        if (s.liveData != before.liveData) {
            com.jlees.miweather.weather.Samples.on = com.jlees.miweather.BuildConfig.DEBUG && !s.liveData
            store.forecasts.clear(); store.air.clear(); store.alerts.clear(); store.others.clear()
            refreshSoon()
        }
        // the other kind of forecast: the place showing is fetched again now (the rest when they're next shown)
        if (s.forecastModel != before.forecastModel) refreshSoon()
    }

    // ---- the place showing

    val place: Place? get() = places[placeId] ?: places.places.firstOrNull()

    /** The home page settled on another place (a swipe): remembered for next time, and freshened if it's due. */
    fun show(id: String) {
        if (placeId == id) return
        placeId = id
        if (settings.lastPlace != id) updateSettings { copy(lastPlace = id) }
        place?.let { freshen(it) }
    }

    /** Opens [id] on the home page (from the places list or search), closing the sheet. */
    fun open(id: String) { show(id); placeJumps++; sheet = Sheet.NONE }

    // ---- keeping it fresh

    /**
     * Per place: how many fetches in a row failed, and not to try again before when (ms). State, so a page waiting on a
     * place's first forecast shows "Couldn't reach" the moment it fails.
     */
    private val failed = androidx.compose.runtime.mutableStateMapOf<String, Pair<Int, Long>>()
    /** "Updated 5 min ago" for My Location's fix, or null before it has one. */
    fun hereUpdated(): String? = places[Locate.ID]?.fixedAt?.takeIf { it > 0 }?.let { updatedAgo(it, System.currentTimeMillis()) }

    /** The places freshened since the app last came up: each at most once an opening. */
    private val freshened = HashSet<String>()

    /**
     * The app came up (opened, or back from another app): nothing refreshes on a timer while it's open, only now. My
     * Location takes a new fix if its last is 15 minutes old; the place showing is fetched if its forecast is (Open-Meteo's
     * free limit is per network: this keeps several places and frequent use well inside it); the radar's frame list
     * (RainViewer's, the same for everyone) if it's 10 minutes old, so the radar starts on its pictures at once.
     */
    private fun opened() {
        freshened.clear()
        val here = places[Locate.ID]
        val fix = if (here != null && System.currentTimeMillis() - here.fixedAt > HERE_EVERY_MS && Locate.allowed(getApplication())) relocate(quiet = true) else null
        // (My Location showing: its fix first, so the forecast isn't asked for where it was, then thrown away: a moved
        // fix fetches the new spot itself)
        val p = place
        if (p != null && p.here && fix != null) viewModelScope.launch { fix.join(); places[p.id]?.let { freshen(it) } } else p?.let { freshen(it) }
        viewModelScope.launch {
            // (NOAA as the radar's source: only its newest radar and forecast run's times, for a US place, so the radar's
            // timeline is whole the moment it opens; two small files, the same for everyone. RainViewer's list only when
            // it's the source)
            if (settings.radarSource == com.jlees.miweather.data.RadarSource.NOAA) {
                place?.let { p -> if (com.jlees.miweather.radar.inUs(p.lon, p.lat)) com.jlees.miweather.radar.UsRadar.times() }
            } else refreshRainViewerList()
            // (the radar's frames to hand: when rain the radar sees reaches the place showing)
            place?.let { checkArrival(it) }
        }
    }

    /**
     * RainViewer's frame list, when it's missing or 10 minutes old (its rule): as the app opens with RainViewer the source,
     * and when the source is switched to it (the card's Use RainViewer, Settings), or the card sat on "Loading radar…"
     * until the app was opened again. A failure says so on the card (RainViewerReach).
     */
    private suspend fun refreshRainViewerList() {
        if (store.radar.let { it != null && System.currentTimeMillis() - it.fetchedAt <= RADAR_EVERY_MS }) return
        withContext(Dispatchers.IO) { runCatching { RainViewer.frames() } }
            .onSuccess { store.radar = it; com.jlees.miweather.radar.RainViewerReach.failed = false }
            .onFailure { com.jlees.miweather.radar.RainViewerReach.failed = true }
    }

    /** The radar's rain arrival by place (Home Page › Rain Arrival), as last worked out. */
    val arrivals = androidx.compose.runtime.mutableStateMapOf<String, com.jlees.miweather.radar.RainArrival>()
    /** When each place's arrival was last asked, and with which forecast and frame list (asked again when either's new). */
    private val arrivalAsked = HashMap<String, Triple<Long, Long, Long?>>()
    /** Each place's read under way: a newer ask takes its place (two at once read the same tiles twice, the older landing last). */
    private val arrivalJobs = HashMap<String, kotlinx.coroutines.Job>()

    /**
     * When rain the radar sees reaches [p] (radar/Arrival.kt): only when its forecast already expects rain or snow within
     * three hours (radarWorthAsking), at most every 10 minutes a place; read as the home page's Radar card reads it.
     */
    private fun checkArrival(p: Place) {
        // (off: nothing kept, so switching it on again never shows an old reading)
        if (!settings.rainArrival) { arrivalJobs.values.forEach { it.cancel() }; arrivalJobs.clear(); arrivals.clear(); arrivalAsked.clear(); return }
        val f = store.forecasts[p.id] ?: return
        val now = System.currentTimeMillis()
        if (!radarWorthAsking(f, now / 1000)) { arrivals.remove(p.id); return }
        // (at most every 10 minutes, unless what it's read from is new: on opening it ran before RainViewer's frame list
        // came, then wasn't asked again for 10 minutes)
        val asked = arrivalAsked[p.id]
        if (asked != null && now - asked.first < 10 * 60_000L && asked.second == f.fetchedAt && asked.third == store.radar?.fetchedAt) return
        arrivalAsked[p.id] = Triple(now, f.fetchedAt, store.radar?.fetchedAt)
        arrivalJobs.remove(p.id)?.cancel()
        arrivalJobs[p.id] = viewModelScope.launch {
            val a = runCatching { com.jlees.miweather.radar.radarArrival(getApplication(), p, f, settings, store.radar) }.getOrNull()
            // (cancelled for a newer ask, or the setting or source changed: not written; moved meanwhile, My Location's new
            // fix: it was for somewhere else)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (!stillFor(p, places[p.id])) return@launch
            if (a != null) arrivals[p.id] = a else arrivals.remove(p.id)
        }
    }

    /**
     * [p] fetched if it's due (its forecast 15 minutes old), once since the app came up; a place with nothing yet, each
     * time it's shown, until it has something.
     */
    private fun freshen(p: Place) {
        checkArrival(p)
        if (!freshened.add(p.id) && store.forecasts[p.id] != null) return
        viewModelScope.launch { fetch(p, force = false) }
    }

    private companion object { const val RADAR_EVERY_MS = 10 * 60_000L }
    /** Places removed lately, and their Undo: their data kept while it's showing and can still bring them back. */
    private val removed = HashMap<String, Undo>()

    /** The place showing fetched now if it's due (a setting changed, places restored). */
    private fun refreshSoon() { if (ready) place?.let { p -> viewModelScope.launch { fetch(p, force = false) } } }

    /** The places being fetched now: one fetch a place at a time, never two of the same at once. */
    private val fetching = HashSet<String>()
    /** The places whose fetch is asking the sources now (the header's spinner beside "Updated …"). */
    var loading by mutableStateOf(emptySet<String>()); private set

    /** Places asked for again while they were being fetched (My Location moving meanwhile): fetched once more after. */
    private val again = HashSet<String>()

    /**
     * Fetches what's due for [p]; false when the forecast couldn't be had (or it's being fetched already: then it's
     * fetched again once this one's done, as the place is then, so a new fix for My Location is never lost behind a
     * fetch for where it was).
     */
    private suspend fun fetch(p: Place, force: Boolean, pulled: Boolean = false): Boolean {
        if (!fetching.add(p.id)) { again += p.id; return false }
        // (only when something's due: a fetch with nothing to ask for is over in a moment, and the spinner flashed)
        val now = System.currentTimeMillis()
        val asks = (force || (failed[p.id]?.second ?: 0L) <= now) && duePlace(p, store, force, now, settings.forecastModel == ForecastModel.BLEND).isNotEmpty()
        if (asks) loading = loading + p.id
        try { return fetchNow(p, force, pulled) } finally {
            fetching.remove(p.id); loading = loading - p.id
            if (again.remove(p.id)) places[p.id]?.let { viewModelScope.launch { fetch(it, force = false) } }
        }
    }

    /** [pulled]: asked for by hand (pull to refresh, Try Again), so a failure is always said. */
    private suspend fun fetchNow(p: Place, force: Boolean, pulled: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (!force && (failed[p.id]?.second ?: 0L) > now) return false
        val r = withContext(Dispatchers.IO) { runCatching { fetchForecast(p, store, force, settings.forecastModel == ForecastModel.BLEND) } }
        // removed while it was fetched: nothing is kept for it (every file has an owner); moved meanwhile (My Location's
        // new fix), it's for somewhere else: let go (the fetch for where it is now follows)
        if (!stillFor(p, places[p.id])) return r.isSuccess
        r.onSuccess { f -> f?.let { store.keep(p.id, it) }; failed.remove(p.id) }
            .onFailure {
                store.keptFrom(p.id, it)
                val n = (failed[p.id]?.first ?: 0) + 1
                failed[p.id] = n to now + backoffMs(n)
                // said once per run of failures, when the forecast on screen is this place's; asked for by hand, every
                // time (a second pull that failed said nothing)
                if ((n == 1 || pulled) && p.id == place?.id && store.forecasts[p.id] != null)
                    Notices.current = Undo(com.jlees.miweather.weather.Http.failure("api.open-meteo.com", str(R.string.open_meteo)), action = str(R.string.try_again), ok = false, ms = 6000) { pullRefresh() }
            }
        // (the alerts whatever became of the forecast: the NWS doesn't depend on Open-Meteo)
        val extras = withContext(Dispatchers.IO) { fetchExtras(p, store, force, airToo = r.isSuccess) }
        // (the new spot's forecast is in: what's shown is for here now, and what's still the old spot's goes)
        if (stillFor(p, places[p.id])) store.settled(p.id, r.getOrNull() != null, extras)
        if (r.isSuccess) {
            if (p.id == place?.id) checkArrival(p) // (a new forecast: whether the radar's worth asking, and with what)
            if (r.getOrNull() != null) { com.jlees.miweather.widgets.Widgets.updateAll(getApplication()); com.jlees.miweather.live.Notify.refreshCurrent(getApplication()) }
        }
        return r.isSuccess
    }

    /** Nothing could be fetched for the place showing and nothing's saved: the page says so, with Try Again. */
    fun offline(p: Place) = store.forecasts[p.id] == null && failed.containsKey(p.id)

    /**
     * Pull to refresh and Try Again: the place showing, now, unless its forecast is under 15 minutes old
     * (Open-Meteo's free limit is per network): then a notice says when it can be, and nothing's fetched. My Location
     * takes a new fix either way (moved, it's a new place, fetched as one).
     */
    fun pullRefresh() = viewModelScope.launch {
        val p = place ?: return@launch
        val f = store.forecasts[p.id]
        val wait = refreshWaitMs(f?.fetchedAt, System.currentTimeMillis())
        // (moved, the forecast showing is the old spot's: its 15 minutes don't hold the new one back)
        if (wait > 0 && f != null && p.id !in store.movedAway) {
            val mins = ((wait + 59_999) / 60_000).toInt()
            Notices.show(str(R.string.x_refresh_again_in_x_min, updatedAgo(f.fetchedAt, System.currentTimeMillis()), mins))
            return@launch
        }
        // (a new fix only once a refresh is going ahead: before, a fix that moved fetched anyway while the notice said to wait)
        refreshing = true
        // (the fix first: a move fetches the new spot itself, so the spinner covers it, and nothing's asked for where it was)
        if (p.here && Locate.allowed(getApplication())) relocate(quiet = true).join()
        failed.remove(p.id)
        if (stillFor(p, places[p.id])) fetch(p, force = true, pulled = true)
        refreshing = false
    }

    /**
     * Refresh All (⋮): every place, one after another (gentle on Open-Meteo's per-network limit: about as many calls as
     * opening each), except those refreshed under 15 minutes ago, as pull to refresh; then a notice of how it went.
     */
    fun refreshAll() = viewModelScope.launch {
        if (refreshing) return@launch
        val now = System.currentTimeMillis()
        val due = places.places.filter { it.id in store.movedAway || refreshWaitMs(store.forecasts[it.id]?.fetchedAt, now) == 0L }
        if (due.isEmpty()) {
            val wait = soonestRefreshMs(places.places.map { store.forecasts[it.id]?.fetchedAt }, now)
            Notices.show(if (wait == null) str(R.string.no_places_to_refresh_yet) else str(R.string.every_place_is_up_to_date, (wait + 59_999) / 60_000))
            return@launch
        }
        // (a new fix only once it's refreshing at all: moved, My Location is fetched at once, which a refusal mustn't do)
        refreshing = true
        // (the fix first: moved, My Location's fetched for the new spot by it, not again here for the old one)
        if (places[Locate.ID] != null && Locate.allowed(getApplication())) relocate(quiet = true).join()
        var ok = 0
        for (p in due) {
            val q = places[p.id] ?: continue
            if (!stillFor(p, q)) { if (q.id !in store.movedAway) ok++; continue }
            failed.remove(p.id); if (fetch(q, force = true)) ok++
        }
        refreshing = false
        val fresh = places.places.size - due.size
        fun n(k: Int) = plural(R.plurals.places, k)
        Notices.show(when {
            ok < due.size -> str(R.string.refreshed_x_of_x_try_again, ok, n(due.size))
            fresh > 0 -> str(R.string.refreshed_x_the_rest_are_up, n(ok))
            else -> str(R.string.refreshed_x, n(ok))
        }, done = ok == due.size)
    }

    // ---- places

    /**
     * Adds [p] (from search), fetches it and shows it on the home page; already saved, it's just shown. Saved at once
     * (the user's call, 2026-12-09), its notice with Undo, which takes it away again and goes back to the place before.
     */
    fun add(p: Place) {
        val before = placeId
        val added = places.add(p)
        if (added) Notices.current = Undo(str(R.string.added_x, p.name), ok = true) {
            if (places.remove(p.id) >= 0) { if (placeId == p.id) placeId = before?.takeIf { places[it] != null } ?: places.places.firstOrNull()?.id; placeJumps++; placesChanged() }
        }
        query = ""; found = emptyList()
        open(p.id)
        viewModelScope.launch { fetch(p, force = true) }
        if (added) placesChanged()
    }

    /** The places removed under the Undo showing, each with where it was then: a second removal joins them. */
    private val undoable = ArrayList<Pair<Place, Int>>()

    /**
     * Removes a place, with Undo (what was fetched for it stays until the notice goes, then it's let go). Removed while
     * another's Undo is up, the two go under one ("Removed 2 places · Undo"), bringing all back: a second Undo took the
     * first's place, and that place was gone for good.
     */
    fun remove(p: Place) {
        val at = places.remove(p.id)
        if (at < 0) return
        if (placeId == p.id) placeId = places.places.getOrNull(maxOf(0, at - 1))?.id
        placeJumps++ // the pages shift: the home page goes to the place showing
        if (removed.values.none { it === Notices.current }) undoable.clear()
        undoable += p to at
        val gone = undoable.toList()
        // (in place of whatever's up, never waiting behind it: while it waited, the place's data was let go)
        Notices.swap(Undo(if (gone.size == 1) str(R.string.removed_x, p.name) else plural(R.plurals.removed_places, gone.size)) {
            // (the last removed back first: each at the place it had when it went, as the list was then)
            gone.asReversed().forEach { (q, i) -> places.put(q, i) }; undoable.clear(); placeJumps++; placesChanged()
        }.also { removed[p.id] = it })
        placesChanged()
    }

    /** A place in Your Places moved from row [from] to [to] (counted among the saved ones, under My Location). */
    fun moveSaved(from: Int, to: Int) {
        val top = if (places.places.firstOrNull()?.here == true) 1 else 0
        places.move(from + top, to + top)
    }

    /** Your places' order settled (a drag let go, or TalkBack's Move up / Move down): the widgets and checks follow. */
    fun placesMoved() { placeJumps++; placesChanged() } // (the pages reorder: the home page stays on the place showing)

    /** [p] to the top of your places: the one the widgets show (under My Location, pinned above everything). */
    fun moveToTop(p: Place) {
        val i = places.places.indexOfFirst { it.id == p.id }
        // the top under My Location, which stays pinned above everything
        val top = if (places.places.firstOrNull()?.here == true) 1 else 0
        if (i <= top) return
        places.move(i, top)
        placeJumps++ // the pages reorder: the home page stays on the place showing
        Notices.show(str(R.string.moved_x_to_the_top, p.name))
        placesChanged()
    }

    private fun placesChanged() {
        Background.schedule(getApplication(), settings, places.places)
        com.jlees.miweather.widgets.Widgets.updateAll(getApplication()); com.jlees.miweather.live.Notify.refreshCurrent(getApplication())
        // what was fetched for places that are gone, once their Undo has gone (it stays as long as Accessibility › Time to
        // take action asks: a fixed 6 seconds let the data go while Undo could still bring the place back, empty)
        viewModelScope.launch {
            androidx.compose.runtime.snapshotFlow { Notices.current }.first { cur -> removed.values.none { it === cur } }
            removed.clear()
            store.forget(places.places.map { it.id }.toSet())
        }
    }

    /**
     * My Location (permission already granted): a fix, added first if it isn't saved, else moved to where you are.
     * [quiet]: a background refresh, which says nothing when it can't get a fix.
     */
    private var relocating: kotlinx.coroutines.Job? = null
    // (asked again while one is running: that one, so joining it waits for the fix, not an empty job)
    // (a quiet one's taken only by quiet askers: tapped My Location says when it can't find you, and adds it)
    fun relocate(quiet: Boolean = false): kotlinx.coroutines.Job = relocating?.takeIf { it.isActive && quiet } ?: viewModelScope.launch {
        locating = true
        val p = withContext(Dispatchers.IO) { Locate.here(getApplication(), places[Locate.ID]) }
        locating = false
        if (p == null) { if (!quiet) Notices.show(if (Locate.on(getApplication())) str(R.string.couldn_t_find_your_location) else str(R.string.turn_on_location_to_find_where)); return@launch }
        val had = places[Locate.ID]
        // (a quiet refresh never brings back a My Location removed meanwhile)
        if (had == null) { if (!quiet) add(p); return@launch }
        // a fix within a grid step or so of the last isn't a move (coarse fixes wobble): only its time and naming change.
        // Moved, the forecast saved for where you were stays on screen until the one for here replaces it (it was thrown
        // away first, and the page went blank while the new one was fetched: the user's report, 2026-12-06); only the
        // radar's arrival, which is about one spot, goes
        val moved = movedFar(had, p)
        val here = if (moved) p else wobbled(had, p)
        places.moveHere(here)
        if (moved) { store.moved(p.id, here.usAlerts); arrivals.remove(p.id); arrivalAsked.remove(p.id) }
        // (into the US or out of it: Severe Weather's check starts or stops)
        if (here.countryCode != had.countryCode) Background.schedule(getApplication(), settings, places.places)
        // (asked for, it's brought up to date even when it hasn't moved, within its 15 minutes)
        // (and when it's just been named into another country: its alerts, the NWS's, are due now)
        if (moved) fetch(here, force = true) else if (!quiet || here.countryCode != had.countryCode) fetch(here, force = false)
    }.also { relocating = it }

    // ---- Settings › Forecast › Summary: Gemini Nano, on the phone

    private val nanoLazy = lazy { com.jlees.miweather.summary.WeatherNano(getApplication()) }
    private val nano by nanoLazy
    /** Whether this phone has Gemini Nano (null until asked). */
    var nanoStatus by mutableStateOf<com.jlees.miweather.summary.NanoStatus?>(null); private set
    /** Its setup's progress while Android fetches it ("120 MB downloaded"). */
    var nanoProgress by mutableStateOf<String?>(null); private set
    /** The summaries written, by place and forecast (a new forecast, a new summary). Memory only. */
    val summaries = androidx.compose.runtime.mutableStateMapOf<String, String>()
    private val writing = HashSet<String>()

    fun checkNano() = viewModelScope.launch { nanoStatus = withContext(Dispatchers.IO) { nano.status() } }

    /** Asks Android to fetch Gemini Nano, showing its progress, then asks again whether it's ready. */
    fun setUpNano() = viewModelScope.launch {
        runCatching { nano.download().collect { nanoProgress = it } }
        nanoProgress = null
        nanoStatus = withContext(Dispatchers.IO) { nano.status() }
    }

    /** [p]'s summary for its forecast [f], written once (only with the setting on and Gemini Nano ready). */
    fun summarize(p: Place, f: com.jlees.miweather.weather.Forecast, h24: Boolean) {
        if (!settings.weatherSummary || nanoStatus != com.jlees.miweather.summary.NanoStatus.READY) return
        val key = "${p.id}@${f.fetchedAt}"
        if (key in summaries || !writing.add(key)) return
        val prompt = com.jlees.miweather.summary.summaryPrompt(p, f, System.currentTimeMillis() / 1000, units) { clock(it, f.zone, h24) }
        viewModelScope.launch {
            val text = com.jlees.miweather.summary.cleanSummary(nano.write(prompt))
            writing.remove(key)
            // (only each place's newest: one was kept for every forecast fetched, for as long as the app ran)
            // (and only while it's for the forecast showing: an older one finishing last took the newer one's place)
            if (text != null && store.forecasts[p.id]?.fetchedAt == f.fetchedAt) { summaries.keys.removeAll { it.startsWith("${p.id}@") }; summaries[key] = text }
        }
    }

    // (Gemini Nano's clients let go with the app's screen: the binding to Android's AI service was held on)
    override fun onCleared() { if (nanoLazy.isInitialized()) nano.close() }

    // ---- search

    private var searchJob: Job? = null
    /** Searches answered this session (the last 30): typing the same again, or backspacing to it, asks nothing. */
    private val searched = object : LinkedHashMap<String, List<Place>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Place>>?) = size > 30
    }
    /** Open-Meteo's places for [q], after a pause in typing. */
    fun search(q: String) {
        query = q
        searchJob?.cancel()
        val key = q.trim().lowercase()
        if (key.length < 2) { found = emptyList(); searching = false; searchFailed = false; return }
        searched[key]?.let { found = it; searching = false; searchFailed = false; return }
        searching = true
        searchJob = viewModelScope.launch {
            delay(350)
            // Open-Meteo's places; when it has none, can't be reached or refuses (or with sample data), the map's own
            // cities, on the phone (Basemap.search)
            var fromOpenMeteo = false
            var failed = false
            val r = withContext(Dispatchers.IO) {
                runCatching { OpenMeteo.search(q.trim()) }.onFailure { failed = true }.getOrNull()?.takeIf { it.isNotEmpty() }?.also { fromOpenMeteo = true }
                    ?: com.jlees.miweather.radar.Basemaps.get(getApplication())?.search(q)
            }
            found = r.orEmpty()
            // (unreachable, not "No Matches": the list says the online search failed, with Try Again)
            searchFailed = failed
            // (only Open-Meteo's answers kept: the map's own cities stood in while it couldn't be reached)
            if (r != null && fromOpenMeteo) searched[key] = r
            searching = false
        }
    }

    /** Try Again on a search that couldn't reach Open-Meteo: asked again now. */
    fun searchAgain() { searchFailed = false; search(query) }

    // ---- pages

    /** Opens [p] on top of the pages showing (or opens the sheet with it; [up]: it comes up from the bottom). */
    fun open(p: Page, up: Boolean = false) {
        if (sheet == Sheet.PAGES) pages = pages + p
        else { pages = listOf(p); pagesUp = up }
        sheet = Sheet.PAGES
    }

    /** [p] in place of the page on top (the Day page stepping to the day before or after). */
    fun replacePage(p: Page) { if (pages.isNotEmpty()) pages = pages.dropLast(1) + p }

    /** Down a level; from the first page, the sheet closes (App slides it away). */
    fun back() {
        // (leaving Add a Place: its search goes too, or the Places page opened under the old query's results)
        if (pages.lastOrNull() == Page.AddPlace) search("")
        if (pages.size > 1) pages = pages.dropLast(1) else sheet = Sheet.NONE
    }

    /** The sheet has slid away: its pages go. */
    fun sheetClosed() { pages = emptyList(); if (!searchOpenedOnHome) { query = ""; found = emptyList() } }
    /** The home Pill's search is open (it holds the query while it is); state, as the home page and its Pill draw by it. */
    var searchOpenedOnHome by mutableStateOf(false)

    // ---- backup

    fun backup() = Backup(settings, places.places)

    /** A backup read back: its places join yours; its settings replace yours. */
    fun restore(b: Backup) {
        val before = places.places.size
        // (not the other phone's My Location: it'd stand here as where you are, notices going by it)
        places.addAll(b.newPlaces(places.places))
        val app = getApplication<Application>()
        val imported = b.settings.importedOver(settings)
        // (what this phone hasn't allowed comes across off: switched on again, it asks)
        val allowed = imported.allowedHere(com.jlees.miweather.live.Notify.allowed(app), Locate.allowedAlways(app))
        updateSettings { allowed }
        val n = places.places.size - before
        val dropped = when {
            imported.anyNotice && !allowed.anyNotice -> str(R.string.turn_notifications_on_again_to_allow)
            imported.backgroundLocation && !allowed.backgroundLocation -> str(R.string.turn_on_update_my_location_again)
            // (the other phone's My Location isn't brought over: said, as notices go by it)
            b.places.any { it.id == Locate.ID } && places[Locate.ID] == null -> str(R.string.add_my_location_from_places_to)
            else -> ""
        }
        Notices.show((when (n) { 0 -> str(R.string.restored_settings); else -> plural(R.plurals.restored_places, n) }) + dropped, done = true)
        if (placeId == null) placeId = places.places.firstOrNull()?.id
        placesChanged()
        refreshSoon()
    }

    /** Back to the defaults; the hidden state (the walkthrough seen, this phone's marks) stays. */
    fun resetSettings() {
        // (as any change: the background check, Current Conditions and the widgets follow)
        updateSettings { Settings(walkthroughSeen = walkthroughSeen, lastPlace = lastPlace, lastUpdateCheck = lastUpdateCheck, lastSeenVersion = lastSeenVersion, cardOrder = cardOrder, permissionsAsked = permissionsAsked) } // (which permissions were asked is the phone's, not a setting)
        Notices.show(str(R.string.settings_reset), done = true)
    }

    /** Wipe All Data: places, saved forecasts and settings are deleted, and the app starts again fresh. */
    fun wipeAll(activity: android.app.Activity) {
        val app = getApplication<Application>()
        Background.cancelAll(app)
        // nothing left behind: Current Conditions, and any alert or notice still showing
        app.getSystemService(android.app.NotificationManager::class.java).cancelAll()
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
            activity.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
        Runtime.getRuntime().exit(0)
    }

    /**
     * Leaving the app (onStop): whatever changed since it was last on disk, written and synced now, off the main thread,
     * on the process's own scope, so a ViewModel cleared meanwhile doesn't cut it off.
     */
    fun saveNow() { if (ready) saving.launch { listOfNotNull(settingsSaver, places.saver).forEach { it.writeNow() }; store.writeNow() } }
}

/** Where leaving the app's writes run (saveNow): the process's own, outliving the ViewModel. */
private val saving = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
