package com.jlees.miweather

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.jlees.miweather.live.Notify
import com.jlees.miweather.ui.App

class MainActivity : ComponentActivity() {
    private val vm: WeatherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { !vm.ready }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Notify.channels(this)
        vm.start()
        if (savedInstanceState == null) handle(intent)
        com.jlees.miweather.ui.common.AnimationScale.refresh(this) // (read before the first frame, not while composing it)
        setContent { if (vm.ready) App(vm, this) }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    /** A notification or the widget opening a place (or one of its alerts), or the Add Place shortcut. */
    private fun handle(i: Intent?) {
        when (i?.action) {
            OPEN_PLACE -> {
                val id = i.getStringExtra("place") ?: return
                val alert = i.getStringExtra("alert")
                // the stores may still be loading: wait for them, then go
                vm.whenReady {
                    if (vm.places[id] == null) return@whenReady
                    vm.open(id)
                    if (alert != null) vm.open(Page.AlertPage(id, alert))
                }
            }
            ADD_PLACE -> vm.whenReady { vm.open(Page.AddPlace, up = true) }
        }
    }

    override fun onStart() { super.onStart(); started = true; vm.visible = true; com.jlees.miweather.radar.smooth.Blobs.background = false }

    // gone to the background: the radar's memory let go (what's on the phone stays, and refills it)
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) com.jlees.miweather.radar.trimRadarMemory()
    }
    override fun onResume() { super.onResume(); com.jlees.miweather.ui.common.AnimationScale.refresh(this) }
    override fun onStop() { started = false; vm.visible = false; vm.saveNow(); super.onStop() }

    companion object {
        /** Whether the app's on screen: the background check, in a process with no screen, lets the radar's memory go after it. */
        @Volatile var started = false
        const val OPEN_PLACE = "com.jlees.miweather.OPEN_PLACE"
        const val ADD_PLACE = "com.jlees.miweather.ADD_PLACE"
    }
}
