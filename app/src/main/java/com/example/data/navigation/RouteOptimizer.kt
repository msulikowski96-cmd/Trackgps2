package com.example.data.navigation

import com.example.data.model.PlaceEntity
import com.example.data.repository.PhotoLocationData
import com.example.data.routes.RouteClustering
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class OptimizationResult(
    val orderedPoints: List<PhotoLocationData>,
    val originalDistanceMeters: Double,
    val optimizedDistanceMeters: Double,
    val distanceSavedMeters: Double,
    val percentageSaved: Double
)

data class PlaceOptimizationResult(
    val orderedPlaces: List<PlaceEntity>,
    val originalDistanceMeters: Double,
    val optimizedDistanceMeters: Double,
    val distanceSavedMeters: Double,
    val percentageSaved: Double
)

/**
 * Silnik optymalizacji trasy (Problem Komiwojażera / TSP).
 * Wykorzystuje algorytm Najbliższego Sąsiada (Nearest Neighbor) oraz lokalne ulepszenie 2-Opt,
 * aby ułożyć punkty w najbardziej optymalnej kolejności z minimalnym dystansem przejazdu.
 */
object RouteOptimizer {

    private const val EARTH_RADIUS_METERS = 6371000.0

    /**
     * Oblicza odległość w metrach między dwoma punktami GPS (wzór Haversine).
     */
    fun calculateDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Oblicza azymut (kąt w stopniach 0-360) z punktu 1 do punktu 2.
     */
    fun calculateBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val lat1Rad = Math.toRadians(lat1)
        val lat2Rad = Math.toRadians(lat2)
        val dLonRad = Math.toRadians(lon2 - lon1)

        val y = sin(dLonRad) * cos(lat2Rad)
        val x = cos(lat1Rad) * sin(lat2Rad) - sin(lat1Rad) * cos(lat2Rad) * cos(dLonRad)
        val bearing = Math.toDegrees(atan2(y, x))
        return ((bearing + 360) % 360).toFloat()
    }

    /**
     * Oblicza całkowity dystans trasy dla listy punktów.
     */
    fun totalRouteDistance(points: List<PhotoLocationData>, startLat: Double? = null, startLon: Double? = null): Double {
        if (points.isEmpty()) return 0.0
        var total = 0.0

        if (startLat != null && startLon != null) {
            total += calculateDistanceMeters(startLat, startLon, points.first().latitude, points.first().longitude)
        }

        for (i in 0 until points.size - 1) {
            total += calculateDistanceMeters(
                points[i].latitude, points[i].longitude,
                points[i + 1].latitude, points[i + 1].longitude
            )
        }
        return total
    }

    /**
     * Układa punkty w najkrótszą kolejność od pozycji startowej (zwykle aktualny GPS kierowcy),
     * opcjonalnie tak, żeby trasa kończyła się przy podanym adresie. Bez startu zaczyna od pierwszego punktu.
     */
    fun optimizeRoute(
        points: List<PhotoLocationData>,
        startLat: Double? = null,
        startLon: Double? = null,
        endLat: Double? = null,
        endLon: Double? = null
    ): OptimizationResult {
        val order = RouteClustering.orderWithEndpoints(points.map { it.latitude to it.longitude }, startLat, startLon, endLat, endLon)
        val ordered = order.map { points[it] }
        val before = totalRouteDistance(points, startLat, startLon)
        val after = totalRouteDistance(ordered, startLat, startLon)
        val saved = (before - after).coerceAtLeast(0.0)
        return OptimizationResult(ordered, before, after, saved, percent(saved, before))
    }

    /** To samo dla miejsc zapisanych w bazie. */
    fun optimizePlaces(
        places: List<PlaceEntity>,
        startLat: Double? = null,
        startLon: Double? = null,
        endLat: Double? = null,
        endLon: Double? = null
    ): PlaceOptimizationResult {
        val order = RouteClustering.orderWithEndpoints(places.map { it.latitude to it.longitude }, startLat, startLon, endLat, endLon)
        val ordered = order.map { places[it] }
        val before = calculatePlacesDistance(places, startLat, startLon)
        val after = calculatePlacesDistance(ordered, startLat, startLon)
        val saved = (before - after).coerceAtLeast(0.0)
        return PlaceOptimizationResult(ordered, before, after, saved, percent(saved, before))
    }

    private fun percent(saved: Double, before: Double): Double = if (before > 0) saved / before * 100.0 else 0.0

    private fun calculatePlacesDistance(places: List<PlaceEntity>, startLat: Double?, startLon: Double?): Double {
        if (places.isEmpty()) return 0.0
        val first = if (startLat != null && startLon != null) {
            calculateDistanceMeters(startLat, startLon, places.first().latitude, places.first().longitude)
        } else 0.0
        return first + places.zipWithNext { a, b -> calculateDistanceMeters(a.latitude, a.longitude, b.latitude, b.longitude) }.sum()
    }
}
