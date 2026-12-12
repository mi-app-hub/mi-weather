// The one screen: the forecast (home), and over it the sheets (places, radar, the details of a forecast; Settings),
// menus, dialogs and notices.
package com.jlees.miweather.ui

import com.jlees.miweather.R

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.jlees.miweather.Page
import com.jlees.miweather.Sheet
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.data.PanArea
import com.jlees.miweather.data.pans
import com.jlees.miweather.home.HomeScreen
import com.jlees.miweather.home.MainBarButtons
import com.jlees.miweather.home.homeTopColor
import com.jlees.miweather.onboarding.Walkthrough
import com.jlees.miweather.pages.PagesView
import com.jlees.miweather.pages.pageTitle
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.ui.settings.SettingsView
import kotlinx.coroutines.launch

@Composable
fun App(vm: WeatherViewModel, activity: Activity) = MiTheme(vm.settings, activity) {
    val s = vm.settings
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    // the home-screen icon follows Look & Feel › App Icon (App only shows once the settings have loaded, so a restored
    // backup's pick applies too); off the main thread, as it asks the package manager
    LaunchedEffect(s.appIcon) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.jlees.miweather.applyAppIcon(activity.applicationContext, s.appIcon) } }
    val density = LocalDensity.current
    val d = density.density
    val imeInsets = WindowInsets.ime
    val imeDp = { imeInsets.getBottom(density) / d }
    val statusDp = maxOf(WindowInsets.statusBars.getTop(density), WindowInsets.displayCutout.getTop(density)) / d
    val navDp = WindowInsets.navigationBars.getBottom(density) / d

    // the status bar takes the colour of what fills the top of the screen: a sheet, or the sky over the forecast
    val topColor = if (vm.sheet != Sheet.NONE) ui.cs.surfaceContainerLow else homeTopColor(vm)
    val darkIcons = topColor.luminance() > 0.5f
    LaunchedEffect(s.showStatusBar, ui.isDark, s.rotateScreen, darkIcons) {
        val ctl = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        ctl.isAppearanceLightStatusBars = darkIcons
        ctl.isAppearanceLightNavigationBars = !ui.isDark
        ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (s.showStatusBar) ctl.show(WindowInsetsCompat.Type.statusBars()) else ctl.hide(WindowInsetsCompat.Type.statusBars())
        activity.requestedOrientation = if (s.rotateScreen) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    // ---- sheets slide in from their side, as their buttons and the Pill's swipes sit: your places from the left,
    // Settings and opened details from the right, the radar and adding a place up from the bottom. sheetX is the
    // offset in screen widths or heights (-1 left, 0 shown, 1 right or below).
    val sheetX = remember { Animatable(1f) }
    var sheetShown by remember { mutableStateOf(Sheet.NONE) }
    var side by remember { mutableFloatStateOf(1f) }
    var fromBottom by remember { mutableStateOf(false) }
    LaunchedEffect(vm.sheet) {
        // already shown: the Pill's swipe is pulling it in with the finger
        if (vm.sheet != Sheet.NONE && sheetShown != vm.sheet) {
            side = sideOf(vm); fromBottom = vm.sheet == Sheet.PAGES && vm.pagesUp
            sheetShown = vm.sheet; sheetX.snapTo(side); sheetX.animateTo(0f, Motion.switcher)
        }
    }
    fun closeSheet(speed: Float? = null) = scope.launch {
        // (never with a speed back the way it came, whoever closes it: it wobbled as it turned)
        if (speed == null) sheetX.animateTo(side, Motion.exit(200)) else sheetX.animateTo(side, Motion.switcher, initialVelocity = side * speed.coerceAtLeast(0f))
        vm.sheet = Sheet.NONE; sheetShown = Sheet.NONE; vm.settingsSearch = ""; vm.sheetClosed()
    }
    // closed from inside (Back on the first page, a place opened from the list): it slides away as Back would
    LaunchedEffect(vm.sheet) { if (vm.sheet == Sheet.NONE && sheetShown != Sheet.NONE) closeSheet() }
    // a swipe on the home Pill pulls a sheet in with the finger ([p]: 0..1 open), then settles it open or shut
    val dragSheet: (Page?, Float) -> Unit = { page, p ->
        val view = if (page == null) Sheet.SETTINGS else Sheet.PAGES
        if (sheetShown != view) {
            if (page != null) vm.open(page, up = page == Page.Radar) else vm.sheet = Sheet.SETTINGS
            side = sideOf(vm); fromBottom = vm.sheet == Sheet.PAGES && vm.pagesUp; sheetShown = view
        }
        scope.launch { sheetX.snapTo(side * (1f - p)) }
    }
    // ([speed]: toward open, in sheets a second: a fling keeps its speed as the sheet settles, mi-brand §4)
    val releaseSheet: (Boolean, Float) -> Unit = { open, speed ->
        if (open) scope.launch { sheetX.animateTo(0f, Motion.switcher, initialVelocity = -side * speed.coerceAtLeast(0f)) }
        else closeSheet((-speed).coerceAtLeast(0f))
    }

    // My Location's permission ask: made here, where it outlives any menu that opens it (see LocalLocationAsk)
    val askLocation = com.jlees.miweather.location.rememberLocationAsk(vm)

    // Back closes the top layer first: a dialog (its own handler), then a page, then the sheet
    // (and while a sheet closed from inside is still sliding out: Back then went to the system, and the app left)
    BackHandler(vm.sheet != Sheet.NONE || sheetShown != Sheet.NONE) {
        if (vm.sheet == Sheet.NONE) { closeSheet(); return@BackHandler } // (on its way out, or left showing by a cut-short close: shut)
        if (vm.sheet == Sheet.PAGES && vm.pages.size > 1) vm.back() else closeSheet()
    }

    CompositionLocalProvider(com.jlees.miweather.location.LocalLocationAsk provides askLocation) { Box(Modifier.fillMaxSize()) {
        Box(Modifier.size(1.dp).focusable()) // focus sink: keeps Compose from handing focus to a search field
        // what's covered is hidden from TalkBack: under a sheet, a dialog, What's New or the walkthrough, its swipes no
        // longer walk into the home page
        val overlay = vm.ask != null || vm.whatsNew.notes != null || !s.walkthroughSeen
        val covered = sheetShown != Sheet.NONE || overlay
        // (wholly behind a sheet that's come to rest: its sky and temperature stop moving, unseen; they go on as it's pulled away)
        // (or under the walkthrough, which covers it whole: its sky went on at 60 a second there, unseen)
        val walkthrough = !s.walkthroughSeen
        val homeCovered by remember(walkthrough) { derivedStateOf { walkthrough || (sheetShown != Sheet.NONE && sheetX.value == 0f) } }
        Box(if (covered) Modifier.clearAndSetSemantics {} else Modifier) {
            CompositionLocalProvider(LocalPan provides s.pans(PanArea.WEATHER), com.jlees.miweather.home.LocalHomeCovered provides homeCovered) { HomeScreen(vm, statusDp, navDp, imeDp, dragSheet, releaseSheet) }
        }

        if (sheetShown != Sheet.NONE) Box(Modifier.fillMaxSize().zIndex(160f).then(
            // (a pane, announced by its title; hidden in turn under a dialog)
            if (overlay) Modifier.clearAndSetSemantics {}
            else Modifier.semantics { paneTitle = if (sheetShown == Sheet.SETTINGS) str(R.string.settings) else vm.pages.lastOrNull()?.let { pageTitle(vm, it) } ?: "" },
        )) { CompositionLocalProvider(LocalPan provides s.pans(PanArea.SETTINGS)) {
            OverlaySheet(
                sheetX, statusDp, imeDp, { closeSheet() },
                // swiping its search Pill pushes it back out the way it came, with the finger
                backTowardEnd = side > 0, fromBottom = fromBottom,
                onBackDrag = { p -> scope.launch { sheetX.snapTo(side * p) } },
                onBackRelease = { close, speed -> if (close) closeSheet(speed) else scope.launch { sheetX.animateTo(0f, Motion.switcher) } },
                // its search Pill grows out of the home bar's Pill as it slides in, and back into it as it slides out
                morphFrom = { vm.barPill },
                morphContent = { MainBarButtons({}, {}, {}) },
                header = {
                    when {
                        // (each title a heading to TalkBack)
                        sheetShown == Sheet.SETTINGS -> Txt(str(R.string.settings), 28f, ui.cs.onSurface, ui.extrabold, Modifier.semantics { heading() }, maxLines = 1)
                        // a page further in: a back arrow and a smaller title, as Settings' sections have
                        vm.pages.size > 1 -> Row(Modifier.offset(x = (-16).dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { vm.back() }) { Sym("arrow_back", 24f, ui.cs.onSurface, label = str(R.string.back)) }
                            Txt(vm.pages.last().let { pageTitle(vm, it) }, 22f, ui.cs.onSurface, ui.bold, Modifier.padding(start = 4.dp).semantics { heading() }, maxLines = 1)
                        }
                        else -> Txt(vm.pages.lastOrNull()?.let { pageTitle(vm, it) } ?: "", 28f, ui.cs.onSurface, ui.extrabold, Modifier.semantics { heading() }, maxLines = 1)
                    }
                },
            ) {
                when (sheetShown) {
                    Sheet.SETTINGS -> SettingsView(vm)
                    Sheet.PAGES -> CompositionLocalProvider(LocalListPan provides s.pans(PanArea.PLACES)) { PagesView(vm) }
                    Sheet.NONE -> {}
                }
            }
        } }

        // pop-ups and notices pan as Settings does (the place they belong to is wherever they opened)
        // (under the walkthrough, hidden from TalkBack too: an update's ask could come up beneath it)
        CompositionLocalProvider(LocalPan provides s.pans(PanArea.SETTINGS)) { Box(Modifier.fillMaxSize().zIndex(400f).then(if (!s.walkthroughSeen) Modifier.clearAndSetSemantics {} else Modifier)) {
            Dialogs(vm)
            com.jlees.miweather.update.WhatsNewDialog(vm)
            UndoBar(Notices.current, onTimeout = { Notices.current = null }, Modifier.align(Alignment.BottomCenter).zIndex(400f).padding(bottom = (maxOf(navDp, 0f) + 92).dp).imePadding())
        } }
        Walkthrough(vm)
    } }
}

/**
 * The side a sheet comes in from (and leaves by), matching its button and swipe on the main bar: your places from the
 * left (the left edge button, a swipe right), Settings and opened details from the right; the radar and adding a place
 * come up from the bottom (OverlaySheet's own direction when [WeatherViewModel.pagesUp]).
 */
private fun sideOf(vm: WeatherViewModel) = if (vm.sheet == Sheet.PAGES && vm.pages.firstOrNull() == Page.Places) -1f else 1f
