package com.example

import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.example.data.model.DaySessionEntity
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TimelineEvent
import com.example.data.model.TransportMode
import com.example.data.model.TripEntity
import com.example.data.share.GroupInfo
import com.example.data.share.GroupMember
import com.example.ui.screens.DayDetailScreen
import com.example.ui.screens.GroupActions
import com.example.ui.screens.GroupScreenContent
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.LocalAppColors
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.GroupUiState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Zrzuty ekranu do karty w Sklepie Play (1080 × 1920, po polsku).
 * Uruchomienie: gradle recordRoborazziDebug --tests 'com.example.StoreScreenshotsTest'
 * Wynik: pliki PNG w app/build/store
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "pl-rPL-w411dp-h731dp-xxhdpi", sdk = [36])
class StoreScreenshotsTest {

  @get:Rule val rule = createComposeRule()

  /** Zrzuty do sklepu robimy tylko na żądanie (recordRoborazziDebug) – w zwykłych testach pomijamy. */
  @org.junit.Before fun onlyWhenRecording() {
    org.junit.Assume.assumeTrue(System.getProperty("roborazzi.test.record") == "true")
  }

  private val base = 1788768300000L // 7 września 2026, 08:05
  private val min = 60_000L

  private val session = DaySessionEntity(
    id = 1, dateString = "2026-09-07", formattedDate = "7 września 2026",
    startTime = base, endTime = base + 9 * 60 * min, totalDistanceMeters = 86400.0,
    tripCount = 5, placeCount = 4, startOdometerKm = 145200.0, endOdometerKm = 145287.5
  )

  // Trasa po Warszawie: Śródmieście -> Wola -> Mokotów
  private val route = listOf(
    52.2297 to 21.0122, 52.2310 to 21.0060, 52.2335 to 20.9990, 52.2360 to 20.9925, 52.2330 to 20.9850,
    52.2280 to 20.9840, 52.2230 to 20.9890, 52.2180 to 20.9960, 52.2120 to 21.0010, 52.2060 to 21.0060,
    52.2010 to 21.0120, 52.1980 to 21.0200, 52.2020 to 21.0260, 52.2080 to 21.0230, 52.2150 to 21.0180
  )
  private val points = route.flatMapIndexed { i, (lat, lon) ->
    val next = route.getOrElse(i + 1) { lat to lon }
    (0 until 4).map { k ->
      val t = k / 4.0
      LocationPointEntity(
        id = (i * 4 + k).toLong(), sessionId = 1,
        latitude = lat + (next.first - lat) * t, longitude = lon + (next.second - lon) * t,
        timestamp = base + (i * 4 + k) * 2 * min, accuracy = 5f, speed = 11f + (k % 3), altitude = 100.0 + (i % 6) * 4
      )
    }
  }
  private val trips = listOf(
    TripEntity(1, 1, base, base + 35 * min, 24500.0, 42.0, 78.0, TransportMode.CAR.name, 52.2297, 21.0122, 52.2360, 20.9925),
    TripEntity(2, 1, base + 120 * min, base + 135 * min, 1200.0, 4.8, 6.1, TransportMode.WALK.name, 52.2360, 20.9925, 52.2330, 20.9850),
    TripEntity(3, 1, base + 200 * min, base + 240 * min, 18300.0, 38.0, 64.0, TransportMode.CAR.name, 52.2330, 20.9850, 52.1980, 21.0200),
  )
  private val places = listOf(
    PlaceEntity(1, 1, 52.2360, 20.9925, base + 35 * min, base + 120 * min, 85, "Biuro, ul. Prosta 20, Warszawa"),
    PlaceEntity(2, 1, 52.2330, 20.9850, base + 135 * min, base + 200 * min, 65, "Klient – ul. Wolska 44, Warszawa"),
    PlaceEntity(3, 1, 52.1980, 21.0200, base + 240 * min, base + 300 * min, 60, "Magazyn, ul. Puławska 145, Warszawa"),
  )
  private val timeline = listOf(
    TimelineEvent.DayStart(base, "08:05"),
    TimelineEvent.TripEvent(trips[0], startFormatted = "08:05", endFormatted = "08:40", durationFormatted = "35 min",
      distanceFormatted = "24,5 km", avgSpeedFormatted = "42 km/h", maxSpeedFormatted = "78 km/h", mode = TransportMode.CAR),
    TimelineEvent.PlaceEvent(places[0], arrivalFormatted = "08:40", departureFormatted = "10:05", durationFormatted = "1h 25m"),
    TimelineEvent.TripEvent(trips[1], startFormatted = "10:05", endFormatted = "10:20", durationFormatted = "15 min",
      distanceFormatted = "1,2 km", avgSpeedFormatted = "5 km/h", maxSpeedFormatted = "6 km/h", mode = TransportMode.WALK),
    TimelineEvent.PlaceEvent(places[1], arrivalFormatted = "10:20", departureFormatted = "11:25", durationFormatted = "1h 5m"),
    TimelineEvent.DayEnd(base + 9 * 60 * min, "17:05")
  )
  private val live = LiveTrackingState(
    isTrackingActive = true, currentSessionId = 1,
    currentLatitude = route.last().first, currentLongitude = route.last().second,
    currentAccuracy = 4f, currentSpeedKmh = 47.0, currentAddress = "ul. Marszałkowska 12, Warszawa",
    trackingDurationMillis = 5 * 3600_000L + 14 * 60_000L + 37_000L, totalDistanceMeters = 64250.0,
    visitedPlacesCount = 3, startTimeMillis = base, lastUpdateMillis = base + 314 * min, pointsCount = 2412
  )

  private fun waitForTiles() {
    repeat(60) {
      shadowOf(Looper.getMainLooper()).idle()
      rule.waitForIdle()
      Thread.sleep(250)
    }
  }

  private fun shot(name: String, dark: Boolean = false, tab: Int? = null, content: @Composable () -> Unit) {
    rule.setContent {
      MyApplicationTheme(darkTheme = dark) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
          Column {
            Surface(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.background) { content() }
            if (tab != null) FakeNavBar(tab)
          }
        }
      }
    }
    waitForTiles()
    rule.onRoot().captureRoboImage("build/store/$name.png")
  }

  @Composable
  private fun FakeNavBar(selected: Int) {
    val colors = NavigationBarItemDefaults.colors(
      selectedIconColor = MaterialTheme.colorScheme.primary,
      selectedTextColor = MaterialTheme.colorScheme.primary,
      indicatorColor = androidx.compose.ui.graphics.Color.Transparent,
      unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
      unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
    HorizontalDivider(color = LocalAppColors.current.cardBorder.copy(alpha = 0.7f))
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
      listOf(Icons.Filled.MyLocation to "Śledzenie", Icons.Filled.Route to "Trasy", Icons.Filled.Groups to "Grupa", Icons.Filled.History to "Historia", Icons.Filled.EmojiEvents to "Kierowcy")
        .forEachIndexed { i, (icon, label) ->
          NavigationBarItem(selected = i == selected, onClick = {}, icon = { Icon(icon, null) }, label = { Text(label) }, colors = colors)
        }
    }
  }

  /** Rozgrzewka: pobiera kafelki map do pamięci, żeby kolejne zrzuty miały pełne mapy. */
  @Test fun s0_warmup() {
    var page by androidx.compose.runtime.mutableIntStateOf(0)
    rule.setContent {
      MyApplicationTheme {
        when (page) {
          0 -> HomeScreen(liveState = live, recentPoints = points, todayPlaces = places, todayTrips = trips,
            activeSession = session, onStartClick = {}, onStopClick = {}, onSimulateClick = {}, showDebugTools = false)
          else -> GroupScreenContent(state = groupState, liveState = live, actions = GroupActions(), onGoToTracking = {})
        }
      }
    }
    waitForTiles(); waitForTiles()
    page = 1
    waitForTiles(); waitForTiles()
  }

  @Test fun s1_tracking() = shot("1_sledzenie", tab = 0) {
    HomeScreen(liveState = live, recentPoints = points, todayPlaces = places, todayTrips = trips, activeSession = session,
      onStartClick = {}, onStopClick = {}, onSimulateClick = {}, showDebugTools = false)
  }

  private val groupState: GroupUiState get() = GroupUiState(
    displayName = "Marek", group = GroupInfo("g", "Rodzina", "K7M2QX"), sharingEnabled = true,
    members = listOf(
      GroupMember("me", "Marek", true, true, route.last().first, route.last().second, 4f, 47.0, 0f, 3),
      GroupMember("a", "Ania", false, true, 52.2400, 21.0000, 6f, 0.0, 0f, 20),
      GroupMember("t", "Tomek", false, true, 52.2550, 21.0350, 8f, 52.0, 40f, 45),
      GroupMember("b", "Babcia Ela", false, true, 52.1850, 20.9600, 10f, 0.0, 0f, 540),
    )
  )

  @Test fun s2_group() = shot("2_grupa", tab = 2) {
    GroupScreenContent(state = groupState, liveState = live, actions = GroupActions(), onGoToTracking = {})
  }

  /** Ania wysłała SOS: migający czerwony znacznik, alarm na górze i lista z SOS na początku. */
  @Test fun s6_group_sos() {
    val state = groupState.copy(members = groupState.members.map {
      if (it.deviceId == "a") it.copy(sos = true, sosAgeSeconds = 95) else it
    })
    shot("6_grupa_sos", tab = 2) {
      GroupScreenContent(state = state, liveState = live, actions = GroupActions(), onGoToTracking = {})
    }
    // Druga klatka migania
    rule.mainClock.advanceTimeBy(350)
    rule.onRoot().captureRoboImage("build/store/6_grupa_sos_b.png")
  }

  @Test fun s3_history() = shot("3_historia", tab = 3) {
    HistoryScreen(
      sessions = listOf(
        session,
        session.copy(id = 2, dateString = "2026-09-06", formattedDate = "6 września 2026", totalDistanceMeters = 42100.0,
          tripCount = 3, placeCount = 2, startOdometerKm = 145150.0, endOdometerKm = 145200.0),
        session.copy(id = 3, dateString = "2026-09-05", formattedDate = "5 września 2026", totalDistanceMeters = 118700.0,
          tripCount = 7, placeCount = 6, startOdometerKm = 145020.0, endOdometerKm = 145150.0),
      ),
      onSessionClick = {}, onDeleteSession = {}, onSeedSampleDay = {}, showDebugTools = false
    )
  }

  @Test fun s4_day_detail() = shot("4_szczegoly_dnia") {
    DayDetailScreen(session = session, points = points, trips = trips, places = places, timelineEvents = timeline, onBackClick = {})
  }

  @Test fun s5_dark() = shot("5_tryb_ciemny", dark = true, tab = 0) {
    HomeScreen(liveState = live, recentPoints = points, todayPlaces = places, todayTrips = trips, activeSession = session,
      onStartClick = {}, onStopClick = {}, onSimulateClick = {}, showDebugTools = false)
  }

  /** Tryb ciemny – zakładka Grupa (mapy są jasne także w trybie ciemnym). */
  @Test fun s7_dark_group() = shot("7_tryb_ciemny_grupa", dark = true, tab = 2) {
    GroupScreenContent(state = groupState, liveState = live, actions = GroupActions(), onGoToTracking = {})
  }
}
