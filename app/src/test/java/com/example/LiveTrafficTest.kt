package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.car.app.testing.TestCarContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoCarSnapshot
import com.example.androidauto.AutoMapSurfaceRenderer
import com.example.data.location.MapProvider
import com.example.data.model.LiveTrackingState
import com.example.data.model.PlaceEntity
import com.example.data.routes.PastedGuidance
import com.example.data.routes.RouteEndpoint
import com.example.data.traffic.TrafficEta
import com.example.data.traffic.TrafficSettings
import com.example.data.traffic.TrafficTiles
import com.example.data.traffic.TrafficTravelTimes
import com.example.data.traffic.startingFrom
import com.example.ui.components.PointByPointNavigationCard
import com.example.ui.components.RouteTodayCard
import com.example.ui.components.TrafficKeyForm
import com.example.ui.components.delayText
import com.example.ui.components.formatDriving
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.NavigationGuidanceState
import com.example.ui.viewmodel.RouteTodayState
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException
import kotlin.math.floor

/** Korki na żywo i czas dojazdu; zamiast TomTom odpowiedzi w jego formacie, bez łączenia z internetem. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h900dp-xhdpi", sdk = [36])
class LiveTrafficTest {

    @get:Rule val compose = createComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val key = "abcdefghijklmnop1234567890ABCDEF"
    private val asked = mutableListOf<String>()
    private val here = 52.402 to 16.912
    private val stops = listOf(52.408 to 16.934, 52.400 to 16.950)
    private val minute = 60_000L

    /** Czasy z prawdziwej odpowiedzi TomTom: zatorów nie zgłoszono, a ruch i tak wydłuża przejazd. */
    private val answer = """{"formatVersion":"0.0.12","routes":[{
        "summary":{"lengthInMeters":6379,"travelTimeInSeconds":1587,"trafficDelayInSeconds":0,"noTrafficTravelTimeInSeconds":1415},
        "legs":[{"summary":{"lengthInMeters":4061,"travelTimeInSeconds":878,"trafficDelayInSeconds":0,"noTrafficTravelTimeInSeconds":638}},
                {"summary":{"lengthInMeters":2318,"travelTimeInSeconds":709,"trafficDelayInSeconds":0,"noTrafficTravelTimeInSeconds":622}}]}]}"""

    private fun answering(code: Int = 200, body: String = answer) {
        TrafficTravelTimes.fetch = { asked += it; TrafficTravelTimes.Reply(code, body) }
    }

    private fun estimate(now: Long, position: Pair<Double, Double> = here, points: List<Pair<Double, Double>> = stops, k: String = key) =
        runBlocking { TrafficTravelTimes.estimate(k, position, points, now) }

    @Before fun fresh() { TrafficTravelTimes.reset(); answering() }

    @After fun clean() {
        TrafficTravelTimes.fetch = { throw IOException("offline") }
        TrafficTravelTimes.reset()
        TrafficSettings.setKey(app, "")
    }

    @Test fun readsTimeAndDelayFromTomTom() {
        val eta = estimate(0L)!!
        assertEquals(878, eta.secondsToNext)
        assertEquals("opóźnienie to różnica względem pustej drogi", 240, eta.delayToNext)
        assertEquals(1587, eta.secondsToEnd)
        assertEquals(172, eta.delayToEnd)
        assertEquals(15, eta.minutesToNext(0L))
        assertEquals("po 5 minutach jazdy zostaje mniej", 10, eta.minutesToNext(5 * minute))
        assertEquals(TrafficEta.Level.SLOW, eta.level)
        assertTrue(asked.single().contains("/calculateRoute/52.40200,16.91200:52.40800,16.93400:52.40000,16.95000/json"))
    }

    @Test fun singleStopHasNoSeparateEnd() {
        assertNull(estimate(0L, points = stops.take(1))!!.secondsToEnd)
    }

    @Test fun savesTheMonthlyLimit() {
        val far = 52.42 to 16.90
        estimate(0L)
        estimate(2 * minute, position = far)
        assertEquals("wynik ważny 3 minuty", 1, asked.size)
        assertEquals("na postoju dojazd liczy się od teraz", 9 * minute, estimate(9 * minute)!!.at)
        assertEquals(1, asked.size)
        estimate(9 * minute, position = far)
        assertEquals("w ruchu odświeża się po 3 minutach", 2, asked.size)
        assertNull("nowy cel zaraz po zapytaniu czeka chwilę", estimate(9 * minute + 1000, points = stops.reversed()))
        assertNotNull(estimate(9 * minute + 11_000, points = stops.reversed()))
        assertEquals(3, asked.size)
    }

    @Test fun refusedKeyIsNotAskedAgainAndAgain() {
        answering(403, "")
        assertNull(estimate(0L))
        assertNull(estimate(20 * minute))
        assertEquals(1, asked.size)
        answering()
        assertNotNull("nowy klucz działa od razu", estimate(20 * minute, k = key.reversed()))
    }

    @Test fun offlineKeepsLastResultForAWhile() {
        estimate(0L)
        TrafficTravelTimes.fetch = { throw IOException("offline") }
        val far = 52.42 to 16.90
        assertNotNull(estimate(5 * minute, position = far))
        assertNull(estimate(12 * minute, position = far))
    }

    @Test fun nothingIsSentWithoutKey() {
        assertNull(estimate(0L, k = ""))
        assertTrue(asked.isEmpty())
        assertFalse(TrafficSettings.config(app).value.layerVisible)
    }

    @Test fun badResponseIsNotACrash() {
        answering(200, "<html>")
        assertNull(estimate(0L))
        answering(200, """{"routes":[]}""")
        assertNull(estimate(5 * minute))
    }

    @Test fun keyIsCheckedBeforeSaving() = runBlocking {
        assertNull(TrafficTravelTimes.checkKey(key))
        assertFalse("sprawdzenie nie wysyła pozycji użytkownika", asked.any { it.contains("52.402,16.912:") })
        answering(403)
        assertTrue(TrafficTravelTimes.checkKey(key)!!.contains("nie przyjął klucza"))
        assertTrue(TrafficTravelTimes.checkKey("za krótki")!!.contains("nie wygląda"))
        TrafficTravelTimes.fetch = { TrafficTravelTimes.Reply(if ("calculateRoute" in it) 403 else 200, "") }
        assertTrue(TrafficTravelTimes.checkKey(key)!!.contains("Routing API"))
        TrafficTravelTimes.fetch = { throw IOException("offline") }
        assertTrue(TrafficTravelTimes.checkKey(key)!!.contains("Sprawdź internet"))
    }

    @Test fun nextStopsFollowTheRouteOrder() {
        fun place(id: Long) = PlaceEntity(
            id = id, sessionId = 0, placeName = "P$id", latitude = id.toDouble(), longitude = 17.0,
            arrivalTimestamp = 0L, departureTimestamp = 0L, durationMinutes = 0L
        )
        val g = PastedGuidance((1L..5L).map { place(it) }, visitedIds = setOf(2L), currentId = 3L, end = RouteEndpoint("Baza", 9.0, 17.0))
        assertEquals(listOf(3.0, 4.0, 5.0, 1.0, 9.0), g.pointsAhead().map { it.first })
        assertTrue(g.copy(active = false).pointsAhead().isEmpty())
        assertEquals(listOf("c", "a", "b"), listOf("a", "b", "c").startingFrom("c"))
    }

    @Test fun textsAreReadable() {
        assertEquals("45 min", formatDriving(45))
        assertEquals("2 h", formatDriving(120))
        assertEquals("3 h 20 min", formatDriving(200))
        assertEquals("Droga wolna", delayText(0))
    }

    /** Kafelek ruchu musi leżeć dokładnie na czterech kafelkach mapy, inaczej korki byłyby obok dróg. */
    @Test fun trafficLiesExactlyOnTheMap() {
        TrafficSettings.setKey(app, key)
        val lat = 50.0617
        val lon = 19.9362
        val carContext = TestCarContext.createCarContext(app)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val bridge = AutoCarDataBridge(carContext, scope)
        val renderer = AutoMapSurfaceRenderer(carContext, bridge)
        try {
            val n = 1 shl 16
            val rad = Math.toRadians(lat)
            val tx = floor((lon + 180) / 360 * n).toInt()
            val ty = floor((1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2 * n).toInt()
            val blue = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            renderer.tileCache.put(MapProvider.tileUrl(MapProvider.Style.STREETS, 16, tx, ty), blue)
            // Czerwona ćwiartka kafelka ruchu odpowiada jednemu kafelkowi mapy
            val red = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            val qx = (tx % 2) * 256f
            val qy = (ty % 2) * 256f
            Canvas(red).drawRect(qx, qy, qx + 256, qy + 256, Paint().apply { color = Color.RED })
            for (p in 0..1) renderer.trafficCache.put(TrafficTiles.cacheKey(15, tx / 2, ty / 2, TrafficTiles.period() + p), red)

            val out = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888)
            val snap = AutoCarSnapshot(live = LiveTrackingState(currentLatitude = lat, currentLongitude = lon))
            renderer.render(Canvas(out), snap, 900, 900, 1f, Rect(0, 0, 900, 900), false)
            var reds = 0
            var blues = 0
            for (x in 0 until 900) for (y in 0 until 900) when (out.getPixel(x, y)) {
                Color.RED -> reds++
                Color.BLUE -> blues++
            }
            assertTrue("czerwony ma przykryć kafelek (czerwone: $reds)", reds > 50_000)
            assertTrue("spod korków nie może wystawać mapa (niebieskie: $blues)", blues < 600)
        } finally {
            renderer.destroy(); bridge.destroy(); scope.cancel()
        }
    }

    @Test fun formSavesOnlyWorkingKey() {
        var closed = false
        compose.setContent { MyApplicationTheme { Surface { TrafficKeyForm("") { closed = true } } } }
        answering(403)
        compose.onNodeWithTag("traffic_key").performTextInput(key)
        compose.onNodeWithTag("traffic_save").performClick()
        compose.waitUntil(5_000) { asked.size >= 2 }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithText("nie przyjął klucza", substring = true).assertExists() }.isSuccess }
        compose.onRoot().captureRoboImage(filePath = "build/screens/traffic_key.png")
        assertFalse(TrafficSettings.config(app).value.hasKey)
        answering()
        compose.onNodeWithTag("traffic_save").performClick()
        compose.waitUntil(5_000) { closed }
        assertEquals(key, TrafficSettings.config(app).value.key)
    }

    @Test fun cardsShowArrival() {
        val now = System.currentTimeMillis()
        val slow = TrafficEta(24 * 60 + 20, 6 * 60, 200 * 60, 21 * 60, now)
        val place = PlaceEntity(
            id = -1, sessionId = 0, placeName = "Sklep Rynek", latitude = 52.4, longitude = 16.9, addressDetails = "Rynek 1, Kościan",
            arrivalTimestamp = 0L, departureTimestamp = 0L, durationMinutes = 0L
        )
        compose.setContent {
            MyApplicationTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        RouteTodayCard(
                            RouteTodayState(1, "Poniedziałek", 25, 3, 0, 20, true, "Sklep Rynek", 18_400.0, trafficEta = slow),
                            onChange = {}, onOpen = {}
                        )
                        PointByPointNavigationCard(
                            navigationState = NavigationGuidanceState(
                                true, 0, 4, place, 18_400.0, 40f, 27, allStops = listOf(place),
                                trafficEta = slow.copy(delayToNext = 14 * 60, secondsToEnd = null)
                            ),
                            onNextStop = {}, onPrevStop = {}, onSelectStop = {}, onStopRouteGuidance = {}, onReoptimizeRoute = {},
                            onOpenExternalMap = { _, _, _ -> }
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Do końca trasy 3 h 20 min", substring = true).assertExists()
        compose.onNodeWithText("Ruch wydłuża dojazd o 14 min").assertExists()
        compose.onRoot().captureRoboImage(filePath = "build/screens/traffic_cards.png")
    }
}
