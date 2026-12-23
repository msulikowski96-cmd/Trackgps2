package com.example

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.example.data.model.PlaceEntity
import com.example.data.model.TimelineEvent
import com.example.ui.screens.DayDetailScreen
import com.example.ui.screens.PlaceCard
import com.example.ui.screens.TimelineEventRow
import com.example.ui.components.PlaceEditForm
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

    @Test fun editedAndDeletedPlacesSurviveRecalculation() = runBlocking {
        val base = 1_788_768_300_000L
        val min = 60_000L
        val id = repo.dao.insertSession(day("2026-09-07", base, base + 3 * hour, 0.0))
        // Dwa postoje po 30 min, między nimi i po nich jazda
        var t = base
        fun stay(lat: Double) { repeat(31) { points += point(id, t, lat, 0f); t += min } }
        fun drive(from: Double) { repeat(20) { points += point(id, t, from + it * 0.002); t += 15_000L } }
        points.clear()
        stay(50.0); drive(50.01); stay(50.06); drive(50.07)
        points.forEach { repo.dao.insertPoint(it) }
        repo.recalculateSession(id)
        val stays = repo.dao.getPlacesForSessionSync(id)
        assertEquals(2, stays.size)

        val edited = stays[0].copy(placeName = "Magazyn", arrivalTimestamp = stays[0].arrivalTimestamp + 5 * min)
        repo.updatePlace(edited)
        repo.deletePlace(stays[1].id)
        assertEquals(1, repo.dao.getSessionById(id)!!.placeCount)

        repo.recalculateSession(id)
        val after = repo.dao.getPlacesForSessionSync(id).single()
        assertEquals("Magazyn", after.placeName)
        assertEquals(edited.arrivalTimestamp, after.arrivalTimestamp)
        assertEquals(stays[0].durationMinutes - 5, after.durationMinutes)
    }

    private val points = mutableListOf<LocationPointEntity>()

    @Test fun editingRoutePointMovesItsVisit() = runBlocking {
        val base = 1_788_768_300_000L
        val id = repo.dao.insertSession(day("2026-09-07", base, base + hour, 30.0))
        val place = repo.addCustomWaypoint(id, "Klient", "Punkt trasy", "Kraków", 50.1, 19.0, base + 10)
        val routes = com.example.data.routes.RouteRepository(app).dao
        routes.insertVisit(StopVisitEntity(stopId = 1, groupId = 1, sessionId = id, timestamp = base + 10, latitude = 0.0, longitude = 0.0, distanceMeters = 0.0))
        assertEquals("Punkt trasy", place.tag)
        assertEquals("Kraków", place.note)

        repo.updatePlace(place.copy(placeName = "Klient 2", arrivalTimestamp = base + 5000))
        val saved = repo.dao.getPlaceById(place.id)!!
        assertEquals("Klient 2", saved.placeName)
        assertEquals("[Punkt trasy] Kraków", saved.addressDetails)
        assertEquals(base + 5000, saved.departureTimestamp)
        assertEquals(0L, saved.durationMinutes)
        assertEquals(base + 5000, routes.getVisit(1, id)!!.timestamp)

        // Punkty dopisane do zakończonego dnia nie dostają dzisiejszej daty
        assertEquals(base + hour, repo.addBatchWaypoints(id, listOf(PhotoLocationData("", "A", "A", 50.0, 19.0))).single().arrivalTimestamp)
    }

    private val stay = PlaceEntity(5, 1, 50.0, 19.0, 1_788_771_900_000L, 1_788_775_500_000L, 60, "Sklep")
    private val stayEvent = TimelineEvent.PlaceEvent(stay, stay.arrivalTimestamp, "10:05", "11:05", "1h")

    /** Mapa w szczegółach dnia ma stałą animację, więc klikanie sprawdza osobny test bez mapy. */
    @Test fun dayDetailsShowEditablePoints() {
        val session = day("2026-09-07", 1_788_768_300_000L, 1_788_779_100_000L, 30.0).copy(id = 1, formattedDate = "7 września 2026")
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                DayDetailScreen(session = session, points = emptyList(), trips = emptyList(), places = listOf(stay), timelineEvents = listOf(stayEvent), onBackClick = {})
            }
        }
        composeTestRule.onRoot().captureRoboImage(filePath = "build/screens/day_points.png")
    }

    @Test fun placeCanBeEditedAndDeleted() {
        val updated = mutableListOf<PlaceEntity>()
        val deleted = mutableListOf<Long>()
        composeTestRule.setContent {
            var open by remember { mutableStateOf(false) }
            MyApplicationTheme(darkTheme = true) {
                Column {
                    TimelineEventRow(stayEvent, onEditPlace = { open = true })
                    PlaceCard(stay)
                    if (open) PlaceEditForm(
                    place = stay, defaultTime = 0, points = emptyList(),
                    onFindAddress = { if (it == "Rynek 1") 51.0 to 20.0 else null },
                    onDismiss = { open = false }, onDelete = { deleted += stay.id; open = false }, onSave = { updated += it; open = false }
                )
                }
            }
        }
        composeTestRule.onNodeWithTag("timeline_place_5").performClick()
        composeTestRule.onRoot().captureRoboImage(filePath = "build/screens/place_edit.png")
        composeTestRule.onNodeWithTag("place_name").performTextReplacement("Sklep Ani")
        composeTestRule.onNodeWithTag("place_address").performTextReplacement("Nieznany")
        composeTestRule.onNodeWithTag("place_save").performClick()
        composeTestRule.onNodeWithTag("place_error").assertExists()
        assertTrue(updated.isEmpty())
        composeTestRule.onNodeWithTag("place_address").performTextReplacement("Rynek 1")
        composeTestRule.onNodeWithTag("place_save").performClick()
        composeTestRule.waitForIdle()
        assertEquals("Sklep Ani", updated.single().placeName)
        assertEquals(51.0, updated.single().latitude, 0.0)
        assertEquals(stay.departureTimestamp, updated.single().departureTimestamp)

        composeTestRule.onNodeWithTag("timeline_place_5").performClick()
        composeTestRule.onNodeWithTag("place_delete").performScrollTo().performClick()
        assertTrue(deleted.isEmpty())
        composeTestRule.onNodeWithTag("place_delete_confirm").performClick()
        assertEquals(listOf(5L), deleted)
    }
}
