// Watching the weather while mi. Weather is closed, without a constant connection: a JobScheduler check (only while
// something uses it: Severe Weather alerts, Rain Soon, Current Conditions, the air, UV or pollen notices, or a widget on
// the home screen with Background Updates on; every 30 minutes for alerts and Rain Soon, else hourly; Wi-Fi Only when
// chosen). Every notification is about where you are (My Location, notifyPlace; with Update My Location, a new fix
// first): the check refreshes its forecast (and its air, for those notices), posts each new NWS alert there once, each
// rain coming once, and each of the day's notices once a day in the morning, and keeps Current Conditions up to date; and
// the first place's forecast for the widget. The Daily Forecast is an alarm at the time you chose (on the minute where
// Android allows exact alarms, else within the hour Android picks), which fetches My Location and posts the day ahead.
package com.jlees.miweather.live

import com.jlees.miweather.ui.common.str

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import com.jlees.miweather.R
import com.jlees.miweather.data.Settings
import com.jlees.miweather.weather.*
import com.jlees.miweather.widgets.Widgets
import kotlinx.serialization.builtins.serializer
import java.time.LocalDateTime
import java.time.ZoneId

object Background {
    private const val PERIODIC = 1
    private const val NOW = 2

    /** Sets the background check and the daily alarm as the settings say. Cheap: call whenever they or the places change. */
    fun schedule(ctx: Context, s: Settings, places: List<Place>) {
        val js = ctx.getSystemService(JobScheduler::class.java)
        // (every notification is about My Location, so where it is decides: call again when it moves)
        val every = checkEvery(s, places, widgets = s.backgroundUpdates && Widgets.anyPlaced(ctx))
        val network = if (s.wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
        // the same check already set: left be (scheduling it again restarts its clock, every app start and place change
        // pushing the next check back a whole period, and stops it if it's running)
        @Suppress("DEPRECATION") val same = js.getPendingJob(PERIODIC)?.let { it.intervalMillis == every && it.networkType == network } == true
        if (every == null) js.cancel(PERIODIC)
        else if (!same) js.schedule(JobInfo.Builder(PERIODIC, ComponentName(ctx, CheckJob::class.java))
            .setPeriodic(every, every / 3)
            .setRequiredNetworkType(network)
            .setPersisted(true).build())
        if (s.dailyForecast && notifyPlace(places) != null) dailyAlarm(ctx, s.dailyAt) else ctx.getSystemService(AlarmManager::class.java).cancel(dailyIntent(ctx))
    }

    /**
     * A check as soon as there's a network (a widget just added, a notice switched on). [manual]: the widget's refresh
     * button, which fetches the widget's place even with Background Updates off (it was asked for). [wifiOnly]: waits for
     * Wi-Fi, as Settings › Wi-Fi Only says widgets and notifications do.
     */
    fun checkSoon(ctx: Context, manual: Boolean, wifiOnly: Boolean) {
        ctx.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(NOW, ComponentName(ctx, CheckJob::class.java))
            .setRequiredNetworkType(if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
            // (a deadline runs it even without what it requires: with Wi-Fi Only, mobile data a minute on)
            .apply { if (!wifiOnly) setOverrideDeadline(60_000) }
            .setExtras(android.os.PersistableBundle().apply { putBoolean(MANUAL, manual) }).build())
    }
    const val MANUAL = "manual"

    fun cancelAll(ctx: Context) {
        ctx.getSystemService(JobScheduler::class.java).cancelAll()
        ctx.getSystemService(AlarmManager::class.java).cancel(dailyIntent(ctx))
    }

    /**
     * The check: the first place's forecast when it's due (the widget shows only that one), My Location's for the
     * notifications (with Update My Location, a new fix first) and its new alerts when Severe Weather is on. Off the main
     * thread.
     */
    fun check(ctx: Context, manual: Boolean = false) {
        val d = WeatherData.get(ctx)
        val s = d.settings
        val now = System.currentTimeMillis()
        follow(ctx, d, s)
        // a forecast only for something that shows it while the app's closed (the widget: the first place; Current
        // Conditions) or tells you about it (Rain Soon, UV: My Location), its air only for the air and pollen notices
        // (nothing to keep up to date otherwise: the app refreshes itself when it's opened); each as gently as the app asks
        val blend = s.forecastModel == com.jlees.miweather.data.ForecastModel.BLEND
        // (kept only while it's still for where the place is: the app moving it meanwhile, it's for somewhere else)
        fun forecast(p: Place) = runCatching { fetchForecast(p, d.data, force = false, blend = blend)?.takeIf { stillFor(p, d.places[p.id]) }?.also { d.data.keep(p.id, it) } }
            .onFailure { if (stillFor(p, d.places[p.id])) d.data.keptFrom(p.id, it) }.getOrNull()
        // (the same place asked twice is fetched once: a forecast under 15 minutes old isn't asked for again)
        val fetchedFor = mutableSetOf<String>() // (the places whose forecast came)
        if ((manual || s.backgroundUpdates) && Widgets.anyPlaced(ctx)) d.places.places.firstOrNull()?.let { p -> if (forecast(p) != null) fetchedFor += p.id }
        val here = notifyPlace(d.places.places)
        var extras: Fetched? = null
        if (here != null) {
            // (the air and pollen notices need its forecast too: its time zone says when the morning is)
            // (not again when it was the widget's place, just fetched: moved, it's still "due" until it's settled)
            if (here.id !in fetchedFor && (s.currentConditions || s.rainSoon || s.uvNotice || s.airNotice || s.pollenNotice)) { if (forecast(here) != null) fetchedFor += here.id }
            // (air quality and, when due, alerts, both kept: the alerts were fetched, thrown away and asked for again)
            if (s.airNotice || s.pollenNotice) extras = runCatching { fetchExtras(here, d.data, force = false) }.getOrNull()?.also { d.data.put(here.id, it) }
            // (its new forecast came: settled now, so the notices read nothing of the old spot's; moved with nothing new: none)
            if (here.id in fetchedFor) d.data.settled(here.id, true, extras)
            if (here.id !in d.data.movedAway) notices(ctx, s, here, d.data, now / 1000)
        }
        if (s.severeAlerts) here?.takeIf { it.usAlerts }?.let { p ->
            // (asked only when due, once: they were asked again whenever they weren't due, and straight after a failure)
            val got = extras ?: runCatching { fetchExtras(p, d.data, force = false, airToo = false) }.getOrNull()?.also { extras = it }
            // (never the spot you've left's: moved and nothing new, no notice)
            (got?.alerts ?: d.data.alerts[p.id]?.takeIf { p.id !in d.data.movedAway })?.let { al ->
                d.data.alerts[p.id] = al
                active(al.list, now / 1000).filter(::notifiable)
                    .forEach { if (once(ctx, it.id)) Notify.alert(ctx, p, it) }
            }
        }
        // (a moved place whose new forecast came: no longer moved, and what's still the old spot's goes; extras already kept)
        fetchedFor.filter { it != here?.id }.forEach { id -> d.data.settled(id, true, null) } // (the widget's place; My Location's is already)
        d.data.writeNow()
        Widgets.updateAll(ctx)
        Notify.refreshCurrent(ctx)
    }

    /**
     * What the radar reads for [p] (radar/Arrival.kt): null when it can't say. RainViewer's frame list fetched for it when
     * that's the source.
     */
    private fun radarRead(ctx: Context, s: Settings, p: Place, f: Forecast): com.jlees.miweather.radar.RainArrival? = runCatching {
        val frames = if (s.radarSource == com.jlees.miweather.data.RadarSource.NOAA) null else RainViewer.frames()
        kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(90_000) { com.jlees.miweather.radar.radarArrival(ctx, p, f, s, frames) } }
    }.getOrNull().also { if (!com.jlees.miweather.MainActivity.started) com.jlees.miweather.radar.trimRadarMemory() } // (no screen: the set read for it isn't held, tens of MB)

    /**
     * The notices about My Location [p] beyond alerts: Rain Soon once for each rain coming, and the air, UV and pollen
     * notices once a day each, in the morning at the place, only when it's bad (Rules.kt decides).
     */
    private fun notices(ctx: Context, s: Settings, p: Place, store: ForecastStore, now: Long) {
        val f = store.forecasts[p.id]
        val h24 = android.text.format.DateFormat.is24HourFormat(ctx)
        // Rain Soon by the radar when the forecast expects rain soon enough to ask it (radarWorthAsking): its own minutes
        // ("Rain in about 25 minutes"); the forecast's hour only when the radar can't say (rainSoonNotice). One rain told once
        // (rainToldNear)
        if (s.rainSoon && f != null) {
            val radar = if (radarWorthAsking(f, now)) radarRead(ctx, s, p, f) else null
            com.jlees.miweather.radar.rainSoonNotice(radar, f, now, f.zone, h24)?.let { n ->
                if (onceRain(ctx, p.id, n.starts)) Notify.notice(ctx, Notify.RAIN, "rain", p, n.title, n.words, if (n.snow) R.drawable.sym_weather_snowy else R.drawable.sym_rainy)
            }
        }
        val zone = f?.zone ?: return
        if (!morningAt(now, zone)) return
        val today = dateAt(now, zone)
        if (s.uvNotice) f.days.getOrNull(todayIndex(f, now))?.takeIf { it.date == today.toString() && uvNoticeDue(it) }?.let { day ->
            if (once(ctx, "uv:${p.id}:$today")) {
                val lv = uvLevel(day.uvMax)
                Notify.notice(ctx, Notify.UV, "uv", p, str(R.string.uv_x_today, com.jlees.miweather.ui.common.lower(lv.label)), str(R.string.up_to_x_around_midday_x, uvShown(day.uvMax), lv.advice), R.drawable.sym_clear_day)
            }
        }
        val air = store.air[p.id] ?: return
        val us = usesUsAqi(p.countryCode)
        if (s.airNotice) worstAqiToday(air, us, now, zone)?.takeIf { airNoticeDue(it, us) }?.let { aqi ->
            if (once(ctx, "air:${p.id}:$today")) {
                val lv = if (us) usAqiLevel(aqi) else euAqiLevel(aqi)
                Notify.notice(ctx, Notify.AIR, "air", p, str(R.string.air_x_today, com.jlees.miweather.ui.common.lower(lv.label)), str(R.string.up_to_x_aqi_x, aqi, str(if (us) R.string.us_aqi_name else R.string.european_aqi_name), lv.advice), R.drawable.sym_masks)
            }
        }
        if (s.pollenNotice) highPollen(air).takeIf { it.isNotEmpty() }?.let { high ->
            if (once(ctx, "pollen:${p.id}:$today")) {
                val (type, lv) = high.first()
                val others = high.drop(1).map { com.jlees.miweather.ui.common.lowerNoun(pollenName(it.first)) }
                Notify.notice(ctx, Notify.POLLEN, "pollen", p, str(R.string.x_pollen_x, pollenName(type), com.jlees.miweather.ui.common.lower(lv.label)),
                    (if (others.isEmpty()) "" else str(R.string.also_x, others.reduce { a, b -> str(R.string.x_and_x, a, b) })) + lv.advice, R.drawable.sym_local_florist)
            }
        }
    }

    /**
     * Settings › Update My Location: a new coarse fix while the app is closed (with "Allow all the time"), so My Location
     * (and every notification) is where you are. Moved, what was fetched stays showing until the new spot's comes (moved()),
     * and the change is saved at once.
     */
    private fun follow(ctx: Context, d: WeatherData.Loaded, s: Settings) {
        if (!s.backgroundLocation || !com.jlees.miweather.location.Locate.allowedAlways(ctx)) return
        val was = d.places[com.jlees.miweather.location.Locate.ID] ?: return
        val p = runCatching { kotlinx.coroutines.runBlocking { com.jlees.miweather.location.Locate.here(ctx, was) } }.getOrNull() ?: return
        // a wobble within a grid step or so isn't a move: only the fix's time and name change, and what was fetched stays
        if (!movedFar(was, p)) d.places.moveHere(wobbled(was, p))
        else {
            d.places.moveHere(p)
            // (what was fetched for where you were stays showing until the new spot's comes, as in the app)
            d.data.moved(p.id, p.usAlerts)
        }
        d.places.saver.writeNow()
        // moved (into the US or out of it, say): the check as often as it's now needed
        if (p.countryCode != was.countryCode) schedule(ctx, s, d.places.places)
    }

    /** The morning notification: My Location's day ahead ("72° / 55° · Partly Cloudy · rain likely from 3 PM"). */
    fun daily(ctx: Context) {
        val d = WeatherData.get(ctx)
        val s = d.settings
        if (!s.dailyForecast) return
        follow(ctx, d, s)
        val p = notifyPlace(d.places.places) ?: return
        // (fetched as the app does: at most every 15 minutes, blended and with the stand-ins, gently; with Wi-Fi Only on a
        // metered network, what's saved, as the background check waits)
        val metered = runCatching { ctx.getSystemService(android.net.ConnectivityManager::class.java).isActiveNetworkMetered }.getOrDefault(false)
        val f = (if (s.wifiOnly && metered) null else runCatching { fetchForecast(p, d.data, force = false, blend = s.forecastModel == com.jlees.miweather.data.ForecastModel.BLEND) }
            .onFailure { d.data.keptFrom(p.id, it); d.data.writeNow() }.getOrNull())
            ?.takeIf { stillFor(p, d.places[p.id]) }?.also { d.data.keep(p.id, it); d.data.settled(p.id, true, null); d.data.writeNow() }?.forecast
            // (moved with nothing new: no morning notice for the spot you've left)
            ?: d.data.forecasts[p.id]?.takeIf { p.id !in d.data.movedAway } ?: return
        val now = System.currentTimeMillis() / 1000
        val u = s.units()
        // no forecast for today (offline, and the saved one is too old): better no notification than a wrong day's
        val day = f.days[todayOrNull(f, now) ?: return]
        val h24 = android.text.format.DateFormat.is24HourFormat(ctx)
        val title = "${u.t(day.hi)} / ${u.t(day.lo)} · ${condition(day.code).label}"
        val text = outlook(f, now, u) { clock(it, f.zone, h24) } + (if (uvLevel(day.uvMax).step >= 2) str(R.string.uv_x_around_midday, com.jlees.miweather.ui.common.lower(uvLevel(day.uvMax).label)) else "")
        val icon = com.jlees.miweather.ui.common.SymbolRes[condition(day.code).day] ?: R.drawable.sym_partly_cloudy_day
        Notify.daily(ctx, p, title, text, icon)
        Widgets.updateAll(ctx)
        Notify.refreshCurrent(ctx)
    }

    private fun dailyAlarm(ctx: Context, minutes: Int) {
        val now = LocalDateTime.now()
        var at = now.toLocalDate().atTime(minutes / 60, minutes % 60)
        if (!at.isAfter(now)) at = at.plusDays(1)
        val ms = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val am = ctx.getSystemService(AlarmManager::class.java)
        // on the minute where Android allows it (Android 12+ makes it a setting); otherwise Android may hold it up to an
        // hour, which for a morning forecast is too late
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, dailyIntent(ctx))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, dailyIntent(ctx))
    }

    private fun dailyIntent(ctx: Context) =
        PendingIntent.getBroadcast(ctx, 1, Intent(ctx, AlarmReceiver::class.java).setAction(ACTION_DAILY), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    const val ACTION_DAILY = "com.jlees.miweather.DAILY"

    /** Each rain once: none starting within 90 minutes of one told already (rainToldNear). */
    @Synchronized
    private fun onceRain(ctx: Context, id: String, starts: Long): Boolean {
        val store = WeatherData.get(ctx).store
        val sent = store.list("alerted", String.serializer())
        if (rainToldNear(sent, id, starts)) return false
        store.putList("alerted", String.serializer(), markSent(sent, "rain:$id:$starts") ?: return false)
        return true
    }

    /** Each alert once: the ones already announced (newest 300 kept). */
    @Synchronized
    private fun once(ctx: Context, key: String): Boolean {
        val store = WeatherData.get(ctx).store
        val next = markSent(store.list("alerted", String.serializer()), key) ?: return false
        store.putList("alerted", String.serializer(), next)
        return true
    }
}

/** The background check: it does its work on another thread and returns at once (or Android calls the app stuck). */
class CheckJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread { runCatching { Background.check(applicationContext, params.extras.getBoolean(Background.MANUAL)) }; jobFinished(params, false) }.start()
        return true
    }
    // (stopped by Android: not run again on top, its thread still finishing this one)
    override fun onStopJob(params: JobParameters) = false
}

/** The daily forecast's alarm: posts it, and sets tomorrow's. Saved data is read on a thread of its own. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Background.ACTION_DAILY) return
        val app = ctx.applicationContext
        val done = goAsync()
        // (let go after 50 seconds at most, the work going on regardless: Android calls a receiver past about a minute stuck
        // and ends the app; a location fix, the geocoder and three sources on a stalled network could take longer)
        val finished = java.util.concurrent.atomic.AtomicBoolean()
        fun finish() { if (finished.compareAndSet(false, true)) done.finish() }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(::finish, 50_000)
        Thread {
            // tomorrow's alarm first, whatever happens to today's notification: the fetch can be slow on a bad network,
            // and Android ends a receiver that runs past about a minute (set after, the Daily Forecast would stop for good)
            runCatching { WeatherData.get(app).let { Background.schedule(app, it.settings, it.places.places) } }
            runCatching { Background.daily(app) }
            finish()
        }.start()
    }
}

/**
 * After a restart: the check and the alarm again (jobs are persisted, alarms aren't). When exact alarms are allowed
 * (Android 12+): the Daily Forecast's alarm set again on the minute (taken away, Android stops the app and its alarms;
 * the app sets it again when it next opens). And after the time zone or the clock changes: the alarm is kept as a time
 * of day, so it's set again for the morning where the phone now is.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED)) return
        val app = ctx.applicationContext
        val done = goAsync()
        Thread { runCatching { WeatherData.get(app).let { Background.schedule(app, it.settings, it.places.places) } }; done.finish() }.start()
    }
}
