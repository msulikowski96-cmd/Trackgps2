package com.example

import com.example.data.navigation.CuOptOptimizer
import com.example.data.navigation.RouteOptimizer
import com.example.data.model.PlaceEntity
import com.example.data.repository.PhotoLocationData
import org.junit.Assert.assertEquals
import org.junit.Test

/** Trasy ze zdjęć/skanu: ustawiony koniec trasy wyznacza ostatni punkt. */
class RouteEndOptimizationTest {

    private fun p(name: String, lat: Double, lon: Double) =
        PhotoLocationData(photoUri = "", address = name, name = name, latitude = lat, longitude = lon)

    @Test fun photoRouteEndsClosestToChosenEnd() {
        val points = listOf(p("A", 50.02, 19.0), p("C", 50.03, 19.0), p("B", 50.01, 19.0))
        val result = CuOptOptimizer.optimizeWithCuOpt(points, 50.0, 19.0, 50.035, 19.0)
        assertEquals(listOf("B", "A", "C"), result.orderedPoints.map { it.name })
    }

    @Test fun twoPointsAreOrderedTowardsTheEnd() {
        val points = listOf(p("Daleko", 50.05, 19.0), p("Blisko", 50.01, 19.0))
        val result = CuOptOptimizer.optimizeWithCuOpt(points, 50.0, 19.0, 50.06, 19.0)
        assertEquals(listOf("Blisko", "Daleko"), result.orderedPoints.map { it.name })
    }

    @Test fun remainingStopsKeepTheEndLast() {
        fun place(id: Long, lat: Double) = PlaceEntity(
            id = id, sessionId = 1, placeName = "P$id", latitude = lat, longitude = 19.0,
            arrivalTimestamp = 0L, departureTimestamp = 0L, durationMinutes = 0L
        )
        val places = listOf(place(1, 50.03), place(2, 50.01), place(3, 50.02))
        val result = RouteOptimizer.optimizePlaces(places, 50.0, 19.0, 50.04, 19.0)
        assertEquals(listOf(2L, 3L, 1L), result.orderedPlaces.map { it.id })
    }
}
