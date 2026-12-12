// The home-screen icon's look (Look & Feel › App Icon): the cloud on its near-black background (Dark) or a near-white
// one (Light). Android takes an app's home-screen icon from its launcher entry, so the manifest has one entry per look
// (AppIconDark, AppIconLight, both opening LaunchActivity), and the one picked is the one turned on.
package com.jlees.miweather

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.jlees.miweather.data.AppIconStyle

/** The launcher entry (manifest activity-alias) that shows [style]'s icon. */
private fun entryOf(ctx: Context, style: AppIconStyle) = ComponentName(ctx.packageName, MainActivity::class.java.name.substringBeforeLast('.') + when (style) {
    AppIconStyle.DARK -> ".AppIconDark"
    AppIconStyle.LIGHT -> ".AppIconLight"
})

/** The entry the launcher shows now: Dark until another has been turned on (the manifest's default). */
private fun shownEntry(ctx: Context): ComponentName {
    val light = entryOf(ctx, AppIconStyle.LIGHT)
    return if (ctx.packageManager.getComponentEnabledSetting(light) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) light else entryOf(ctx, AppIconStyle.DARK)
}

/**
 * Turns on [style]'s launcher entry and off the other's. The new one goes on first, and the other goes off only once it
 * has, so mi. Weather always has an icon. It runs at every launch, off the main thread where nothing would catch a
 * failure: a phone that refuses (a maker's launcher, a package manager mid-update) keeps the icon it had, and the app
 * opens as usual. [set] is Android's switch (a test can make it fail).
 */
fun applyAppIcon(
    ctx: Context, style: AppIconStyle,
    set: (ComponentName, Int) -> Unit = { c, state -> ctx.packageManager.setComponentEnabledSetting(c, state, PackageManager.DONT_KILL_APP) },
) {
    // Android ignores a setting that's already in place, so there's no need to read each one first
    val on = runCatching { set(entryOf(ctx, style), PackageManager.COMPONENT_ENABLED_STATE_ENABLED) }.isSuccess
    if (on) AppIconStyle.entries.filter { it != style }.forEach { runCatching { set(entryOf(ctx, it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED) } }
    // and the Add Place shortcut, under whichever entry is on (Android drops it with the entry it was under; it returns at
    // once when it's already in place). Without it the app works the same, so a refusal is let go
    runCatching { ctx.addPlaceShortcut() }
}

/** [style]'s icon colours: its background, and its foreground drawable (the cloud, the ring round its sun in that background). */
fun appIconLook(style: AppIconStyle): Pair<Color, Int> = when (style) {
    AppIconStyle.DARK -> Color(0xFF0D0D0F) to R.drawable.ic_launcher_foreground
    AppIconStyle.LIGHT -> Color(0xFFF5F5F7) to R.drawable.ic_launcher_foreground_light
}

/**
 * An app icon as the home screen shows it, [size] across: [foreground] (a 108dp adaptive-icon layer) on [background],
 * cut to a circle. The layer's 72dp visible part fills the circle, so it's drawn at 1.5 times [size].
 */
@Composable
fun AppIconPreview(foreground: Int, background: Color, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Image(painterResource(foreground), null, Modifier.requiredSize(size * 1.5f))
    }
}

/** "Add Place" on the app icon (long-press it), opening what the + opens, under the entry the launcher shows. */
fun Context.addPlaceShortcut() {
    val sm = getSystemService(ShortcutManager::class.java) ?: return
    val on = shownEntry(this)
    if (sm.dynamicShortcuts.any { it.id == "add_place" && it.activity == on }) return
    sm.dynamicShortcuts = listOf(
        ShortcutInfo.Builder(this, "add_place").setShortLabel(str(R.string.add_place)).setActivity(on)
            .setIcon(Icon.createWithResource(this, R.drawable.shortcut_add))
            .setIntent(Intent(MainActivity.ADD_PLACE, null, this, MainActivity::class.java)).build(),
    )
}

/** Where the launcher entries lead: straight on to MainActivity, in mi. Weather's own task. Android removes the task an
 *  entry opened when that entry is turned off, which would close mi. Weather the moment its icon is changed; this one's
 *  task is its own (manifest: taskAffinity "") and is gone as soon as it has handed on. */
class LaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
