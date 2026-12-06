// How much of Open-Meteo's free limit this phone has used: Open-Meteo allows 10,000 calls a day, 5,000 an hour and 600 a
// minute per network, and weighs each request by what it asks for (a call per 10 variables and per two weeks of data,
// at least one: its pricing page). Each request the app sends is counted here with its weight, over a rolling day, kept
// in a small file so it survives the app closing (files/openmeteo-use.txt: a time and a weight a line, nothing else).
// Only this phone's requests are known: other phones on the same network count against the same limit.
package com.jlees.miweather.weather

import java.io.File

object OpenMeteoUse {
    const val PER_DAY = 10_000
    const val PER_HOUR = 5_000
    const val PER_MINUTE = 600

    /** A request's weight: a call per 10 variables ([variables]) and per 14 days ([days]), at least one, per place. */
    fun weight(variables: Int, days: Int, places: Int = 1): Float =
        maxOf(1f, variables / 10f) * maxOf(1f, days / 14f) * places

    private val log = ArrayDeque<Pair<Long, Float>>()
    @Volatile private var file: File? = null

    /** Where it's kept (the app's files folder), read once. */
    fun at(dir: File) { synchronized(log) {
        if (file != null) return
        val f = File(dir, "openmeteo-use.txt"); file = f
        val since = System.currentTimeMillis() - DAY_MS
        runCatching {
            f.takeIf { it.exists() }?.readLines()?.forEach { line ->
                val (t, w) = line.split(' ').takeIf { it.size == 2 } ?: return@forEach
                val time = t.toLongOrNull() ?: return@forEach
                if (time > since) log.addLast(time to (w.toFloatOrNull() ?: return@forEach))
            }
        }
    } }

    /** A request of [weight] calls, just sent. */
    fun record(weight: Float) { synchronized(log) {
        val now = System.currentTimeMillis()
        log.addLast(now to weight)
        while (log.isNotEmpty() && now - log.first().first > DAY_MS) log.removeFirst()
        file?.let { f -> runCatching { f.writeText(log.joinToString("\n") { "${it.first} ${it.second}" }) } }
    } }

    /** Calls used in the last [ms]. */
    fun used(ms: Long): Float = synchronized(log) {
        val since = System.currentTimeMillis() - ms
        log.filter { it.first > since }.sumOf { it.second.toDouble() }.toFloat()
    }

    /** The share of the day's, hour's and minute's limits used, whichever is the most (0 … 1). */
    fun share(): Float = maxOf(used(DAY_MS) / PER_DAY, used(HOUR_MS) / PER_HOUR, used(60_000) / PER_MINUTE).coerceIn(0f, 1f)

    const val DAY_MS = 24 * 3_600_000L
    const val HOUR_MS = 3_600_000L
}
