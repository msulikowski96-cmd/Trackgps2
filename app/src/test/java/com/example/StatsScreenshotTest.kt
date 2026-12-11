package com.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.data.model.DaySessionEntity
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import com.example.ui.components.DayMovementSummaryCard
import com.example.ui.components.TravelRecordsCard
import com.example.ui.components.TravelStatsCard
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

/** Zrzuty kart statystyk, rekordów i ruchu dnia z przykładowymi danymi (app/build/screens/). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h2600dp-xhdpi", sdk = [36])
class StatsScreenshotTest {

    @get:Rule val composeTestRule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 20)
    private val zone = ZoneId.systemDefault()
    private val min = 60_000L

    private fun at(date: LocalDate, h: Int, m: Int = 0) = date.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    // Listopad: dni robocze z dojazdem rano i powrotem po południu, czasem spacer
    private val days = (1..20).map { today.withDayOfMonth(it) }
        .filter { it.dayOfWeek.value <= 5 || it.dayOfMonth == 15 }

    private val sessions = days.mapIndexed { i, d ->
        val km = 30.0 + (i * 17 % 40)
        DaySessionEntity(
            id = i + 1L, dateString = d.toString(), formattedDate = "${d.dayOfMonth} listopada 2026",
            startTime = at(d, 7, 10), endTime = at(d, 17, 0), totalDistanceMeters = km * 1000
        )
    }

    private val trips = sessions.flatMapIndexed { i, s ->
        val d = LocalDate.parse(s.dateString)
        val km = s.totalDistanceMeters / 1000
        listOfNotNull(
            TripEntity(0, s.id, at(d, 7, 15 + i % 20), at(d, 8, 5 + i % 20), km * 0.45 * 1000, 48.0, 92.0 + i % 15, "CAR", 0.0, 0.0, 0.0, 0.0),
            TripEntity(0, s.id, at(d, 12, 10), at(d, 12, 35), 1800.0, 4.5, 6.0, "WALK", 0.0, 0.0, 0.0, 0.0).takeIf { i % 3 == 0 },
            TripEntity(0, s.id, at(d, 15, 40 + i % 15), at(d, 16, 45), km * 0.5 * 1000, 44.0, 85.0, "CAR", 0.0, 0.0, 0.0, 0.0),
            TripEntity(0, s.id, at(d, 17, 20), at(d, 17, 50), 6000.0, 14.0, 24.0, "BICYCLE", 0.0, 0.0, 0.0, 0.0).takeIf { i % 4 == 1 },
        )
    }

    private val places = sessions.flatMapIndexed { i, s ->
        val d = LocalDate.parse(s.dateString)
        listOfNotNull(
            PlaceEntity(0, s.id, 0.0, 0.0, at(d, 8, 10), at(d, 15, 30), 440, "Biuro, Prosta 20, Warszawa"),
            PlaceEntity(0, s.id, 0.0, 0.0, at(d, 16, 50), at(d, 17, 10), 20, "Biedronka, Marszałkowska 12").takeIf { i % 2 == 0 },
            PlaceEntity(0, s.id, 0.0, 0.0, at(d, 12, 40), at(d, 13, 20), 40, "Bar Mleczny").takeIf { i % 3 == 0 },
        )
    }

    private val loader: suspend (List<Long>) -> Pair<List<TripEntity>, List<PlaceEntity>> = { ids ->
        trips.filter { it.sessionId in ids } to places.filter { it.sessionId in ids }
    }

    private fun shot(name: String, dark: Boolean = false, before: () -> Unit = {}, content: @androidx.compose.runtime.Composable () -> Unit) {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = dark) {
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
                }
            }
        }
        composeTestRule.waitForIdle()
        before()
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = "build/screens/$name.png")
    }

    @Test fun stats_week() = shot("stats_week") {
        TravelStatsCard(sessions = sessions, loadTripsAndPlaces = loader, today = today)
    }

    @Test fun stats_month() = shot("stats_month", before = {
        composeTestRule.onNodeWithTag("stats_period_month").performClick()
    }) {
        TravelStatsCard(sessions = sessions, loadTripsAndPlaces = loader, today = today)
    }

    @Test fun stats_year_dark() = shot("stats_year_dark", dark = true, before = {
        composeTestRule.onNodeWithTag("stats_period_year").performClick()
    }) {
        TravelStatsCard(sessions = sessions, loadTripsAndPlaces = loader, today = today)
    }

    @Test fun records() = shot("records") {
        TravelRecordsCard(sessions = sessions, loadTripsAndPlaces = loader, today = today)
    }

    @Test fun day_activity() {
        val s = sessions.last()
        val d = LocalDate.parse(s.dateString)
        val dayTrips = trips.filter { it.sessionId == s.id } +
            TripEntity(0, s.id, at(d, 12, 10), at(d, 12, 35), 1800.0, 4.5, 6.0, "WALK", 0.0, 0.0, 0.0, 0.0)
        val dayPlaces = places.filter { it.sessionId == s.id }
        val points = (0 until 6 * 60).map { i ->
            val t = at(d, 7, 20) + i * 10_000L
            LocationPointEntity(sessionId = s.id, latitude = 0.0, longitude = 0.0, timestamp = t, accuracy = 5f,
                speed = (listOf(20, 35, 55, 70, 95, 45)[i / 60] / 3.6).toFloat())
        }
        shot("day_activity") {
            DayMovementSummaryCard(
                liveState = LiveTrackingState(), recentPoints = points, todayTrips = dayTrips, todayPlaces = dayPlaces,
                session = s, title = "Ruch i aktywność"
            )
        }
    }
}
