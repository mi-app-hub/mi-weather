// Asking for location the first time My Location is used: mi.'s question first ("Allow mi. Weather to use your
// location?"), then Android's prompt. Refused for good, Android's settings for the app open (the user just asked for it).
// The launcher lives in App, which is always on screen: one made inside a menu would be gone (menus close as their row is
// tapped) by the time the question is answered, and launching it then crashes. Everything else asks through
// [LocalLocationAsk].
package com.jlees.miweather.location

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.jlees.miweather.Ask
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.common.Notices

/** Add or update My Location, asking for permission first when it has to (provided by App). */
val LocalLocationAsk = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

/** What [LocalLocationAsk] provides: called once, in App. */
@Composable
fun rememberLocationAsk(vm: WeatherViewModel): () -> Unit {
    val ctx = LocalContext.current
    val activity = ctx as? android.app.Activity
    val ask = com.jlees.miweather.rememberScreenAsk(vm)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.relocate()
        else if (activity != null && !activity.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION))
            runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}"))) }
        else Notices.show("Search for a place instead")
    }
    return remember(launcher) {
        {
            if (Locate.allowed(ctx)) vm.relocate()
            else ask(Ask(
                "Allow mi. Weather to Use Your Location?",
                "Only to show the weather where you are. It's rounded to about a kilometer and never kept anywhere but your phone.",
                "Allow", cancel = "Not Now",
            ) { launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) })
        }
    }
}

/**
 * Settings › Update My Location switched on: location "all the time", so My Location follows you while the app is closed.
 * mi.'s question first, then Android's: the location permission when it isn't there yet, then the background one (from
 * Android 11 that opens Android's settings, where the person picks "Allow all the time"). [onResult] says whether it can.
 */
@Composable
fun rememberBackgroundLocationAsk(vm: WeatherViewModel): ((onResult: (Boolean) -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val pending = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    val ask = com.jlees.miweather.rememberScreenAsk(vm)
    fun done(ok: Boolean) { pending[0]?.invoke(ok); pending[0] = null }
    val always = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { done(it) }
    val coarse = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) done(false)
        else if (android.os.Build.VERSION.SDK_INT < 29) done(true)
        else always.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    }
    return remember(always, coarse) {
        { onResult ->
            if (Locate.allowedAlways(ctx)) onResult(true)
            else ask(Ask(
                "Allow Location All the Time?",
                "So My Location stays where you are while mi. Weather is closed, for the widget and your notifications. " +
                    "It's still rounded to about a kilometer, and only sent to the weather services for your forecast." +
                    if (android.os.Build.VERSION.SDK_INT >= 30) " Android will open its settings: choose Allow all the time." else "",
                "Allow", cancel = "Not Now",
                // (Not Now: no location all the time, said so, so a notification switch goes by My Location's last fix)
                onCancel = { onResult(false) },
            ) {
                pending[0] = onResult
                if (!Locate.allowed(ctx)) coarse.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                else always.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            })
        }
    }
}
