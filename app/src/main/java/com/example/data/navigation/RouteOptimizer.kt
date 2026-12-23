package com.example.data.navigation

import com.example.data.routes.RouteClustering
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Punkty w kolejności jazdy. */
data class OptimizedRoute<T>(
    val ordered: List<T>,
    /** Czas jazdy całą trasą po drogach, bez korków i postojów; null = nie było czasów z mapy dróg (np. brak internetu) i liczono w linii prostej. */
    val drivingSeconds: Double?
) {
    /** Dopisek do komunikatu: skąd wzięła się kolejność. */
    val basis: String
        get() {
            val minutes = ((drivingSeconds ?: return "Mapa dróg nie odpowiada – policzono w linii prostej.") / 60).roundToInt().coerceAtLeast(1)
            val time = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
            return "Według czasu przejazdu po drogach: ok. $time jazdy bez korków."
        }
}

/**
 * Układa kolejność punktów: według czasu przejazdu po drogach ([RoadTravelTimes]), a bez internetu według
 * odległości w linii prostej. Najbliższy sąsiad plus poprawki, patrz [RouteClustering].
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
     * Najszybsza kolejność od [start] (zwykle GPS kierowcy) do [end]. Bez obu zaczyna od pierwszego punktu,
     * bez samego końca kończy się tam, gdzie wyjdzie najkrócej.
     */
    suspend fun <T> optimize(
        items: List<T>,
        start: Pair<Double, Double>?,
        end: Pair<Double, Double>?,
        position: (T) -> Pair<Double, Double>
    ): OptimizedRoute<T> = withContext(Dispatchers.Default) {
        if (items.isEmpty()) return@withContext OptimizedRoute(items, null)
        if (start == null && end == null) {
            val rest = optimizeBetween(items.drop(1), position(items.first()), null, position)
            return@withContext rest.copy(ordered = items.take(1) + rest.ordered)
        }
        optimizeBetween(items, start, end, position)
    }

    private suspend fun <T> optimizeBetween(
        items: List<T>,
        start: Pair<Double, Double>?,
        end: Pair<Double, Double>?,
        position: (T) -> Pair<Double, Double>
    ): OptimizedRoute<T> {
        val points = items.map(position)
        val straight = RouteClustering.orderWithEndpoints(points, start?.first, start?.second, end?.first, end?.second)
        val times = RoadTravelTimes.between(points + listOfNotNull(start, end))
            ?: return OptimizedRoute(straight.map { items[it] }, null)
        val startIndex = if (start != null) points.size else null
        val endIndex = if (end != null) points.size + listOfNotNull(start).size else null
        val (order, seconds) = RouteClustering.orderByTimes(times, straight, startIndex, endIndex)
        return OptimizedRoute(order.map { items[it] }, seconds)
    }
}
