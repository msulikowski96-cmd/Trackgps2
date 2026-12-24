package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.LiveTrackingState
import com.example.data.traffic.IncidentWatch
import com.example.data.traffic.RoadIncident
import com.example.data.traffic.RoadIncident.Kind
import com.example.data.traffic.RoadIncidents
import com.example.data.traffic.RoadPath
import com.example.data.traffic.SpeedLimitSection
import com.example.data.traffic.TrafficSettings
import com.example.data.traffic.TrafficTravelTimes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/** Droga po ulicach, ograniczenia prędkości i zdarzenia; odpowiedzi w formacie TomTom, bez internetu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoadAheadTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val key = "abcdefghijklmnop1234567890ABCDEF"
    private val asked = mutableListOf<String>()
    private val minute = 60_000L

    /** Prosto na północ, punkt co ok. 111 m; pierwszy przystanek w punkcie 20. */
    private fun north(count: Int = 41) = (0 until count).map { 52.0 + it * 0.001 to 16.6 }
    private val path = RoadPath(north(), 20, listOf(SpeedLimitSection(0, 10, 50), SpeedLimitSection(10, 40, 90)))

    private fun answering(code: Int = 200, body: String) {
        TrafficTravelTimes.fetch = { asked += it; TrafficTravelTimes.Reply(code, body) }
    }

    @Before fun fresh() { TrafficTravelTimes.reset(); RoadIncidents.reset(); TrafficSettings.setKey(app, "") }

    @After fun clean() {
        TrafficTravelTimes.fetch = { throw IOException("offline") }
        fresh()
    }

    private fun leg(points: List<Pair<Double, Double>>) =
        """{"summary":{"travelTimeInSeconds":300,"noTrafficTravelTimeInSeconds":300},"points":[${points.joinToString(",") { """{"latitude":${it.first},"longitude":${it.second}}""" }}]}"""

    private val route = """{"routes":[{"summary":{"travelTimeInSeconds":600,"noTrafficTravelTimeInSeconds":600},
        "legs":[${leg(north().subList(0, 21))},${leg(north().subList(20, 41))}],
        "sections":[{"startPointIndex":0,"endPointIndex":41,"sectionType":"TRAVEL_MODE","travelMode":"car"},
          {"startPointIndex":0,"endPointIndex":10,"sectionType":"SPEED_LIMIT","maxSpeedLimitInKmh":50},
          {"startPointIndex":10,"endPointIndex":30,"sectionType":"SPEED_LIMIT","maxSpeedLimitInKmh":90},
          {"startPointIndex":30,"endPointIndex":41,"sectionType":"SPEED_LIMIT"}]}]}"""

    @Test fun readsRoadAndLimits() {
        answering(body = route)
        val eta = runBlocking { TrafficTravelTimes.estimate(key, 52.0 to 16.6, listOf(52.02 to 16.6, 52.04 to 16.6), 0L, heading = 12) }!!
        val road = eta.path!!
        assertEquals("oba odcinki, razem z powtórzonym punktem na styku", 42, road.points.size)
        assertEquals(20, road.nextStopIndex)
        assertEquals("sekcje bez liczby nie dają znaku", listOf(50, 90), road.limits.map { it.kmh })
        assertTrue(asked.single().contains("sectionType=speedLimit") && asked.single().contains("vehicleHeading=12"))
    }

    @Test fun limitIsShownOnlyOnTheRoad() {
        assertEquals(50, path.speedLimitAt(52.0052, 16.6))
        assertEquals(90, path.speedLimitAt(52.0152, 16.6001))
        assertNull("równoległa ulica 130 m dalej", path.speedLimitAt(52.0052, 16.602))
        assertNull(path.speedLimitAt(null, null))
        assertTrue(RoadPath.isTooFast(54.0, 50))
        assertFalse("licznik GPS bywa o 2–3 km/h za wysoki", RoadPath.isTooFast(52.0, 50))
        assertFalse(RoadPath.isTooFast(200.0, null))
    }

    @Test fun matchKnowsHowFarWeAre() {
        val m = path.match(52.0105, 16.6)!!
        assertEquals(10, m.segment)
        assertEquals(1167.0, m.alongMeters, 5.0)
        // Trasa wraca tą samą ulicą: liczy się dojazd do najbliższego punktu
        val back = RoadPath(north(21) + north(20).reversed(), 20)
        assertEquals(5, back.match(52.0055, 16.6)!!.segment)
    }

    @Test fun leavingTheRoadAsksForANewOne() {
        answering(body = route)
        fun ask(now: Long, at: Pair<Double, Double>) = runBlocking { TrafficTravelTimes.estimate(key, at, listOf(52.02 to 16.6), now) }
        ask(0L, 52.0 to 16.6)
        ask(minute, 52.01 to 16.6)
        assertEquals("na trasie wynik jest ważny 3 minuty", 1, asked.size)
        ask(30_000L, 52.005 to 16.61)
        assertEquals("zaraz po zapytaniu jeszcze czekamy", 1, asked.size)
        ask(minute, 52.005 to 16.61)
        assertEquals("po zjechaniu z drogi nowa trasa", 2, asked.size)
    }

    private fun incident(id: String, category: Int, vararg line: Pair<Double, Double>) =
        """{"type":"Feature","geometry":{"type":"LineString","coordinates":[${line.joinToString(",") { "[${it.second},${it.first}]" }}]},
           "properties":{"id":"$id","iconCategory":$category,"events":[{"description":"Zderzenie"}],"from":"Kościan","to":"Śmigiel","delay":310}}"""

    @Test fun readsIncidents() {
        val body = """{"incidents":[${incident("a", 1, 52.01 to 16.6, 52.012 to 16.6)},null,{"type":"Feature"},
            {"type":"Feature","geometry":{"type":"Point","coordinates":[16.7,52.1]},"properties":{"iconCategory":9,"from":null,"events":null}},
            ${incident("jam", 6, 52.0 to 16.6)}]}"""
        val all = RoadIncidents.parse(body)
        assertEquals("korki pokazuje już mapa", listOf(Kind.ACCIDENT, Kind.ROAD_WORKS), all.map { it.kind })
        assertEquals(52.01 to 16.6, all[0].line.first())
        assertEquals("Kościan – Śmigiel · Zderzenie · opóźnienie 5 min", all[0].details)
        assertEquals("", all[1].details)
        val url = RoadIncidents.url(key, 52.0 to 16.6)
        assertTrue(url, url.contains("bbox=16.2800,51.8000,16.9200,52.2000") && url.contains("language=pl-PL") && "{" !in url)
    }

    @Test fun warnsOnlyAboutOurRoadAndDirection() {
        fun event(id: String, vararg line: Pair<Double, Double>) = RoadIncident(id, Kind.ROAD_CLOSED, line.toList())
        val ours = event("ours", 52.030 to 16.6, 52.032 to 16.6)
        val opposite = event("opposite", 52.012 to 16.6, 52.010 to 16.6)
        val side = event("side", 52.010 to 16.6, 52.010 to 16.602, 52.010 to 16.604)
        val on = RoadIncidents.onPath(listOf(side, ours, opposite), path)
        assertEquals(listOf("ours"), on.map { it.first.id })

        assertNull("jeszcze za daleko", RoadIncidents.ahead(on, path.match(52.0, 16.6)))
        assertEquals(1112.0, RoadIncidents.ahead(on, path.match(52.02, 16.6))!!.meters, 10.0)
        assertEquals("w trakcie zdarzenia", 0.0, RoadIncidents.ahead(on, path.match(52.031, 16.6))!!.meters, 0.1)
        assertNull("już za nami", RoadIncidents.ahead(on, path.match(52.034, 16.6)))
        assertNull("poza trasą", RoadIncidents.ahead(on, path.match(52.02, 16.61)))
    }

    @Test fun savesTheIncidentLimit() {
        answering(body = """{"incidents":[]}""")
        fun ask(now: Long, lat: Double = 52.0) = runBlocking { RoadIncidents.around(key, lat to 16.6, now) }
        ask(1L); ask(4 * minute, 52.1); ask(15 * minute)
        assertEquals("5 minut w ruchu, 20 na postoju", 1, asked.size)
        ask(6 * minute, 52.1)
        assertEquals(2, asked.size)
        answering(429, "")
        ask(30 * minute, 52.0); ask(50 * minute, 52.3)
        assertEquals("po wyczerpaniu limitu pół godziny ciszy", 3, asked.size)
        assertTrue(runBlocking { RoadIncidents.around("", 52.0 to 16.6) }.isEmpty())
        assertEquals(3, asked.size)
    }

    @Test fun watchAsksOnlyWhileDrivingAndSwitchedOn() {
        answering(body = """{"incidents":[${incident("a", 1, 52.01 to 16.6, 52.012 to 16.6)}]}""")
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val watch = IncidentWatch(app, scope)
        val live = LiveTrackingState(isTrackingActive = true, currentLatitude = 52.0, currentLongitude = 16.6)
        fun settle(ready: () -> Boolean) { repeat(100) { if (!ready()) Thread.sleep(20) } }
        try {
            watch.update(live, path)
            assertTrue("bez klucza nic nie wysyłamy", asked.isEmpty())
            TrafficSettings.setKey(app, key)
            watch.update(live.copy(isPaused = true), path)
            assertTrue(asked.isEmpty())
            watch.update(live, path)
            settle { watch.ahead.value != null }
            assertEquals("a", watch.ahead.value!!.incident.id)
            assertNotNull(watch.incidents.value.singleOrNull())
            TrafficSettings.setShowIncidents(app, false)
            watch.update(live, path)
            assertNull(watch.ahead.value)
            assertTrue(watch.incidents.value.isEmpty())
        } finally { scope.cancel() }
    }
}
