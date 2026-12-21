package com.example.androidauto.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.Traffic
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoDashboardPainter
import com.example.androidauto.AutoDesign
import com.example.ui.theme.Green600
import com.example.ui.theme.HazardColors

/**
 * Ekran asystenta radarowego w Android Auto: aktywne ostrzeżenie oraz szybkie zgłaszanie
 * fotoradarów, kontroli, wypadków i korków jednym dotknięciem.
 */
class AutoRadarScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge)
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val alert = snap.activeCameraAlert

        val statusTitle = if (alert != null) {
            "Uwaga: " + alert.headline(formatCarDistance(alert.distanceMeters))
        } else {
            "Brak zagrożeń w promieniu 1 km"
        }
        val statusSub = alert?.hazard?.description ?: "Punkty w bazie: ${snap.allHazards.size}"

        val listBuilder = ItemList.Builder()
            .addItem(
                Row.Builder()
                    .setTitle(statusTitle)
                    .addText(statusSub)
                    .setImage(
                        if (alert == null) AutoDesign.badge(Icons.Default.GppGood, background = Green600)
                        else AutoDesign.badge(
                            if (alert.hazard.isSpeedCamera) Icons.Default.CameraAlt else AutoDashboardPainter.hazardIcon(alert.hazard.type),
                            background = HazardColors.forType(alert.hazard.type)
                        )
                    )
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Zgłoś fotoradar (50 km/h)")
                    .setImage(AutoDesign.badge(Icons.Default.CameraAlt, background = HazardColors.speedCamera))
                    .addText("Zapisz fotoradar w Twojej bieżącej pozycji")
                    .setOnClickListener {
                        bridge.reportHazard("SPEED_CAMERA", 50, "Fotoradar zgłoszony z auta")
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Zgłoś kontrolę policji")
                    .setImage(AutoDesign.badge(Icons.Default.LocalPolice, background = HazardColors.police))
                    .addText("Zapisz kontrolę drogową w bieżącym punkcie")
                    .setOnClickListener {
                        bridge.reportHazard("POLICE_CHECK", null, "Kontrola drogowa (Android Auto)")
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Zgłoś wypadek / przeszkodę")
                    .setImage(AutoDesign.badge(Icons.Default.CarCrash, background = HazardColors.accident))
                    .addText("Oznacz utrudnienie na trasie")
                    .setOnClickListener {
                        bridge.reportHazard("ACCIDENT", null, "Wypadek / przeszkoda (Android Auto)")
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Zgłoś korek")
                    .setImage(AutoDesign.badge(Icons.Default.Traffic, background = HazardColors.trafficJam))
                    .addText("Oznacz zator drogowy na trasie")
                    .setOnClickListener {
                        bridge.reportHazard("TRAFFIC_JAM", null, "Korek drogowy (Android Auto)")
                    }
                    .build()
            )

        val strip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle(if (snap.radarAudioEnabled) "Dźwięk wł." else "Dźwięk wył.")
                    .setIcon(AutoDesign.actionIcon(if (snap.radarAudioEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff))
                    .setOnClickListener { bridge.toggleRadarAudio() }
                    .build()
            )
            .build()

        return ListTemplate.Builder()
            .setSingleList(listBuilder.build())
            .setTitle("Radar drogowy")
            .setHeaderAction(backAction())
            .setActionStrip(strip)
            .build()
    }
}
