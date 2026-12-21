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
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocationOn
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoDesign
import com.example.ui.theme.Plum600
import com.example.androidauto.AutoNavTarget
import com.example.data.location.TripAndPlaceDetector
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ekran „Gdzie stoi auto” w Android Auto: zapis pozycji parkowania, prowadzenie powrotne i czyszczenie.
 */
class AutoParkingScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge)
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val parked = snap.parkedCar
        val timeFmt = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())

        val paneBuilder = Pane.Builder()
        if (parked == null) {
            paneBuilder.addRow(
                Row.Builder()
                    .setTitle("Brak zapisanego miejsca parkowania")
                    .setImage(AutoDesign.badge(Icons.Default.LocalParking))
                    .addText("Zapisz pozycję tutaj przed wyjściem z samochodu.")
                    .build()
            )
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle("Zapisz miejsce teraz")
                    .setBackgroundColor(CarColor.PRIMARY)
                    .setOnClickListener { bridge.saveParkedCarHere() }
                    .build()
            )
        } else {
            val dist = if (snap.live.currentLatitude != null && snap.live.currentLongitude != null) {
                formatCarDistance(
                    TripAndPlaceDetector.calculateDistance(
                        snap.live.currentLatitude,
                        snap.live.currentLongitude,
                        parked.latitude,
                        parked.longitude
                    )
                )
            } else null

            paneBuilder.addRow(
                Row.Builder()
                    .setTitle(parked.address ?: "Zapisana pozycja parkowania")
                    .setImage(AutoDesign.badge(Icons.Default.LocalParking, background = Plum600))
                    .addText(
                        "Zapisano: ${timeFmt.format(Date(parked.savedAt))}" +
                            (if (parked.automatic) " · auto-Bluetooth" else " · ręcznie") +
                            (dist?.let { " · $it" } ?: "")
                    )
                    .build()
            )
            paneBuilder.addRow(
                Row.Builder()
                    .setTitle("Współrzędne")
                    .setImage(AutoDesign.badge(Icons.Default.LocationOn))
                    .addText(String.format(Locale.US, "%.5f, %.5f", parked.latitude, parked.longitude))
                    .build()
            )
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle("Prowadź do auta")
                    .setBackgroundColor(CarColor.PRIMARY)
                    .setOnClickListener {
                        bridge.startNavigation(
                            AutoNavTarget(
                                title = "Zaparkowane auto",
                                subtitle = parked.address ?: "Miejsce parkowania",
                                latitude = parked.latitude,
                                longitude = parked.longitude
                            )
                        )
                        screenManager.popToRoot()
                    }
                    .build()
            )
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle("Zapisz na nowo")
                    .setOnClickListener { bridge.saveParkedCarHere() }
                    .build()
            )
        }

        val headerStrip = if (parked != null) {
            ActionStrip.Builder()
                .addAction(
                    Action.Builder()
                        .setTitle("Wyczyść")
                        .setOnClickListener { bridge.clearParkedCar() }
                        .build()
                )
                .build()
        } else null

        val templateBuilder = PaneTemplate.Builder(paneBuilder.build())
            .setTitle("Gdzie stoi auto")
            .setHeaderAction(backAction())
        if (headerStrip != null) {
            templateBuilder.setActionStrip(headerStrip)
        }
        return templateBuilder.build()
    }
}
