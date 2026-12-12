// Asking for location the first time My Location is used: mi.'s question first ("Allow mi. Weather to use your
// location?"), then Android's prompt. Refused for good, mi. says what's off and offers Android's settings for the app
// (never opened without that word first), and coming back with it allowed finishes what was asked.
// The launcher lives in App, which is always on screen: one made inside a menu would be gone (menus close as their row is
// tapped) by the time the question is answered, and launching it then crashes. Everything else asks through
// [LocalLocationAsk].
package com.jlees.miweather.location

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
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
    val toSettings = rememberSettingsAsk(vm)
    val prompt = remember(activity) { PermissionAsk(vm, activity) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.relocate()
        else if (prompt.blocked(Manifest.permission.ACCESS_COARSE_LOCATION))
            toSettings(str(R.string.location_off_title), str(R.string.location_off_message), appSettings(ctx), { Locate.allowed(ctx) }) { if (it) vm.relocate() }
        else Notices.show(str(R.string.search_for_a_place_instead))
    }
    return remember(launcher) {
        {
            if (Locate.allowed(ctx)) vm.relocate()
            else ask(Ask(
                str(R.string.allow_mi_weather_to_use_your),
                str(R.string.only_to_show_the_weather_where),
                str(R.string.allow), cancel = str(R.string.not_now),
            ) { prompt.launch(launcher, Manifest.permission.ACCESS_COARSE_LOCATION) })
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
    val toSettings = rememberSettingsAsk(vm)
    val activity = ctx as? android.app.Activity
    val prompt = remember(activity) { PermissionAsk(vm, activity) }
    fun done(ok: Boolean) { pending[0]?.invoke(ok); pending[0] = null }
    // Android won't ask again: mi.'s word and Android's settings, the answer waiting till the person's back (all the time,
    // or at least while using the app: a notification goes by that). Location itself refused, the word asks for "Allow all
    // the time" as well (it said "while using the app", and doing just that left Update My Location off)
    fun refused(perm: String) {
        if (!prompt.blocked(perm)) { done(false); return }
        val waiting = pending[0]; pending[0] = null
        toSettings(str(R.string.location_always_off_title), str(R.string.location_always_off_message), appSettings(ctx), { Locate.allowed(ctx) }) { waiting?.invoke(it && Locate.allowedAlways(ctx)) }
    }
    val always = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) done(true) else refused(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    }
    val coarse = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) refused(Manifest.permission.ACCESS_COARSE_LOCATION)
        else if (android.os.Build.VERSION.SDK_INT < 29) done(true)
        else prompt.launch(always, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    }
    return remember(always, coarse) {
        { onResult ->
            if (Locate.allowedAlways(ctx)) onResult(true)
            else ask(Ask(
                str(R.string.allow_location_all_the_time),
                str(R.string.so_my_location_stays_where_you) +
                    str(R.string.it_s_still_rounded_to_about) +
                    if (android.os.Build.VERSION.SDK_INT >= 30) str(R.string.android_will_open_its_settings_choose) else "",
                str(R.string.allow), cancel = str(R.string.not_now),
                // (Not Now: no location all the time, said so, so a notification switch goes by My Location's last fix)
                onCancel = { onResult(false) },
            ) {
                pending[0] = onResult
                if (!Locate.allowed(ctx)) prompt.launch(coarse, Manifest.permission.ACCESS_COARSE_LOCATION)
                else prompt.launch(always, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            })
        }
    }
}

/**
 * Whether Android won't show its prompt for a permission again, from whether it wanted it explained ("rationale") just
 * before the prompt and just after the refusal: it had and doesn't now ("Don't allow" for the last time), or it didn't
 * either time though it's been asked for before (no prompt shown at all). A first prompt dismissed with Back is refused
 * with no explanation wanted too, and isn't blocked.
 */
fun permissionBlocked(rationaleBefore: Boolean, rationaleAfter: Boolean, askedBefore: Boolean) = !rationaleAfter && (rationaleBefore || askedBefore)

/**
 * Android's prompt for a permission, launched noting what [blocked] needs to read a refusal rightly: whether Android
 * wanted it explained just before, and whether it had been asked for on this phone ([com.jlees.miweather.data.Settings.permissionsAsked]).
 */
class PermissionAsk(private val vm: WeatherViewModel, private val activity: android.app.Activity?) {
    private var before = false
    private var asked = false
    fun launch(launcher: androidx.activity.result.ActivityResultLauncher<String>, perm: String) {
        before = activity?.shouldShowRequestPermissionRationale(perm) == true
        asked = perm in vm.settings.permissionsAsked
        if (!asked) vm.updateSettings { copy(permissionsAsked = permissionsAsked + perm) }
        launcher.launch(perm)
    }
    /** After [perm] was refused: whether Android won't ask again, so only its settings can allow it. */
    fun blocked(perm: String) = activity != null && permissionBlocked(before, activity.shouldShowRequestPermissionRationale(perm), asked)
}

/** Android's page for mi. Weather (its permissions). */
fun appSettings(ctx: android.content.Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}"))

/**
 * A permission Android won't ask for again: mi.'s own word on what's off ([title], [message]) with Open Settings, which
 * opens [intent] (Android's page for the app, or its notifications); never Android's settings without that word first.
 * Back in the app ([allowed] checked as it comes to the front again), [onResult] hears whether it's allowed now, so a
 * switch finishes turning on; Not Now, it hears no (a notification goes on without location all the time, by the last fix).
 */
@Composable
fun rememberSettingsAsk(vm: WeatherViewModel): (title: String, message: String, intent: Intent, allowed: () -> Boolean, onResult: (Boolean) -> Unit) -> Unit {
    val ctx = LocalContext.current
    val ask = com.jlees.miweather.rememberScreenAsk(vm)
    val waiting = remember { arrayOfNulls<Pair<() -> Boolean, (Boolean) -> Unit>>(1) }
    LifecycleResumeEffect(Unit) {
        waiting[0]?.let { (allowed, onResult) -> waiting[0] = null; onResult(allowed()) }
        onPauseOrDispose {}
    }
    return remember(ask) {
        { title, message, intent, allowed, onResult ->
            ask(Ask(title, message, str(R.string.open_settings), cancel = str(R.string.not_now), onCancel = { onResult(false) }) {
                if (runCatching { ctx.startActivity(intent) }.isSuccess) waiting[0] = allowed to onResult else onResult(false)
            })
        }
    }
}
