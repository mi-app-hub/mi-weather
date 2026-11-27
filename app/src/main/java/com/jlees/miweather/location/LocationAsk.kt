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
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.relocate()
        else if (activity != null && !activity.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION))
            runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}"))) }
        else Notices.show("Search for a place instead")
    }
    return remember(launcher) {
        {
            if (Locate.allowed(ctx)) vm.relocate()
            else vm.ask = Ask(
                "Allow mi. Weather to Use Your Location?",
                "Only to show the weather where you are. It's taken once each time, rounded to about a kilometre, and never kept anywhere but your phone.",
                "Allow", cancel = "Not Now",
            ) { launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
        }
    }
}
