package com.example.ui.viewmodel

import com.example.data.model.PlaceEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.StopVisitEntity
import com.example.data.navigation.RouteOptimizer

/** Punkt wskazany ręcznie na karcie prowadzenia (dotknięcie listy albo „Poprzedni”). */
data class GuidanceSelection(
    val stopId: Long,
    /** Punkt był już załatwiony w chwili wyboru – wtedy samo zaliczenie nie przesuwa celu dalej. */
    val wasHandled: Boolean
)

/**
 * Prowadzenie punkt po punkcie dla trasy z bazy adresów wybranej na dziś. Stan jest liczony z bazy
 * (kolejność punktów i zaliczenia dnia), więc zgadza się z zakładką Trasy i automatycznym zapisem.
 * Identyfikatory w [NavigationGuidanceState.allStops] to identyfikatory punktów trasy, a nie miejsc z historii.
 */
object RouteGuidance {

    fun build(
        stops: List<RouteStopEntity>,
        visits: List<StopVisitEntity>,
        selection: GuidanceSelection?,
        latitude: Double?,
        longitude: Double?
    ): NavigationGuidanceState {
        val located = stops.filter { it.hasPosition }.sortedWith(compareBy({ it.orderIndex }, { it.id }))
        val visitByStop = visits.associateBy { it.stopId }
        val selected = selection?.let { sel ->
            located.firstOrNull { it.id == sel.stopId }?.takeIf { sel.wasHandled || it.id !in visitByStop }
        }
        val target = selected ?: located.firstOrNull { it.id !in visitByStop } ?: return NavigationGuidanceState()

        val places = located.map { s ->
            val time = visitByStop[s.id]?.timestamp ?: 0L
            PlaceEntity(
                id = s.id,
                sessionId = 0,
                latitude = s.latitude!!,
                longitude = s.longitude!!,
                arrivalTimestamp = time,
                departureTimestamp = time,
                durationMinutes = 0,
                placeName = s.name,
                addressDetails = s.address.takeIf { it != s.name }
            )
        }
        val index = located.indexOf(target)
        val distance = if (latitude != null && longitude != null) {
            RouteOptimizer.calculateDistanceMeters(latitude, longitude, target.latitude!!, target.longitude!!)
        } else null
        return NavigationGuidanceState(
            isNavigating = true,
            currentStopIndex = index,
            totalStops = located.size,
            currentTargetPlace = places[index],
            distanceToTargetMeters = distance,
            bearingToTarget = if (latitude != null && longitude != null) {
                RouteOptimizer.calculateBearing(latitude, longitude, target.latitude!!, target.longitude!!)
            } else 0f,
            estimatedTimeMinutes = distance?.let { estimateMinutes(it) } ?: 0,
            completedStopIds = located.filter { visitByStop[it.id]?.missed == false }.map { it.id }.toSet(),
            missedStopIds = located.filter { visitByStop[it.id]?.missed == true }.map { it.id }.toSet(),
            allStops = places
        )
    }

    /** Orientacyjny czas dojazdu przy średnio 40 km/h w linii prostej. */
    fun estimateMinutes(distanceMeters: Double): Int = (distanceMeters / 1000.0 / 40.0 * 60.0).toInt().coerceAtLeast(1)
}
