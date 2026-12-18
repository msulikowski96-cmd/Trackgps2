package com.example.androidauto.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import com.example.R
import com.example.androidauto.AutoCarDataBridge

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
            "Uwaga: Limit ${alert.speedLimit} km/h za ${formatCarDistance(alert.distanceMeters)}"
        } else {
            "Brak zagrożeń w promieniu 1 km"
        }
        val statusSub = alert?.hazard?.description ?: "Aktywna baza punktów: ${snap.allHazards.size}"

        val listBuilder = ItemList.Builder()
            .addItem(
                Row.Builder()
                    .setTitle(statusTitle)
                    .addText(statusSub)
                    .setImage(carIcon(carContext, R.drawable.ic_car_radar))
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Zgłoś fotoradar (50 km/h)")
                    .addText("Zapisz fotoradar w Twojej bieżącej pozycji")
                    .setOnClickListener {
                        bridge.reportHazard("SPEED_CAMERA", 50, "Fotoradar zgłoszony z auta")
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Zgłoś kontrolę policji")
                    .addText("Zapisz kontrolę drogową w bieżącym punkcie")
                    .setOnClickListener {
                        bridge.reportHazard("POLICE", null, "Kontrola drogowa (Android Auto)")
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Zgłoś wypadek / przeszkodę")
                    .addText("Oznacz utrudnienie na trasie")
                    .setOnClickListener {
                        bridge.reportHazard("ACCIDENT", null, "Wypadek / przeszkoda (Android Auto)")
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Zgłoś korek")
                    .addText("Oznacz zator drogowy na trasie")
                    .setOnClickListener {
                        bridge.reportHazard("TRAFFIC_JAM", null, "Korek drogowy (Android Auto)")
                    }
                    .build()
            )

        val strip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle(if (snap.radarAudioEnabled) "Dźwięk: Wł." else "Dźwięk: Wył.")
                    .setOnClickListener { bridge.toggleRadarAudio() }
                    .build()
            )
            .build()

        return ListTemplate.Builder()
            .setSingleList(listBuilder.build())
            .setTitle("Radary i Zgłoszenia")
            .setHeaderAction(backAction())
            .setActionStrip(strip)
            .build()
    }
}
