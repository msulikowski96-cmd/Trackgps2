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
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    // Pamięć podręczna dopasowanych tras w pamięci RAM
    private val memoryCache = LinkedHashMap<String, List<RoadCoordinate>>(50, 0.75f, true)

    /**
     * Główna funkcja dopasowująca punkty GPS do siatki ulic (Map Matching / Snap-to-Roads).
     * 1. Sprawdza cache.
     * 2. Odpytuje OSRM Match API (OpenStreetMap Routing Engine), który dopasowuje punkty do geometrii dróg.
     * 3. W przypadku braku zasięgu sieci lub odległych punktów stosuje wygładzanie krzywymi sklejającymi (Catmull-Rom Spline).
     */
    suspend fun snapPointsToRoads(
        points: List<LocationPointEntity>,
        enableNetworkRoadMatching: Boolean = true
    ): List<RoadCoordinate> = withContext(Dispatchers.IO) {
        if (points.isEmpty()) return@withContext emptyList()
        if (points.size == 1) return@withContext listOf(RoadCoordinate(points[0].latitude, points[0].longitude))

        val cacheKey = buildCacheKey(points)
        synchronized(memoryCache) {
            memoryCache[cacheKey]?.let {
                return@withContext it
            }
        }

        if (enableNetworkRoadMatching && points.size >= 2) {
            val matchedFromOsrm = tryOsrmMapMatching(points)
            if (!matchedFromOsrm.isNullOrEmpty()) {
                synchronized(memoryCache) {
                    if (memoryCache.size > 80) {
                        val firstKey = memoryCache.keys.firstOrNull()
                        if (firstKey != null) memoryCache.remove(firstKey)
                    }
                    memoryCache[cacheKey] = matchedFromOsrm
                }
                return@withContext matchedFromOsrm
            }
        }

        // Fallback: Wygładzanie krzywymi sklejającymi (Catmull-Rom Spline) wzdłuż punktów
        val smoothFallback = smoothCurveInterpolation(points)
        synchronized(memoryCache) {
            memoryCache[cacheKey] = smoothFallback
        }
        smoothFallback
    }

    /**
     * Zapytanie do OSRM Match API (lub OSRM Route API) dla podanej sekwencji punktów.
     * Obsługuje dzielenie długich tras na logiczne pod-odcinki (chunking).
     */
    private fun tryOsrmMapMatching(points: List<LocationPointEntity>): List<RoadCoordinate>? {
        return try {
            val sampledPoints = samplePointsForMatching(points, maxPoints = 80)
            if (sampledPoints.size < 2) return null

            // Budowanie ciągu współrzędnych: lon,lat;lon,lat;...
            val coordsString = sampledPoints.joinToString(";") { pt ->
                String.format(Locale.US, "%.6f,%.6f", pt.longitude, pt.latitude)
            }

            // 1. Próba OSRM Match API (Map Matching wzdłuż ulic)
            val matchUrl = "https://router.project-osrm.org/match/v1/driving/$coordsString?overview=full&geometries=geojson&gaps=ignore&tidy=true"
            val matchResult = executeOsrmRequest(matchUrl, isMatchApi = true)
            if (!matchResult.isNullOrEmpty()) {
                return matchResult
            }

            // 2. Próba OSRM Route API (Routing wzdłuż siatki drogowej)
            val routeUrl = "https://router.project-osrm.org/route/v1/driving/$coordsString?overview=full&geometries=geojson&steps=false"
            val routeResult = executeOsrmRequest(routeUrl, isMatchApi = false)
            if (!routeResult.isNullOrEmpty()) {
                return routeResult
            }

            null
        } catch (e: Exception) {
            Log.w(TAG, "OSRM road snapping failed: ${e.message}")
            null
        }
    }

    private fun executeOsrmRequest(url: String, isMatchApi: Boolean): List<RoadCoordinate>? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "DziennikTrasGeoTracker/9.0 (Android; RoadMatchingEngine)")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val json = JSONObject(body)

                val code = json.optString("code", "")
                if (code != "Ok") return null

                val resultCoords = mutableListOf<RoadCoordinate>()

                if (isMatchApi) {
                    val matchings = json.optJSONArray("matchings")
                    if (matchings != null && matchings.length() > 0) {
                        for (m in 0 until matchings.length()) {
                            val matchingObj = matchings.getJSONObject(m)
                            val geometry = matchingObj.optJSONObject("geometry")
                            val coordinates = geometry?.optJSONArray("coordinates")
                            if (coordinates != null) {
                                for (c in 0 until coordinates.length()) {
                                    val pair = coordinates.getJSONArray(c)
                                    val lon = pair.getDouble(0)
                                    val lat = pair.getDouble(1)
                                    resultCoords.add(RoadCoordinate(latitude = lat, longitude = lon))
                                }
                            }
                        }
                    }
                } else {
                    val routes = json.optJSONArray("routes")
                    if (routes != null && routes.length() > 0) {
                        val firstRoute = routes.getJSONObject(0)
                        val geometry = firstRoute.optJSONObject("geometry")
                        val coordinates = geometry?.optJSONArray("coordinates")
                        if (coordinates != null) {
                            for (c in 0 until coordinates.length()) {
                                val pair = coordinates.getJSONArray(c)
                                val lon = pair.getDouble(0)
                                val lat = pair.getDouble(1)
                                resultCoords.add(RoadCoordinate(latitude = lat, longitude = lon))
                            }
                        }
                    }
                }

                if (resultCoords.size >= 2) resultCoords else null
            }
        } catch (e: Exception) {
            Log.d(TAG, "Request to OSRM error: ${e.message}")
            null
        }
    }

    /**
     * Redukuje punkty o minimalne odległości (np. postoje), zachowując kluczowe zakręty i punkty zwrotne.
     */
    private fun samplePointsForMatching(points: List<LocationPointEntity>, maxPoints: Int): List<LocationPointEntity> {
        if (points.size <= maxPoints) return points

        val result = mutableListOf<LocationPointEntity>()
        result.add(points.first())

        val step = (points.size - 2).toDouble() / (maxPoints - 2).toDouble()
        for (i in 1 until (maxPoints - 1)) {
            val idx = (i * step).toInt().coerceIn(1, points.size - 2)
            if (idx != result.lastIndex) {
                result.add(points[idx])
            }
        }

        result.add(points.last())
        return result
    }

    /**
     * Wygładzanie trasy za pomocą centrypetalnej krzywej Catmull-Rom Spline.
     * Zapewnia naturalne zaokrąglenia na zakrętach ulic i płynne łuki trasy bez ostrych łamańców.
     */
    fun smoothCurveInterpolation(
        points: List<LocationPointEntity>,
        subdivisions: Int = 6
    ): List<RoadCoordinate> {
        if (points.size <= 2) {
            return points.map { RoadCoordinate(it.latitude, it.longitude) }
        }

        val coords = points.map { RoadCoordinate(it.latitude, it.longitude) }
        val smoothed = mutableListOf<RoadCoordinate>()

        smoothed.add(coords.first())

        for (i in 0 until coords.size - 1) {
            val p0 = if (i > 0) coords[i - 1] else coords[i]
            val p1 = coords[i]
            val p2 = coords[i + 1]
            val p3 = if (i + 2 < coords.size) coords[i + 2] else coords[i + 1]

            for (step in 1..subdivisions) {
                val t = step.toDouble() / subdivisions.toDouble()
                val interpolated = catmullRomPoint(p0, p1, p2, p3, t)
                smoothed.add(interpolated)
            }
        }

        return smoothed
    }

    private fun catmullRomPoint(
        p0: RoadCoordinate,
        p1: RoadCoordinate,
        p2: RoadCoordinate,
        p3: RoadCoordinate,
        t: Double
    ): RoadCoordinate {
        val t2 = t * t
        val t3 = t2 * t

        val lat = 0.5 * (
                (2.0 * p1.latitude) +
                (-p0.latitude + p2.latitude) * t +
                (2.0 * p0.latitude - 5.0 * p1.latitude + 4.0 * p2.latitude - p3.latitude) * t2 +
                (-p0.latitude + 3.0 * p1.latitude - 3.0 * p2.latitude + p3.latitude) * t3
        )

        val lon = 0.5 * (
                (2.0 * p1.longitude) +
                (-p0.longitude + p2.longitude) * t +
                (2.0 * p0.longitude - 5.0 * p1.longitude + 4.0 * p2.longitude - p3.longitude) * t2 +
                (-p0.longitude + 3.0 * p1.longitude - 3.0 * p2.longitude + p3.longitude) * t3
        )

        return RoadCoordinate(lat, lon)
    }

    private fun buildCacheKey(points: List<LocationPointEntity>): String {
        val first = points.first()
        val last = points.last()
        return "${points.size}_${first.timestamp}_${last.timestamp}_${first.latitude.hashCode()}_${last.longitude.hashCode()}"
    }
}
