package com.example.androidauto.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Speed
import com.example.BuildConfig
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoDesign
import com.example.ui.theme.Graphite750
import com.example.ui.theme.Signal600
import kotlin.math.roundToInt

/**
 * Ekran sterowania śledzeniem dnia, punktami postoju, symulacją oraz statystykami stylu jazdy.
 */
class AutoTrackingStatsScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge)
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val live = snap.live

        val statusLabel = when {
            live.isTrackingActive && live.isPaused -> "Pauza"
            live.isTrackingActive -> "W trasie"
            else -> "Dzień nie rozpoczęty"
        }

        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle(statusLabel)
                    .setImage(AutoDesign.badge(Icons.Default.MyLocation, background = if (live.isTrackingActive) Signal600 else Graphite750))
                    .addText(
                        "${formatCarDistance(live.totalDistanceMeters)} · ${formatCarDuration(live.trackingDurationMillis)}"
                    )
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("Zapisane miejsca: ${live.visitedPlacesCount}")
                    .setImage(AutoDesign.badge(Icons.Default.Place))
                    .addText(
                        "Prędkość ${live.currentSpeedKmh.roundToInt()} km/h"
                    )
                    .build()
            )

        val score = snap.todayScore
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("Ocena stylu jazdy")
                    .setImage(AutoDesign.badge(Icons.Default.Speed))
                .addText(
                    if (score != null) {
                        "${score.score}/100 (${score.label}) · Maks. ${score.maxSpeedKmh.roundToInt()} km/h"
                    } else {
                        "Pojawi się po przejechaniu 1 km"
                    }
                )
                .build()
        )

        if (!live.isTrackingActive) {
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle("Rozpocznij dzień")
                    .setBackgroundColor(CarColor.PRIMARY)
                    .setOnClickListener { bridge.startTracking() }
                    .build()
            )
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle("Dodaj punkt")
                    .setOnClickListener { bridge.markQuickCheckpoint() }
                    .build()
            )
        } else {
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle(if (live.isPaused) "Wznów" else "Pauza")
                    .setBackgroundColor(CarColor.PRIMARY)
                    .setOnClickListener { bridge.pauseOrResumeTracking() }
                    .build()
            )
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle("Zakończ dzień")
                    .setOnClickListener { bridge.stopTracking() }
                    .build()
            )
        }

        val headerStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(AutoDesign.actionIcon(Icons.Default.AddLocationAlt))
                    .setOnClickListener { bridge.markQuickCheckpoint() }
                    .build()
            )
        if (BuildConfig.DEBUG) {
            headerStrip.addAction(
                Action.Builder()
                    .setTitle(if (live.isAutoSimulating) "Sym. OFF" else "Sym. ON")
                    .setOnClickListener { bridge.toggleAutoSimulation() }
                    .build()
            )
        }

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("Śledzenie dnia")
            .setHeaderAction(backAction())
            .setActionStrip(headerStrip.build())
            .build()
    }
}
