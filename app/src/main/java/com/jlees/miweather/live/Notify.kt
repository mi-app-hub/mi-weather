// mi. Weather's notifications: a channel for each kind (so each can be turned off on its own), how each looks, and asking
// for permission the first time one is switched on.
package com.jlees.miweather.live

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

object Notify {
    const val ALERTS = "alerts"
    const val DAILY = "daily"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        fun ch(id: String, name: String, desc: String, imp: Int) = NotificationChannel(id, name, imp).apply { description = desc; setShowBadge(false) }
        nm.createNotificationChannels(listOf(
            // warnings people asked for: let them through with sound (Android lets each be quietened on its own)
            ch(ALERTS, "Severe weather", "Warnings, watches and advisories from the National Weather Service for your places", NotificationManager.IMPORTANCE_HIGH),
            ch(DAILY, "Daily forecast", "The day ahead, each morning at the time you choose", NotificationManager.IMPORTANCE_DEFAULT),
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
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify("alert", a.id.hashCode(), n)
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
 * [onResult] says whether it can work. Refused for good, Android's settings for the app open (the user just switched it on).
 */
@Composable
fun rememberNotifyAsk(vm: WeatherViewModel): ((onResult: (Boolean) -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val pending = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    val activity = ctx as? android.app.Activity
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && activity != null && Build.VERSION.SDK_INT >= 33 && !activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
            runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }
        pending[0]?.invoke(granted); pending[0] = null
    }
    return remember(launcher) {
        { onResult ->
            if (Notify.allowed(ctx)) onResult(true)
            else vm.ask = Ask("Allow Notifications?", "mi. Weather needs to send notifications to tell you about the weather at your places.", "Allow", cancel = "Not Now") {
                pending[0] = onResult; launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
