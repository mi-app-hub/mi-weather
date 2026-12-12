// "My Location": one coarse fix at a time (never tracking), asked for only when you add My Location, and rounded to about
// a kilometre before it's used, so it never leaves the phone more precise than that. Its name comes from Android's own
// geocoder on the phone; when that can't name it, it's just "My Location".
package com.jlees.miweather.location

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.os.Build
import androidx.core.location.LocationManagerCompat
import com.jlees.miweather.weather.Place
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.round

object Locate {
    const val ID = "here"
    /** How old a fix Android already has can be and still count as where you are. */
    private const val FRESH_MS = 2 * 60_000L

    fun allowed(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Location while the app is closed too ("Allow all the time"); before Android 10 that came with [allowed]. */
    fun allowedAlways(ctx: Context) = allowed(ctx) &&
        (Build.VERSION.SDK_INT < 29 || ctx.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED)

    /** Whether the phone's Location is switched on at all (off, there's no fix to wait for: say so, Turn on Location). */
    fun on(ctx: Context): Boolean = ctx.getSystemService(LocationManager::class.java)?.let { androidx.core.location.LocationManagerCompat.isLocationEnabled(it) } ?: false

    /**
     * A coarse fix as My Location (named, rounded), or null without permission, a provider or a fix within 20 seconds.
     * A fix Android already has from the last two minutes is used at once (a fresh one can take many seconds, longest on
     * an emulator or indoors); and when the spot is the same as [was] (to the kilometre), its name is kept rather than
     * asking the geocoder again (unless it was never named).
     */
    suspend fun here(ctx: Context, was: Place? = null): Place? {
        if (!allowed(ctx)) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val provider = listOf(if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filterNotNull().firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) } ?: return null
        val loc = lastKnown(ctx, lm, provider)?.takeIf { System.currentTimeMillis() - it.time < FRESH_MS } ?: withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine { cont ->
                val cancel = androidx.core.os.CancellationSignal()
                cont.invokeOnCancellation { cancel.cancel() }
                try {
                    // the answer only resumes this coroutine, so it runs where it arrives: no thread of its own (one per fix leaked)
                    LocationManagerCompat.getCurrentLocation(lm, provider, cancel, { it.run() }) { cont.resume(it) }
                } catch (_: SecurityException) { cont.resume(null) }
            }
        } ?: lastKnown(ctx, lm, provider) ?: return null
        val lat = round(loc.latitude * 100) / 100; val lon = round(loc.longitude * 100) / 100
        // (the same spot keeps its name, unless it never had one: the geocoder failed the first time)
        if (was != null && was.lat == lat && was.lon == lon && was.countryCode.isNotEmpty()) return was.copy(fixedAt = System.currentTimeMillis())
        return com.jlees.miweather.weather.hereNamed(name(ctx, lat, lon), was, lat, lon).copy(fixedAt = System.currentTimeMillis())
    }

    /** The last fix Android has, when no fresh one came: only with the permission (checked right here), never throwing. */
    @android.annotation.SuppressLint("MissingPermission") // checked on the line below
    private fun lastKnown(ctx: Context, lm: LocationManager, provider: String) =
        if (!allowed(ctx)) null else runCatching { lm.getLastKnownLocation(provider) }.getOrNull()

    /** The phone's geocoder names the spot (on the phone, no request of ours), or null when it can't; off the main thread. */
    @Suppress("DEPRECATION")
    private fun name(ctx: Context, lat: Double, lon: Double): Place? {
        // (debug installs on sample data ask nothing of anyone's servers, the phone's geocoder's included: unnamed)
        if (com.jlees.miweather.weather.Samples.on) return null
        val a = runCatching { if (Geocoder.isPresent()) Geocoder(ctx, com.jlees.miweather.ui.common.Words.locale).getFromLocation(lat, lon, 1)?.firstOrNull() else null }.getOrNull() ?: return null
        return Place(
            ID, a.locality ?: a.subAdminArea ?: a.adminArea ?: str(R.string.my_location), a.adminArea.orEmpty(), a.countryName.orEmpty(),
            a.countryCode.orEmpty(), lat, lon, here = true,
        )
    }
}
