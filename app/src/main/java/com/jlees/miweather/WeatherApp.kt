// The app's process: set up before anything else runs in it (the screen, the background check, a widget, an alarm).
package com.jlees.miweather

import android.app.Application

class WeatherApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // (the words, in the app's language: everything that shows text asks Words for it)
        com.jlees.miweather.ui.common.Words.init(this)
        // (and the language pack chosen, if one is: its words and its dates from the first screen on)
        com.jlees.miweather.data.Languages.apply(this)
    }
}
