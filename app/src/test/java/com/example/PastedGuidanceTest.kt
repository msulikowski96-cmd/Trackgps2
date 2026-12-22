package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.PlaceEntity
import com.example.data.navigation.RouteOptimizer
import com.example.data.repository.PhotoLocationData
import com.example.data.repository.TrackingRepository
import com.example.data.routes.PastedGuidance
import com.example.data.routes.RoutePlanStore
import com.example.ui.viewmodel.TrackerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import kotlin.random.Random

/** Prowadzenie po wklejonych adresach i układanie kolejności od pozycji GPS. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PastedGuidanceTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private fun point(name: String, lat: Double, lon: Double = 19.0) =
        PhotoLocationData(photoUri = "", address = name, name = name, latitude = lat, longitude = lon)

    private fun place(id: Long, lat: Double) = PlaceEntity(
        id = id, sessionId = 1, placeName = "P$id", latitude = lat, longitude = 19.0,
        arrivalTimestamp = 0L, departureTimestamp = 0L, durationMinutes = 0L
    )

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
        assertTrue("warunek nie został spełniony", condition())
    }

    @Test fun orderStartsFromCurrentPosition() {
        val points = listOf(point("Środek", 50.02), point("Daleko", 50.03), point("Blisko", 50.01))
        assertEquals(listOf("Blisko", "Środek", "Daleko"), RouteOptimizer.optimizeRoute(points, 50.0, 19.0).orderedPoints.map { it.name })
        assertEquals(listOf("Daleko", "Środek", "Blisko"), RouteOptimizer.optimizeRoute(points, 50.04, 19.0).orderedPoints.map { it.name })
        assertEquals(listOf("Blisko", "Daleko"), RouteOptimizer.optimizeRoute(points.drop(1), 50.0, 19.0).orderedPoints.map { it.name })
    }

    @Test fun chosenEndIsLast() {
        val points = listOf(point("A", 50.02), point("C", 50.03), point("B", 50.01))
        assertEquals(listOf("B", "A", "C"), RouteOptimizer.optimizeRoute(points, 50.0, 19.0, 50.035, 19.0).orderedPoints.map { it.name })
    }

    /** 40 losowych tras po 7 punktów: wynik porównany z najlepszą z wszystkich możliwych kolejności. */
    @Test fun orderIsCloseToTheBestPossible() {
        val random = Random(7)
        var total = 0.0
        var best = 0.0
        repeat(40) {
            val points = List(7) { i -> point("$i", 50.0 + random.nextDouble() * 0.2, 19.0 + random.nextDouble() * 0.3) }
            val result = RouteOptimizer.optimizeRoute(points, 50.1, 19.15)
            assertEquals(points.toSet(), result.orderedPoints.toSet())
            val optimum = permutations(points).minOf { RouteOptimizer.totalRouteDistance(it, 50.1, 19.15) }
            assertTrue(result.optimizedDistanceMeters <= optimum * 1.15)
            total += result.optimizedDistanceMeters
            best += optimum
        }
        assertTrue("średnio ${total / best}", total <= best * 1.02)
    }

    private fun <T> permutations(items: List<T>): Sequence<List<T>> =
        if (items.size <= 1) sequenceOf(items)
        else items.indices.asSequence().flatMap { i -> permutations(items - items[i]).map { listOf(items[i]) + it } }

    @Test fun visitingMovesToNextAndReturnsToSkippedStops() {
        var g = PastedGuidance(1, listOf(place(1, 50.01), place(2, 50.02), place(3, 50.03))).select(1)
        g = g.visitCurrent()
        assertEquals(3L, g.currentId)
        g = g.visitCurrent()
        assertEquals(1L, g.currentId)
        assertFalse(g.isFinished)
        assertTrue(g.visitCurrent().isFinished)
    }

    @Test fun reorderKeepsVisitedAndStartsNearest() {
        val g = PastedGuidance(1, listOf(place(1, 50.01), place(2, 50.02), place(3, 50.03), place(4, 50.04))).visitCurrent()
        val reordered = g.reorderFrom(50.05, 19.0)
        assertEquals(listOf(1L, 4L, 3L, 2L), reordered.stops.map { it.id })
        assertEquals(4L, reordered.currentId)
    }

    @Test fun pastedRouteDoesNotTouchTodayAndSurvivesRestart() {
        val repo = TrackingRepository(app)
        val today = runBlocking {
            repo.getOrCreateTodaySession().also { repo.addCustomWaypoint(it.id, "Rano", "Punkt", "", 50.2, 19.2) }
        }
        RoutePlanStore.setActiveGroup(app, 77)
        val vm = TrackerViewModel(app)
        vm.startPastedRoute("Kurs", listOf(point("X", 50.01), point("Y", 50.02), point("Z", 50.03)))
        waitUntil { vm.navigationState.value.isNavigating }
        assertEquals(3, vm.navigationState.value.totalStops)
        assertEquals(listOf("Rano"), runBlocking { repo.dao.getPlacesForSessionSync(today.id) }.map { it.placeName })
        assertEquals(77L, RoutePlanStore.current(app).activeGroupId)

        vm.nextStop()
        val restored = TrackerViewModel(app)
        waitUntil { restored.navigationState.value.isNavigating }
        assertEquals(1, restored.navigationState.value.completedStopIds.size)
        assertEquals(1, restored.navigationState.value.currentStopIndex)

        restored.stopRouteGuidance()
        assertFalse(restored.navigationState.value.isNavigating)
        RoutePlanStore.setActiveGroup(app, null)
    }
}
