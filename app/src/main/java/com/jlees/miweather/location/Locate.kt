// "My Location": one coarse fix at a time (never tracking), asked for only when you add My Location, and rounded to about
// a kilometre before it's used, so it never leaves the phone more precise than that. Its name comes from Android's own
// geocoder on the phone; when that can't name it, it's just "My Location".
package com.jlees.miweather.location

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
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.round

object Locate {
    const val ID = "here"

    fun allowed(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** A fresh coarse fix as My Location (named, rounded), or null without permission, a provider or a fix within 20 seconds. */
    suspend fun here(ctx: Context): Place? {
        if (!allowed(ctx)) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val provider = listOf(if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filterNotNull().firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) } ?: return null
        val loc = withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine { cont ->
                val cancel = androidx.core.os.CancellationSignal()
                cont.invokeOnCancellation { cancel.cancel() }
                try {
                    // the answer only resumes this coroutine, so it runs where it arrives: no thread of its own (one per fix leaked)
                    LocationManagerCompat.getCurrentLocation(lm, provider, cancel, { it.run() }) { cont.resume(it) }
                } catch (_: SecurityException) { cont.resume(null) }
            }
        } ?: runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: return null
        val lat = round(loc.latitude * 100) / 100; val lon = round(loc.longitude * 100) / 100
        return name(ctx, lat, lon)
    }

    /** The phone's geocoder names the spot (on the phone, no request of ours); off the main thread. */
    @Suppress("DEPRECATION")
    private fun name(ctx: Context, lat: Double, lon: Double): Place {
        val a = runCatching { if (Geocoder.isPresent()) Geocoder(ctx, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull() else null }.getOrNull()
        return Place(
            ID, a?.locality ?: a?.subAdminArea ?: a?.adminArea ?: "My Location", a?.adminArea.orEmpty(), a?.countryName.orEmpty(),
            a?.countryCode.orEmpty(), lat, lon, here = true,
        )
    }
}
