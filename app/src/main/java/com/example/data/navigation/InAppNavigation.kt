package com.example.data.navigation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.data.traffic.TrafficSettings
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Trwająca nawigacja w aplikacji. Żyje poza ekranem, żeby obrót telefonu jej nie przerywał.
 * Nie zapisuje niczego w Historii – dzień nagrywa osobno usługa śledzenia.
 */
object InAppNavigation {

    class Session(val guide: TurnByTurnGuide, val voice: NavigationVoice, internal val scope: CoroutineScope) {
        internal var gps: Job? = null
    }

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    /** Odczyty GPS co sekundę; podmieniane w testach. */
    @Volatile internal var fixes: (Context) -> Flow<NavFix> = ::deviceFixes

    /** Zaczyna prowadzenie. Zwraca false, gdy nie ma klucza TomTom. */
    fun open(context: Context, target: NavTarget): Boolean {
        val app = context.applicationContext
        val key = TrafficSettings.config(app).value.key
        if (key.isBlank()) return false
        close()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val voice = NavigationVoice(app)
        val guide = TurnByTurnGuide(target, key, scope, voice::say)
        _session.value = Session(guide, voice, scope)
        listen(app)
        return true
    }

    /** „Spróbuj ponownie”: także wtedy, gdy użytkownik dopiero teraz włączył dostęp do lokalizacji. */
    fun retry(context: Context) {
        val session = _session.value ?: return
        session.guide.retry()
        if (session.gps?.isActive != true) listen(context.applicationContext)
    }

    private fun listen(app: Context) {
        val session = _session.value ?: return
        if (!hasPermission(app)) {
            session.guide.fail("Aplikacja nie ma dostępu do dokładnej lokalizacji. Włącz go w ustawieniach telefonu i spróbuj ponownie.")
            return
        }
        session.gps = session.scope.launch {
            fixes(app)
                .catch { session.guide.fail("Telefon nie podaje lokalizacji. Sprawdź, czy jest włączona, i spróbuj ponownie.") }
                .collect(session.guide::onFix)
        }
    }

    fun close() {
        val session = _session.value ?: return
        _session.value = null
        session.scope.cancel()
        session.voice.release()
    }

    private fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun deviceFixes(context: Context): Flow<NavFix> = callbackFlow {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                val speed = if (location.hasSpeed()) location.speed * 3.6 else 0.0
                trySend(
                    NavFix(
                        location.latitude, location.longitude, speed,
                        if (location.hasBearing() && speed > 4) location.bearing else null,
                        if (location.hasAccuracy()) location.accuracy else 20f
                    )
                )
            }
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L).setMinUpdateIntervalMillis(500L).build()
        client.requestLocationUpdates(request, callback, Looper.getMainLooper()).addOnFailureListener { close(it) }
        awaitClose { client.removeLocationUpdates(callback) }
    }
}
