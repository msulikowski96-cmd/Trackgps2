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
import com.example.R
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoMapSurfaceRenderer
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

        val builder = NavigationTemplate.Builder()

        // Karta prowadzenia aktywnego celu (kolejny punkt trasy, zaparkowane auto lub członek grupy)
        if (target != null) {
            val distMeters = snap.distanceToTargetMeters ?: 0.0
            val distObj = if (distMeters < 1000.0) {
                Distance.create(distMeters.coerceAtLeast(1.0), Distance.UNIT_METERS)
            } else {
                Distance.create((distMeters / 1000.0).coerceAtLeast(0.1), Distance.UNIT_KILOMETERS)
            }

            val maneuver = Maneuver.Builder(bridge.computeRelativeManeuverType())
                .setIcon(carIcon(carContext, R.drawable.ic_car_nav_arrow))
                .build()

            val cue = bridge.buildDirectionCue(target)
            val step = Step.Builder(cue)
                .setManeuver(maneuver)
                .setRoad(target.subtitle.ifBlank { target.title })
                .build()

            val routingInfo = RoutingInfo.Builder()
                .setCurrentStep(step, distObj)
                .build()

            val etaMin = snap.etaMinutes ?: 1
            val arrivalEpoch = System.currentTimeMillis() + etaMin * 60_000L
            val travelEstimate = TravelEstimate.Builder(
                distObj,
                DateTimeWithZone.create(arrivalEpoch, TimeZone.getDefault())
            )
                .setRemainingTimeSeconds(etaMin * 60L)
                .setRemainingTimeColor(CarColor.GREEN)
                .build()

            builder.setNavigationInfo(routingInfo)
            builder.setDestinationTravelEstimate(travelEstimate)
        }

        // Pasek akcji głównych (maks. 4 akcje)
        val actionStripBuilder = ActionStrip.Builder()
        if (target != null) {
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle("Stop naw.")
                    .setOnClickListener { bridge.stopNavigation() }
                    .build()
            )
            val targetStop = target.stopId?.let { id -> snap.allStops.firstOrNull { it.id == id } }
            if (targetStop != null && snap.live.isTrackingActive) {
                actionStripBuilder.addAction(
                    Action.Builder()
                        .setTitle("Zalicz")
                        .setOnClickListener { bridge.toggleStopVisit(targetStop) }
                        .build()
                )
            } else {
                actionStripBuilder.addAction(trackingToggleAction(snap.live.isTrackingActive, snap.live.isPaused))
            }
        } else {
            actionStripBuilder.addAction(trackingToggleAction(snap.live.isTrackingActive, snap.live.isPaused))
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle("Trasa")
                    .setIcon(carIcon(carContext, R.drawable.ic_car_flag))
                    .setOnClickListener { screenManager.push(AutoRoutesScreen(carContext, bridge)) }
                    .build()
            )
        }

        actionStripBuilder.addAction(
            Action.Builder()
                .setIcon(carIcon(carContext, R.drawable.ic_car_radar))
                .setOnClickListener { screenManager.push(AutoRadarScreen(carContext, bridge)) }
                .build()
        )
        actionStripBuilder.addAction(
            Action.Builder()
                .setTitle("Menu")
                .setIcon(carIcon(carContext, R.drawable.ic_car_menu))
                .setOnClickListener { screenManager.push(AutoDashboardMenuScreen(carContext, bridge)) }
                .build()
        )
        builder.setActionStrip(actionStripBuilder.build())

        // Pasek interakcji z mapą (wymaga Car App API >= 2)
        if (carContext.safeCarAppApiLevel() >= 2) {
            val mapStrip = ActionStrip.Builder()
                .addAction(Action.PAN)
                .addAction(
                    Action.Builder()
                        .setIcon(carIcon(carContext, R.drawable.ic_car_zoom_in))
                        .setOnClickListener { surfaceRenderer.zoomIn() }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setIcon(carIcon(carContext, R.drawable.ic_car_zoom_out))
                        .setOnClickListener { surfaceRenderer.zoomOut() }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setIcon(carIcon(carContext, R.drawable.ic_car_recenter))
                        .setOnClickListener { surfaceRenderer.recenter() }
                        .build()
                )
                .build()
            builder.setMapActionStrip(mapStrip)
            builder.setPanModeListener { isPan -> surfaceRenderer.setPanMode(isPan) }
        }

        return builder.build()
    }

    private fun trackingToggleAction(active: Boolean, paused: Boolean): Action {
        val label = when {
            !active -> "Start"
            paused -> "Wznów"
            else -> "Pauza"
        }
        return Action.Builder()
            .setTitle(label)
            .setOnClickListener { bridge.pauseOrResumeTracking() }
            .build()
    }
}
