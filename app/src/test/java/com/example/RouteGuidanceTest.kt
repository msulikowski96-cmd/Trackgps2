package com.example

import com.example.data.model.RouteStopEntity
import com.example.data.model.StopVisitEntity
import com.example.ui.viewmodel.GuidanceSelection
import com.example.ui.viewmodel.RouteGuidance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prowadzenie punkt po punkcie po trasie wybranej w zakładce Trasy. */
class RouteGuidanceTest {

    private fun stop(id: Long, order: Int, lat: Double? = 50.0 + order * 0.01) = RouteStopEntity(
        id = id, groupId = 1, name = "Klient $id", address = "Adres $id", latitude = lat, longitude = lat?.let { 19.9 }, orderIndex = order
    )

    private fun visit(stopId: Long, missed: Boolean = false) = StopVisitEntity(
        stopId = stopId, groupId = 1, sessionId = 5, timestamp = 1000L, latitude = 50.0, longitude = 19.9,
        distanceMeters = 0.0, missed = missed
    )

    private val stops = listOf(stop(12, 1), stop(11, 0), stop(13, 2), stop(14, 3, lat = null))

    @Test fun startsAtFirstStopInRouteOrderAndSkipsUnlocated() {
        val g = RouteGuidance.build(stops, emptyList(), null, 50.0, 19.9)
        assertTrue(g.isNavigating)
        assertEquals(listOf(11L, 12L, 13L), g.allStops.map { it.id })
        assertEquals(11L, g.currentTargetPlace?.id)
        assertEquals(3, g.totalStops)
        assertEquals(0.0, g.distanceToTargetMeters!!, 1.0)
    }

    @Test fun visitedAndMissedStopsMoveTheTarget() {
        val g = RouteGuidance.build(stops, listOf(visit(11), visit(12, missed = true)), null, 50.0, 19.9)
        assertEquals(13L, g.currentTargetPlace?.id)
        assertEquals(setOf(11L), g.completedStopIds)
        assertEquals(setOf(12L), g.missedStopIds)
    }

    @Test fun selectedStopIsTargetUntilItIsVisited() {
        val sel = GuidanceSelection(13, wasHandled = false)
        assertEquals(13L, RouteGuidance.build(stops, emptyList(), sel, null, null).currentTargetPlace?.id)
        assertEquals(11L, RouteGuidance.build(stops, listOf(visit(13)), sel, null, null).currentTargetPlace?.id)
    }

    @Test fun alreadyVisitedStopCanBeOpenedAgain() {
        val g = RouteGuidance.build(stops, listOf(visit(11)), GuidanceSelection(11, wasHandled = true), null, null)
        assertEquals(11L, g.currentTargetPlace?.id)
    }

    @Test fun withoutGpsDistanceIsUnknown() {
        assertNull(RouteGuidance.build(stops, emptyList(), null, null, null).distanceToTargetMeters)
    }

    @Test fun endsWhenEveryStopIsHandled() {
        assertFalse(RouteGuidance.build(stops, listOf(visit(11), visit(12), visit(13)), null, 50.0, 19.9).isNavigating)
        assertFalse(RouteGuidance.build(emptyList(), emptyList(), null, 50.0, 19.9).isNavigating)
    }
}
