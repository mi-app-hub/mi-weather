// mi. Weather's notifications: a channel for each kind (so each can be turned off on its own), how each looks, and asking
// for permission the first time one is switched on.
package com.jlees.miweather.live

import com.jlees.miweather.ui.common.str

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.jlees.miweather.Ask
import com.jlees.miweather.MainActivity
import com.jlees.miweather.R
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.weather.Place
import com.jlees.miweather.weather.WeatherAlert
import com.jlees.miweather.weather.units

object Notify {
    const val ALERTS = "alerts"
    const val DAILY = "daily"
    const val CURRENT = "current"
    const val RAIN = "rain"
    const val AIR = "air"
    const val UV = "uv"
    const val POLLEN = "pollen"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        fun ch(id: String, name: String, desc: String, imp: Int) = NotificationChannel(id, name, imp).apply { description = desc; setShowBadge(false) }
        nm.createNotificationChannels(listOf(
            // warnings people asked for: let them through with sound (Android lets each be quietened on its own)
            ch(ALERTS, str(R.string.severe_weather), str(R.string.warnings_watches_and_advisories_from_the), NotificationManager.IMPORTANCE_HIGH),
            ch(DAILY, str(R.string.daily_forecast), str(R.string.the_day_ahead_each_morning_at), NotificationManager.IMPORTANCE_DEFAULT),
            // the weather now, kept in the shade: no sound, no pop-up, no badge
            ch(CURRENT, str(R.string.current_conditions), str(R.string.the_weather_now_where_you_are), NotificationManager.IMPORTANCE_LOW),
            ch(RAIN, str(R.string.rain_soon), str(R.string.when_rain_or_snow_is_about), NotificationManager.IMPORTANCE_DEFAULT),
            ch(AIR, str(R.string.air_quality_2), str(R.string.when_the_air_is_unhealthy_where), NotificationManager.IMPORTANCE_DEFAULT),
            ch(UV, str(R.string.uv_index_2), str(R.string.when_uv_is_very_high_where), NotificationManager.IMPORTANCE_DEFAULT),
            ch(POLLEN, str(R.string.pollen), str(R.string.when_pollen_is_high_where_you), NotificationManager.IMPORTANCE_DEFAULT),
        ))
    }

    fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Opens a place in the app (and one of its alerts, when given). */
    fun openPlace(ctx: Context, p: Place, alert: String? = null): PendingIntent = PendingIntent.getActivity(
        ctx, (p.id + (alert ?: "")).hashCode(),
        Intent(ctx, MainActivity::class.java).setAction(MainActivity.OPEN_PLACE).putExtra("place", p.id).putExtra("alert", alert)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun alert(ctx: Context, p: Place, a: WeatherAlert) {
        if (!allowed(ctx)) return
        val n = android.app.Notification.Builder(ctx, ALERTS)
            .setSmallIcon(R.drawable.sym_warning)
            .setContentTitle(a.event).setContentText(a.headline.ifBlank { a.area })
            .setStyle(android.app.Notification.BigTextStyle().bigText(a.headline.ifBlank { a.area }))
            .setSubText(p.name).setCategory(android.app.Notification.CATEGORY_EVENT)
            .setContentIntent(openPlace(ctx, p, a.id)).setAutoCancel(true)
            // (gone when the alert ends: it stayed in the shade, then opened a page saying it had ended)
            .apply { (a.ends ?: a.expires)?.let { end -> setTimeoutAfter((end * 1000 - System.currentTimeMillis()).coerceAtLeast(60_000)) } }
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify("alert", a.id.hashCode(), n)
    }

    /** A notice about the day ([channel]: Rain Soon, Air Quality, UV, Pollen), one of each showing at a time ([tag]). */
    fun notice(ctx: Context, channel: String, tag: String, p: Place, title: String, text: String, icon: Int) {
        if (!allowed(ctx)) return
        val n = android.app.Notification.Builder(ctx, channel)
            .setSmallIcon(icon).setContentTitle(title).setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setSubText(p.name).setContentIntent(openPlace(ctx, p)).setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(tag, 1, n)
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()

    /**
     * Current Conditions: the quiet notification that stays, with My Location's weather now ("52° · Drizzle", its
     * high, low and feels like), posted or brought up to date from what's saved, or taken away when it's switched off
     * or there's nothing to show. Cheap, off the main thread: called whenever My Location's forecast or the settings
     * change (as the widgets are).
     */
    fun refreshCurrent(ctx: Context) {
        val app = ctx.applicationContext
        worker.execute {
            runCatching {
                val nm = app.getSystemService(NotificationManager::class.java)
                val d = com.jlees.miweather.weather.WeatherData.get(app)
                val s = d.settings
                val p = com.jlees.miweather.weather.notifyPlace(d.places.places)
                val f = p?.let { d.data.forecasts[it.id] }
                if (!s.currentConditions || p == null || f == null || !allowed(app)) { nm.cancel("current", 1); return@runCatching }
                val u = s.units()
                val now = System.currentTimeMillis()
                val c = f.current; val cond = com.jlees.miweather.weather.condition(c.code)
                val day = f.days[com.jlees.miweather.weather.todayIndex(f, now / 1000)]
                val text = str(R.string.h_x_l_x_feels_x, u.t(day.hi), u.t(day.lo), u.t(c.feels)) +
                    (if (now - f.fetchedAt > 3 * 3_600_000L) " · " + com.jlees.miweather.weather.updatedAgo(f.fetchedAt, now) else "")
                val n = android.app.Notification.Builder(app, CURRENT)
                    .setSmallIcon(com.jlees.miweather.ui.common.SymbolRes[cond.symbol(c.isDay)] ?: R.drawable.sym_partly_cloudy_day)
                    .setContentTitle("${u.t(c.temp)} · ${cond.label}").setContentText(text).setSubText(p.name)
                    .setOngoing(true).setLocalOnly(true).setOnlyAlertOnce(true).setShowWhen(false).setCategory(android.app.Notification.CATEGORY_STATUS)
                    .setContentIntent(openPlace(app, p))
                    .build()
                nm.notify("current", 1, n)
            }
        }
    }

    fun daily(ctx: Context, p: Place, title: String, text: String, icon: Int) {
        if (!allowed(ctx)) return
        val n = android.app.Notification.Builder(ctx, DAILY)
            .setSmallIcon(icon).setContentTitle(title).setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setSubText(p.name).setContentIntent(openPlace(ctx, p)).setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify("daily", 1, n)
    }
}

/**
 * Turning a notification on: asks for notifications (Android 13+) with mi.'s question first, then Android's prompt.
 * [onResult] says whether it can work. Refused for good, mi. says notifications are off and offers Android's notification
 * settings for the app; back with them on, [onResult] hears yes and the switch goes on.
 */
@Composable
fun rememberNotifyAsk(vm: WeatherViewModel): ((onResult: (Boolean) -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val pending = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    val ask = com.jlees.miweather.rememberScreenAsk(vm)
    val activity = ctx as? android.app.Activity
    val toSettings = com.jlees.miweather.location.rememberSettingsAsk(vm)
    val prompt = remember(activity) { com.jlees.miweather.location.PermissionAsk(vm, activity) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val waiting = pending[0]; pending[0] = null
        if (!granted && Build.VERSION.SDK_INT >= 33 && prompt.blocked(Manifest.permission.POST_NOTIFICATIONS))
            toSettings(str(R.string.notifications_off_title), str(R.string.notifications_off_message),
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName), { Notify.allowed(ctx) }) { waiting?.invoke(it) }
        else waiting?.invoke(granted)
    }
    return remember(launcher) {
        { onResult ->
            if (Notify.allowed(ctx)) onResult(true)
            else ask(Ask(str(R.string.allow_notifications), str(R.string.mi_weather_needs_to_send_notifications), str(R.string.allow), cancel = str(R.string.not_now)) {
                pending[0] = onResult; prompt.launch(launcher, Manifest.permission.POST_NOTIFICATIONS)
            })
        }
    }
}

/**
 * On Android 12+ alarms on the minute are a setting of their own (off by default from Android 14): without it the Daily
 * Forecast can come up to an hour late, so it's offered once, when the Daily Forecast is switched on. Allowed, Android
 * tells the app (BootReceiver), which sets the alarm again on the minute.
 */
fun offerExactAlarms(ctx: Context, vm: WeatherViewModel) {
    if (Build.VERSION.SDK_INT < 31 || ctx.getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()) return
    // (the app's context, not the screen's: the ask outlives a screen made again)
    val app = ctx.applicationContext
    vm.ask = Ask(
        str(R.string.allow_alarms),
        str(R.string.with_alarms_allowed_the_daily_forecast),
        str(R.string.allow), cancel = str(R.string.not_now),
    ) { runCatching { app.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}
