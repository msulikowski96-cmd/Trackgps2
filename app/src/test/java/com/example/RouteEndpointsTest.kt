package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.routes.RouteClustering
import com.example.data.routes.RouteEndpoint
import com.example.data.routes.RoutePlanStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RouteEndpointsTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @org.junit.Before fun offline() { com.example.data.navigation.RoadTravelTimes.fetch = { null } }

    // Punkty na jednej linii na wschód od startu (lon rośnie): 0 jest najbliżej startu, 4 najdalej.
    private val line = (0..4).map { 50.0 to (20.0 + it * 0.1) }

    @Test fun orderFollowsLineFromStart() {
        val shuffled = listOf(line[3], line[0], line[4], line[2], line[1])
        val order = RouteClustering.orderWithEndpoints(shuffled, 50.0, 19.9)
        assertEquals(listOf(1, 4, 3, 0, 2), order)
    }

    @Test fun endpointPullsRouteToFinishNearEnd() {
        // Start na środku, koniec na zachodzie: trasa ma się skończyć przy zachodnim punkcie, a nie na wschodzie.
        val order = RouteClustering.orderWithEndpoints(line, 50.0, 20.2, 50.0, 19.9)
        assertEquals(0, order.last())
        assertEquals(5, order.size)
        assertEquals(order.toSet(), line.indices.toSet())
    }

    @Test fun withoutEndpointsMatchesNearestNeighbour() {
        val pts = listOf(50.0 to 20.3, 50.0 to 20.0, 50.0 to 20.1)
        assertEquals(RouteClustering.nearestNeighbourOrder(pts), RouteClustering.orderWithEndpoints(pts))
    }

    @Test fun endpointsSurviveRestart() {
        RoutePlanStore.setStart(app, RouteEndpoint("Dom, Prosta 1, Kraków", 50.06, 19.94))
        RoutePlanStore.setEnd(app, RouteEndpoint("Baza", 50.1, 20.0))
        // Nowy odczyt z pamięci telefonu (RoutePlanStore trzyma stan w pamięci, więc sprawdzamy bezpośrednio prefs)
        val p = app.getSharedPreferences("route_plan", android.content.Context.MODE_PRIVATE)
        assertEquals("Dom, Prosta 1, Kraków", p.getString("start_label", null))
        assertEquals("19.94", p.getString("start_lon", null))
        assertEquals("Baza", p.getString("end_label", null))
        assertEquals("Baza", RoutePlanStore.current(app).end?.label)

        RoutePlanStore.setEnd(app, null)
        assertNull(RoutePlanStore.current(app).end)
        assertNull(p.getString("end_label", null))
        assertTrue(RoutePlanStore.current(app).start != null)
        RoutePlanStore.setStart(app, null)
    }

    @Test fun optimizeOrderEndsNearEndAddress() = kotlinx.coroutines.runBlocking {
        val repo = com.example.data.routes.RouteRepository(app)
        val stops = line.mapIndexed { i, (lat, lon) ->
            com.example.data.routes.ImportedStop("P$i", "Adres $i", lat, lon, group = "Test końca")
        }
        repo.importStops(stops.shuffled(java.util.Random(3)), null, null)
        val group = repo.dao.getGroups().first { it.name == "Test końca" }
        // Start na środku (20.2), koniec na zachodzie (19.9): ostatni ma być najbardziej zachodni punkt P0.
        repo.optimizeOrder(group.id, 50.0, 20.2, 50.0, 19.9)
        val ordered = repo.dao.getStops(group.id).sortedBy { it.orderIndex }
        assertEquals("P0", ordered.last().name)
        assertEquals(5, ordered.size)
    }
}
