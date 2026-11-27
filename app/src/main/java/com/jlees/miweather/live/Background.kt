// Watching your places while mi. Weather is closed, without a constant connection: a JobScheduler check (only while
// something uses it: Severe Weather alerts, or the widget on the home screen with Background Updates on; every 30
// minutes for alerts, else hourly; Wi-Fi Only when chosen) refreshes the top place's forecast (all the widget shows) and
// posts each new NWS alert once. The Daily Forecast is an alarm at the time you chose (on the minute where Android allows
// exact alarms, else within the hour Android picks), which fetches your top place and posts the day ahead.
package com.jlees.miweather.live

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
        val alerts = s.severeAlerts && places.any { it.usAlerts }
        val widgets = s.backgroundUpdates && Widgets.anyPlaced(ctx)
        if (!alerts && !widgets) js.cancel(PERIODIC)
        else js.schedule(JobInfo.Builder(PERIODIC, ComponentName(ctx, CheckJob::class.java))
            .setPeriodic(if (alerts) 30 * 60_000L else 60 * 60_000L, if (alerts) 10 * 60_000L else 20 * 60_000L)
            .setRequiredNetworkType(if (s.wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true).build())
        if (s.dailyForecast && places.isNotEmpty()) dailyAlarm(ctx, s.dailyAt) else ctx.getSystemService(AlarmManager::class.java).cancel(dailyIntent(ctx))
    }

    /** A check as soon as there's a network (a widget just added, its refresh button). */
    fun checkSoon(ctx: Context) {
        ctx.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(NOW, ComponentName(ctx, CheckJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setOverrideDeadline(60_000).build())
    }

    fun cancelAll(ctx: Context) {
        ctx.getSystemService(JobScheduler::class.java).cancelAll()
        ctx.getSystemService(AlarmManager::class.java).cancel(dailyIntent(ctx))
    }

    /**
     * The check: the first place's forecast when it's due (the widget shows only that one), and new alerts for every US
     * place when Severe Weather is on. Off the main thread.
     */
    fun check(ctx: Context) {
        val d = WeatherData.get(ctx)
        val s = d.settings
        val now = System.currentTimeMillis()
        d.places.places.firstOrNull()?.let { p -> if (s.backgroundUpdates) runCatching { fetchForecast(p, d.data, force = false)?.let { d.data.forecasts[p.id] = it } } }
        if (s.severeAlerts) for (p in d.places.places.filter { it.usAlerts }) {
            runCatching { Nws.alerts(p.lat, p.lon) }.getOrNull()?.let { al ->
                d.data.alerts[p.id] = al
                active(al.list, now / 1000).filter { it.severity in setOf("Extreme", "Severe", "Moderate") }
                    .forEach { if (once(ctx, it.id)) Notify.alert(ctx, p, it) }
            }
        }
        d.data.writeNow()
        Widgets.updateAll(ctx)
    }

    /** The morning notification: your first place's day ahead ("72° / 55° · Partly Cloudy · rain likely from 3 PM"). */
    fun daily(ctx: Context) {
        val d = WeatherData.get(ctx)
        val s = d.settings
        if (!s.dailyForecast) return
        val p = d.places.places.firstOrNull() ?: return
        val f = runCatching { OpenMeteo.forecast(p.lat, p.lon) }.getOrNull()?.also { d.data.forecasts[p.id] = it; d.data.writeNow() } ?: d.data.forecasts[p.id] ?: return
        val now = System.currentTimeMillis() / 1000
        val u = s.units()
        // no forecast for today (offline, and the saved one is too old): better no notification than a wrong day's
        val day = f.days[todayOrNull(f, now) ?: return]
        val h24 = android.text.format.DateFormat.is24HourFormat(ctx)
        val title = "${u.t(day.hi)} / ${u.t(day.lo)} · ${condition(day.code).label}"
        val text = outlook(f, now, u) { clock(it, f.zone, h24) } + (if (day.uvMax >= 6) ". UV ${uvLevel(day.uvMax).label.lowercase()} around midday" else "")
        val icon = com.jlees.miweather.ui.common.SymbolRes[condition(day.code).day] ?: R.drawable.sym_partly_cloudy_day
        Notify.daily(ctx, p, title, text, icon)
        Widgets.updateAll(ctx)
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
        Thread { runCatching { Background.check(applicationContext) }; jobFinished(params, false) }.start()
        return true
    }
    override fun onStopJob(params: JobParameters) = true
}

/** The daily forecast's alarm: posts it, and sets tomorrow's. Saved data is read on a thread of its own. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Background.ACTION_DAILY) return
        val app = ctx.applicationContext
        val done = goAsync()
        Thread {
            runCatching {
                Background.daily(app)
                WeatherData.get(app).let { Background.schedule(app, it.settings, it.places.places) }
            }
            done.finish()
        }.start()
    }
}

/** After a restart: the check and the alarm again (jobs are persisted, alarms aren't). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = ctx.applicationContext
        val done = goAsync()
        Thread { runCatching { WeatherData.get(app).let { Background.schedule(app, it.settings, it.places.places) } }; done.finish() }.start()
    }
}
