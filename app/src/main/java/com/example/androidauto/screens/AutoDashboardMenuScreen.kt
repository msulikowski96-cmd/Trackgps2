package com.example.androidauto.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import com.example.R
import com.example.androidauto.AutoCarDataBridge
import java.util.Locale

/**
 * Główne menu funkcji aplikacji w Android Auto – dostęp do wszystkich modułów z wersji telefonowej.
 */
class AutoDashboardMenuScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge)
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val activeGroup = snap.groups.firstOrNull { it.id == snap.plan.activeGroupId }
        val groupStops = snap.allStops.filter { it.groupId == snap.plan.activeGroupId }
        val visitedCount = snap.todayVisits.count { v -> !v.missed && groupStops.any { it.id == v.stopId } }

        val trackingStatus = when {
            snap.live.isTrackingActive && !snap.live.isPaused ->
                String.format(Locale.getDefault(), "Aktywny · %.1f km", snap.live.totalDistanceMeters / 1000.0)
            snap.live.isTrackingActive && snap.live.isPaused -> "Pauza · ${formatCarDistance(snap.live.totalDistanceMeters)}"
            else -> "Dzień niezaczęty"
        }

        val routeSubtitle = if (activeGroup != null) {
            "${activeGroup.name}: $visitedCount/${groupStops.size} pkt"
        } else {
            "Wybierz trasę lub przeglądaj punkty (${snap.groups.size})"
        }

        val radarSubtitle = snap.activeCameraAlert?.let {
            "Uwaga: ${it.speedLimit} km/h za ${formatCarDistance(it.distanceMeters)}"
        } ?: "Baza radarów (${snap.allHazards.size}) · Zgłoś zdarzenie"

        val parkingSubtitle = snap.parkedCar?.let {
            it.address ?: "Zapisano pozycję parkowania"
        } ?: "Zapisz miejsce lub prowadź do auta"

        val extrasSubtitle = buildString {
            append(snap.defaultVehicle?.name ?: "Garaż")
            snap.groupSnapshot?.info?.let { append(" · Grupa: ${it.name}") }
            append(" · Historia (${snap.allSessions.size})")
        }

        val listBuilder = ItemList.Builder()
            .addItem(
                Row.Builder()
                    .setTitle("Śledzenie dnia i Statystyki")
                    .addText(trackingStatus)
                    .setImage(carIcon(carContext, R.drawable.ic_car_nav_arrow))
                    .setBrowsable(true)
                    .setOnClickListener { screenManager.push(AutoTrackingStatsScreen(carContext, bridge)) }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Trasy i Punkty na dziś")
                    .addText(routeSubtitle)
                    .setImage(carIcon(carContext, R.drawable.ic_car_flag))
                    .setBrowsable(true)
                    .setOnClickListener { screenManager.push(AutoRoutesScreen(carContext, bridge)) }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Fotoradary i Zgłoszenia")
                    .addText(radarSubtitle)
                    .setImage(carIcon(carContext, R.drawable.ic_car_radar))
                    .setBrowsable(true)
                    .setOnClickListener { screenManager.push(AutoRadarScreen(carContext, bridge)) }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Gdzie stoi auto (Parkowanie)")
                    .addText(parkingSubtitle)
                    .setImage(carIcon(carContext, R.drawable.ic_car_parking))
                    .setBrowsable(true)
                    .setOnClickListener { screenManager.push(AutoParkingScreen(carContext, bridge)) }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Garaż, Grupa (SOS), Historia i Kierowcy")
                    .addText(extrasSubtitle)
                    .setImage(carIcon(carContext, R.drawable.ic_car_menu))
                    .setBrowsable(true)
                    .setOnClickListener { screenManager.push(AutoExtrasMenuScreen(carContext, bridge)) }
                    .build()
            )

        return ListTemplate.Builder()
            .setSingleList(listBuilder.build())
            .setTitle("Dziennik Tras")
            .setHeaderAction(backAction())
            .build()
    }
}
