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
        addPlaceShortcut()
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

    /** "Add Place" on the app icon (long-press it), opening what the + opens. */
    private fun addPlaceShortcut() {
        val sm = getSystemService(android.content.pm.ShortcutManager::class.java) ?: return
        if (sm.dynamicShortcuts.any { it.id == "add_place" }) return
        sm.dynamicShortcuts = listOf(
            android.content.pm.ShortcutInfo.Builder(this, "add_place").setShortLabel("Add Place")
                .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.shortcut_add))
                .setIntent(Intent(ADD_PLACE, null, this, MainActivity::class.java)).build(),
        )
    }

    override fun onStart() { super.onStart(); vm.visible = true }
    override fun onStop() { vm.visible = false; vm.saveNow(); super.onStop() }

    companion object {
        const val OPEN_PLACE = "com.jlees.miweather.OPEN_PLACE"
        const val ADD_PLACE = "com.jlees.miweather.ADD_PLACE"
    }
}
