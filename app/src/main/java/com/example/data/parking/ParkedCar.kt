package com.example.data.parking

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.Manifest
import androidx.core.content.ContextCompat
import com.example.data.location.ReverseGeocoder
import com.example.service.LocationTrackingService
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Miejsce, w którym zostało auto. */
data class ParkedCar(
    val latitude: Double,
    val longitude: Double,
    val savedAt: Long,
    val address: String?,
    /** Zapisane samo po rozłączeniu z Bluetooth auta (a nie ręcznie). */
    val automatic: Boolean,
)

/**
 * „Gdzie stoi auto”: zapis miejsca parkowania (prefs `parked_car`). Zapisuje się samo po rozłączeniu
 * telefonu z Bluetooth wybranego samochodu albo ręcznie przyciskiem na ekranie głównym.
 */
object ParkingStore {
    private const val PREFS = "parked_car"
    /** Pozycja z trwającego śledzenia jest dobra, jeśli ma najwyżej tyle lat. */
    private const val LIVE_POSITION_MAX_AGE_MS = 3 * 60_000L

    private val _parked = MutableStateFlow<ParkedCar?>(null)
    /** Aktualne miejsce parkowania (odświeżane po każdym zapisie). */
    val parked: StateFlow<ParkedCar?> = _parked.asStateFlow()

    fun load(context: Context): ParkedCar? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains("lat")) return null
        return ParkedCar(
            latitude = p.getString("lat", null)?.toDoubleOrNull() ?: return null,
            longitude = p.getString("lon", null)?.toDoubleOrNull() ?: return null,
            savedAt = p.getLong("at", 0L),
            address = p.getString("address", null),
            automatic = p.getBoolean("auto", false),
        ).also { _parked.value = it }
    }

    fun save(context: Context, car: ParkedCar) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("lat", car.latitude.toString())
            .putString("lon", car.longitude.toString())
            .putLong("at", car.savedAt)
            .putString("address", car.address)
            .putBoolean("auto", car.automatic)
            .apply()
        _parked.value = car
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        _parked.value = null
    }

    /**
     * Zapisuje bieżącą pozycję jako miejsce parkowania: z trwającego śledzenia albo ostatnia znana
     * pozycja telefonu. Zwraca zapisane miejsce albo null, gdy pozycja nie jest znana.
     */
    suspend fun saveCurrentPosition(context: Context, automatic: Boolean): ParkedCar? {
        val position = currentPosition(context) ?: return null
        val address = withTimeoutOrNull(8_000L) {
            try {
                ReverseGeocoder(context).getPlaceName(position.first, position.second).takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            }
        }
        val car = ParkedCar(position.first, position.second, System.currentTimeMillis(), address, automatic)
        save(context, car)
        return car
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentPosition(context: Context): Pair<Double, Double>? {
        val live = LocationTrackingService.liveState.value
        val fresh = live.lastUpdateMillis?.let { System.currentTimeMillis() - it < LIVE_POSITION_MAX_AGE_MS } == true
        if (live.isTrackingActive && fresh && live.currentLatitude != null && live.currentLongitude != null) {
            return live.currentLatitude to live.currentLongitude
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        return withTimeoutOrNull(6_000L) {
            suspendCancellableCoroutine { cont ->
                try {
                    LocationServices.getFusedLocationProviderClient(context).lastLocation
                        .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc?.let { it.latitude to it.longitude }) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }
}
