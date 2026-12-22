package com.example.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.service.LocationTrackingService
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Aktualna pozycja GPS, także zanim zacznie się dzień (wtedy usługa śledzenia nie ma jeszcze odczytów).
 * Zwraca null, gdy nie ma uprawnień albo sygnału – nigdy starej ani zmyślonej pozycji.
 */
object CurrentPosition {

    private const val TIMEOUT_MS = 10_000L
    private const val MAX_AGE_MS = 5 * 60_000L

    suspend fun get(context: Context): Pair<Double, Double>? {
        val live = LocationTrackingService.liveState.value
        val lat = live.currentLatitude
        val lon = live.currentLongitude
        if (live.isTrackingActive && lat != null && lon != null) return lat to lon
        return fromDevice(context)?.let { it.latitude to it.longitude }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fromDevice(context: Context): Location? {
        val allowed = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (!allowed) return null
        return try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val cancel = CancellationTokenSource()
            val fresh = withTimeoutOrNull(TIMEOUT_MS) {
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cancel.token).awaitOrNull()
            }
            cancel.cancel()
            fresh ?: withTimeoutOrNull(2_000L) { client.lastLocation.awaitOrNull() }
                ?.takeIf { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < MAX_AGE_MS * 1_000_000L }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun <T> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine { cont ->
        addOnCompleteListener { task -> if (cont.isActive) cont.resume(if (task.isSuccessful) task.result else null) }
    }
}
