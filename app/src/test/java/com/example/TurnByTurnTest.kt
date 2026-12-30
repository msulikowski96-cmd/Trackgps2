package com.example

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.navigation.GuidedRoute
import com.example.data.navigation.InAppNavigation
import com.example.data.navigation.NavFix
import com.example.data.navigation.NavState
import com.example.data.navigation.NavTarget
import com.example.data.navigation.TurnByTurnGuide
import com.example.data.traffic.TrafficSettings
import com.example.data.traffic.TrafficTravelTimes
import com.example.ui.components.navigationZoom
import com.example.ui.components.openNavigation
import com.example.ui.screens.NavigationContent
import com.example.ui.screens.navDistance
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException

/** Nawigacja w aplikacji: wskazówki, głos, zmiana trasy i ekran. Odpowiedzi w formacie TomTom, bez internetu. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi", sdk = [36])
class TurnByTurnTest {
    @get:Rule val rule = createComposeRule()
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val key = "abcdefghijklmnop1234567890ABCDEF"
    private val asked = mutableListOf<String>()
    private val spoken = mutableListOf<String>()
    private var now = 1_000_000L
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    /** 20 punktów na północ co ok. 111 m, potem 10 na wschód co ok. 68 m: skręt w prawo po 2,1 km. */
    private val points = (0..19).map { 52.0 + it * 0.001 to 16.6 } + (1..10).map { 52.019 to 16.6 + it * 0.001 }
    private val target = NavTarget(points.last().first, points.last().second, "Sklep Racławicka 5")

    private fun instruction(index: Int, seconds: Int, code: String, message: String, more: String = "") =
        """{"routeOffsetInMeters":0,"travelTimeInSeconds":$seconds,"pointIndex":$index,"maneuver":"$code","message":"$message",
        "point":{"latitude":${points[index].first},"longitude":${points[index].second}}$more}"""

    private val body = """{"routes":[{"summary":{"travelTimeInSeconds":300,"noTrafficTravelTimeInSeconds":120},
        "legs":[{"summary":{"travelTimeInSeconds":300},"points":[${points.joinToString(",") { """{"latitude":${it.first},"longitude":${it.second}}""" }}]}],
        "sections":[{"startPointIndex":0,"endPointIndex":19,"sectionType":"SPEED_LIMIT","maxSpeedLimitInKmh":50},
            {"startPointIndex":8,"endPointIndex":12,"sectionType":"TRAFFIC","magnitudeOfDelay":3},
            {"startPointIndex":2,"endPointIndex":4,"sectionType":"TRAFFIC","magnitudeOfDelay":1}],
        "guidance":{"instructions":[${instruction(0, 0, "DEPART", "Wyjedź z Poznańskiej")},
            ${instruction(5, 60, "FOLLOW", "Jedź Poznańską")},
            ${instruction(19, 200, "TURN_RIGHT", "Skręć w prawo w Racławicką", ""","possibleCombineWithNext":true,"combinedMessage":"Skręć w prawo w Racławicką, a potem skręć w lewo"""")},
            ${instruction(22, 230, "ROUNDABOUT_CROSS", "Na rondzie jedź prosto", ""","roundaboutExitNumber":2""")},
            ${instruction(29, 300, "ARRIVE", "Dotarłeś do celu")}]}}]}"""

    private fun answering(code: Int = 200, text: String = body) {
        TrafficTravelTimes.fetch = { asked += it; TrafficTravelTimes.Reply(code, text) }
    }
    private fun guide(to: NavTarget = target) = TurnByTurnGuide(to, key, scope, { spoken += it }, Dispatchers.Unconfined) { now }
    private fun TurnByTurnGuide.at(lat: Double, lon: Double, speed: Double = 50.0, bearing: Float? = 0f) {
        now += 1_000
        onFix(NavFix(lat, lon, speed, bearing, 5f))
    }

    /** Jazda trasą od punktu do punktu, odczyt co ok. 14 m, czyli co sekundę przy 50 km/h. */
    private fun TurnByTurnGuide.drive(from: Int, to: Int) {
        for (i in from until to) for (step in 0 until 8) {
            val (a, b) = points[i] to points[i + 1]
            at(a.first + (b.first - a.first) * step / 8, a.second + (b.second - a.second) * step / 8, bearing = if (i < 19) 0f else 90f)
        }
    }

    @Before fun fresh() { TrafficSettings.setKey(app, "") }

    @After fun clean() {
        TrafficTravelTimes.fetch = { throw IOException("offline") }
        InAppNavigation.close()
        scope.cancel()
        fresh()
    }

    @Test fun asksForEverythingAtOnceAndWithoutTheName() {
        val url = GuidedRoute.url(key, 52.0 to 16.6, target, 90)
        listOf("instructionsType=text", "language=pl-PL", "traffic=true", "sectionType=speedLimit", "sectionType=traffic", "vehicleHeading=90", "travelMode=car")
            .forEach { assertTrue(it, url.contains(it)) }
        assertFalse(url.contains("Sklep"))
        val walk = GuidedRoute.url(key, 52.0 to 16.6, target.copy(walking = true), 90)
        assertTrue(walk.contains("travelMode=pedestrian"))
        assertFalse(walk.contains("vehicleHeading") || walk.contains("traffic=true"))
    }

    @Test fun readsManeuversJamsAndTimes() {
        val route = GuidedRoute.parse(body)!!
        assertEquals(listOf("TURN_RIGHT", "ROUNDABOUT_CROSS", "ARRIVE"), route.maneuvers.map { it.code })
        assertEquals(2, route.maneuvers[1].roundaboutExit)
        assertEquals(1, route.jams.size)
        assertTrue(route.jams[0].heavy)
        assertEquals(180, route.delaySeconds)
        assertEquals(300, route.secondsLeft(0.0))
        assertEquals(100, route.secondsLeft(route.path.along[19]))
        assertEquals(0, route.secondsLeft(route.lengthMeters))
        assertNull(GuidedRoute.parse("""{"routes":[{"summary":{"travelTimeInSeconds":1},"legs":[{"points":[]}]}]}"""))
    }

    @Test fun guidesThroughTheWholeRouteWithOneQuestion() {
        answering()
        val guide = guide()
        guide.drive(0, 29)
        assertEquals(
            listOf(
                "Prowadzę do celu. 3 kilometry, 5 minut",
                "Za 300 metrów skręć w prawo w Racławicką",
                "Skręć w prawo w Racławicką, a potem skręć w lewo",
                "Za 200 metrów na rondzie jedź prosto",
                "Na rondzie jedź prosto",
                "Za 300 metrów cel podróży",
                "Dotarłeś do celu"
            ),
            spoken
        )
        assertEquals(NavState.Phase.ARRIVED, guide.state.value.phase)
        assertEquals(1, asked.size)
    }

    @Test fun showsNextTurnLimitAndSnapsToTheRoad() {
        answering()
        val guide = guide()
        guide.drive(0, 10)
        guide.at(52.0101, 16.6002)
        val s = guide.state.value
        assertEquals("TURN_RIGHT", s.next!!.code)
        assertEquals(990.0, s.metersToNext, 10.0)
        assertEquals("ROUNDABOUT_CROSS", s.afterNext!!.code)
        assertEquals(50, s.speedLimit)
        assertEquals(16.6, s.fix!!.lon, 1e-6)
    }

    @Test fun findsNewRouteAfterLeavingTheRoadButNotAfterOneJump() {
        answering()
        val guide = guide()
        guide.at(52.0, 16.6)
        guide.at(52.001, 16.6)
        guide.at(52.0015, 16.605)
        guide.at(52.002, 16.6)
        assertEquals(1, asked.size)
        now += 20_000
        repeat(6) { guide.at(52.002, 16.602 + it * 0.0005, bearing = 90f) }
        assertEquals(2, asked.size)
        assertTrue("Zmieniam trasę" in spoken)
    }

    @Test fun drivingTheOtherWayAlsoChangesTheRoute() {
        answering()
        val guide = guide()
        guide.at(52.010, 16.6)
        now += 20_000
        (1..6).forEach { guide.at(52.010 - it * 0.0003, 16.6, bearing = 180f) }
        assertEquals(2, asked.size)
    }

    @Test fun longTunnelDoesNotChangeTheRoute() {
        answering()
        val guide = guide()
        guide.drive(0, 2)
        now += 60_000
        guide.drive(14, 16)
        assertEquals(1, asked.size)
        assertEquals(330.0, guide.state.value.metersToNext, 30.0)
    }

    @Test fun standingNextToTheRoadDoesNotUseUpTheLimit() {
        answering()
        val guide = guide()
        repeat(600) { guide.at(52.002, 16.602, speed = 0.0, bearing = null) }
        assertEquals(1, asked.size)
    }

    @Test fun refreshesTrafficWithoutRepeatingAnnouncements() {
        answering()
        val guide = guide()
        guide.drive(0, 17)
        now += 6 * 60_000
        guide.drive(17, 18)
        assertEquals(2, asked.size)
        assertEquals(1, spoken.count { it.startsWith("Za 300 metrów") })
        assertFalse("Zmieniam trasę" in spoken)
    }

    @Test fun explainsProblemsAndRetries() {
        TrafficTravelTimes.fetch = { asked += it; throw IOException() }
        val offline = guide()
        offline.at(52.0, 16.6)
        assertEquals("Brak połączenia z internetem.", offline.state.value.problem)
        answering()
        now += 11_000
        offline.at(52.0, 16.6)
        assertEquals(NavState.Phase.DRIVING, offline.state.value.phase)
        assertNull(offline.state.value.problem)

        answering(403, "")
        val refused = guide()
        refused.at(52.0, 16.6)
        assertEquals(NavState.Phase.FAILED, refused.state.value.phase)
        asked.clear()
        now += 60_000
        refused.at(52.0, 16.6)
        assertEquals(0, asked.size)
        answering()
        refused.retry()
        assertEquals(NavState.Phase.DRIVING, refused.state.value.phase)
    }

    @Test fun speaksPolish() {
        assertEquals("Za 60 metrów", TurnByTurnGuide.inMeters(62.0))
        assertEquals("Za 300 metrów", TurnByTurnGuide.inMeters(310.0))
        assertEquals("Za kilometr", TurnByTurnGuide.inMeters(980.0))
        assertEquals("Za półtora kilometra", TurnByTurnGuide.inMeters(1500.0))
        assertEquals("Za 2 kilometry", TurnByTurnGuide.inMeters(2050.0))
        assertEquals("22 kilometry", TurnByTurnGuide.kilometers(22_100.0))
        assertEquals("12 kilometrów", TurnByTurnGuide.kilometers(12_100.0))
        assertEquals("1 godzina 2 minuty", TurnByTurnGuide.minutes(3_720))
        assertEquals("2 godziny", TurnByTurnGuide.minutes(7_200))
        assertEquals("350 m", navDistance(340.0))
        assertEquals("1,0 km", navDistance(980.0))
        assertEquals(-20f, TurnByTurnGuide.turn(10f, 350f), 0.01f)
        assertEquals(17, navigationZoom(65.0, 17))
        assertEquals(16, navigationZoom(65.0, 16))
    }

    @Test fun buttonGuidesInsideTheAppOnlyWithAKey() {
        InAppNavigation.fixes = { emptyFlow() }
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        openNavigation(app, 52.0, 16.6, "Sklep")
        assertNull(InAppNavigation.session.value)
        assertTrue(shadowOf(app).nextStartedActivity.dataString!!.contains("osrm_car"))
        openNavigation(app, 52.0, 16.6, "Twoje auto", walking = true)
        assertTrue(shadowOf(app).nextStartedActivity.dataString!!.contains("osrm_foot"))
        TrafficSettings.setKey(app, key)
        openNavigation(app, 52.0, 16.6, "Sklep")
        assertEquals("Sklep", InAppNavigation.session.value!!.guide.state.value.target.label)
        assertNull(shadowOf(app).nextStartedActivity)
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        openNavigation(app, 52.0, 16.6, "Sklep")
        assertEquals(NavState.Phase.FAILED, InAppNavigation.session.value!!.guide.state.value.phase)
    }

    @Test fun retryStartsGpsAfterPermissionOrFailure() {
        answering()
        TrafficSettings.setKey(app, key)
        InAppNavigation.fixes = { flow { throw SecurityException("brak zgody") } }
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        openNavigation(app, 52.0, 16.6, "Sklep")
        val state = InAppNavigation.session.value!!.guide.state
        assertEquals(NavState.Phase.FAILED, state.value.phase)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        InAppNavigation.retry(app)
        assertTrue(state.value.problem!!.startsWith("Telefon nie podaje"))
        InAppNavigation.fixes = { flowOf(NavFix(52.0, 16.7)) }
        InAppNavigation.retry(app)
        assertEquals(52.0, state.value.fix!!.lat, 0.0)
        assertFalse(state.value.phase == NavState.Phase.FAILED)
    }

    private fun show(state: NavState, name: String, onRetry: () -> Unit = {}) {
        rule.setContent {
            MyApplicationTheme(darkTheme = false) {
                NavigationContent(state, muted = false, noVoice = false, onMute = {}, onRetry = onRetry, onClose = {}, onOpenOtherApp = {}, now = 1788768300000L)
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(filePath = "build/screens/nav_$name.png")
    }

    private fun driving(): NavState {
        answering()
        return guide().apply { drive(0, 16); at(52.0162, 16.6, 47.0) }.state.value
    }

    @Test fun screenShowsTurnArrivalAndButtons() {
        show(driving(), "driving")
        listOf("nav_maneuver", "nav_distance", "nav_arrival", "nav_close", "nav_mute", "nav_heading", "map_speed", "speed_limit_sign", "navigation_map")
            .forEach { rule.onNodeWithTag(it, useUnmergedTree = true).assertIsDisplayed() }
        rule.onNodeWithTag("nav_heading").performClick()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(filePath = "build/screens/nav_north.png")
    }

    @Test @Config(qualifiers = "w800dp-h400dp-land-xhdpi") fun screenFitsLandscape() {
        show(driving(), "landscape")
        rule.onNodeWithText("Sklep Racławicka 5").assertIsDisplayed()
        listOf("nav_distance", "nav_close", "nav_mute", "map_speed").forEach { rule.onNodeWithTag(it, useUnmergedTree = true).assertIsDisplayed() }
    }

    @Test fun failedScreenOffersOtherApp() {
        answering(429, "")
        var retried = false
        show(guide().apply { at(52.0, 16.6) }.state.value, "failed") { retried = true }
        rule.onNodeWithText("Limit zapytań TomTom jest wyczerpany.").assertIsDisplayed()
        rule.onNodeWithTag("nav_other_app").assertIsDisplayed()
        rule.onNodeWithTag("nav_retry").performClick()
        assertTrue(retried)
    }
}
