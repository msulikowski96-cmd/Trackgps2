package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import androidx.car.app.testing.TestCarContext
import androidx.test.core.app.ApplicationProvider
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoCarSnapshot
import com.example.androidauto.AutoDashboardPainter
import com.example.androidauto.AutoMapSurfaceRenderer
import com.example.androidauto.AutoNavTarget
import com.example.data.location.MapProvider
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.RoadHazardEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.StopVisitEntity
import com.example.data.routes.RouteEndpoint
import com.example.data.routes.RoutePlan
import com.example.data.safety.ActiveCameraAlert
import com.example.data.safety.AlertLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Podgląd mapy i pulpitu Android Auto (app/build/screens/auto_*.png). Kafelki mapy są brane z katalogu
 * app/build/auto-tiles (zoom_x_y.png), jeśli istnieje; bez niego tło jest jednolite.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class AutoDashboardScreenshotTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private val stops = listOf(50.0590 to 19.9310, 50.0612 to 19.9345, 50.0632 to 19.9372, 50.0605 to 19.9415, 50.0580 to 19.9440)
        .mapIndexed { i, (lat, lon) ->
            RouteStopEntity(id = i + 1L, groupId = 1, name = "Klient ${i + 1}", address = "ul. Długa ${i + 1}", latitude = lat, longitude = lon, orderIndex = i)
        }

    private fun visit(stopId: Long, missed: Boolean = false) = StopVisitEntity(
        stopId = stopId, groupId = 1, sessionId = 1, timestamp = 1L, latitude = 0.0, longitude = 0.0, distanceMeters = 0.0, missed = missed
    )

    private val hazard = RoadHazardEntity(
        id = 1, type = "SPEED_CAMERA", latitude = 50.0626, longitude = 19.9405, speedLimit = 50, description = "Fotoradar", timestampMillis = 0L
    )

    private val driving = AutoCarSnapshot(
        live = LiveTrackingState(
            isTrackingActive = true, currentSessionId = 1, currentLatitude = 50.0617, currentLongitude = 19.9362, currentSpeedKmh = 47.0,
            currentBearing = 62f, totalDistanceMeters = 48_300.0, trackingDurationMillis = 3 * 3_600_000L + 24 * 60_000L
        ),
        recentPoints = listOf(50.0590 to 19.9310, 50.0598 to 19.9330, 50.0612 to 19.9345, 50.0617 to 19.9362)
            .mapIndexed { i, (lat, lon) -> LocationPointEntity(sessionId = 1, timestamp = i * 1000L, latitude = lat, longitude = lon, accuracy = 5f, speed = 10f) },
        plan = RoutePlan(activeGroupId = 1, start = RouteEndpoint("Magazyn", 50.0583, 19.9292)),
        allStops = stops,
        todayVisits = listOf(visit(1), visit(2, missed = true)),
        navTarget = AutoNavTarget("Klient 3", "ul. Długa 3", 50.0632, 19.9372, stopId = 3, groupId = 1),
        allHazards = listOf(hazard)
    )

    private fun alert(h: RoadHazardEntity, level: AlertLevel, speeding: Boolean) = ActiveCameraAlert(
        hazard = h, distanceMeters = 318.0, isAhead = true, speedLimit = 50, currentSpeedKmh = 64.0, isSpeeding = speeding, alertLevel = level
    )

    private fun shot(name: String, snap: AutoCarSnapshot, width: Int = 1280, height: Int = 720, scale: Float = 1.33f, visible: Rect? = null, dark: Boolean = false) {
        val carContext = TestCarContext.createCarContext(app)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val bridge = AutoCarDataBridge(carContext, scope)
        val renderer = AutoMapSurfaceRenderer(carContext, bridge)
        try {
            File("build/auto-tiles").listFiles()?.forEach { f ->
                val (z, x, y) = f.nameWithoutExtension.split("_").map { it.toInt() }
                renderer.tileCache.put(MapProvider.tileUrl(MapProvider.Style.STREETS, z, x, y), BitmapFactory.decodeFile(f.path))
            }
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            renderer.render(Canvas(bitmap), snap, width, height, scale, visible ?: Rect(0, 0, width, height), dark)
            File("build/screens").mkdirs()
            File("build/screens/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            renderer.destroy()
            bridge.destroy()
            scope.cancel()
        }
    }

    @Test fun auto_driving() = shot("auto_driving", driving, visible = Rect(420, 0, 1200, 720))

    @Test fun auto_traffic() = shot(
        "auto_traffic",
        driving.copy(trafficEta = com.example.data.traffic.TrafficEta(720, 300, 200 * 60, 900, System.currentTimeMillis())),
        visible = Rect(420, 0, 1200, 720)
    )

    @Test fun auto_road_ahead() {
        val bend = listOf(50.0617 to 19.9362, 50.0622 to 19.9372, 50.0627 to 19.9366, 50.0632 to 19.9372, 50.0628 to 19.9385, 50.0615 to 19.9395, 50.0606 to 19.9402)
        val road = com.example.data.traffic.RoadPath(bend, 3, listOf(com.example.data.traffic.SpeedLimitSection(0, 3, 30)))
        val crash = com.example.data.traffic.RoadIncident("1", com.example.data.traffic.RoadIncident.Kind.ACCIDENT, listOf(50.0627 to 19.9366), "Zderzenie", "Rynek", "Floriańska", 240)
        shot("auto_road_ahead", driving.copy(
            trafficEta = com.example.data.traffic.TrafficEta(720, 300, 200 * 60, 900, System.currentTimeMillis(), road),
            incidents = listOf(crash), incidentAhead = com.example.data.traffic.IncidentAhead(crash, 180.0)
        ), visible = Rect(420, 0, 1200, 720))
    }

    @Test fun auto_alert_night() = shot(
        "auto_alert_night",
        driving.copy(live = driving.live.copy(currentSpeedKmh = 64.0), activeCameraAlert = alert(hazard, AlertLevel.CRITICAL, true)),
        dark = true
    )

    @Test fun auto_idle_small() = shot(
        "auto_idle_small",
        AutoCarSnapshot(live = LiveTrackingState(currentLatitude = 50.0617, currentLongitude = 19.9362)),
        width = 800, height = 480, scale = 1f
    )

    @Test fun auto_narrow() = shot(
        "auto_narrow",
        driving.copy(activeCameraAlert = alert(hazard.copy(type = "POLICE_CHECK", description = "Kontrola zgłoszona z auta"), AlertLevel.WARNING, false)),
        width = 800, height = 480, scale = 1f, visible = Rect(400, 0, 740, 480)
    )

    @Test fun progressCountsOnlyVisitedStopsOfTheActiveRoute() {
        assertEquals(1 to 5, AutoDashboardPainter.routeProgress(driving))
        assertNull(AutoDashboardPainter.routeProgress(driving.copy(plan = RoutePlan())))
    }

    @Test fun textsAreShortAndStable() {
        assertEquals("3:24", AutoDashboardPainter.formatClock(driving.live.trackingDurationMillis))
        assertEquals("320 m", AutoDashboardPainter.formatDistance(318.0))
    }
}
