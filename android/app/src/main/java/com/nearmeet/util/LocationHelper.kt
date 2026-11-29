package com.nearmeet.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class LatLng(val latitude: Double, val longitude: Double)

enum class LocationStatus { Locating, Ready, PermissionDenied, Unavailable }

object LocationHelper {
    /** Human-readable area name. Geocoder does blocking network I/O, so this runs on [Dispatchers.IO]. */
    suspend fun getAddressName(context: Context, lat: Double, lng: Double): String = withContext(Dispatchers.IO) {
        try {
            val geocoder = android.location.Geocoder(context, java.util.Locale.getDefault())
            @Suppress("DEPRECATION")
            val list = geocoder.getFromLocation(lat, lng, 1)
            if (!list.isNullOrEmpty()) {
                val addr = list[0]
                val subLoc = addr.subLocality
                val locality = addr.locality
                val admin = addr.adminArea
                when {
                    !subLoc.isNullOrBlank() && !locality.isNullOrBlank() -> "$subLoc, $locality"
                    !locality.isNullOrBlank() && !admin.isNullOrBlank() -> "$locality, $admin"
                    !locality.isNullOrBlank() -> locality
                    !admin.isNullOrBlank() -> admin
                    else -> "Nearby"
                }
            } else {
                "Nearby"
            }
        } catch (e: Exception) {
            "Nearby"
        }
    }

    private const val LAST_KNOWN_TIMEOUT_MS = 2_000L
    private const val FRESH_FIX_TIMEOUT_MS = 8_000L
    // A fix up to 30 min old is plenty accurate for a 5 km "nearby" search and avoids a slow GPS wait.
    private const val MAX_LAST_KNOWN_AGE_MS = 30 * 60 * 1000L

    val PERMISSIONS = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    fun hasPermission(context: Context): Boolean = PERMISSIONS.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Returns the device location quickly, or null. Never hangs: a recent cached fix is used first,
     * then a fresh fix is requested with a hard timeout (GPS can take very long or never respond).
     */
    suspend fun currentLocation(context: Context): LatLng? {
        if (!hasPermission(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        val cached = withTimeoutOrNull(LAST_KNOWN_TIMEOUT_MS) { lastKnown(client) }
        if (cached != null && System.currentTimeMillis() - cached.time <= MAX_LAST_KNOWN_AGE_MS) {
            return LatLng(cached.latitude, cached.longitude)
        }
        // No recent fix: ask for a fresh one, and if GPS doesn't answer in time, an older cached
        // position is still far better than a hard-coded default city.
        return withTimeoutOrNull(FRESH_FIX_TIMEOUT_MS) { freshFix(client) }
            ?: cached?.let { LatLng(it.latitude, it.longitude) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun lastKnown(client: FusedLocationProviderClient): android.location.Location? =
        suspendCancellableCoroutine { cont ->
            client.lastLocation
                .addOnSuccessListener { loc -> cont.resume(loc) }
                .addOnFailureListener { cont.resume(null) }
        }

    @SuppressLint("MissingPermission")
    private suspend fun freshFix(client: FusedLocationProviderClient): LatLng? =
        suspendCancellableCoroutine { cont ->
            val cts = CancellationTokenSource()
            val request = CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                .setDurationMillis(FRESH_FIX_TIMEOUT_MS)
                .setMaxUpdateAgeMillis(MAX_LAST_KNOWN_AGE_MS)
                .build()
            client.getCurrentLocation(request, cts.token)
                .addOnSuccessListener { loc -> cont.resume(loc?.let { LatLng(it.latitude, it.longitude) }) }
                .addOnFailureListener { cont.resume(null) }
            cont.invokeOnCancellation { cts.cancel() }
        }
}
