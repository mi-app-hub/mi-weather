// How much of each outside service's limit this phone is using, for the usage rings (Settings › Usage, the radar's
// corner, under the forecast): every request [Http] sends is counted here by service; Open-Meteo's are weighed as it
// weighs them (OpenMeteoUse.kt). Services without a published limit (fair use) show their count alone.
package com.jlees.miweather.weather

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

/** A service the app talks to, how much of its limit is used ([share], 0 … 1; null: no set limit), and in words (equal when unchanged, so a ring redraws only when it moves). */
data class ApiUse(val name: String, val share: Float?, val used: String, val about: String, val count: Int = 0) {
    /** What the ring shows, said plainly: a share of a limit, or (no set limit, [count]) how many requests this phone has made. */
    val meaning: String get() = if (share == null) str(R.string.the_number_in_the_ring_x, count, name)
        else str(R.string.the_ring_is_how_much_of, name, used, (share * 100).toInt())
}

object ApiUses {
    private val sent = HashMap<String, ArrayDeque<Long>>()

    /** The service a host belongs to, as the rings name it (null: not one of the weather or map services). */
    fun serviceOf(host: String): String? = when {
        "open-meteo.com" in host -> OPEN_METEO
        "rainviewer.com" in host -> RAINVIEWER
        host == "api.met.no" -> MET_NORWAY
        host == "api.weather.gov" -> NWS_NAME
        "mesonet" in host && "iastate.edu" in host -> IOWA_STATE
        host == Gfs.HOST -> NOAA_GFS
        host == "api.github.com" -> GITHUB
        else -> null
    }

    /** A request just sent to [host]. */
    fun record(host: String) {
        val s = serviceOf(host) ?: return
        val now = System.currentTimeMillis()
        synchronized(sent) {
            val q = sent.getOrPut(s) { ArrayDeque() }
            q.addLast(now)
            while (q.isNotEmpty() && now - q.first() > OpenMeteoUse.DAY_MS) q.removeFirst()
        }
    }

    /** Requests sent to [service] in the last [ms]. */
    fun count(service: String, ms: Long): Int = synchronized(sent) {
        val since = System.currentTimeMillis() - ms
        sent[service]?.count { it > since } ?: 0
    }

    /** Each service's use now, in the order they matter to the app. */
    fun all(): List<ApiUse> = listOf(openMeteo(), rainViewer(), metNorway(), nws(), iowaState(), noaaGfs(), gitHub())

    fun openMeteo() = ApiUse(
        OPEN_METEO, OpenMeteoUse.share(),
        str(R.string.x_of_x_in_24_hours, String.format(com.jlees.miweather.ui.common.Words.locale, "%,d", OpenMeteoUse.used(OpenMeteoUse.DAY_MS).toInt()), String.format(com.jlees.miweather.ui.common.Words.locale, "%,d", OpenMeteoUse.PER_DAY)),
        str(R.string.the_forecast_air_quality_and_place) +
            str(R.string.data_make_10_000_calls_a) +
            str(R.string.those_this_phone_has_used_a) +
            str(R.string.on_the_same_network_count_too),
    )

    fun rainViewer(): ApiUse {
        val n = count(RAINVIEWER, 60_000)
        return ApiUse(
            RAINVIEWER, (n / Http.PER_MINUTE.toFloat()).coerceAtMost(1f), str(R.string.x_of_x_this_minute, n, Http.PER_MINUTE),
            str(R.string.with_settings_radar_source_set_to) +
                str(R.string.it_s_never_blocked_and_the) +
                str(R.string.minute_to_roll_over_new_places),
        )
    }

    fun metNorway() = ApiUse(
        MET_NORWAY, null, str(R.string.x_in_24_hours, count(MET_NORWAY, OpenMeteoUse.DAY_MS)), count = count(MET_NORWAY, OpenMeteoUse.DAY_MS), about =
        str(R.string.blend_averages_in_met_norway_s) +
            str(R.string.apps_to_keep_each_forecast_at),
    )

    fun nws() = ApiUse(
        NWS_NAME, null, str(R.string.x_in_24_hours, count(NWS_NAME, OpenMeteoUse.DAY_MS)), count = count(NWS_NAME, OpenMeteoUse.DAY_MS), about =
        str(R.string.us_alerts_and_with_blend_the) +
            str(R.string.app_asks_for_alerts_at_most) +
            str(R.string.storm_warnings_at_most_every_2),
    )

    fun iowaState() = ApiUse(
        IOWA_STATE, null, str(R.string.x_in_24_hours, count(IOWA_STATE, OpenMeteoUse.DAY_MS)), count = count(IOWA_STATE, OpenMeteoUse.DAY_MS), about =
        str(R.string.the_radar_s_pictures_settings_radar) +
            str(R.string.mesonet_noaa_s_nexrad_radar_and) +
            str(R.string.and_asks_apps_to_be_gentle) +
            str(R.string.rain_soon_read_the_same_pictures),
    )

    fun gitHub(): ApiUse {
        val n = count(GITHUB, OpenMeteoUse.HOUR_MS)
        return ApiUse(
            GITHUB, (n / 60f).coerceAtMost(1f), str(R.string.x_of_60_this_hour, n),
            str(R.string.checking_for_a_newer_version_of) +
                str(R.string.the_app_checks_at_most_every),
        )
    }

    const val IOWA_STATE = "Iowa State (NOAA)"
    // (names, the same in every language, and the keys the counts are kept by: a translated key restarted the count)
    const val RAINVIEWER = "RainViewer"
    const val GITHUB = "GitHub"
    const val NOAA_GFS = "NOAA GFS"

    fun noaaGfs() = ApiUse(
        NOAA_GFS, null, str(R.string.x_in_24_hours, count(NOAA_GFS, OpenMeteoUse.DAY_MS)), count = count(NOAA_GFS, OpenMeteoUse.DAY_MS), about =
        str(R.string.the_radar_s_forecast_maps_wind) +
            str(R.string.publishes_on_amazon_s_open_data) +
            str(R.string.so_moving_the_map_around_asks),
    )
}
