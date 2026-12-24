package com.example

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.DaySessionEntity
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TimelineEvent
import com.example.data.model.VehicleEntity
import com.example.data.routes.ImportedStop
import com.example.data.routes.RoutePlanStore
import com.example.data.routes.RouteRepository
import com.example.data.safety.ActiveCameraAlert
import com.example.data.safety.AlertLevel
import com.example.data.traffic.TrafficEta
import com.example.ui.components.RouteBarItem
import com.example.ui.components.RouteBarStop
import com.example.ui.components.routeBarItems
import com.example.ui.screens.DayDetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.RoutesScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.NavigationGuidanceState
import com.example.ui.viewmodel.RouteTodayState
import com.example.ui.viewmodel.RoutesViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Układ „mapa na cały ekran” w rozmiarze zwykłego telefonu: panel zwinięty, rozwinięty i wszystkie funkcje na miejscu. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi", sdk = [36])
class MapLayoutTest {

    @get:Rule val rule = createComposeRule()
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val base = 1788768300000L // 2026-09-07 08:05
    private val min = 60_000L

    @Before fun freshDatabase() {
        com.example.data.db.AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(null, null)
    }

    private val live = LiveTrackingState(
        isTrackingActive = true, currentSessionId = 1, currentLatitude = 52.052, currentLongitude = 16.70, currentBearing = 200f,
        currentAccuracy = 4f, currentSpeedKmh = 47.0, currentAddress = "Leszno, Poznańska 12",
        trackingDurationMillis = 134 * min, totalDistanceMeters = 38250.0, visitedPlacesCount = 3,
        startTimeMillis = base, lastUpdateMillis = base + 134 * min, pointsCount = 812
    )
    private val names = listOf("Hurtownia Osiecka", "Sklep Racławicka", "Piekarnia Słowiańska", "Apteka Rynek 12", "Kwiaciarnia", "Warsztat", "Magazyn Święciechowa")
    private val stops = names.mapIndexed { i, name ->
        PlaceEntity(i + 1L, 0, 52.062 - i * 0.0045, 16.71 - (i % 3) * 0.012, if (i < 3) base + i * 20 * min else 0L, 0L, 0, name)
    }
    private val route = RouteTodayState(
        groupId = 1, groupName = "Trasa Leszno", total = 7, visited = 3, withoutPosition = 0, radiusMeters = 20, isTracking = true,
        nextStopName = "Apteka Rynek 12", nextStopDistanceMeters = 1800.0, lastVisitName = "Piekarnia Słowiańska",
        lastVisitTime = base + 40 * min, trafficEta = TrafficEta(360, 120, 4500, 420, base + 63 * min), nextStopId = 4, missedStopIds = setOf(2L)
    )
    private val track = (0 until 40).map { i ->
        LocationPointEntity(id = i.toLong(), sessionId = 1, latitude = 52.075 - i * 0.0006, longitude = 16.712 - i * 0.0003, timestamp = base + i * min, accuracy = 5f, speed = 13f)
    }
    private val car = VehicleEntity(id = 1, name = "Dostawczak", licensePlate = "PO 1234X", odometerKm = 145200.0)

    @Composable
    private fun Home(live: LiveTrackingState = this.live, route: RouteTodayState? = this.route, alert: ActiveCameraAlert? = null, navigation: NavigationGuidanceState = NavigationGuidanceState()) = HomeScreen(
        liveState = live, recentPoints = track, onStartClick = {}, onStopClick = {}, onSimulateClick = {},
        routeToday = route, routePlaces = if (route != null) stops else emptyList(), navigationState = navigation,
        activeCameraAlert = alert, defaultVehicle = car,
        accountHeaderButton = { com.example.ui.components.AccountHeaderButton("Marek", null, {}) }
    )

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent {
            MyApplicationTheme(darkTheme = dark) { Surface(color = MaterialTheme.colorScheme.background) { content() } }
        }
        rule.waitForIdle()
    }

    private fun save(name: String) = rule.onRoot().captureRoboImage(filePath = "build/screens/map_$name.png")
    private fun toggleSheet() { rule.onNodeWithTag("sheet_handle").performClick(); rule.waitForIdle() }

    @Test fun trackingShowsMapNextStopAndButtons() {
        show { Home() }
        save("home")
        listOf("tracking_map_view", "route_bar", "map_speed", "map_traffic_button", "map_layers_button", "map_report_button",
            "pause_route_button", "checkpoint_quick_button", "start_stop_button").forEach { rule.onNodeWithTag(it).assertIsDisplayed() }
        rule.onNodeWithTag("next_stop_panel", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("ruch +2 min").assertExists()
        rule.onNodeWithTag("route_today_card").assertIsNotDisplayed()

        toggleSheet()
        save("home_open")
        rule.onNodeWithTag("route_today_card").assertIsDisplayed()
        rule.onNodeWithTag("next_stop_panel", useUnmergedTree = true).assertIsDisplayed()
        // Wszystkie dotychczasowe karty da się przewinąć
        listOf("drive_mode_card", "radar_idle_card", "odometer_card", "add_waypoint_button", "floating_bar_card", "toggle_auto_simulate_button")
            .forEach { rule.onNodeWithTag(it).performScrollTo().assertIsDisplayed() }
        save("home_end")
        toggleSheet()
        rule.onNodeWithTag("route_today_card").assertIsNotDisplayed()
    }

    @Test fun routeBarOpensTheSheet() {
        show(dark = true) { Home() }
        save("home_dark")
        rule.onNodeWithTag("route_bar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("route_today_card").assertIsDisplayed()
        save("home_open_dark")
    }

    /** Droga ulicami do punktu 4 i dalej, z ograniczeniem 50 i wypadkiem przed nami. */
    @Test fun roadAheadLimitAndIncident() {
        val bend = listOf(52.052 to 16.70, 52.0535 to 16.703, 52.0515 to 16.706, 52.0495 to 16.7095, 52.0485 to 16.71,
            52.0465 to 16.708, 52.0455 to 16.703, 52.044 to 16.698, 52.041 to 16.694, 52.0395 to 16.686, 52.037 to 16.695, 52.035 to 16.71)
        val road = com.example.data.traffic.RoadPath(bend, 4, listOf(com.example.data.traffic.SpeedLimitSection(0, 4, 50)))
        val crash = com.example.data.traffic.RoadIncident("1", com.example.data.traffic.RoadIncident.Kind.ACCIDENT,
            listOf(52.0515 to 16.706, 52.0505 to 16.708), "Zderzenie", "Racot", "Kościan", 300)
        val works = com.example.data.traffic.RoadIncident("2", com.example.data.traffic.RoadIncident.Kind.ROAD_WORKS, listOf(52.0455 to 16.703))
        var hidden = ""
        show {
            HomeScreen(
                liveState = live.copy(currentSpeedKmh = 61.0), recentPoints = track, onStartClick = {}, onStopClick = {}, onSimulateClick = {},
                routeToday = route.copy(trafficEta = route.trafficEta!!.copy(path = road)), routePlaces = stops, incidents = listOf(crash, works),
                incidentAhead = com.example.data.traffic.IncidentAhead(crash, 640.0), onDismissIncident = { hidden = it }
            )
        }
        save("road_ahead")
        rule.onNodeWithTag("speed_limit_sign").assertIsDisplayed()
        rule.onNodeWithText("Wypadek za 650 m").assertIsDisplayed()
        rule.onNodeWithTag("incident_dismiss").performClick()
        org.junit.Assert.assertEquals("1", hidden)
    }

    @Test fun driveModeShowsLimit() {
        val crash = com.example.data.traffic.RoadIncident("1", com.example.data.traffic.RoadIncident.Kind.ROAD_CLOSED, listOf(52.05 to 16.7), from = "Racot", to = "Kościan")
        show {
            com.example.ui.screens.DriveModeScreen(live.copy(currentSpeedKmh = 97.0), {}, {}, {}, {}, {}, speedLimit = 90,
                incidentAhead = com.example.data.traffic.IncidentAhead(crash, 1400.0))
        }
        save("drive_limit")
        rule.onNodeWithTag("speed_limit_sign").assertIsDisplayed()
        rule.onNodeWithTag("incident_ahead_card").assertIsDisplayed()
    }

    @Test fun idleDay() {
        show { Home(LiveTrackingState(), route = null) }
        save("home_idle")
        rule.onNodeWithTag("start_stop_button").assertIsDisplayed()
        rule.onNodeWithTag("open_account_sync_button").assertIsDisplayed()
        rule.onNodeWithTag("map_speed").assertDoesNotExist()
    }

    @Test fun pausedDay() {
        show { Home(live.copy(isPaused = true)) }
        save("home_paused")
        listOf("pause_status_banner", "resume_route_button", "save_point_during_pause_button", "start_stop_button")
            .forEach { rule.onNodeWithTag(it).assertIsDisplayed() }
    }

    @Test fun radarAlertIsAlwaysVisible() {
        val hazard = com.example.data.model.RoadHazardEntity(1, "SPEED_CAMERA", 52.05, 16.69, 50, "Leszno, al. Konstytucji 3 Maja", 0L)
        show { Home(alert = ActiveCameraAlert(hazard, 320.0, true, 50, 62.0, true, AlertLevel.CRITICAL)) }
        rule.onNodeWithTag("radar_alert_card").assertIsDisplayed()
        save("home_radar")
        toggleSheet()
        rule.onNodeWithTag("radar_alert_card").assertIsDisplayed()
    }

    @Test fun pastedAddressesTakeOverThePanel() {
        show {
            Home(navigation = NavigationGuidanceState(isNavigating = true, currentStopIndex = 1, totalStops = 3, currentTargetPlace = stops[5],
                distanceToTargetMeters = 640.0, bearingToTarget = 90f, estimatedTimeMinutes = 2, completedStopIds = setOf(5L), allStops = stops.subList(4, 7)))
        }
        save("home_pasted")
        rule.onNodeWithText("ok. 2 min").assertExists()
        toggleSheet()
        rule.onNodeWithTag("point_by_point_navigation_card").assertExists()
        save("home_pasted_open")
    }

    @Test fun routesKeepAllActions() {
        runBlocking {
            val repo = RouteRepository(app)
            repo.importStops(names.mapIndexed { i, n -> ImportedStop(n, "ul. Długa ${i + 1}, Leszno", stops[i].latitude, stops[i].longitude, group = "Trasa Leszno") }, null, null)
            RoutePlanStore.setActiveGroup(app, repo.dao.getGroups().single().id)
        }
        val vm = RoutesViewModel(app)
        show { RoutesScreen(viewModel = vm) }
        val end = System.currentTimeMillis() + 10_000
        while ((vm.stops.value.size < 7 || vm.groups.value.isEmpty()) && System.currentTimeMillis() < end) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(50)
        }
        rule.waitForIdle()
        save("routes")
        rule.onNodeWithTag("routes_import").assertIsDisplayed()
        toggleSheet()
        save("routes_open")
        rule.onNodeWithTag("route_endpoints_card").performScrollTo().assertIsDisplayed()
        val id = vm.groups.value.single().id
        rule.onNodeWithTag("route_group_$id").performScrollTo().performClick()
        rule.waitForIdle()
        save("route_detail")
        rule.onNodeWithTag("route_back").assertIsDisplayed()
        rule.onNodeWithTag("route_menu").performClick()
        rule.onNodeWithText("Ułóż kolejność trasy").assertIsDisplayed()
        rule.onNodeWithText("Podziel na kilka tras").assertIsDisplayed()
    }

    @Test fun dayDetailKeepsEverySection() {
        val session = DaySessionEntity(1, "2026-09-07", "7 września 2026", base, base + 540 * min, totalDistanceMeters = 86400.0, tripCount = 3, placeCount = 3,
            startOdometerKm = 145200.0, endOdometerKm = 145287.5)
        val places = stops.take(3).map { it.copy(departureTimestamp = it.arrivalTimestamp + 10 * min, durationMinutes = 10) }
        show {
            DayDetailScreen(session, track, emptyList(), places, places.map { TimelineEvent.PlaceEvent(it, it.arrivalTimestamp, "8:40", "8:50", "10 min") }, onBackClick = {})
        }
        save("day")
        rule.onNodeWithTag("export_route_button").assertIsDisplayed()
        rule.onNodeWithTag("day_back").assertIsDisplayed()
        toggleSheet()
        save("day_open")
        rule.onNodeWithText("Nawiguj trasą").assertIsDisplayed()
    }

    @Test fun scaleBarUsesRoundDistances() {
        assertEquals(listOf(50.0, 100.0, 200.0, 5000.0, 10_000.0), listOf(73.0, 180.0, 499.0, 9_000.0, 10_400.0).map { com.example.ui.components.roundScaleMeters(it) })
    }

    @Test fun routeBarFitsLongRoutes() {
        fun bar(n: Int, done: Int, slots: Int) = routeBarItems((1..n).map { RouteBarStop(it.toLong(), it, done = it <= done) }, nextId = done + 1L, slots = slots)
        assertEquals("wszystko się mieści: 7 punktów i pozycja", 8, bar(7, 3, 10).size)
        for (n in 1..60) for (done in 0..n) for (slots in 3..14) {
            val items = bar(n, done, slots)
            assertTrue("$n/$done/$slots: ${items.size}", items.size <= slots)
            val shown = items.sumOf { when (it) { is RouteBarItem.Stop -> 1; is RouteBarItem.DoneGroup -> it.count; is RouteBarItem.More -> it.count; else -> 0 } }
            assertEquals("$n/$done/$slots: żaden punkt nie ginie", n, shown)
            if (done < n && slots >= 5) assertTrue("$n/$done/$slots: widać najbliższy", items.any { it is RouteBarItem.Stop && it.next })
        }
        assertTrue(bar(5, 2, 2).isEmpty())
    }
}
