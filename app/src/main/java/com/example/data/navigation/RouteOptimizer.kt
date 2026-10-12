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

object RouteOptimizer {

    private const val EARTH_RADIUS_METERS = 6371000.0

    fun calculateDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_METERS * c
    }

    fun calculateBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val lat1Rad = Math.toRadians(lat1)
        val lat2Rad = Math.toRadians(lat2)
        val dLonRad = Math.toRadians(lon2 - lon1)

        val y = sin(dLonRad) * cos(lat2Rad)
        val x = cos(lat1Rad) * sin(lat2Rad) - sin(lat1Rad) * cos(lat2Rad) * cos(dLonRad)
        val bearing = Math.toDegrees(atan2(y, x))
        return ((bearing + 360) % 360).toFloat()
    }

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

    fun optimizeRoute(
        points: List<PhotoLocationData>,
        startLat: Double? = null,
        startLon: Double? = null
    ): OptimizationResult {
        if (points.size <= 2) {
            val dist = totalRouteDistance(points, startLat, startLon)
            return OptimizationResult(points, dist, dist, 0.0, 0.0)
        }

        val originalDistance = totalRouteDistance(points, startLat, startLon)

        val unvisited = points.toMutableList()
        val route = mutableListOf<PhotoLocationData>()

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

            val nextPoint = unvisited.removeAt(nearestIndex)
            route.add(nextPoint)
            currentLat = nextPoint.latitude
            currentLon = nextPoint.longitude
        }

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

    fun optimizePlaces(
        places: List<PlaceEntity>,
        startLat: Double? = null,
        startLon: Double? = null
    ): PlaceOptimizationResult {
        val photoData = places.map {
            PhotoLocationData(
                uriString = it.photoUri ?: "",
                latitude = it.latitude,
                longitude = it.longitude,
                title = it.name
            )
        }
        val result = optimizeRoute(photoData, startLat, startLon)
        val reorderedPlaces = result.orderedPoints.mapNotNull { p ->
            places.firstOrNull { it.latitude == p.latitude && it.longitude == p.longitude }
        }
        return PlaceOptimizationResult(
            orderedPlaces = reorderedPlaces,
            originalDistanceMeters = result.originalDistanceMeters,
            optimizedDistanceMeters = result.optimizedDistanceMeters,
            distanceSavedMeters = result.distanceSavedMeters,
            percentageSaved = result.percentageSaved
        )
    }

    private fun twoOptOptimization(
        route: List<PhotoLocationData>,
        startLat: Double?,
        startLon: Double?
    ): List<PhotoLocationData> {
        var bestRoute = route.toMutableList()
        var bestDist = totalRouteDistance(bestRoute, startLat, startLon)
        var improved = true

        while (improved) {
            improved = false
            for (i in 1 until bestRoute.size - 1) {
                for (j in i + 1 until bestRoute.size) {
                    val newRoute = bestRoute.toMutableList()
                    newRoute.subList(i, j + 1).reverse()
                    val newDist = totalRouteDistance(newRoute, startLat, startLon)
                    if (newDist < bestDist - 1.0) {
                        bestRoute = newRoute
                        bestDist = newDist
                        improved = true
                    }
                }
            }
        }
        return bestRoute
    }
}
