package com.example.androidauto.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.model.Distance
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAlert
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Route
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoDesign
import com.example.androidauto.AutoMapSurfaceRenderer
import com.example.data.traffic.TrafficEta
import java.util.TimeZone

/**
 * Główny ekran samochodowy (`NavigationTemplate`) z mapą na żywo, prowadzeniem do celu,
 * szybkim startem/pauzą dnia oraz przejściem do tras, radarów i pełnego menu.
 */
class AutoNavigationHomeScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge,
    private val surfaceRenderer: AutoMapSurfaceRenderer
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge)
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val target = snap.navTarget

        // Karta prowadzenia w tym samym graficie co karta „Prowadzenie punkt po punkcie” na telefonie
        val builder = NavigationTemplate.Builder().setBackgroundColor(AutoDesign.panelColor)

        if (target != null) {
            val meters = snap.distanceToTargetMeters
            val etaMin = snap.etaMinutes
            if (meters == null || etaMin == null) {
                // Bez pozycji GPS nie znamy odległości – host pokazuje wczytywanie
                builder.setNavigationInfo(RoutingInfo.Builder().setLoading(true).build())
            } else {
                val distance = if (meters < 1000.0) {
                    Distance.create(meters.coerceAtLeast(1.0), Distance.UNIT_METERS)
                } else {
                    Distance.create(meters / 1000.0, Distance.UNIT_KILOMETERS)
                }
                val step = Step.Builder(bridge.buildDirectionCue(target))
                    .setManeuver(Maneuver.Builder(bridge.computeRelativeManeuverType()).setIcon(bridge.directionIcon()).build())
                    .setRoad(target.subtitle.ifBlank { target.title })
                    .build()
                builder.setNavigationInfo(RoutingInfo.Builder().setCurrentStep(step, distance).build())
                builder.setDestinationTravelEstimate(
                    TravelEstimate.Builder(
                        distance,
                        DateTimeWithZone.create(System.currentTimeMillis() + etaMin * 60_000L, TimeZone.getDefault())
                    )
                        .setRemainingTimeSeconds(etaMin * 60L)
                        .setRemainingTimeColor(
                            when (snap.trafficEta?.level) {
                                TrafficEta.Level.HEAVY -> CarColor.RED
                                TrafficEta.Level.SLOW -> CarColor.YELLOW
                                else -> CarColor.GREEN
                            }
                        )
                        .build()
                )
            }
        }

        // Pasek akcji głównych (maks. 4)
        val strip = ActionStrip.Builder()
        val targetStop = target?.stopId?.let { id -> snap.allStops.firstOrNull { it.id == id } }
        if (targetStop != null && snap.live.isTrackingActive) {
            strip.addAction(action(Icons.Default.CheckCircle, "Odwiedzono") { bridge.toggleStopVisit(targetStop) })
        } else {
            strip.addAction(trackingToggleAction(snap.live.isTrackingActive, snap.live.isPaused))
        }
        if (target != null) {
            strip.addAction(action(Icons.Default.Close, null) { bridge.stopNavigation() })
        } else {
            strip.addAction(action(Icons.Default.Route, "Trasa") { screenManager.push(AutoRoutesScreen(carContext, bridge)) })
        }
        strip.addAction(action(Icons.Default.AddAlert, null) { screenManager.push(AutoRadarScreen(carContext, bridge)) })
        strip.addAction(action(Icons.Default.GridView, null) { screenManager.push(AutoDashboardMenuScreen(carContext, bridge)) })
        builder.setActionStrip(strip.build())

        // Pasek interakcji z mapą (wymaga Car App API >= 2)
        if (carContext.safeCarAppApiLevel() >= 2) {
            val mapStrip = ActionStrip.Builder()
                .addAction(Action.PAN)
                .addAction(
                    Action.Builder()
                        .setIcon(AutoDesign.actionIcon(Icons.Default.Add))
                        .setOnClickListener { surfaceRenderer.zoomIn() }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setIcon(AutoDesign.actionIcon(Icons.Default.Remove))
                        .setOnClickListener { surfaceRenderer.zoomOut() }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setIcon(AutoDesign.actionIcon(Icons.Default.MyLocation))
                        .setOnClickListener { surfaceRenderer.recenter() }
                        .build()
                )
                .build()
            builder.setMapActionStrip(mapStrip)
            builder.setPanModeListener { isPan -> surfaceRenderer.setPanMode(isPan) }
        }

        return builder.build()
    }

    private fun trackingToggleAction(active: Boolean, paused: Boolean): Action = when {
        !active -> action(Icons.Default.PlayArrow, "Start") { bridge.pauseOrResumeTracking() }
        paused -> action(Icons.Default.PlayArrow, "Wznów") { bridge.pauseOrResumeTracking() }
        else -> action(Icons.Default.Pause, "Pauza") { bridge.pauseOrResumeTracking() }
    }

    private fun action(icon: ImageVector, title: String?, onClick: () -> Unit): Action {
        val builder = Action.Builder().setIcon(AutoDesign.actionIcon(icon)).setOnClickListener(onClick)
        if (title != null) builder.setTitle(title)
        return builder.build()
    }
}
