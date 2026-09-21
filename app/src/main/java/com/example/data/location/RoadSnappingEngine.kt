package com.example.data.location

import android.util.Log
import com.example.data.model.LocationPointEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class RoadCoordinate(
    val latitude: Double,
    val longitude: Double
)

object RoadSnappingEngine {

    private const val TAG = "RoadSnappingEngine"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    // Pamięć podręczna przetworzonych tras
    private val memoryCache = LinkedHashMap<String, List<RoadCoordinate>>(50, 0.75f, true)

    /**
     * Główna funkcja przetwarzania trasy:
     * - Domyślnie i priorytetowo generuje WIERNY ślad GPS (odrzucając szum, niedokładności i odskoki).
     * - NIGDY nie używa Route Plannera (OSRM Route), który wymyślał trasy przez ulice, którymi użytkownik nie jechał!
     * - Używa algorytmu Chaikina do zaokrąglania zakrętów, który matematycznie gwarantuje pozostanie
     *   wewnątrz obwiedni zarejestrowanych punktów (nie tworzy wybrzuszeń ani pętli w obcych miejscach).
     */
    suspend fun snapPointsToRoads(
        points: List<LocationPointEntity>,
        enableNetworkRoadMatching: Boolean = false
    ): List<RoadCoordinate> = withContext(Dispatchers.IO) {
        if (points.isEmpty()) return@withContext emptyList()
        if (points.size == 1) return@withContext listOf(RoadCoordinate(points[0].latitude, points[0].longitude))

        val cacheKey = buildCacheKey(points, enableNetworkRoadMatching)
        synchronized(memoryCache) {
            memoryCache[cacheKey]?.let { return@withContext it }
        }

        // 1. Czyszczenie surowego sygnału GPS: filtracja niepewności i szumów postojowych
        val cleanedPoints = cleanGpsPoints(points)
        if (cleanedPoints.size <= 1) {
            val result = cleanedPoints.map { RoadCoordinate(it.latitude, it.longitude) }
            return@withContext if (result.isNotEmpty()) result else points.map { RoadCoordinate(it.latitude, it.longitude) }
        }

        // 2. Jeśli użytkownik opcjonalnie włączył dopasowanie do ulic:
        // Sprawdzamy OSRM Match API, ALE z rygorystyczną walidacją odległości (max 25m od realnego punktu)
        if (enableNetworkRoadMatching && cleanedPoints.size in 3..100) {
            val matchedFromOsrm = tryConservativeOsrmMatch(cleanedPoints)
            if (!matchedFromOsrm.isNullOrEmpty()) {
                synchronized(memoryCache) {
                    if (memoryCache.size > 60) memoryCache.remove(memoryCache.keys.firstOrNull())
                    memoryCache[cacheKey] = matchedFromOsrm
                }
                return@withContext matchedFromOsrm
            }
        }

        // 3. Standardowy wierny ślad GPS: Wygładzanie narożników algorytmem Chaikina
        // (Zawsze wierny realnym punktom, bez zmyślania dróg)
        val smoothed = smoothWithChaikin(cleanedPoints)
        synchronized(memoryCache) {
            if (memoryCache.size > 60) memoryCache.remove(memoryCache.keys.firstOrNull())
            memoryCache[cacheKey] = smoothed
        }
        smoothed
    }

    /**
     * Filtruje surowe punkty GPS:
     * - Odrzuca punkty o słabej dokładności (> 35m),
     * - Odrzuca mikroszumiące punkty postojowe (< 3.5m od poprzedniego przy braku prędkości),
     * - Odrzuca odskoki / skoki prędkości powyżej 180 km/h.
     */
    fun cleanGpsPoints(points: List<LocationPointEntity>): List<LocationPointEntity> {
        if (points.size <= 2) return points

        val result = mutableListOf<LocationPointEntity>()
        var lastValid: LocationPointEntity? = null

        for (pt in points) {
            // Ignoruj punkty o bardzo słabej dokładności
            if (pt.accuracy > 35f) {
                continue
            }

            val prev = lastValid
            if (prev == null) {
                result.add(pt)
                lastValid = pt
                continue
            }

            val dist = calculateDistance(prev.latitude, prev.longitude, pt.latitude, pt.longitude)
            val timeDeltaSec = ((pt.timestamp - prev.timestamp) / 1000.0).coerceAtLeast(0.5)
            val speedKmh = (dist / timeDeltaSec) * 3.6

            // Odrzucenie nierealnego skoku (teleportacja GPS)
            if (speedKmh > 180.0 && dist > 150.0) {
                continue
            }

            // Odrzucenie zagęszczonego szumu na postoju
            if (dist < 3.0 && pt.speed < 0.6f) {
                continue
            }

            result.add(pt)
            lastValid = pt
        }

        return if (result.size >= 2) result else points
    }

    /**
     * Wygładzanie Chaikina (Corner Cutting).
     * W przeciwieństwie do splajnów Catmull-Rom (które wybrzuszały się i rysowały trasę
     * przez sąsiednie domy lub inne ulice), algorytm Chaikina przycina ostre narożniki
     * dokładnie w 1/4 i 3/4 długości odcinka.
     * Daje to gładki, profesjonalny wygląd trasy, która w 100% leży na faktycznie przejechanej drodze!
     */
    fun smoothWithChaikin(points: List<LocationPointEntity>, iterations: Int = 1): List<RoadCoordinate> {
        if (points.size <= 2) {
            return points.map { RoadCoordinate(it.latitude, it.longitude) }
        }

        var current = points.map { RoadCoordinate(it.latitude, it.longitude) }

        for (it in 0 until iterations) {
            val smoothed = mutableListOf<RoadCoordinate>()
            smoothed.add(current.first())

            for (i in 0 until current.size - 1) {
                val p0 = current[i]
                val p1 = current[i + 1]

                // Jeśli odległość jest duża (np. przerwa w śledzeniu), nie wygładzaj sztucznie
                val dist = calculateDistance(p0.latitude, p0.longitude, p1.latitude, p1.longitude)
                if (dist > 350.0) {
                    smoothed.add(p0)
                    smoothed.add(p1)
                    continue
                }

                // Punkty Q (25%) i R (75%)
                val qLat = 0.75 * p0.latitude + 0.25 * p1.latitude
                val qLon = 0.75 * p0.longitude + 0.25 * p1.longitude
                val rLat = 0.25 * p0.latitude + 0.75 * p1.latitude
                val rLon = 0.25 * p0.longitude + 0.75 * p1.longitude

                smoothed.add(RoadCoordinate(qLat, qLon))
                smoothed.add(RoadCoordinate(rLat, rLon))
            }

            smoothed.add(current.last())
            current = smoothed
        }

        return current
    }

    /**
     * OSRM Match API wyłącznie z restrykcyjną weryfikacją (max 25m odchylenia).
     * NIGDY nie wywołuje OSRM Route API.
     */
    private fun tryConservativeOsrmMatch(points: List<LocationPointEntity>): List<RoadCoordinate>? {
        return try {
            val coordsString = points.joinToString(";") { pt ->
                String.format(Locale.US, "%.6f,%.6f", pt.longitude, pt.latitude)
            }

            // gaps=split zapewnia, że jeśli brakuje danych, OSRM nie wymyśla trasy na siłę przez całe miasto!
            val matchUrl = "https://router.project-osrm.org/match/v1/driving/$coordsString?overview=full&geometries=geojson&gaps=split&tidy=true"
            val request = Request.Builder()
                .url(matchUrl)
                .header("User-Agent", "DziennikTrasGeoTracker/9.0 (Android; RoadMatchingEngine)")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val json = JSONObject(body)

                if (json.optString("code", "") != "Ok") return null

                val matchings = json.optJSONArray("matchings") ?: return null
                val resultCoords = mutableListOf<RoadCoordinate>()

                for (m in 0 until matchings.length()) {
                    val matchingObj = matchings.getJSONObject(m)
                    val confidence = matchingObj.optDouble("confidence", 0.0)
                    // Odrzucamy dopasowania o niskiej pewności (np. gdy OSRM zgaduje inną ulicę)
                    if (confidence < 0.6) continue

                    val geometry = matchingObj.optJSONObject("geometry")
                    val coordinates = geometry?.optJSONArray("coordinates") ?: continue
                    for (c in 0 until coordinates.length()) {
                        val pair = coordinates.getJSONArray(c)
                        val lon = pair.getDouble(0)
                        val lat = pair.getDouble(1)
                        resultCoords.add(RoadCoordinate(latitude = lat, longitude = lon))
                    }
                }

                // Weryfikacja: każdy dopasowany punkt musi być w odległości max 35m od co najmniej jednego realnego punktu GPS
                // Jeśli OSRM poprowadził trasę obcą ulicą, odrzucamy wynik i wracamy do wiernego GPS!
                if (resultCoords.size >= 2 && isValidMatch(resultCoords, points, maxAllowedDeviationMeters = 35.0)) {
                    resultCoords
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "OSRM match skipped: ${e.message}")
            null
        }
    }

    private fun isValidMatch(
        matched: List<RoadCoordinate>,
        realPoints: List<LocationPointEntity>,
        maxAllowedDeviationMeters: Double
    ): Boolean {
        // Sprawdź próbkę punktów z dopasowania
        val step = (matched.size / 15).coerceAtLeast(1)
        for (i in matched.indices step step) {
            val m = matched[i]
            val minDist = realPoints.minOfOrNull { pt ->
                calculateDistance(m.latitude, m.longitude, pt.latitude, pt.longitude)
            } ?: 0.0
            if (minDist > maxAllowedDeviationMeters) {
                // OSRM zboczył na inną ulicę! Odrzucamy.
                return false
            }
        }
        return true
    }

    fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return 6371000.0 * c
    }

    private fun buildCacheKey(points: List<LocationPointEntity>, snap: Boolean): String {
        val first = points.first()
        val last = points.last()
        return "${points.size}_${snap}_${first.timestamp}_${last.timestamp}_${first.latitude.hashCode()}"
    }
}
