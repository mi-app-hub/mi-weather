package com.jlees.miweather

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.jlees.miweather.data.Settings
import com.jlees.miweather.weather.WeatherData
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WeatherDataTest {
    // a notification switched on is posted at once, before the settings are saved: it must see the switch on
    @Test fun theWidgetAndNotificationsGoByTheAppsSettingsBeforeTheyreSaved() {
        val app: Application = ApplicationProvider.getApplicationContext()
        WeatherData.live = Settings(currentConditions = true)
        try { assertTrue(WeatherData.get(app).settings.currentConditions) } finally { WeatherData.live = null }
    }
}
