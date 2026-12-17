// Your places (places.json), and what was last fetched for each: forecasts, air quality and alerts. All shown at
// once at launch, then refreshed. One copy per process (WeatherData), shared by the app, the background check and the
// widget, so they all see the same places and forecasts. Fetching is in the functions at the end: off the main thread,
// throwing on failure so the last good answer stays.
package com.jlees.miweather.weather

import java.util.concurrent.CompletableFuture
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jlees.miweather.data.JsonStore
import com.jlees.miweather.data.Saver
import com.jlees.miweather.data.Settings
import com.jlees.miweather.data.migrated
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

class PlaceStore(private val store: JsonStore) {
    /** Your places, My Location always first (pinned: every change goes through [hereFirst]). */
    var places by mutableStateOf<List<Place>>(emptyList()); private set
    private fun set(ps: List<Place>) { places = hereFirst(ps) }
    private val ser = ListSerializer(Place.serializer())
    val saver = Saver(300, { places }) { store.write("places", ser, it) }

    fun load() { set(store.read("places", ser).orEmpty().distinctBy { it.id }); saver.loaded() }

    operator fun get(id: String?) = places.firstOrNull { it.id == id }

    /** Adds [p] at the end (My Location first), or returns false when it's already saved. */
    // (each change whole, one at a time: the background check moves My Location while the app may add or remove)
    @Synchronized fun add(p: Place): Boolean {
        if (places.any { it.id == p.id }) return false
        set(places + p)
        return true
    }

    /** Removes the place, returning where it was (for Undo's [put]), or -1. */
    @Synchronized fun remove(id: String): Int = places.indexOfFirst { it.id == id }.also { i -> if (i >= 0) places = places.filterIndexed { j, _ -> j != i } }
    @Synchronized fun put(p: Place, at: Int) { if (places.none { it.id == p.id }) set(places.toMutableList().apply { add(at.coerceIn(0, size), p) }) }

    /** My Location's new fix (and its name), in place. */
    @Synchronized fun moveHere(p: Place) { set(places.map { if (it.here) p else it }) }

    @Synchronized fun move(from: Int, to: Int) {
        if (from !in places.indices || to !in places.indices) return
        set(places.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** A backup's places joined to yours (yours stay as they are). */
    @Synchronized fun addAll(ps: List<Place>) { set((places + ps).distinctBy { it.id }) }
}

/** Where the moved places' list is written (ForecastStore.movedAway): one write at a time, in order. */
private val movedWrites = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "moved").apply { isDaemon = true } }

class ForecastStore(private val store: JsonStore) {
    val forecasts = mutableStateMapOf<String, Forecast>()
    val air = mutableStateMapOf<String, Air>()
    val alerts = mutableStateMapOf<String, Alerts>()
    /** The other sources' forecasts (MET Norway, the NWS), kept between fetches: Blend's, and the stand-in for Open-Meteo. */
    val others = mutableStateMapOf<String, OtherForecasts>()
    /**
     * Places that moved (My Location's new fix far from the last) since their forecast, air and alerts were fetched: those
     * stay on screen until the new spot's replace them, and are due now however fresh. Saved ("moved"), so a process
     * started after the move (the background check's, mostly) doesn't take the old spot's data for the new one's.
     */
    val movedAway: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    // (a few ids, written in order off the caller's thread: the app calls it on the main thread, and a write is synced)
    // (copied as it's written, so writes queued from two threads can't land older last)
    private fun saveMoved() = movedWrites.execute { store.putList("moved", String.serializer(), synchronized(movedAway) { movedAway.toList() }) }
    /** Waits for the moved list's writes queued so far (tests). */
    internal fun flushMoved() { movedWrites.submit {}.get() }
    /** Radar frames: memory only, they're good for ten minutes. */
    var radar by mutableStateOf<Radar?>(null)

    private val fSer = MapSerializer(String.serializer(), Forecast.serializer())
    private val aSer = MapSerializer(String.serializer(), Air.serializer())
    private val alSer = MapSerializer(String.serializer(), Alerts.serializer())
    private val oSer = MapSerializer(String.serializer(), OtherForecasts.serializer())
    // caches, so written rarely: a little after a change, and when the app leaves the screen
    val savers = listOf(
        Saver(10_000, { forecasts.toMap() }) { store.write("forecasts", fSer, it) },
        Saver(10_000, { air.toMap() }) { store.write("air", aSer, it) },
        Saver(10_000, { alerts.toMap() }) { store.write("alerts", alSer, it) },
        Saver(10_000, { others.toMap() }) { store.write("others", oSer, it) },
    )

    fun load() {
        store.read("forecasts", fSer)?.let { forecasts.putAll(it) }
        store.read("air", aSer)?.let { air.putAll(it) }
        store.read("alerts", alSer)?.let { alerts.putAll(it) }
        store.read("others", oSer)?.let { others.putAll(it) }
        movedAway.addAll(store.list("moved", String.serializer()))
        store.delete("climate") // (History & Records, removed: the copies it kept go too)
        savers.forEach { it.loaded() }
    }

    /** A place gone for good: what was fetched for it goes too (every file has an owner). */
    fun forget(keep: Set<String>) {
        listOf(forecasts, air, alerts, others).forEach { m -> m.keys.filter { it !in keep }.forEach { m.remove(it) } }
    }

    fun writeNow() = savers.forEach { it.writeNow() }

    /**
     * [id] moved far (My Location's new fix): what was fetched stays showing until the new spot's comes, and all of it's due
     * now ([movedAway]); the other sources' forecasts, for one spot, go; and its alerts too when the new spot has none (out of
     * the US they're never asked again, and the old spot's stayed up until they ended). One rule for the app and the
     * background check (which deleted everything, and the page went blank: found 2026-12-06).
     */
    fun moved(id: String, usAlerts: Boolean) { movedAway += id; saveMoved(); others.remove(id); if (!usAlerts) alerts.remove(id) }

    /** A forecast fetched for [id] kept, with the other sources' as they now are. */
    fun keep(id: String, f: ForecastFetch) { forecasts[id] = f.forecast; others[id] = f.others }

    /**
     * A round of fetching for [id] done: its [extras] kept; and when a moved place's new forecast came ([gotForecast]),
     * what's still the old spot's (air or alerts this round didn't bring) goes, and it's no longer moved. Every fetcher
     * ends with this (the background check's forecast left it moved, and the app asked again within 15 minutes).
     */
    fun settled(id: String, gotForecast: Boolean, extras: Fetched?) {
        extras?.let { put(id, it) }
        if (gotForecast && movedAway.remove(id)) {
            if (extras?.air == null) air.remove(id)
            if (extras?.alerts == null) alerts.remove(id)
            saveMoved()
        }
    }
}

/** The process's one copy of the saved data (the app, the background check and the widget all use it). */
object WeatherData {
    @Volatile private var loaded: Loaded? = null
    /**
     * The app's settings as they are now, handed over on every change (WeatherViewModel): saving waits a moment, and
     * a notification or widget redrawn at once must go by the switch just flipped, not the file. Null without the app.
     */
    @Volatile var live: Settings? = null
    class Loaded(ctx: Context) {
        val store = JsonStore(File(ctx.filesDir, "data"))
        val places = PlaceStore(store)
        val data = ForecastStore(store)
        /** The settings the background work and widget go by: the app's own while it's running, else as last saved. */
        val settings: Settings get() = live ?: store.read("settings", Settings.serializer())?.sanitized()?.migrated() ?: Settings()
        init {
            // (debug installs: sample weather unless Settings › Developer › Live Weather Data is on)
            Samples.init(ctx.assets); Samples.on = com.jlees.miweather.BuildConfig.DEBUG && !settings.liveData
            OpenMeteoUse.at(ctx.filesDir)
            places.load(); data.load()
        }
    }

    /** Loads on first use: call off the main thread. */
    fun get(ctx: Context): Loaded = loaded ?: synchronized(this) { loaded ?: Loaded(ctx.applicationContext).also { loaded = it } }
}

/** A list of [T] saved under [key] (small state: which alerts were already sent). */
internal fun <T> JsonStore.list(key: String, s: KSerializer<T>): List<T> = read(key, ListSerializer(s)).orEmpty()
internal fun <T> JsonStore.putList(key: String, s: KSerializer<T>, v: List<T>) = write(key, ListSerializer(s), v)

/** The extras fetched for a place in one go (null: not due, or it failed). */
class Fetched(val air: Air? = null, val alerts: Alerts? = null)

/** What a place could fetch, each on its own clock. */
enum class Part { FORECAST, AIR, ALERTS }

/**
 * Which parts of [p] are due at [now]: each when it's never been fetched or is older than it's good for. [force] (pull to
 * refresh) takes alerts at once, never Open-Meteo's forecast or air quality early: its free limit is per network, so
 * a forecast is fetched at most every 15 minutes however it's asked for. Alerts only for US places.
 * The forecast is due at once, too, when it was made the other way than [blend] asks (the setting just changed).
 */
fun duePlace(p: Place, d: ForecastStore, force: Boolean, now: Long, blend: Boolean = true): Set<Part> {
    fun due(at: Long?, fresh: Long, force: Boolean) = force || at == null || now - at >= fresh
    // (moved since they were fetched: everything's for where it was, so all of it's due)
    val moved = p.id in d.movedAway
    return buildSet {
        val f = d.forecasts[p.id]
        if (due(f?.fetchedAt, FORECAST_FRESH_MS, moved || (f != null && f.blended != blend))) add(Part.FORECAST)
        if (due(d.air[p.id]?.fetchedAt, AIR_FRESH_MS, moved)) add(Part.AIR)
        if (p.usAlerts && due(d.alerts[p.id]?.fetchedAt, ALERTS_FRESH_MS, force || moved)) add(Part.ALERTS)
    }
}

/** A forecast fetched, and the other sources' forecasts as they now are (to keep). */
class ForecastFetch(val forecast: Forecast, val others: OtherForecasts)

/**
 * No forecast to keep, but the other sources were asked: what they sent is kept all the same ([keptFrom]), or they'd be
 * asked again at every try (MET Norway's 3 hours run from its answer).
 */
class OthersOnly(val others: OtherForecasts, cause: Throwable) : java.io.IOException(cause.message, cause)

/** What a failed [fetchForecast] still brought ([OthersOnly]) kept for [id]. */
fun ForecastStore.keptFrom(id: String, e: Throwable) { if (e is OthersOnly) others[id] = e.others }

/**
 * The forecast, when it's due (every 15 minutes at most, however it's asked for). Gently: Open-Meteo's (one model's
 * worth), not even asked while it's turning this network away (an hour after its daily limit, 10 minutes after its
 * hourly one, or as long as it says: Http); with [blend],
 * averaged with MET Norway's and, in the US, the NWS's (each asked no more than its own terms allow, and kept); when
 * Open-Meteo can't be had, made from those two alone. Off the main thread; throws when nothing can be had, so the last
 * one stays. ([limited], [openMeteo] and [fetchOthers] are the sources as they are; tests stand them in.)
 */
fun fetchForecast(
    p: Place, d: ForecastStore, force: Boolean, blend: Boolean, now: Long = System.currentTimeMillis(),
    limited: Boolean = Http.limited(OPEN_METEO_HOST),
    openMeteo: (Place) -> Forecast = { OpenMeteo.forecast(it.lat, it.lon) },
    fetchOthers: (Place, OtherForecasts, Long) -> OtherForecasts = { q, had, at -> freshOthers(q, had, at) },
): ForecastFetch? {
    if (Part.FORECAST !in duePlace(p, d, force, now, blend)) return null
    val had = d.others[p.id] ?: OtherForecasts()
    // (with Blend, the others asked alongside Open-Meteo, not after it: the wait is the slowest of them, not all added up)
    val othersAlong = if (blend) CompletableFuture.supplyAsync { fetchOthers(p, had, now) } else null
    val om = if (limited) Result.failure(java.io.IOException("Open-Meteo's limit")) else runCatching { openMeteo(p) }
    val others = othersAlong?.join() ?: if (om.isFailure) fetchOthers(p, had, now) else had
    om.getOrNull()?.let { f -> return ForecastFetch(if (blend) blendForecast(f, others.usable(now)).copy(blended = true) else f, others) }
    // Open-Meteo unavailable: the others alone, in the place's time zone as last known (none known: the place's own
    // longitude's hour, never the phone's, which can be half a world away)
    // (moved: what's saved is the old spot's, its zone and today's high and low not this one's)
    val saved = d.forecasts[p.id]?.takeIf { p.id !in d.movedAway }
    val zone = saved?.zone ?: others.nwsZone?.let { runCatching { java.time.ZoneId.of(it) }.getOrNull() }
        ?: java.time.ZoneOffset.ofHours(Math.round(p.lon / 15).toInt().coerceIn(-12, 14))
    val usable = others.usable(now)
    val failed = om.exceptionOrNull() ?: java.io.IOException("no forecast")
    // (nothing to keep, but what the others sent is kept: OthersOnly)
    fun fail(): Nothing = throw if (others !== had) OthersOnly(others, failed) else failed
    // only as fresh as what it's made from: stamped with its oldest source's fetch (offline, the others' saved hours
    // were made into a "new" forecast stamped now, over a better saved one, found 2026-12-05), and kept only when
    // newer than what's saved
    val madeAt = usable.minOfOrNull { (name, _) -> if (name == MET_NORWAY) others.metAt else others.nwsAt } ?: fail()
    if (saved != null && saved.fetchedAt >= madeAt) fail()
    // (its offset as at its stamp, which the zone's rules are checked against: Forecast.zone)
    val made = forecastFrom(usable, zone, p.lat, p.lon, now, blend)
        ?.copy(fetchedAt = madeAt, utcOffset = zone.rules.getOffset(java.time.Instant.ofEpochMilli(madeAt)).totalSeconds) ?: fail()
    // today's high and low kept from what was saved where wider: the stand-in only has the hours still to come, so in the
    // evening it said 5° / 3° for a day that reached 12°; only from a forecast made today, which saw today's earlier
    // hours (one from days ago only guessed them)
    val savedToday = made.days.firstOrNull()?.let { day ->
        saved?.takeIf { dateAt(it.fetchedAt / 1000, zone) == dateAt(now / 1000, zone) }?.days?.firstOrNull { it.date == day.date }
    }
    val f = if (savedToday == null) made else made.copy(days = made.days.mapIndexed { i, day -> if (i == 0) day.copy(hi = maxOf(day.hi, savedToday.hi), lo = minOf(day.lo, savedToday.lo)) else day })
    return ForecastFetch(f, others)
}

/** Open-Meteo's forecast host (its free limit is counted per network). */
const val OPEN_METEO_HOST = "api.open-meteo.com"

/**
 * [had] brought up to date where it's due: MET Norway's every 3 hours at most (its terms), the NWS's (US places) hourly;
 * failures keep what was. ([met] and [nws] are the sources as they are; tests stand them in.)
 */
internal fun freshOthers(
    p: Place, had: OtherForecasts, now: Long,
    met: (Place) -> List<PointHour> = { MetNo.forecast(it.lat, it.lon) },
    nws: (Place, String?) -> Triple<String, String?, List<PointHour>> = { q, known -> Nws.hourly(q.lat, q.lon, known) },
): OtherForecasts {
    // (both at once: the NWS is often the slow one)
    val metNow = if (now - had.metAt >= MET_FRESH_MS) CompletableFuture.supplyAsync { runCatching { met(p) } } else null
    val nwsNow = if (p.usAlerts && now - had.nwsAt >= NWS_FRESH_MS) CompletableFuture.supplyAsync { runCatching { nws(p, had.nwsHourly) } } else null
    var o = had
    metNow?.join()?.onSuccess { o = o.copy(metAt = now, met = it) }
    nwsNow?.join()
        ?.onSuccess { (url, zone, hours) -> o = o.copy(nwsAt = now, nws = hours, nwsHourly = url, nwsZone = zone ?: o.nwsZone) }
        // (failed: its address looked up again next time, in case the NWS moved the point)
        ?.onFailure { o = o.copy(nwsHourly = null) }
    return o
}

/**
 * The rest, each only when due, each failing on its own: air quality and alerts (US places). Fetched after the forecast
 * so that shows first.
 */
fun fetchExtras(
    p: Place, d: ForecastStore, force: Boolean, now: Long = System.currentTimeMillis(), airToo: Boolean = true,
    air: (Place) -> Air = { OpenMeteo.air(it.lat, it.lon) }, alerts: (Place) -> Alerts = { Nws.alerts(it.lat, it.lon) },
): Fetched {
    val due = duePlace(p, d, force, now)
    // (both at once; [airToo] false: Open-Meteo's forecast just failed, so its air quality isn't asked either; the NWS's alerts still are)
    val a = if (airToo && Part.AIR in due) CompletableFuture.supplyAsync { runCatching { air(p) }.getOrNull() } else null
    val b = if (Part.ALERTS in due) CompletableFuture.supplyAsync { runCatching { alerts(p) }.getOrNull() } else null
    return Fetched(air = a?.join(), alerts = b?.join())
}

fun ForecastStore.put(id: String, r: Fetched) {
    r.air?.let { air[id] = it }
    r.alerts?.let { alerts[id] = it }
}
