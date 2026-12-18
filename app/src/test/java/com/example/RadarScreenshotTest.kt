package com.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.example.data.model.LiveTrackingState
import com.example.data.model.RoadHazardEntity
import com.example.data.model.VehicleEntity
import com.example.data.safety.ActiveCameraAlert
import com.example.data.safety.AlertLevel
import com.example.ui.components.RadarWarningCard
import com.example.ui.screens.DriveModeScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Zrzuty ostrzeżeń drogowych (fotoradar, zgłoszenie zdarzenia, tryb jazdy) – app/build/screens/. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h1100dp-xhdpi", sdk = [36])
class RadarScreenshotTest {

    @get:Rule val composeTestRule = createComposeRule()

    private val camera = RoadHazardEntity(
        id = 1, type = "SPEED_CAMERA", latitude = 52.23, longitude = 21.01, speedLimit = 50,
        description = "ul. Puławska, kierunek centrum", timestampMillis = 0L
    )

    private fun alert(level: AlertLevel, speeding: Boolean, distance: Double, speed: Double) = ActiveCameraAlert(
        hazard = camera, distanceMeters = distance, isAhead = true, speedLimit = 50,
        currentSpeedKmh = speed, isSpeeding = speeding, alertLevel = level
    )

    private val hazards = listOf(
        camera,
        RoadHazardEntity(2, "SPEED_CAMERA", 52.20, 21.05, 70, "Trasa S8", 0L),
        RoadHazardEntity(3, "AVERAGE_SPEED_ZONE", 52.26, 20.95, 90, "Odcinkowy pomiar", 0L),
        RoadHazardEntity(4, "POLICE_CHECK", 52.24, 21.03, null, "Patrol", 0L, true),
        RoadHazardEntity(5, "ACCIDENT", 52.22, 21.00, null, "Wypadek", 0L, true),
        RoadHazardEntity(6, "TRAFFIC_JAM", 52.25, 21.08, null, "Korek", 0L, true),
        RoadHazardEntity(7, "ROAD_DANGER", 52.21, 20.98, null, "Dziura w jezdni", 0L, true),
    )

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = dark) {
                Surface(color = MaterialTheme.colorScheme.background) { content() }
            }
        }
        composeTestRule.onRoot().captureRoboImage(filePath = "build/screens/$name.png")
    }

    @Composable
    private fun CardsStack() {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RadarWarningCard(activeAlert = null, totalHazardsCount = 52, onReportClick = {})
            RadarWarningCard(activeAlert = alert(AlertLevel.INFO, false, 820.0, 48.0), totalHazardsCount = 52, onReportClick = {})
            RadarWarningCard(activeAlert = alert(AlertLevel.WARNING, false, 380.0, 49.0), totalHazardsCount = 52, onReportClick = {})
            RadarWarningCard(activeAlert = alert(AlertLevel.CRITICAL, true, 140.0, 71.0), totalHazardsCount = 52, onReportClick = {})
        }
    }

    @Test fun radar_cards() = shot("radar_cards") { CardsStack() }

    @Test fun radar_cards_dark() = shot("radar_cards_dark", dark = true) { CardsStack() }

    @Test fun drive_mode_radar() {
        composeTestRule.setContent {
            DriveModeScreen(
                liveState = LiveTrackingState(isTrackingActive = true, currentSpeedKmh = 71.0, totalDistanceMeters = 18400.0),
                onClose = {}, onStart = {}, onPause = {}, onResume = {}, onCheckpoint = {},
                activeAlert = alert(AlertLevel.CRITICAL, true, 140.0, 71.0)
            )
        }
        composeTestRule.onNodeWithTag("drive_mode").captureRoboImage(filePath = "build/screens/drive_mode_radar.png")
    }

    @Test fun home_with_radar() = shot("home_with_radar", dark = true) {
        HomeScreen(
            liveState = LiveTrackingState(isTrackingActive = true, currentSpeedKmh = 71.0, totalDistanceMeters = 18400.0),
            recentPoints = emptyList(), onStartClick = {}, onStopClick = {}, onSimulateClick = {},
            activeCameraAlert = alert(AlertLevel.CRITICAL, true, 140.0, 71.0), allHazards = hazards,
            defaultVehicle = VehicleEntity(1, "Fabia", "SM3571F", 110000.0, "PB", null, null, null, true)
        )
    }
}
