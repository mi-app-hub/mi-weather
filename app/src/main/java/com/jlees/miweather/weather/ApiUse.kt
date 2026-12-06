// How much of each outside service's limit this phone is using, for the usage rings (Settings › Usage, the radar's
// corner, under the forecast): every request [Http] sends is counted here by service; Open-Meteo's are weighed as it
// weighs them (OpenMeteoUse.kt). Services without a published limit (fair use) show their count alone.
package com.jlees.miweather.weather

/** A service the app talks to, how much of its limit is used ([share], 0 … 1; null: no set limit), and in words (equal when unchanged, so a ring redraws only when it moves). */
data class ApiUse(val name: String, val share: Float?, val used: String, val about: String) {
    /** What the ring shows, said plainly: a share of a limit, or (no set limit) how many requests this phone has made. */
    val meaning: String get() = if (share == null) "The number in the ring, ${used.substringBefore(' ')}, is how many requests this phone has made to $name in the last 24 hours (counted since the app last started). It has no set limit, so there's no share of one to show."
        else "The ring is how much of $name's limit is in use: $used (${(share * 100).toInt()}%)."
}

object ApiUses {
    private val sent = HashMap<String, ArrayDeque<Long>>()

    /** The service a host belongs to, as the rings name it (null: not one of the weather or map services). */
    fun serviceOf(host: String): String? = when {
        "open-meteo.com" in host -> OPEN_METEO
        "rainviewer.com" in host -> "RainViewer"
        host == "api.met.no" -> MET_NORWAY
        host == "api.weather.gov" -> NWS_NAME
        "mesonet" in host && "iastate.edu" in host -> IOWA_STATE
        host == Gfs.HOST -> NOAA_GFS
        host == "api.github.com" -> "GitHub"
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
        "${"%,d".format(OpenMeteoUse.used(OpenMeteoUse.DAY_MS).toInt())} of ${"%,d".format(OpenMeteoUse.PER_DAY)} in 24 hours",
        "The forecast, air quality and place search come from Open-Meteo, which lets each network (your Wi-Fi, or your phone's mobile " +
            "data) make 10,000 calls a day, 5,000 an hour and 600 a minute, counting big requests as several. The ring shows the most of " +
            "those this phone has used. A forecast refresh counts about 5.5, and the app refreshes at most every 15 minutes. Other phones " +
            "on the same network count too, and this phone can't see them.",
    )

    fun rainViewer(): ApiUse {
        val n = count("RainViewer", 60_000)
        return ApiUse(
            "RainViewer", (n / Http.PER_MINUTE.toFloat()).coerceAtMost(1f), "$n of ${Http.PER_MINUTE} this minute",
            "With Settings › Radar › Source set to RainViewer, the radar's pictures, worldwide, come from RainViewer, which lets each network ask for 100 a minute. The radar keeps itself to 90, so " +
                "it's never blocked, and the ring shows how much of those 90 this minute has used. When it's full, the radar waits for the " +
                "minute to roll over: new places can take a little longer to fill in. Places you've looked at before come from your phone.",
        )
    }

    fun metNorway() = ApiUse(
        MET_NORWAY, null, "${count(MET_NORWAY, OpenMeteoUse.DAY_MS)} in 24 hours",
        "Blend averages in MET Norway's forecast, and it stands in when Open-Meteo can't be had. It has no set daily limit; its terms ask " +
            "apps to keep each forecast at least 3 hours outside the Nordic countries, which the app does, so each place asks at most 8 times a day.",
    )

    fun nws() = ApiUse(
        NWS_NAME, null, "${count(NWS_NAME, OpenMeteoUse.DAY_MS)} in 24 hours",
        "US alerts, and with Blend the US hourly forecast, come from the National Weather Service. It has no set limit (fair use); the " +
            "app asks for alerts at most every 10 minutes and the forecast at most hourly, for US places only, and for the radar's " +
            "storm warnings at most every 2 minutes while it's open over the US.",
    )

    fun iowaState() = ApiUse(
        IOWA_STATE, null, "${count(IOWA_STATE, OpenMeteoUse.DAY_MS)} in 24 hours",
        "The radar's pictures (Settings › Radar › Source › NOAA, the default) come from Iowa State University's Iowa Environmental " +
            "Mesonet: NOAA's NEXRAD radar and HRRR forecast for the lower 48 states. It has no set limit, but it's a university's server " +
            "and asks apps to be gentle, so the radar asks only for what's on screen, and nothing outside the lower 48. Rain Arrival and " +
            "Rain Soon read the same pictures round a place, only when its forecast already expects rain or snow.",
    )

    fun gitHub(): ApiUse {
        val n = count("GitHub", OpenMeteoUse.HOUR_MS)
        return ApiUse(
            "GitHub", (n / 60f).coerceAtMost(1f), "$n of 60 this hour",
            "Checking for a newer version of mi. Weather asks GitHub, which allows 60 requests an hour per network without an account. " +
                "The app checks at most every 12 hours, and when you tap Check for Updates.",
        )
    }

    const val IOWA_STATE = "Iowa State (NOAA)"
    const val NOAA_GFS = "NOAA GFS"

    fun noaaGfs() = ApiUse(
        NOAA_GFS, null, "${count(NOAA_GFS, OpenMeteoUse.DAY_MS)} in 24 hours",
        "The radar's forecast maps (wind, temperature, pressure) come from NOAA's GFS forecast, which NOAA " +
            "publishes on Amazon's open data, free, with no set limit. Each 3 hours of a map is the whole world's in a small piece or two, " +
            "so moving the map around asks for nothing more.",
    )
}
