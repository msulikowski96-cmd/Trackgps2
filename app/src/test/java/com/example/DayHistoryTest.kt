package com.example

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.location.TripAndPlaceDetector
import com.example.data.model.DaySessionEntity
import com.example.data.model.LocationPointEntity
import com.example.data.model.StopVisitEntity
import com.example.data.repository.PhotoLocationData
import com.example.data.repository.TrackingRepository
import com.example.ui.screens.HistoryScreen
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Historia: jeden dzień kalendarzowy to jeden wpis. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h1900dp-xhdpi", sdk = [36])
class DayHistoryTest {

    @get:Rule val composeTestRule = createComposeRule()
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val hour = 3_600_000L
    private lateinit var repo: TrackingRepository

    @Before fun freshDatabase() {
        AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(null, null)
        repo = TrackingRepository(app)
    }

    private fun point(session: Long, time: Long, lat: Double, speed: Float = 12f) =
        LocationPointEntity(sessionId = session, latitude = lat, longitude = 19.0, timestamp = time, accuracy = 5f, speed = speed)

    private fun day(date: String, start: Long, end: Long, km: Double, trips: Int = 1) = DaySessionEntity(
        dateString = date, formattedDate = date, startTime = start, endTime = end, totalDistanceMeters = km * 1000, tripCount = trips, placeCount = 1
    )

    @Test fun secondStartContinuesTheSameDay() = runBlocking {
        val first = repo.startNewDaySession()
        repo.closeDaySession(first.id)
        // STOP był 2 godziny temu, po godzinie jazdy
        val now = System.currentTimeMillis()
        repo.dao.updateSession(repo.dao.getSessionById(first.id)!!.copy(startTime = now - 3 * hour, endTime = now - 2 * hour, totalDistanceMeters = 40_000.0))

        val again = repo.startNewDaySession()
        assertEquals(first.id, again.id)
        assertTrue(again.isActive)
        assertEquals(40_000.0, again.totalDistanceMeters, 0.1)
        assertEquals(hour.toDouble(), again.durationMillis().toDouble(), 5_000.0)
        assertEquals(1, repo.allSessions.first().size)

        repo.stopDaySession(again.id)
        assertFalse(repo.dao.getSessionById(first.id)!!.isActive)
    }

    @Test fun forgottenDayEndsAtLastGpsPointAndNewDayStarts() = runBlocking {
        val old = System.currentTimeMillis() - 30 * hour
        val id = repo.dao.insertSession(DaySessionEntity(dateString = "2020-01-01", formattedDate = "1 stycznia 2020", startTime = old, isActive = true))
        repo.dao.insertPoint(point(id, old + 2 * hour, 50.0))
        val today = repo.startNewDaySession()
        assertNotEquals(id, today.id)
        val closed = repo.dao.getSessionById(id)!!
        assertFalse(closed.isActive)
        assertEquals(old + 2 * hour, closed.endTime)
        assertEquals(today.id, repo.getActiveSession()!!.id)
    }

    @Test fun splitDaysAreMergedWithoutLosingData() = runBlocking {
        val base = 1_788_768_300_000L
        val a = repo.dao.insertSession(day("2026-09-07", base, base + hour, 30.0))
        val b = repo.dao.insertSession(day("2026-09-07", base + 3 * hour, base + 5 * hour, 50.0, trips = 2))
        val other = repo.dao.insertSession(day("2026-09-08", base + 24 * hour, base + 25 * hour, 10.0))
        val planned = repo.createSessionFromPhotos("Trasa ze zdjęć", listOf(PhotoLocationData("", "A", "A", 50.0, 19.0), PhotoLocationData("", "B", "B", 51.0, 19.0)))
        repo.dao.insertPoint(point(a, base, 50.0)); repo.dao.insertPoint(point(b, base + 3 * hour, 50.1))
        repo.addCustomWaypoint(b, "Klient", "Punkt trasy", "", 50.1, 19.0)
        val routes = com.example.data.routes.RouteRepository(app).dao
        listOf(a to 1L, b to 1L, b to 2L).forEach { (s, stop) ->
            routes.insertVisit(StopVisitEntity(stopId = stop, groupId = 1, sessionId = s, timestamp = base, latitude = 0.0, longitude = 0.0, distanceMeters = 0.0))
        }

        assertEquals(1, repo.mergeSameDaySessions())
        val merged = repo.dao.getSessionById(a)!!
        assertEquals(80_000.0, merged.totalDistanceMeters, 0.1)
        assertEquals(3, merged.tripCount)
        assertEquals(3 * hour, merged.durationMillis())
        assertEquals(base + 5 * hour, merged.endTime)
        assertEquals(2, repo.getPointsForSessionSync(a).size)
        assertEquals(listOf("Klient"), repo.dao.getPlacesForSessionSync(a).map { it.placeName })
        assertEquals(setOf(1L, 2L), routes.getVisitedStopIds(a).toSet())
        assertEquals(setOf(a, other, planned), repo.dao.getAllSessionsSync().map { it.id }.toSet())
        assertEquals(0, repo.mergeSameDaySessions())
        // Przywrócenie kopii nie doda z powrotem wpisu wchłoniętego przez połączony dzień
        assertTrue(merged.containsStart("2026-09-07", base + 3 * hour))
        assertFalse(merged.containsStart("2026-09-08", base + 3 * hour))
    }

    @Test fun plannedRouteIsNotTheLatestDay() = runBlocking {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val now = System.currentTimeMillis()
        val id = repo.dao.insertSession(day(today, now - 9 * hour, now - hour, 20.0))
        val planned = repo.createSessionFromPhotos("Trasa ze zdjęć", listOf(PhotoLocationData("", "A", "A", 50.0, 19.0), PhotoLocationData("", "B", "B", 51.0, 19.0)))
        assertTrue(repo.dao.getSessionById(planned)!!.isPlannedRoute)
        assertEquals(id, repo.latestSessionFlow.first()!!.id)
        assertEquals(id, repo.startNewDaySession().id)
    }

    @Test fun breakWithoutTrackingIsNotATrip() = runBlocking {
        val base = 1_788_768_300_000L
        // 5 km jazdy, 2 godziny przerwy i start 55 km dalej, potem znowu 5 km
        val points = (0..50).map { point(1, base + it * 10_000L, 50.0 + it * 0.0009) } +
            (0..50).map { point(1, base + 2 * hour + it * 10_000L, 50.5 + it * 0.0009) }
        val result = TripAndPlaceDetector.analyze(1, points, repo.geocoder)
        assertEquals(2, result.trips.size)
        assertEquals(10_000.0, result.trips.sumOf { it.distanceMeters }, 300.0)
    }

    @Test fun historyScreenSeparatesPlannedRoutes() {
        val base = 1_788_768_300_000L
        val sessions = listOf(
            day("2026-09-08", base + 24 * hour, base + 33 * hour, 86.4).copy(id = 4, formattedDate = "8 września 2026"),
            day("2026-09-07", base + 3 * hour, base + 5 * hour, 50.0).copy(id = 2, formattedDate = "7 września 2026"),
            day("2026-09-07", base, base + hour, 30.0).copy(id = 1, formattedDate = "7 września 2026"),
            day("2026-09-07_1788768300000", base, base + hour, 120.0).copy(id = 3, formattedDate = "Trasa ze zdjęć")
        )
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                    HistoryScreen(sessions = sessions, viewModel = null, onSessionClick = {}, onDeleteSession = {}, onSeedSampleDay = {}, showDebugTools = false)
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_merge_card").assertExists()
        composeTestRule.onRoot().captureRoboImage(filePath = "build/screens/history_days.png")
    }
}
