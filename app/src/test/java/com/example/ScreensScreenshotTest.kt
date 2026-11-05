package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.example.data.model.DaySessionEntity
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TimelineEvent
import com.example.data.model.TransportMode
import com.example.data.model.TripEntity
import com.example.ui.screens.DayDetailScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Zrzuty głównych ekranów z przykładowymi danymi (podgląd wyglądu bez telefonu).
 * Pliki trafiają do app/build/screens/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h1500dp-xhdpi", sdk = [36])
class ScreensScreenshotTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val base = 1788768300000L // 2026-09-07 08:05
  private val min = 60_000L

  private val session = DaySessionEntity(
    id = 1,
    dateString = "2026-09-07",
    formattedDate = "7 września 2026",
    startTime = base,
    endTime = base + 9 * 60 * min,
    totalDistanceMeters = 86400.0,
    tripCount = 3,
    placeCount = 2,
    startOdometerKm = 145200.0,
    endOdometerKm = 145287.5
  )

  private val points = (0 until 60).map { i ->
    LocationPointEntity(
      id = i.toLong(), sessionId = 1,
      latitude = 52.2297 + i * 0.0012, longitude = 21.0122 + i * 0.0018,
      timestamp = base + i * min, accuracy = 5f, speed = 12f + (i % 7), altitude = 100.0 + (i % 10) * 3
    )
  }

  private val trips = listOf(
    TripEntity(1, 1, base, base + 35 * min, 24500.0, 42.0, 78.0, TransportMode.CAR.name, 52.2297, 21.0122, 52.26, 21.06),
    TripEntity(2, 1, base + 120 * min, base + 135 * min, 1200.0, 4.8, 6.1, TransportMode.WALK.name, 52.26, 21.06, 52.265, 21.065)
  )

  private val places = listOf(
    PlaceEntity(1, 1, 52.26, 21.06, base + 35 * min, base + 120 * min, 85, "Biedronka, Marszałkowska 12, Warszawa"),
    PlaceEntity(2, 1, 52.265, 21.065, base + 135 * min, base + 200 * min, 65, "Biuro, Prosta 20, Warszawa")
  )

  private val timeline = listOf(
    TimelineEvent.DayStart(base, "08:05"),
    TimelineEvent.TripEvent(trips[0], startFormatted = "08:05", endFormatted = "08:40", durationFormatted = "35 min",
      distanceFormatted = "24,5 km", avgSpeedFormatted = "42 km/h", maxSpeedFormatted = "78 km/h", mode = TransportMode.CAR),
    TimelineEvent.PlaceEvent(places[0], arrivalFormatted = "08:40", departureFormatted = "10:05", durationFormatted = "1h 25m"),
    TimelineEvent.DayEnd(base + 9 * 60 * min, "17:05")
  )

  private fun shot(name: String, dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
    composeTestRule.setContent {
      MyApplicationTheme(darkTheme = dark) {
        androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) { content() }
      }
    }
    composeTestRule.onRoot().captureRoboImage(filePath = "build/screens/$name.png")
  }

  @Test fun home_idle() = shot("home_idle") {
    HomeScreen(liveState = LiveTrackingState(), recentPoints = emptyList(), onStartClick = {}, onStopClick = {}, onSimulateClick = {})
  }

  @Test fun home_tracking() = shot("home_tracking") {
    HomeScreen(
      liveState = LiveTrackingState(
        isTrackingActive = true, currentSessionId = 1, currentLatitude = 52.30, currentLongitude = 21.10,
        currentAccuracy = 4f, currentSpeedKmh = 47.0, currentAddress = "Marszałkowska 12, Warszawa",
        trackingDurationMillis = 2 * 3600_000L + 14 * 60_000L, totalDistanceMeters = 38250.0,
        visitedPlacesCount = 2, startTimeMillis = base, lastUpdateMillis = base + 134 * min, pointsCount = 812
      ),
      recentPoints = points, todayPlaces = places, todayTrips = trips, activeSession = session,
      onStartClick = {}, onStopClick = {}, onSimulateClick = {}
    )
  }

  @Test fun home_tracking_dark() = shot("home_tracking_dark", dark = true) {
    HomeScreen(
      liveState = LiveTrackingState(
        isTrackingActive = true, currentSessionId = 1, currentLatitude = 52.30, currentLongitude = 21.10,
        currentSpeedKmh = 47.0, currentAddress = "Marszałkowska 12, Warszawa",
        trackingDurationMillis = 2 * 3600_000L, totalDistanceMeters = 38250.0, startTimeMillis = base
      ),
      recentPoints = points, todayPlaces = places, todayTrips = trips, activeSession = session,
      onStartClick = {}, onStopClick = {}, onSimulateClick = {}
    )
  }

  @Test fun history() = shot("history") {
    HistoryScreen(
      sessions = listOf(session, session.copy(id = 2, formattedDate = "6 września 2026", dateString = "2026-09-06", totalDistanceMeters = 12300.0)),
      onSessionClick = {}, onDeleteSession = {}, onSeedSampleDay = {}
    )
  }

  @Test fun history_empty() = shot("history_empty") {
    HistoryScreen(sessions = emptyList(), onSessionClick = {}, onDeleteSession = {}, onSeedSampleDay = {})
  }

  @Test fun day_detail() = shot("day_detail") {
    DayDetailScreen(session = session, points = points, trips = trips, places = places, timelineEvents = timeline, onBackClick = {})
  }

  @Test fun day_detail_dark() = shot("day_detail_dark", dark = true) {
    DayDetailScreen(session = session, points = points, trips = trips, places = places, timelineEvents = timeline, onBackClick = {})
  }
}
