package com.example

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.LiveTrackingState
import com.example.data.routes.ImportedStop
import com.example.data.routes.RouteEndpoint
import com.example.data.routes.RoutePlanStore
import com.example.data.routes.RouteRepository
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.RoutesScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.RouteChoice
import com.example.ui.viewmodel.RouteTodayState
import com.example.ui.viewmodel.RoutesViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Podgląd zakładki „Trasy” i karty trasy na dziś (app/build/screens/). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h1500dp-xhdpi", sdk = [36])
class RoutesScreenshotTest {

  @get:Rule val composeTestRule = createComposeRule()
  private val app: Application = ApplicationProvider.getApplicationContext()

  /** Każdy test ma własną bazę – singleton z poprzedniego testu wskazuje na nieistniejący już plik. */
  @org.junit.Before fun freshDatabase() {
    com.example.data.db.AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(null, null)
  }

  private fun shot(name: String, dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
    composeTestRule.setContent {
      MyApplicationTheme(darkTheme = dark) {
        androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) { content() }
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onRoot().captureRoboImage(filePath = "build/screens/$name.png")
  }

  private fun seed() = runBlocking {
    val repo = RouteRepository(app)
    val items = List(7) { i ->
      ImportedStop("Klient ${i + 1}", "ul. Długa ${i + 3}, Kraków", 50.06 + i * 0.004, 19.93 + i * 0.006, group = "Trasa nr 1")
    } + List(5) { i ->
      ImportedStop("Sklep ${i + 1}", "Rynek ${i + 1}, Wieliczka", 49.985 + i * 0.003, 20.05 + i * 0.004, group = "Trasa nr 2")
    }
    repo.importStops(items, null, null)
    val first = repo.dao.getGroups().first { it.name == "Trasa nr 1" }
    RoutePlanStore.setActiveGroup(app, first.id)
  }

  @Test fun routes_overview() {
    seed()
    val vm = RoutesViewModel(app)
    val deadline = System.currentTimeMillis() + 10_000
    while ((vm.groups.value.size < 2 || vm.stops.value.size < 12) && System.currentTimeMillis() < deadline) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      Thread.sleep(50)
    }
    shot("routes_overview") { RoutesScreen(viewModel = vm) }
  }

  @Test fun routes_start_end() {
    seed()
    RoutePlanStore.setStart(app, RouteEndpoint("Magazyn, ul. Przemysłowa 12, Kraków", 50.04, 19.95))
    RoutePlanStore.setEnd(app, RouteEndpoint("Dom, ul. Słoneczna 5, Wieliczka", 49.98, 20.06))
    val vm = RoutesViewModel(app)
    val deadline = System.currentTimeMillis() + 10_000
    while ((vm.groups.value.size < 2 || vm.stops.value.size < 12) && System.currentTimeMillis() < deadline) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      Thread.sleep(50)
    }
    shot("routes_start_end") { RoutesScreen(viewModel = vm) }
    RoutePlanStore.setStart(app, null)
    RoutePlanStore.setEnd(app, null)
  }

  @Test fun routes_empty() = shot("routes_empty") { RoutesScreen(viewModel = RoutesViewModel(app)) }

  private fun waitUntil(condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + 10_000
    while (!condition() && System.currentTimeMillis() < deadline) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      Thread.sleep(50)
    }
    org.junit.Assert.assertTrue("warunek nie został spełniony", condition())
  }

  private fun live() = LiveTrackingState(isTrackingActive = true, currentSessionId = 1, currentLatitude = 50.06, currentLongitude = 19.93,
    trackingDurationMillis = 3_600_000L, totalDistanceMeters = 23400.0, lastUpdateMillis = 1L)

  /** Sama trasa z zakładki Trasy: karta „Trasa na dziś” i punkty na mapie, bez karty prowadzenia. */
  @Test fun home_active_route_only() {
    seed()
    val vm = RoutesViewModel(app)
    waitUntil { vm.activeRoutePlaces.value.size == 7 && vm.today.value != null }
    shot("home_active_route_only", dark = true) {
      HomeScreen(
        liveState = live(), recentPoints = emptyList(), onStartClick = {}, onStopClick = {}, onSimulateClick = {},
        routePlaces = vm.activeRoutePlaces.value,
        routeToday = vm.today.value?.copy(isTracking = true, visited = 1), routeChoices = vm.choices.value,
        activeRouteId = RoutePlanStore.current(app).activeGroupId
      )
    }
    composeTestRule.onNodeWithTag("route_today_card").assertExists()
    composeTestRule.onNodeWithTag("point_by_point_navigation_card").assertDoesNotExist()
  }

  /** Wklejone adresy: karta prowadzi tylko po nich, a licznik trasy na dziś je obejmuje. */
  @Test fun home_pasted_guidance() {
    seed()
    val vm = RoutesViewModel(app)
    waitUntil { vm.activeRoutePlaces.value.size == 7 && vm.today.value != null }
    val stops = List(3) { i ->
      com.example.data.model.PlaceEntity(id = 100L + i, sessionId = 9, latitude = 50.063 + i * 0.003, longitude = 19.934, arrivalTimestamp = 0L,
        departureTimestamp = 0L, durationMinutes = 0, placeName = "Wklejony ${i + 1}", addressDetails = "ul. Krótka ${i + 1}, Kraków")
    }
    shot("home_pasted_guidance", dark = true) {
      HomeScreen(
        liveState = live(), recentPoints = emptyList(), onStartClick = {}, onStopClick = {}, onSimulateClick = {},
        navigationState = com.example.ui.viewmodel.NavigationGuidanceState(isNavigating = true, totalStops = 3, currentTargetPlace = stops[0],
          distanceToTargetMeters = 440.0, bearingToTarget = 40f, estimatedTimeMinutes = 1, allStops = stops,
          start = com.example.data.routes.RouteEndpoint("Magazyn, ul. Długa 5, Kraków", 50.05, 19.93), end = com.example.data.routes.RouteEndpoint("Dom, ul. Polna 3, Wieliczka", 49.98, 20.06)),
        routePlaces = vm.activeRoutePlaces.value,
        routeToday = vm.today.value?.copy(isTracking = true, visited = 1)?.withPasted(com.example.data.routes.PastedProgress(0, 3)), routeChoices = vm.choices.value,
        activeRouteId = RoutePlanStore.current(app).activeGroupId
      )
    }
    composeTestRule.onNodeWithTag("route_today_card").assertExists()
    composeTestRule.onNodeWithTag("route_today_pasted", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithTag("point_by_point_navigation_card").assertExists()
    composeTestRule.onNodeWithTag("nav_route_start").assertExists()
    composeTestRule.onNodeWithTag("nav_route_end_navigate").assertExists()
  }

  /** Pola startu i końca we wklejaniu adresów (bez okna dialogowego, którego testy nie obsługują z polami tekstowymi). */
  @Test fun paste_endpoints() {
    var start by androidx.compose.runtime.mutableStateOf("")
    var end by androidx.compose.runtime.mutableStateOf("Nieznana 7")
    shot("paste_endpoints") {
      androidx.compose.material3.Surface {
        com.example.ui.components.PasteEndpointFields(start, end, { start = it }, { end = it }, endNotFound = end == "Nieznana 7")
      }
    }
    composeTestRule.onNodeWithTag("paste_end_same").assertDoesNotExist()
    composeTestRule.onNodeWithTag("paste_start").performTextReplacement("Rynek 1, Kraków")
    composeTestRule.onNodeWithTag("paste_end_same").performClick()
    org.junit.Assert.assertEquals("Rynek 1, Kraków", end)
    composeTestRule.onNodeWithTag("paste_start_clear").performClick()
    org.junit.Assert.assertEquals("", start)
  }

  @Test fun home_with_route() = shot("home_with_route") {
    HomeScreen(
      liveState = LiveTrackingState(isTrackingActive = true, currentSessionId = 1, currentLatitude = 50.06, currentLongitude = 19.93,
        trackingDurationMillis = 3_600_000L, totalDistanceMeters = 23400.0, lastUpdateMillis = 1L),
      recentPoints = emptyList(),
      onStartClick = {}, onStopClick = {}, onSimulateClick = {},
      routeToday = RouteTodayState(
        groupId = 1, groupName = "Trasa nr 1", total = 12, visited = 5, withoutPosition = 1, radiusMeters = 20,
        isTracking = true, nextStopName = "Klient 6", nextStopDistanceMeters = 640.0,
        lastVisitName = "Klient 5", lastVisitTime = 1788768300000L
      ),
      routeChoices = listOf(RouteChoice(1, "Trasa nr 1", 12), RouteChoice(2, "Trasa nr 2", 8)),
      activeRouteId = 1
    )
  }
}
