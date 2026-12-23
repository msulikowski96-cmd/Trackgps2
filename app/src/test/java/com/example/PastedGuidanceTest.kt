package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.PlaceEntity
import com.example.data.navigation.RoadTravelTimes
import com.example.data.navigation.RouteOptimizer
import com.example.data.repository.PhotoLocationData
import com.example.data.repository.TrackingRepository
import com.example.data.routes.PasteOrder
import com.example.data.routes.PastedGuidance
import com.example.data.routes.PastedProgress
import com.example.data.routes.RouteEndpoint
import com.example.data.routes.RoutePlanStore
import com.example.ui.components.lookupEndpoint
import com.example.ui.viewmodel.TrackerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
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

    /** Testy nie łączą się z internetem: bez czasów przejazdu liczy się linia prosta. */
    @Before fun offline() { RoadTravelTimes.fetch = { null } }

    private fun order(points: List<PhotoLocationData>, start: Pair<Double, Double>?, end: Pair<Double, Double>? = null) =
        runBlocking { RouteOptimizer.optimize(points, start, end) { it.latitude to it.longitude } }.ordered

    @Test fun orderStartsFromCurrentPosition() {
        val points = listOf(point("Środek", 50.02), point("Daleko", 50.03), point("Blisko", 50.01))
        assertEquals(listOf("Blisko", "Środek", "Daleko"), order(points, 50.0 to 19.0).map { it.name })
        assertEquals(listOf("Daleko", "Środek", "Blisko"), order(points, 50.04 to 19.0).map { it.name })
        assertEquals(listOf("Blisko", "Daleko"), order(points.drop(1), 50.0 to 19.0).map { it.name })
    }

    @Test fun chosenEndIsLast() {
        val points = listOf(point("A", 50.02), point("C", 50.03), point("B", 50.01))
        assertEquals(listOf("B", "A", "C"), order(points, 50.0 to 19.0, 50.035 to 19.0).map { it.name })
    }

    /** 40 losowych tras po 7 punktów: wynik porównany z najlepszą z wszystkich możliwych kolejności. */
    @Test fun orderIsCloseToTheBestPossible() {
        fun length(route: List<PhotoLocationData>) = (listOf(50.1 to 19.15) + route.map { it.latitude to it.longitude })
            .zipWithNext { a, b -> RouteOptimizer.calculateDistanceMeters(a.first, a.second, b.first, b.second) }.sum()
        val random = Random(7)
        var total = 0.0
        var best = 0.0
        repeat(40) {
            val points = List(7) { i -> point("$i", 50.0 + random.nextDouble() * 0.2, 19.0 + random.nextDouble() * 0.3) }
            val result = order(points, 50.1 to 19.15)
            assertEquals(points.toSet(), result.toSet())
            val optimum = permutations(points).minOf { length(it) }
            assertTrue(length(result) <= optimum * 1.15)
            total += length(result)
            best += optimum
        }
        assertTrue("średnio ${total / best}", total <= best * 1.02)
    }

    private fun <T> permutations(items: List<T>): Sequence<List<T>> =
        if (items.size <= 1) sequenceOf(items)
        else items.indices.asSequence().flatMap { i -> permutations(items - items[i]).map { listOf(items[i]) + it } }

    @Test fun visitingMovesToNextAndReturnsToSkippedStops() {
        var g = PastedGuidance(listOf(place(1, 50.01), place(2, 50.02), place(3, 50.03))).select(1)
        g = g.visitCurrent()
        assertEquals(3L, g.currentId)
        g = g.visitCurrent()
        assertEquals(1L, g.currentId)
        assertFalse(g.isFinished)
        assertTrue(g.visitCurrent().isFinished)
    }

    @Test fun newOrderKeepsVisitedFirst() {
        val g = PastedGuidance(listOf(place(1, 50.01), place(2, 50.02), place(3, 50.03), place(4, 50.04))).visitCurrent()
        val reordered = g.withOrder(listOf(4, 3))
        // Punkt 2 pominięty w kolejności (np. dodany w czasie liczenia) trafia na koniec, a nie znika
        assertEquals(listOf(1L, 4L, 3L, 2L), reordered.stops.map { it.id })
        assertEquals(4L, reordered.currentId)
    }

    @Test fun nextPastedAddressesJoinTheSameList() {
        var g = PastedGuidance.EMPTY.plus(listOf(point("A", 50.01), point("B", 50.02))).visitCurrent()
        g = g.plus(listOf(point("B", 50.02), point("C", 50.03)))
        assertEquals(listOf("A", "B", "C"), g.stops.map { it.placeName })
        assertEquals("B", g.current?.placeName)
        assertEquals(3, g.stops.map { it.id }.toSet().size)
        assertTrue(g.stops.all { it.id < 0 })
        assertEquals(PastedProgress(1, 3), g.progress)
        // Zamknięcie karty: zostają odwiedzone, a następne wklejenie zaczyna nową listę z nowymi identyfikatorami
        val closed = g.copy(active = false)
        assertEquals(PastedProgress(1, 1), closed.progress)
        val again = closed.plus(listOf(point("D", 50.04)))
        assertEquals(listOf("A", "D"), again.stops.map { it.placeName })
        assertEquals("D", again.current?.placeName)
        assertEquals(2, again.stops.map { it.id }.toSet().size)
    }

    @Test fun newDayDropsYesterdaysVisits() {
        val g = PastedGuidance.EMPTY.plus(listOf(point("A", 50.01), point("B", 50.02))).forDay(1)!!.visitCurrent()
        assertEquals(1, g.forDay(1)!!.visitedIds.size)
        val tomorrow = g.forDay(2)!!
        assertEquals(listOf("B"), tomorrow.stops.map { it.placeName })
        assertEquals(PastedProgress(0, 1), tomorrow.progress)
        assertEquals(null, g.visitCurrent().forDay(2))
    }

    /** Wklejone adresy należą do bieżącego dnia: bez osobnej trasy w Historii i bez zmian w zapisanych miejscach. */
    @Test fun pastedAddressesJoinTodayAndSurviveRestart() {
        val repo = TrackingRepository(app)
        val today = runBlocking {
            repo.getOrCreateTodaySession().also { repo.addCustomWaypoint(it.id, "Rano", "Punkt", "", 50.2, 19.2) }
        }
        RoutePlanStore.setActiveGroup(app, 77)
        val vm = TrackerViewModel(app)
        vm.startPastedRoute(listOf(point("X", 50.01), point("Y", 50.02), point("Z", 50.03)))
        waitUntil { vm.navigationState.value.isNavigating }
        assertEquals(3, vm.navigationState.value.totalStops)
        assertEquals(1, runBlocking { repo.allSessions.first() }.size)
        assertEquals(listOf("Rano"), runBlocking { repo.dao.getPlacesForSessionSync(today.id) }.map { it.placeName })
        assertEquals(77L, RoutePlanStore.current(app).activeGroupId)
        assertEquals(PastedProgress(0, 3), vm.pastedProgress.value)

        vm.nextStop()
        val restored = TrackerViewModel(app)
        assertTrue(restored.navigationState.value.isNavigating)
        assertEquals(PastedProgress(1, 3), restored.pastedProgress.value)
        assertEquals(1, restored.navigationState.value.currentStopIndex)

        restored.stopRouteGuidance()
        assertFalse(restored.navigationState.value.isNavigating)
        assertEquals(PastedProgress(1, 1), restored.pastedProgress.value)
        RoutePlanStore.setActiveGroup(app, null)
    }

    private fun end(label: String, lat: Double) = RouteEndpoint(label, lat, 19.0)

    /** Kolejność idzie od wybranego początku do wybranego końca, a oba przeżywają zamknięcie aplikacji. */
    @Test fun chosenStartAndEndOrderTheRoute() {
        val points = listOf(point("Środek", 50.02), point("Południe", 50.01), point("Północ", 50.03))
        val vm = TrackerViewModel(app)
        vm.startPastedRoute(points, PasteOrder(start = end("Baza", 50.05), end = end("Dom", 50.0)))
        waitUntil { vm.navigationState.value.isNavigating }
        val state = vm.navigationState.value
        assertEquals(listOf("Północ", "Środek", "Południe"), state.allStops.map { it.placeName })
        assertEquals(3, state.totalStops)

        val restored = PastedGuidance.restore(app)!!
        assertEquals("Baza", restored.start?.label)
        assertEquals("Dom", restored.end?.label)
        vm.stopRouteGuidance()
    }

    /** W trasie układamy od miejsca, gdzie jest kierowca, ale nadal do wybranego końca. */
    @Test fun reorderOnTheWayKeepsChosenEnd() {
        val stops = listOf(place(1, 50.01), place(2, 50.02), place(3, 50.04))
        val g = PastedGuidance(stops, end = end("Dom", 50.0))
        assertFalse(g.underway)
        assertTrue(g.visitCurrent().underway)
        assertFalse(g.visitCurrent().copy(active = false).underway)
        // Z 50.022 najbliżej jest punkt 2, ale trasa kończy się na południu, więc najpierw północ
        fun reordered(end: RouteEndpoint?) = runBlocking {
            RouteOptimizer.optimize(g.waiting, 50.022 to 19.0, end?.let { it.latitude to it.longitude }) { it.latitude to it.longitude }
        }.ordered.map { it.id }
        assertEquals(listOf(3L, 2L, 1L), reordered(g.end))
        assertEquals(2L, reordered(null).first())
    }

    @Test fun pasteEndpointsAreRememberedAndLookedUpOnce() = runBlocking {
        RoutePlanStore.setEnd(app, end("Koniec z Tras", 50.5))
        assertEquals(PasteOrder(end = end("Koniec z Tras", 50.5)), PasteOrder.last(app))
        val order = PasteOrder(start = end("Baza", 50.1))
        PasteOrder.remember(app, order)
        assertEquals(order, PasteOrder.last(app))
        RoutePlanStore.setEnd(app, null)

        val asked = mutableListOf<String>()
        val geocode: suspend (String) -> Pair<Double, Double>? = { asked += it; if (it == "Rynek 1") 51.0 to 20.0 else null }
        assertEquals(order.start, lookupEndpoint(" Baza ", listOf(order.start), geocode).endpoint)
        assertTrue(asked.isEmpty())
        assertEquals(RouteEndpoint("Rynek 1", 51.0, 20.0), lookupEndpoint("Rynek 1", emptyList(), geocode).endpoint)
        assertTrue(lookupEndpoint("Nieznany", emptyList(), geocode).notFound)
        assertFalse(lookupEndpoint("  ", emptyList(), geocode).notFound)
    }
}
