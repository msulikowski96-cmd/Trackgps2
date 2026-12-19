package com.example.data.navigation

import com.example.data.model.PlaceEntity
import com.example.data.repository.PhotoLocationData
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
     * Optymalizuje kolejność listy punktów PhotoLocationData.
     * @param points Lista punktów do odwiedzenia
     * @param startLat Opcjonalna początkowa szerokość geograficzna (np. obecna pozycja GPS kierowcy)
     * @param startLon Opcjonalna początkowa długość geograficzna
     */
    fun optimizeRoute(
        points: List<PhotoLocationData>,
        startLat: Double? = null,
        startLon: Double? = null
    ): OptimizationResult {
        if (points.size <= 2) {
            val dist = totalRouteDistance(points, startLat, startLon)
            return OptimizationResult(
                orderedPoints = points,
                originalDistanceMeters = dist,
                optimizedDistanceMeters = dist,
                distanceSavedMeters = 0.0,
                percentageSaved = 0.0
            )
        }

        val originalDistance = totalRouteDistance(points, startLat, startLon)

        // Krok 1: Konstrukcja trasy algorytmem Najbliższego Sąsiada (Nearest Neighbor)
        val unvisited = points.toMutableList()
        val route = mutableListOf<PhotoLocationData>()

        var currentLat = startLat ?: unvisited.first().latitude
        var currentLon = startLon ?: unvisited.first().longitude

        // Jeśli nie podano startu, pierwszy punkt w liście traktujemy jako bazę/początek
        if (startLat == null || startLon == null) {
            val first = unvisited.removeAt(0)
            route.add(first)
            currentLat = first.latitude
            currentLon = first.longitude
        }

        while (unvisited.isNotEmpty()) {
            var nearestIndex = 0
            var nearestDist = Double.MAX_VALUE

            for (i in unvisited.indices) {
                val d = calculateDistanceMeters(currentLat, currentLon, unvisited[i].latitude, unvisited[i].longitude)
                if (d < nearestDist) {
                    nearestDist = d
                    nearestIndex = i
                }
            }

            val nextPoint = unvisited.removeAt(nearestIndex)
            route.add(nextPoint)
            currentLat = nextPoint.latitude
            currentLon = nextPoint.longitude
        }

        // Krok 2: Ulepszenie trasy algorytmem 2-Opt (odkręcanie przecinających się odcinków)
        val optimizedRoute = twoOptOptimization(route, startLat, startLon)
        val optimizedDistance = totalRouteDistance(optimizedRoute, startLat, startLon)

        val saved = (originalDistance - optimizedDistance).coerceAtLeast(0.0)
        val percent = if (originalDistance > 0) (saved / originalDistance) * 100.0 else 0.0

        return OptimizationResult(
            orderedPoints = optimizedRoute,
            originalDistanceMeters = originalDistance,
            optimizedDistanceMeters = optimizedDistance,
            distanceSavedMeters = saved,
            percentageSaved = percent
        )
    }

    /**
     * Optymalizuje kolejność obiektów PlaceEntity.
     */
    fun optimizePlaces(
        places: List<PlaceEntity>,
        startLat: Double? = null,
        startLon: Double? = null,
        endLat: Double? = null,
        endLon: Double? = null
    ): PlaceOptimizationResult {
        if (endLat != null && endLon != null && places.size > 1) {
            val original = calculatePlacesDistance(places, startLat, startLon)
            val order = com.example.data.routes.RouteClustering.orderWithEndpoints(
                places.map { it.latitude to it.longitude }, startLat, startLon, endLat, endLon
            )
            val ordered = order.map { places[it] }
            val optimized = calculatePlacesDistance(ordered, startLat, startLon)
            val saved = (original - optimized).coerceAtLeast(0.0)
            return PlaceOptimizationResult(ordered, original, optimized, saved, if (original > 0) saved / original * 100.0 else 0.0)
        }
        if (places.size <= 2) {
            val dist = calculatePlacesDistance(places, startLat, startLon)
            return PlaceOptimizationResult(
                orderedPlaces = places,
                originalDistanceMeters = dist,
                optimizedDistanceMeters = dist,
                distanceSavedMeters = 0.0,
                percentageSaved = 0.0
            )
        }

        val originalDistance = calculatePlacesDistance(places, startLat, startLon)

        val unvisited = places.toMutableList()
        val route = mutableListOf<PlaceEntity>()

        var currentLat = startLat ?: unvisited.first().latitude
        var currentLon = startLon ?: unvisited.first().longitude

        if (startLat == null || startLon == null) {
            val first = unvisited.removeAt(0)
            route.add(first)
            currentLat = first.latitude
            currentLon = first.longitude
        }

        while (unvisited.isNotEmpty()) {
            var nearestIndex = 0
            var nearestDist = Double.MAX_VALUE

            for (i in unvisited.indices) {
                val d = calculateDistanceMeters(currentLat, currentLon, unvisited[i].latitude, unvisited[i].longitude)
                if (d < nearestDist) {
                    nearestDist = d
                    nearestIndex = i
                }
            }

            val nextPlace = unvisited.removeAt(nearestIndex)
            route.add(nextPlace)
            currentLat = nextPlace.latitude
            currentLon = nextPlace.longitude
        }

        // 2-Opt dla PlaceEntity
        val optimized = twoOptPlaces(route, startLat, startLon)
        val optimizedDist = calculatePlacesDistance(optimized, startLat, startLon)

        val saved = (originalDistance - optimizedDist).coerceAtLeast(0.0)
        val percent = if (originalDistance > 0) (saved / originalDistance) * 100.0 else 0.0

        return PlaceOptimizationResult(
            orderedPlaces = optimized,
            originalDistanceMeters = originalDistance,
            optimizedDistanceMeters = optimizedDist,
            distanceSavedMeters = saved,
            percentageSaved = percent
        )
    }

    private fun calculatePlacesDistance(places: List<PlaceEntity>, startLat: Double?, startLon: Double?): Double {
        if (places.isEmpty()) return 0.0
        var total = 0.0
        if (startLat != null && startLon != null) {
            total += calculateDistanceMeters(startLat, startLon, places.first().latitude, places.first().longitude)
        }
        for (i in 0 until places.size - 1) {
            total += calculateDistanceMeters(
                places[i].latitude, places[i].longitude,
                places[i + 1].latitude, places[i + 1].longitude
            )
        }
        return total
    }

    private fun twoOptOptimization(
        route: List<PhotoLocationData>,
        startLat: Double?,
        startLon: Double?
    ): List<PhotoLocationData> {
        var currentRoute = route.toMutableList()
        var improved = true
        var iterations = 0
        val maxIterations = 50

        while (improved && iterations < maxIterations) {
            improved = false
            iterations++
            val startIndex = if (startLat != null && startLon != null) 0 else 1

            for (i in startIndex until currentRoute.size - 1) {
                for (k in i + 1 until currentRoute.size) {
                    val currentDist = totalRouteDistance(currentRoute, startLat, startLon)
                    val newRoute = twoOptSwap(currentRoute, i, k)
                    val newDist = totalRouteDistance(newRoute, startLat, startLon)

                    if (newDist < currentDist - 1.0) { // minimum 1 metr poprawy
                        currentRoute = newRoute
                        improved = true
                        break
                    }
                }
                if (improved) break
            }
        }
        return currentRoute
    }

    private fun twoOptSwap(route: List<PhotoLocationData>, i: Int, k: Int): MutableList<PhotoLocationData> {
        val result = mutableListOf<PhotoLocationData>()
        // 1. od 0 do i-1
        for (c in 0 until i) {
            result.add(route[c])
        }
        // 2. od i do k w odwrotnej kolejności
        for (c in k downTo i) {
            result.add(route[c])
        }
        // 3. od k+1 do końca
        for (c in k + 1 until route.size) {
            result.add(route[c])
        }
        return result
    }

    private fun twoOptPlaces(
        route: List<PlaceEntity>,
        startLat: Double?,
        startLon: Double?
    ): List<PlaceEntity> {
        var currentRoute = route.toMutableList()
        var improved = true
        var iterations = 0
        val maxIterations = 50

        while (improved && iterations < maxIterations) {
            improved = false
            iterations++
            val startIndex = if (startLat != null && startLon != null) 0 else 1

            for (i in startIndex until currentRoute.size - 1) {
                for (k in i + 1 until currentRoute.size) {
                    val currentDist = calculatePlacesDistance(currentRoute, startLat, startLon)
                    val newRoute = twoOptSwapPlaces(currentRoute, i, k)
                    val newDist = calculatePlacesDistance(newRoute, startLat, startLon)

                    if (newDist < currentDist - 1.0) {
                        currentRoute = newRoute
                        improved = true
                        break
                    }
                }
                if (improved) break
            }
        }
        return currentRoute
    }

    private fun twoOptSwapPlaces(route: List<PlaceEntity>, i: Int, k: Int): MutableList<PlaceEntity> {
        val result = mutableListOf<PlaceEntity>()
        for (c in 0 until i) result.add(route[c])
        for (c in k downTo i) result.add(route[c])
        for (c in k + 1 until route.size) result.add(route[c])
        return result
    }
}
