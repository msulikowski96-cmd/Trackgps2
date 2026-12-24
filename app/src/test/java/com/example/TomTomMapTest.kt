package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.view.View
import androidx.car.app.testing.TestCarContext
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.network.HttpException
import coil.request.ErrorResult
import coil.request.SuccessResult
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoCarSnapshot
import com.example.androidauto.AutoMapSurfaceRenderer
import com.example.data.location.TomTomMap
import com.example.data.location.TomTomMap.Source
import com.example.data.model.LiveTrackingState
import com.example.data.traffic.TrafficConfig
import com.example.data.traffic.TrafficSettings
import com.example.ui.components.GroupMap
import com.example.ui.components.MapAttribution
import com.example.ui.components.MapMember
import com.example.ui.components.MapTilesLayer
import com.example.ui.components.MapVisualTheme
import com.example.ui.components.TrafficKeyForm
import com.example.ui.components.TrafficTilesLayer
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Collections

/** Mapa TomTom w miejscu OpenStreetMap; zamiast serwera sztuczne kafelki w szachownicę. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi", sdk = [36])
class TomTomMapTest {

    @get:Rule val compose = createComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val key = "abcdefghijklmnop1234567890ABCDEF"
    private val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var refuse: (String) -> Int? = { null }
    private val lat = 52.4064
    private val lon = 16.9252

    /** Kolor zależy od miejsca na świecie, więc ten sam punkt ma ten sam kolor na każdej mapie. */
    private fun tile(url: String): Bitmap {
        val (z, x, y) = Regex("/(\\d+)/(\\d+)/(\\d+)").find(url)!!.destructured.toList().map { it.toInt() }
        val big = "tileSize=512" in url
        val part = if (big) 2 else 1
        val bitmap = Bitmap.createBitmap(256 * part, 256 * part, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        for (i in 0 until part) for (j in 0 until part) {
            paint.color = if ((x * part + i + y * part + j) % 2 == 0) Color.RED else Color.BLUE
            canvas.drawRect(i * 256f, j * 256f, (i + 1) * 256f, (j + 1) * 256f, paint)
        }
        assertTrue("przybliżenie $z", z in 1..19)
        return bitmap
    }

    @Before fun fakeServer() {
        TomTomMap.reset()
        val fake = Interceptor { chain ->
            val url = chain.request.data.toString()
            asked += url
            val code = refuse(url)
            if (code == null) SuccessResult(BitmapDrawable(app.resources, tile(url)), chain.request, DataSource.MEMORY_CACHE)
            else {
                val response = Response.Builder().request(Request.Builder().url(url).build()).protocol(Protocol.HTTP_1_1)
                    .code(code).message("").body("".toResponseBody()).build()
                ErrorResult(null, chain.request, HttpException(response))
            }
        }
        Coil.setImageLoader(ImageLoader.Builder(app).components { add(fake) }.build())
    }

    @After fun clean() {
        TrafficSettings.setKey(app, "")
        Coil.reset()
    }

    private fun pixels(view: View): Bitmap = compose.runOnIdle {
        Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }

    private fun differing(a: Bitmap, b: Bitmap): Int {
        var n = 0
        for (x in 0 until a.width) for (y in 0 until a.height) if (a.getPixel(x, y) != b.getPixel(x, y)) n++
        return n
    }

    @Test fun usesNewestMapThenOlderThenOpenStreetMap() {
        val on = TrafficConfig(key)
        assertNull("bez klucza zostaje OpenStreetMap", TomTomMap.source(TrafficConfig()))
        assertNull("użytkownik wyłączył", TomTomMap.source(on.copy(tomTomMap = false)))
        assertEquals(Source.ORBIS, TomTomMap.source(on, 0L))
        TomTomMap.report(Source.ORBIS, 500, 0L)
        assertEquals("chwilowa awaria nie zmienia mapy", Source.ORBIS, TomTomMap.source(on, 0L))
        repeat(5) { TomTomMap.report(Source.ORBIS, 403, 0L) }
        assertEquals("wiele odmów naraz to jeden krok", Source.CLASSIC, TomTomMap.source(on, 1L))
        TomTomMap.report(Source.CLASSIC, 429, 1L)
        assertNull(TomTomMap.source(on, 2L))
        assertEquals("po przerwie próbuje od nowa", Source.ORBIS, TomTomMap.source(on, 2L + TomTomMap.RETRY_MS))
    }

    @Test fun cacheKeyDoesNotHoldTheUserKey() {
        assertFalse(TomTomMap.cacheKey(Source.ORBIS, 10, 1, 2).contains(key))
        assertTrue(TomTomMap.url(Source.ORBIS, key, 10, 559, 336).contains("/raster/tile/10/559/336?apiVersion=2"))
        assertTrue(TomTomMap.url(Source.CLASSIC, key, 10, 559, 336).contains("/map/1/tile/basic/main/10/559/336.png"))
    }

    /** Pinezki i trasa rysują się na obu mapach w tych samych miejscach, także przy ułamkowym przybliżeniu. */
    @Test fun phoneMapLiesExactlyLikeOpenStreetMap() {
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            Box(Modifier.size(300.dp)) { MapTilesLayer(lat, lon, 14.6, 600f, 600f, MapVisualTheme.LIGHT) }
        }
        compose.waitForIdle()
        val osm = pixels(view)
        assertTrue(asked.isNotEmpty() && asked.all { "openstreetmap" in it })
        val osmTiles = asked.size
        asked.clear()

        compose.runOnIdle { TrafficSettings.setKey(app, key) }
        compose.waitForIdle()
        val tomTom = pixels(view)
        assertTrue(asked.isNotEmpty() && asked.all { "orbis" in it })
        assertTrue("mniej kafelków niż OSM (${asked.size} z $osmTiles)", asked.size < osmTiles)
        assertTrue("na mapie mają być oba kolory", (0 until 600).map { osm.getPixel(it, 300) }.toSet().containsAll(listOf(Color.RED, Color.BLUE)))
        val diff = differing(osm, tomTom)
        assertTrue("różne piksele: $diff z 360000", diff < 7200)
    }

    @Test fun phoneTrafficLiesExactlyOnTheMap() {
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            Box(Modifier.size(300.dp)) { MapTilesLayer(lat, lon, 14.6, 600f, 600f, MapVisualTheme.LIGHT) }
            if (TrafficSettings.config(app).value.showOnMap && traffic) {
                Box(Modifier.size(300.dp)) { TrafficTilesLayer(key, lat, lon, 14.6, 600f, 600f) {} }
            }
        }
        compose.waitForIdle()
        val osm = pixels(view)
        compose.runOnIdle { traffic = true }
        compose.waitForIdle()
        assertTrue(asked.any { "/traffic/map/4/" in it })
        val diff = differing(osm, pixels(view))
        assertTrue("różne piksele: $diff z 360000", diff < 7200)
    }

    private var traffic by mutableStateOf(false)

    @Test fun refusedKeyGoesBackToOpenStreetMap() {
        refuse = { if ("tomtom" in it) 403 else null }
        TrafficSettings.setKey(app, key)
        compose.setContent {
            MyApplicationTheme {
                Column {
                    Box(Modifier.size(300.dp)) { MapTilesLayer(lat, lon, 14.0, 600f, 600f, MapVisualTheme.LIGHT) }
                    MapAttribution(MapVisualTheme.LIGHT)
                }
            }
        }
        compose.waitUntil(5_000) { asked.any { "openstreetmap" in it } }
        assertTrue("najpierw starsza mapa TomTom", asked.any { "/map/1/tile/basic/main/" in it })
        compose.onNodeWithText("© OpenStreetMap").assertExists()
    }

    @Test fun terrainStaysOnOpenTopoMap() {
        TrafficSettings.setKey(app, key)
        compose.setContent {
            Column {
                Box(Modifier.size(300.dp)) { MapTilesLayer(lat, lon, 13.0, 600f, 600f, MapVisualTheme.TERRAIN) }
                MapAttribution(MapVisualTheme.TERRAIN)
            }
        }
        compose.waitForIdle()
        assertTrue(asked.isNotEmpty() && asked.all { "opentopomap" in it })
        compose.onNodeWithText("OpenTopoMap", substring = true).assertExists()
    }

    @Test fun groupMapOffersTomTomAndTerrain() {
        TrafficSettings.setKey(app, key)
        compose.setContent {
            MyApplicationTheme {
                GroupMap(listOf(MapMember("1", "Ola", lat, lon, androidx.compose.ui.graphics.Color.Black, isMe = true, stale = false)), Modifier.size(380.dp))
            }
        }
        compose.onNodeWithText("TomTom").assertExists()
        compose.onNodeWithText("Szczegółowa").assertDoesNotExist()
        compose.onNodeWithText("©TomTom, ©OpenStreetMap").assertExists()
        assertTrue(asked.isNotEmpty() && asked.all { "tomtom" in it })
    }

    @Test fun settingsSwitchTurnsTheMapOff() {
        TrafficSettings.setKey(app, key)
        compose.setContent { MyApplicationTheme { Surface { TrafficKeyForm(key) {} } } }
        compose.onRoot().captureRoboImage(filePath = "build/screens/tomtom_settings.png")
        compose.onNodeWithTag("tomtom_map_switch").performClick()
        compose.waitForIdle()
        val config = TrafficSettings.config(app).value
        assertFalse(config.mapEnabled)
        assertTrue("korki zostają", config.layerVisible)
    }

    @Test fun carMapLiesExactlyLikeOpenStreetMap() {
        val carContext = TestCarContext.createCarContext(app)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val bridge = AutoCarDataBridge(carContext, scope)
        val renderer = AutoMapSurfaceRenderer(carContext, bridge)
        val snap = AutoCarSnapshot(live = LiveTrackingState(currentLatitude = lat, currentLongitude = lon))
        fun draw(): Bitmap = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888).also {
            renderer.render(Canvas(it), snap, 900, 600, 1f, Rect(0, 0, 900, 600), false)
        }
        fun loaded(): Bitmap {
            draw()
            // Kafelki pobierają się w tle
            repeat(100) {
                Thread.sleep(20)
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
            }
            return draw()
        }
        try {
            val osm = loaded()
            TrafficSettings.setKey(app, key)
            TrafficSettings.setShowOnMap(app, false)
            val tomTom = loaded()
            assertTrue(asked.any { "openstreetmap" in it } && asked.any { "orbis" in it })
            val diff = differing(osm, tomTom)
            assertTrue("różne piksele: $diff z 540000", diff < 10_800)
        } finally {
            renderer.destroy(); bridge.destroy(); scope.cancel()
        }
    }
}
