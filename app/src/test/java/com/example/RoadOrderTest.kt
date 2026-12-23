package com.example

import com.example.data.navigation.OptimizedRoute
import com.example.data.navigation.RoadTravelTimes
import com.example.data.navigation.RouteOptimizer
import com.example.data.routes.RouteClustering
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import kotlin.random.Random

/** Kolejność według czasu przejazdu po drogach; zamiast serwera OSRM udawane odpowiedzi w jego formacie. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoadOrderTest {

    private val asked = mutableListOf<String>()

    @After fun offline() { RoadTravelTimes.fetch = { null } }

    /** Odpowiada jak OSRM: [seconds] daje czas między współrzędnymi (szerokość, długość); null = brak dojazdu. */
    private fun server(seconds: (Pair<Double, Double>, Pair<Double, Double>) -> Double?): (String) -> String? = { url ->
        asked += url
        val points = url.substringAfter("/driving/").substringBefore("?").split(";").map { p ->
            p.split(",").let { it[1].toDouble() to it[0].toDouble() }
        }
        val sources = url.substringAfter("sources=", "").ifEmpty { points.indices.joinToString(";") }.split(";").map { it.toInt() }
        sources.joinToString(",", "{\"code\":\"Ok\",\"durations\":[", "]}") { from ->
            points.joinToString(",", "[", "]") { to -> if (points[from] == to) "0" else seconds(points[from], to).toString() }
        }
    }

    private fun line(a: Pair<Double, Double>, b: Pair<Double, Double>) =
        RouteOptimizer.calculateDistanceMeters(a.first, a.second, b.first, b.second) / 14

    private fun optimize(points: List<Pair<Double, Double>>, start: Pair<Double, Double>?, end: Pair<Double, Double>? = null) =
        runBlocking { RouteOptimizer.optimize(points, start, end) { it } }

    /** Rzeka wzdłuż południka 19.0: przejazd na drugi brzeg to pół godziny, choć punkty naprzeciw siebie dzieli 700 m. */
    @Test fun riverIsCrossedOnce() {
        val west = listOf(50.01, 50.03, 50.05).map { it to 18.995 }
        val east = listOf(50.01, 50.03, 50.05).map { it to 19.005 }
        val points = (west + east).shuffled(Random(3))
        fun crossings(route: OptimizedRoute<Pair<Double, Double>>) = route.ordered.zipWithNext().count { (a, b) -> (a.second < 19) != (b.second < 19) }

        RoadTravelTimes.fetch = { throw IOException("brak sieci") }
        val straight = optimize(points, 50.0 to 18.995)
        assertNull(straight.drivingSeconds)
        assertTrue("linia prosta skacze przez rzekę", crossings(straight) > 1)
        assertTrue(straight.basis.contains("linii prostej"))

        RoadTravelTimes.fetch = server { a, b -> line(a, b) + if ((a.second < 19) != (b.second < 19)) 1800.0 else 0.0 }
        val road = optimize(points, 50.0 to 18.995)
        assertEquals(1, crossings(road))
        assertEquals(points.toSet(), road.ordered.toSet())
        assertTrue(road.drivingSeconds!! in 1800.0..3600.0)
        assertTrue(road.basis, road.basis.contains("min jazdy bez korków"))
    }

    /** Czas tam i z powrotem jest inny (drogi jednokierunkowe): 60 losowych tras kontra najlepsza możliwa kolejność. */
    @Test fun oneWayTimesAreRespected() {
        val random = Random(11)
        var total = 0.0
        var best = 0.0
        repeat(60) { round ->
            val n = 6
            val times = Array(n + 2) { a -> DoubleArray(n + 2) { b -> if (a == b) 0.0 else 100 + random.nextDouble() * 1000 } }
            val end = if (round % 2 == 0) n + 1 else null
            fun cost(order: List<Int>) = (listOf(n) + order + listOfNotNull(end)).zipWithNext { a, b -> times[a][b] }.sum()
            val (order, seconds) = RouteClustering.orderByTimes(times, (0 until n).toList(), n, end)
            assertEquals((0 until n).toSet(), order.toSet())
            assertEquals(cost(order), seconds, 1e-6)
            total += seconds
            best += permutations((0 until n).toList()).minOf { cost(it) }
        }
        assertTrue("średnio ${total / best}", total <= best * 1.08)
    }

    private fun permutations(items: List<Int>): Sequence<List<Int>> =
        if (items.size <= 1) sequenceOf(items) else items.asSequence().flatMap { i -> permutations(items - i).map { listOf(i) + it } }

    @Test fun withoutStartFirstPointStaysFirst() {
        RoadTravelTimes.fetch = server(::line)
        val points = listOf(50.02 to 19.0, 50.09 to 19.0, 50.03 to 19.0)
        assertEquals(listOf(50.02 to 19.0, 50.03 to 19.0, 50.09 to 19.0), optimize(points, null).ordered)
        assertEquals(points.take(1), optimize(points.take(1), null).ordered)
        assertTrue(optimize(emptyList(), null).ordered.isEmpty())
    }

    @Test fun backupServerAndMissingRoad() = runBlocking {
        val points = listOf(50.0 to 19.0, 50.1 to 19.0)
        val works = server { a, _ -> if (a.first == 50.0) 600.0 else null }
        RoadTravelTimes.fetch = { url -> if ("project-osrm" in url) "{\"code\":\"TooBig\"}" else works(url) }
        val times = RoadTravelTimes.between(points)!!
        assertEquals(600.0, times[0][1], 0.0)
        assertEquals("bez dojazdu: zgrubny czas w linii prostej", 11_119.0 / 8, times[1][0], 5.0)
        assertTrue(asked.single().contains("19.00000,50.00000;19.00000,50.10000?"))
        RoadTravelTimes.fetch = { "<html>" }
        assertNull(RoadTravelTimes.between(points))
    }

    /** Ponad 100 punktów nie mieści się w jednym zapytaniu, więc czasy przychodzą partiami. */
    @Test fun longRouteIsAskedInParts() = runBlocking {
        RoadTravelTimes.fetch = server(::line)
        val points = List(120) { 50.0 + it * 0.001 to 19.0 }
        val times = RoadTravelTimes.between(points)!!
        assertEquals(2, asked.size)
        assertEquals(120, times.size)
        assertEquals(line(points[119], points[0]), times[119][0], 0.5)
        assertNull(RoadTravelTimes.between(List(201) { 50.0 to 19.0 + it * 0.001 }))
        assertEquals(2, asked.size)
    }
}
