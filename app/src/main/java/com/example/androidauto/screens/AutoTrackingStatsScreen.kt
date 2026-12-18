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
import com.example.androidauto.AutoCarDataBridge
import java.util.Locale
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
            live.isTrackingActive && live.isPaused -> "Wstrzymany (Pauza)"
            live.isTrackingActive -> "Śledzenie aktywne"
            else -> "Dzień niezaczęty"
        }

        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle(statusLabel)
                    .addText(
                        String.format(
                            Locale.getDefault(),
                            "Dystans: %.2f km · Czas: %s · Punkty GPS: %d",
                            live.totalDistanceMeters / 1000.0,
                            formatCarDuration(live.trackingDurationMillis),
                            live.pointsCount
                        )
                    )
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("Prędkość i Postoje")
                    .addText(
                        "Prędkość: ${live.currentSpeedKmh.roundToInt()} km/h · Zapisane miejsca: ${live.visitedPlacesCount}"
                    )
                    .build()
            )

        val score = snap.todayScore
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("Ocena stylu jazdy")
                .addText(
                    if (score != null) {
                        "${score.score}/100 (${score.label}) · Maks. ${score.maxSpeedKmh.roundToInt()} km/h"
                    } else {
                        "Zbieranie danych (wymagane min. 1 km jazdy)"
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
                    .setIcon(carIcon(carContext, com.example.R.drawable.ic_car_flag))
                    .setOnClickListener { bridge.markQuickCheckpoint() }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle(if (live.isAutoSimulating) "Sym. OFF" else "Sym. ON")
                    .setOnClickListener { bridge.toggleAutoSimulation() }
                    .build()
            )
            .build()

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("Śledzenie dnia")
            .setHeaderAction(backAction())
            .setActionStrip(headerStrip)
            .build()
    }
}
