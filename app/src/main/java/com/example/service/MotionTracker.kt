package com.example.service

import com.example.data.location.TripAndPlaceDetector
import kotlin.math.max

/**
 * Prędkość na żywo i wykrywanie postoju z kolejnych odczytów GPS.
 *
 * Wcześniej jeden lub dwa odczyty z prędkością 0 (odczyt bez prędkości albo zero od dostawcy fused)
 * przełączały trasę w postój i licznik w czasie jazdy skakał 40 → 0 → 40. Tutaj:
 *  - brakującą lub zerową prędkość liczymy z przesunięcia między odczytami,
 *  - postój potwierdzamy dopiero, gdy od ostatniego szybszego odczytu minęło [STOP_CONFIRM_MS],
 *  - wyświetlana prędkość to mediana z 3 ostatnich odczytów (pojedynczy fałszywy odczyt nie pokaże 0).
 */
class MotionTracker {

    data class Fix(
        val latitude: Double,
        val longitude: Double,
        val timeMillis: Long,
        /** Prędkość podana przez GPS (km/h) albo null, gdy odczyt jej nie ma. */
        val reportedSpeedKmh: Double?,
        val accuracyMeters: Float?
    )

    private var previous: Fix? = null
    private var lastFastMillis: Long? = null
    private val recentSpeeds = ArrayDeque<Double>()

    /** Prędkość tego odczytu: z GPS, a gdy jej brak lub jest zerowa mimo wyraźnego ruchu – z przesunięcia. */
    fun speedOf(fix: Fix): Double {
        val prev = previous
        previous = fix
        val reported = fix.reportedSpeedKmh
        if (reported != null && reported >= 1.0) return reported

        val derived = prev?.let { derivedSpeedKmh(it, fix) }
        return when {
            derived != null && derived >= 5.0 -> derived
            else -> reported ?: derived ?: 0.0
        }
    }

    /** Czy auto naprawdę stoi: wszystkie odczyty z ostatnich [STOP_CONFIRM_MS] były wolniejsze niż [SLOW_KMH]. */
    fun isStopConfirmed(fix: Fix, speedKmh: Double): Boolean {
        if (speedKmh >= SLOW_KMH) {
            lastFastMillis = fix.timeMillis
            return false
        }
        val since = lastFastMillis ?: fix.timeMillis.also { lastFastMillis = it }
        return fix.timeMillis - since >= STOP_CONFIRM_MS
    }

    /** Prędkość do pokazania w czasie jazdy: mediana z ostatnich odczytów. */
    fun displaySpeed(speedKmh: Double): Double {
        recentSpeeds.addLast(speedKmh)
        while (recentSpeeds.size > 3) recentSpeeds.removeFirst()
        val sorted = recentSpeeds.sorted()
        return if (sorted.size == 2) (sorted[0] + sorted[1]) / 2 else sorted[sorted.size / 2]
    }

    /** Ruszenie albo wznowienie: odliczanie postoju zaczyna się od [atMillis], stare prędkości idą w niepamięć. */
    fun startMoving(atMillis: Long) {
        lastFastMillis = atMillis
        recentSpeeds.clear()
    }

    /** GPS długo milczy (auto stoi) – następny odczyt nie powinien być uśredniany ze starą prędkością. */
    fun clearDisplay() {
        recentSpeeds.clear()
    }

    private fun derivedSpeedKmh(from: Fix, to: Fix): Double? {
        val dtSec = (to.timeMillis - from.timeMillis) / 1000.0
        if (dtSec < 0.8 || dtSec > 30.0) return null
        val dist = distance(from, to)
        // Przesunięcie mniejsze niż niepewność pozycji to szum GPS, a nie jazda.
        val noise = max(10.0, max(from.accuracyMeters ?: 10f, to.accuracyMeters ?: 10f).toDouble())
        if (dist <= noise) return 0.0
        return dist / dtSec * 3.6
    }

    private fun distance(a: Fix, b: Fix) =
        TripAndPlaceDetector.calculateDistance(a.latitude, a.longitude, b.latitude, b.longitude)

    companion object {
        const val SLOW_KMH = 2.0
        const val STOP_CONFIRM_MS = 15_000L
        /** Bez nowego odczytu przez tyle ms w czasie jazdy pokazujemy 0 km/h (auto stoi, GPS nic nie wysyła). */
        const val STALE_FIX_MS = 10_000L
    }
}
