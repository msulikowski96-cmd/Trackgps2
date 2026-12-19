package com.example.androidauto.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import com.example.R
import com.example.androidauto.AutoCarDataBridge
import com.example.data.location.TripAndPlaceDetector
import com.example.data.model.RouteStopEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ekran trasy na dziś w Android Auto: podgląd punktów, prowadzenie do najbliższego,
 * zmiana aktywnej trasy oraz układanie kolejności.
 */
class AutoRoutesScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge)
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val activeGroup = snap.groups.firstOrNull { it.id == snap.plan.activeGroupId }
        val limit = safeListLimit()
        val listBuilder = ItemList.Builder()

        if (activeGroup == null) {
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Brak wybranej trasy na dziś")
                    .addText("Dotknij, aby wybrać trasę z bazy (${snap.groups.size})")
                    .setBrowsable(true)
                    .setOnClickListener { screenManager.push(AutoRoutePickerScreen(carContext, bridge)) }
                    .build()
            )
            snap.groups.take((limit - 1).coerceAtLeast(1)).forEach { group ->
                val count = snap.allStops.count { it.groupId == group.id }
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle(group.name)
                        .addText("Liczba punktów: $count")
                        .setOnClickListener { bridge.selectRouteForToday(group.id) }
                        .build()
                )
            }
            return ListTemplate.Builder()
                .setSingleList(listBuilder.build())
                .setTitle("Trasy")
                .setHeaderAction(backAction())
                .build()
        }

        val groupStops = snap.allStops.filter { it.groupId == activeGroup.id }
        val visitMap = snap.todayVisits.associateBy { it.stopId }
        val visitedCount = groupStops.count { visitMap[it.id]?.missed == false }
        val missedCount = groupStops.count { visitMap[it.id]?.missed == true }
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

        // Pierwszy wiersz: szybki start prowadzenia do najbliższego nieodwiedzonego punktu
        listBuilder.addItem(
            Row.Builder()
                .setTitle("Prowadź do najbliższego punktu")
                .addText("Postęp: $visitedCount/${groupStops.size}" + (if (missedCount > 0) " · nie było: $missedCount" else "") + " · promień ${snap.plan.radiusMeters} m")
                .setImage(carIcon(carContext, R.drawable.ic_car_nav_arrow))
                .setOnClickListener {
                    if (bridge.navigateToNextActiveRouteStop()) {
                        screenManager.popToRoot()
                    } else {
                        bridge.showCarToast("Brak nieodwiedzonych punktów ze współrzędnymi")
                    }
                }
                .build()
        )

        val includeOptimizeRow = groupStops.size >= 2
        val maxStopRows = (limit - if (includeOptimizeRow) 2 else 1).coerceAtLeast(1)

        if (includeOptimizeRow) {
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Optymalizuj kolejność trasy")
                    .addText(
                        when {
                            snap.plan.start != null || snap.plan.end != null -> "Z uwzględnieniem ustawionego startu i końca trasy"
                            else -> "Ułóż punkty od najbliższego względem Twojej pozycji"
                        }
                    )
                    .setOnClickListener { bridge.optimizeActiveRouteOrder() }
                    .build()
            )
        }

        // Najpierw punkty nieodwiedzone, potem odwiedzone – do limitu listy hosta
        val orderedStops = groupStops.sortedWith(compareBy({ visitMap[it.id] != null }, { visitMap[it.id]?.missed == true }))
        orderedStops.take(maxStopRows).forEach { stop ->
            val visit = visitMap[stop.id]
            val distText = if (stop.hasPosition && snap.live.currentLatitude != null && snap.live.currentLongitude != null) {
                formatCarDistance(
                    TripAndPlaceDetector.calculateDistance(
                        snap.live.currentLatitude,
                        snap.live.currentLongitude,
                        stop.latitude!!,
                        stop.longitude!!
                    )
                )
            } else null

            val subtitle = when {
                visit?.missed == true -> "Dziś go nie było" + (distText?.let { " · $it" } ?: "")
                visit != null -> "Zaliczono o ${timeFmt.format(Date(visit.timestamp))}" + (distText?.let { " · $it" } ?: "")
                distText != null -> "$distText · ${stop.address}"
                else -> stop.address
            }

            listBuilder.addItem(
                Row.Builder()
                    .setTitle(
                        when {
                            visit?.missed == true -> "✕ ${stop.name}"
                            visit != null -> "✓ ${stop.name}"
                            else -> stop.name
                        }
                    )
                    .addText(subtitle)
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(AutoStopDetailScreen(carContext, bridge, stop.id))
                    }
                    .build()
            )
        }

        val strip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("Zmień trasę")
                    .setOnClickListener { screenManager.push(AutoRoutePickerScreen(carContext, bridge)) }
                    .build()
            )
            .build()

        return ListTemplate.Builder()
            .setSingleList(listBuilder.build())
            .setTitle(activeGroup.name)
            .setHeaderAction(backAction())
            .setActionStrip(strip)
            .build()
    }
}

/** Wybór aktywnej trasy na dziś bezpośrednio z ekranu Android Auto. */
class AutoRoutePickerScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge)
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val limit = safeListLimit()
        val listBuilder = ItemList.Builder()

        listBuilder.addItem(
            Row.Builder()
                .setTitle(if (snap.plan.activeGroupId == null) "✓ Bez trasy" else "Bez trasy")
                .addText("Odznacz aktywną trasę na dziś")
                .setOnClickListener {
                    bridge.selectRouteForToday(null)
                    screenManager.pop()
                }
                .build()
        )

        snap.groups.take((limit - 1).coerceAtLeast(1)).forEach { group ->
            val selected = snap.plan.activeGroupId == group.id
            val count = snap.allStops.count { it.groupId == group.id }
            listBuilder.addItem(
                Row.Builder()
                    .setTitle(if (selected) "✓ ${group.name}" else group.name)
                    .addText("Punkty: $count")
                    .setOnClickListener {
                        bridge.selectRouteForToday(group.id)
                        screenManager.pop()
                    }
                    .build()
            )
        }

        return ListTemplate.Builder()
            .setSingleList(listBuilder.build())
            .setTitle("Wybierz trasę na dziś")
            .setHeaderAction(backAction())
            .build()
    }
}

/** Szczegóły punktu trasy: nawigacja do punktu oraz ręczne zaliczenie lub cofnięcie. */
class AutoStopDetailScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge,
    private val stopId: Long
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge)
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val stop: RouteStopEntity? = snap.allStops.firstOrNull { it.id == stopId }
        if (stop == null) {
            return PaneTemplate.Builder(
                Pane.Builder()
                    .addRow(Row.Builder().setTitle("Punkt został usunięty").build())
                    .build()
            )
                .setTitle("Punkt trasy")
                .setHeaderAction(backAction())
                .build()
        }

        val visit = snap.todayVisits.firstOrNull { it.stopId == stop.id }
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val distText = if (stop.hasPosition && snap.live.currentLatitude != null && snap.live.currentLongitude != null) {
            formatCarDistance(
                TripAndPlaceDetector.calculateDistance(
                    snap.live.currentLatitude,
                    snap.live.currentLongitude,
                    stop.latitude!!,
                    stop.longitude!!
                )
            )
        } else {
            "Brak współrzędnych"
        }

        val statusText = when {
            visit?.missed == true -> "Dziś go nie było"
            visit != null -> "Zaliczono o ${timeFmt.format(Date(visit.timestamp))}" +
                if (visit.automatic) " (automatycznie)" else " (ręcznie)"
            !snap.live.isTrackingActive -> "Rozpocznij dzień, aby zaliczyć punkt"
            else -> "Punkt oczekuje na odwiedzenie"
        }

        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle(stop.name)
                    .addText(stop.address)
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("Status i odległość")
                    .addText("$statusText · $distText")
                    .build()
            )

        if (!stop.note.isNullOrBlank()) {
            paneBuilder.addRow(
                Row.Builder()
                    .setTitle("Uwagi")
                    .addText(stop.note)
                    .build()
            )
        }

        paneBuilder.addAction(
            Action.Builder()
                .setTitle("Prowadź tutaj")
                .setBackgroundColor(CarColor.PRIMARY)
                .setOnClickListener {
                    bridge.navigateToStop(stop)
                    if (stop.hasPosition) screenManager.popToRoot()
                }
                .build()
        )
        paneBuilder.addAction(
            Action.Builder()
                .setTitle(if (visit != null && !visit.missed) "Cofnij zalicz." else "Zalicz teraz")
                .setOnClickListener { bridge.toggleStopVisit(stop) }
                .build()
        )

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("Szczegóły punktu")
            .setHeaderAction(backAction())
            .setActionStrip(
                ActionStrip.Builder()
                    .addAction(
                        Action.Builder()
                            .setTitle(if (visit?.missed == true) "Cofnij „nie było”" else "Nie było go dziś")
                            .setOnClickListener { bridge.toggleStopMissed(stop) }
                            .build()
                    )
                    .build()
            )
            .build()
    }
}
