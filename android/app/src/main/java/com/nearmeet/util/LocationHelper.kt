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
    private const val FRESH_FIX_TIMEOUT_MS = 10_000L
    /** Normal lookups accept a fix up to this old; it's still "where you are now". */
    const val DEFAULT_MAX_AGE_MS = 2 * 60 * 1000L
    /** When the app comes back to the foreground, re-check a location older than this. */
    const val STALE_AFTER_MS = 5 * 60 * 1000L

    val PERMISSIONS = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    fun hasPermission(context: Context): Boolean = PERMISSIONS.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasFinePermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * The device's current position, or null. Always asks the location service for a live fix first
     * (accepting one at most [maxAgeMs] old; pass 0 to force a brand-new reading). Only if that
     * times out (no GPS signal, location services off) does it fall back to the last known position.
     */
    suspend fun currentLocation(context: Context, maxAgeMs: Long = DEFAULT_MAX_AGE_MS): LatLng? {
        if (!hasPermission(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        withTimeoutOrNull(FRESH_FIX_TIMEOUT_MS) { freshFix(client, hasFinePermission(context), maxAgeMs) }
            ?.let { return it }
        return withTimeoutOrNull(LAST_KNOWN_TIMEOUT_MS) { lastKnown(client) }
            ?.let { LatLng(it.latitude, it.longitude) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun lastKnown(client: FusedLocationProviderClient): android.location.Location? =
        suspendCancellableCoroutine { cont ->
            client.lastLocation
                .addOnSuccessListener { loc -> cont.resume(loc) }
                .addOnFailureListener { cont.resume(null) }
        }

    @SuppressLint("MissingPermission")
    private suspend fun freshFix(client: FusedLocationProviderClient, precise: Boolean, maxAgeMs: Long): LatLng? =
        suspendCancellableCoroutine { cont ->
            val cts = CancellationTokenSource()
            val request = CurrentLocationRequest.Builder()
                // GPS when the user granted precise location; Wi-Fi/cell otherwise.
                .setPriority(if (precise) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                .setDurationMillis(FRESH_FIX_TIMEOUT_MS)
                .setMaxUpdateAgeMillis(maxAgeMs)
                .build()
            client.getCurrentLocation(request, cts.token)
                .addOnSuccessListener { loc -> cont.resume(loc?.let { LatLng(it.latitude, it.longitude) }) }
                .addOnFailureListener { cont.resume(null) }
            cont.invokeOnCancellation { cts.cancel() }
        }
}
