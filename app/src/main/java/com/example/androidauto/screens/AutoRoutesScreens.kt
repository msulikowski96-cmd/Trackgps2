package com.example.androidauto.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SectionedItemList
import androidx.car.app.model.Template
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.SwapVert
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoDesign
import com.example.data.location.TripAndPlaceDetector
import com.example.data.model.RouteStopEntity
import com.example.data.model.StopVisitEntity
import com.example.ui.theme.Green600
import com.example.ui.theme.MapColors
import com.example.ui.theme.Red600
import com.example.ui.theme.Signal600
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
                    .setImage(AutoDesign.badge(Icons.Default.Route))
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
                        .addText("Punkty: $count")
                        .setImage(AutoDesign.badge(Icons.Default.Route, background = Signal600))
                        .setOnClickListener { startRoute(bridge, group.id) }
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
                .setTitle("Prowadź do najbliższego")
                .addText("Postęp: $visitedCount/${groupStops.size}" + (if (missedCount > 0) " · nie było: $missedCount" else "") + " · promień ${snap.plan.radiusMeters} m")
                .setImage(AutoDesign.badge(Icons.Default.Navigation, background = Signal600))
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
                    .setTitle("Ułóż kolejność trasy")
                    .setImage(AutoDesign.badge(Icons.Default.SwapVert))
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
        val numbers = groupStops.withIndex().associate { (i, s) -> s.id to i + 1 }
        val pending = ItemList.Builder()
        val handled = ItemList.Builder()
        var pendingCount = 0
        var handledCount = 0
        orderedStops.take(maxStopRows).forEachIndexed { index, stop ->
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

            val row = Row.Builder()
                .setTitle(stop.name)
                .addText(subtitle)
                .setBrowsable(true)
                .setOnClickListener { screenManager.push(AutoStopDetailScreen(carContext, bridge, stop.id)) }
            if (index < MAX_STOP_BADGES) row.setImage(stopBadge(carContext, visit, numbers.getValue(stop.id), snap.navTarget?.stopId == stop.id))
            if (visit == null) {
                pending.addItem(row.build())
                pendingCount++
            } else {
                handled.addItem(row.build())
                handledCount++
            }
        }

        val strip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("Zmień trasę")
                    .setIcon(AutoDesign.actionIcon(Icons.Default.Route))
                    .setOnClickListener { screenManager.push(AutoRoutePickerScreen(carContext, bridge)) }
                    .build()
            )
            .build()

        val template = ListTemplate.Builder()
            .addSectionedList(SectionedItemList.create(listBuilder.build(), "Trasa na dziś"))
        if (pendingCount > 0) template.addSectionedList(SectionedItemList.create(pending.build(), "Do odwiedzenia"))
        if (handledCount > 0) template.addSectionedList(SectionedItemList.create(handled.build(), "Załatwione"))
        return template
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
                .setTitle("Bez trasy")
                .setImage(if (snap.plan.activeGroupId == null) AutoDesign.badge(Icons.Default.Check, background = Green600) else AutoDesign.badge(Icons.Default.Close))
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
                    .setTitle(group.name)
                    .setImage(if (selected) AutoDesign.badge(Icons.Default.Check, background = Green600) else AutoDesign.badge(Icons.Default.Route))
                    .addText("Punkty: $count")
                    .setOnClickListener {
                        startRoute(bridge, group.id)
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

/** Wybór trasy od razu włącza prowadzenie i wraca na mapę, tak jak w aplikacji na telefonie. */
private fun Screen.startRoute(bridge: AutoCarDataBridge, groupId: Long) {
    bridge.selectRouteForToday(groupId)
    bridge.navigateToNextActiveRouteStop(groupId)
    screenManager.popToRoot()
}

/** Ile wierszy dostaje kółko z numerem (każde to osobny obrazek przesyłany do ekranu auta). */
private const val MAX_STOP_BADGES = 16

/** Kółko punktu: numer w kolejności, ✓ zaliczony, ✕ nie było; bieżący cel na pomarańczowo. */
private fun stopBadge(context: CarContext, visit: StopVisitEntity?, number: Int, isTarget: Boolean): CarIcon = when {
    visit?.missed == true -> AutoDesign.stopBadge(context, Red600, icon = Icons.Default.Close)
    visit != null -> AutoDesign.stopBadge(context, MapColors.routeStopVisited, icon = Icons.Default.Check)
    else -> AutoDesign.stopBadge(context, if (isTarget) MapColors.activeTarget else MapColors.place, number = number)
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
        val stopNumber = snap.allStops.filter { it.groupId == stop.groupId }.indexOfFirst { it.id == stop.id } + 1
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
                    .setImage(stopBadge(carContext, visit, stopNumber, snap.navTarget?.stopId == stop.id))
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle(distText)
                    .addText(statusText)
                    .setImage(AutoDesign.badge(Icons.Default.Navigation))
                    .build()
            )

        if (!stop.note.isNullOrBlank()) {
            paneBuilder.addRow(
                Row.Builder()
                    .setTitle("Uwagi")
                    .setImage(AutoDesign.badge(Icons.AutoMirrored.Filled.Notes))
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
                .setTitle(if (visit != null && !visit.missed) "Cofnij" else "Odwiedzono")
                .setOnClickListener { bridge.toggleStopVisit(stop) }
                .build()
        )

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("Punkt trasy")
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
