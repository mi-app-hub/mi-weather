// Your places (places.json), and what was last fetched for each: forecasts, air quality, alerts and climate. All shown at
// once at launch, then refreshed. One copy per process (WeatherData), shared by the app, the background check and the
// widget, so they all see the same places and forecasts. Fetching is in the functions at the end: off the main thread,
// throwing on failure so the last good answer stays.
package com.jlees.miweather.weather

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jlees.miweather.data.JsonStore
import com.jlees.miweather.data.Saver
import com.jlees.miweather.data.Settings
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

class PlaceStore(private val store: JsonStore) {
    var places by mutableStateOf<List<Place>>(emptyList()); private set
    private val ser = ListSerializer(Place.serializer())
    val saver = Saver(300, { places }) { store.write("places", ser, it) }

    fun load() { places = store.read("places", ser).orEmpty().distinctBy { it.id } }

    operator fun get(id: String?) = places.firstOrNull { it.id == id }

    /** Adds [p] at the end (My Location first), or returns false when it's already saved. */
    fun add(p: Place): Boolean {
        if (places.any { it.id == p.id }) return false
        places = if (p.here) listOf(p) + places else places + p
        return true
    }

    /** Removes the place, returning where it was (for Undo's [put]), or -1. */
    fun remove(id: String): Int = places.indexOfFirst { it.id == id }.also { i -> if (i >= 0) places = places.filterIndexed { j, _ -> j != i } }
    fun put(p: Place, at: Int) { if (places.none { it.id == p.id }) places = places.toMutableList().apply { add(at.coerceIn(0, size), p) } }

    /** My Location's new fix (and its name), in place. */
    fun moveHere(p: Place) { places = places.map { if (it.here) p else it } }

    fun move(from: Int, to: Int) {
        if (from !in places.indices || to !in places.indices) return
        places = places.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** A backup's places joined to yours (yours stay as they are). */
    fun addAll(ps: List<Place>) { places = (places + ps).distinctBy { it.id } }
}

class ForecastStore(private val store: JsonStore) {
    val forecasts = mutableStateMapOf<String, Forecast>()
    val air = mutableStateMapOf<String, Air>()
    val alerts = mutableStateMapOf<String, Alerts>()
    val climate = mutableStateMapOf<String, Climate>()
    /** Radar frames: memory only, they're good for ten minutes. */
    var radar by mutableStateOf<Radar?>(null)

    private val fSer = MapSerializer(String.serializer(), Forecast.serializer())
    private val aSer = MapSerializer(String.serializer(), Air.serializer())
    private val alSer = MapSerializer(String.serializer(), Alerts.serializer())
    private val cSer = MapSerializer(String.serializer(), Climate.serializer())
    // caches, so written rarely: a little after a change, and when the app leaves the screen
    val savers = listOf(
        Saver(10_000, { forecasts.toMap() }) { store.write("forecasts", fSer, it) },
        Saver(10_000, { air.toMap() }) { store.write("air", aSer, it) },
        Saver(10_000, { alerts.toMap() }) { store.write("alerts", alSer, it) },
        Saver(10_000, { climate.toMap() }) { store.write("climate", cSer, it) },
    )

    fun load() {
        store.read("forecasts", fSer)?.let { forecasts.putAll(it) }
        store.read("air", aSer)?.let { air.putAll(it) }
        store.read("alerts", alSer)?.let { alerts.putAll(it) }
        store.read("climate", cSer)?.let { climate.putAll(it) }
    }

    /** A place gone for good: what was fetched for it goes too (every file has an owner). */
    fun forget(keep: Set<String>) {
        listOf(forecasts, air, alerts, climate).forEach { m -> m.keys.filter { it !in keep }.forEach { m.remove(it) } }
    }

    fun writeNow() = savers.forEach { it.writeNow() }
}

/** The process's one copy of the saved data (the app, the background check and the widget all use it). */
object WeatherData {
    @Volatile private var loaded: Loaded? = null
    class Loaded(ctx: Context) {
        val store = JsonStore(File(ctx.filesDir, "data"))
        val places = PlaceStore(store)
        val data = ForecastStore(store)
        /** Settings as last saved: what the background work and widget go by (the app keeps its own live copy). */
        val settings: Settings get() = store.read("settings", Settings.serializer())?.sanitized() ?: Settings()
        init { places.load(); data.load() }
    }

    /** Loads on first use: call off the main thread. */
    fun get(ctx: Context): Loaded = loaded ?: synchronized(this) { loaded ?: Loaded(ctx.applicationContext).also { loaded = it } }
}

/** A list of [T] saved under [key] (small state: which alerts were already sent). */
internal fun <T> JsonStore.list(key: String, s: KSerializer<T>): List<T> = read(key, ListSerializer(s)).orEmpty()
internal fun <T> JsonStore.putList(key: String, s: KSerializer<T>, v: List<T>) = write(key, ListSerializer(s), v)

/** The extras fetched for a place in one go (null: not due, or it failed). */
class Fetched(val air: Air? = null, val alerts: Alerts? = null, val climate: Climate? = null)

/** What a place could fetch, each on its own clock. */
enum class Part { FORECAST, AIR, ALERTS, CLIMATE }

/**
 * Which parts of [p] are due at [now]: each when it's never been fetched or is older than it's good for; [force] (pull to
 * refresh) takes all but climate, which is 230 KB, changes once a year and is never forced. Alerts only for US places.
 */
fun duePlace(p: Place, d: ForecastStore, force: Boolean, now: Long): Set<Part> {
    fun due(at: Long?, fresh: Long, force: Boolean) = force || at == null || now - at >= fresh
    return buildSet {
        if (due(d.forecasts[p.id]?.fetchedAt, FORECAST_FRESH_MS, force)) add(Part.FORECAST)
        if (due(d.air[p.id]?.fetchedAt, AIR_FRESH_MS, force)) add(Part.AIR)
        if (p.usAlerts && due(d.alerts[p.id]?.fetchedAt, ALERTS_FRESH_MS, force)) add(Part.ALERTS)
        if (due(d.climate[p.id]?.fetchedAt, CLIMATE_FRESH_MS, false)) add(Part.CLIMATE)
    }
}

/** The forecast, when it's due ([force]: now). Off the main thread; throws when it can't be had, so the last one stays. */
fun fetchForecast(p: Place, d: ForecastStore, force: Boolean, now: Long = System.currentTimeMillis()): Forecast? =
    if (Part.FORECAST in duePlace(p, d, force, now)) OpenMeteo.forecast(p.lat, p.lon) else null

/**
 * The rest, each only when due, each failing on its own: air quality, alerts (US places) and climate (only when missing
 * or a year old, never forced: it's 230 KB and changes once a year). Fetched after the forecast so that shows first.
 */
fun fetchExtras(p: Place, d: ForecastStore, force: Boolean, now: Long = System.currentTimeMillis()): Fetched {
    val due = duePlace(p, d, force, now)
    return Fetched(
        air = if (Part.AIR in due) runCatching { OpenMeteo.air(p.lat, p.lon) }.getOrNull() else null,
        alerts = if (Part.ALERTS in due) runCatching { Nws.alerts(p.lat, p.lon) }.getOrNull() else null,
        climate = if (Part.CLIMATE in due) runCatching { OpenMeteo.climate(p.lat, p.lon) }.getOrNull() else null,
    )
}

fun ForecastStore.put(id: String, r: Fetched) {
    r.air?.let { air[id] = it }
    r.alerts?.let { alerts[id] = it }
    r.climate?.let { climate[id] = it }
}
