package com.example.androidauto.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.Template
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAlert
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Route
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoCarSnapshot
import com.example.androidauto.AutoDashboardPainter
import com.example.androidauto.AutoDesign
import com.example.ui.theme.Graphite750
import com.example.ui.theme.Red600
import com.example.ui.theme.Signal600

/** Kafelek menu: ikona jak w dolnym pasku telefonu, nazwa i bieżący stan. */
private class MenuTile(
    val title: String,
    val text: String,
    val icon: ImageVector,
    val background: Color = Graphite750,
    val screen: () -> Screen
)

/**
 * Menu główne w Android Auto: duże kafelki z tymi samymi działami co aplikacja na telefonie.
 * Gdy ekran auta mieści mniej kafelków, reszta trafia pod „Więcej”.
 */
class AutoDashboardMenuScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge,
    /** true = kafelki, które nie zmieściły się w menu głównym. */
    private val overflow: Boolean = false
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge)
    }

    override fun onGetTemplate(): Template {
        val tiles = tiles(bridge.snapshot.value)
        val limit = gridLimit()
        val split = tiles.size > limit
        val shown = when {
            overflow -> tiles.drop(limit - 1).take(limit)
            split -> tiles.take(limit - 1)
            else -> tiles
        }
        val list = ItemList.Builder()
        shown.forEach { list.addItem(gridItem(it)) }
        if (split && !overflow) {
            list.addItem(gridItem(MenuTile("Więcej", "Pozostałe działy", Icons.Default.MoreHoriz) {
                AutoDashboardMenuScreen(carContext, bridge, overflow = true)
            }))
        }
        return GridTemplate.Builder()
            .setSingleList(list.build())
            .setTitle(if (overflow) "Więcej" else "Dziennik Tras")
            .setHeaderAction(backAction())
            .build()
    }

    private fun gridItem(tile: MenuTile): GridItem = GridItem.Builder()
        .setTitle(tile.title)
        .setText(tile.text)
        .setImage(AutoDesign.badge(tile.icon, background = tile.background, size = AutoDesign.TILE_PX), GridItem.IMAGE_TYPE_LARGE)
        .setOnClickListener { screenManager.push(tile.screen()) }
        .build()

    private fun gridLimit(): Int {
        if (carContext.safeCarAppApiLevel() < 2) return 6
        return try {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_GRID).coerceAtLeast(6)
        } catch (_: Exception) {
            6
        }
    }

    private fun tiles(snap: AutoCarSnapshot): List<MenuTile> {
        val live = snap.live
        val progress = AutoDashboardPainter.routeProgress(snap)
        return listOf(
            MenuTile(
                "Śledzenie",
                when {
                    live.isTrackingActive && live.isPaused -> "Pauza"
                    live.isTrackingActive -> formatCarDistance(live.totalDistanceMeters)
                    else -> "Dzień nie rozpoczęty"
                },
                Icons.Default.MyLocation,
                if (live.isTrackingActive) Signal600 else Graphite750
            ) { AutoTrackingStatsScreen(carContext, bridge) },
            MenuTile(
                "Trasy",
                progress?.let { (done, total) -> "$done z $total punktów" } ?: "Wybierz na dziś",
                Icons.Default.Route
            ) { AutoRoutesScreen(carContext, bridge) },
            MenuTile(
                "Radar",
                snap.activeCameraAlert?.let { "Uwaga: " + formatCarDistance(it.distanceMeters) } ?: "Zgłoś zdarzenie",
                Icons.Default.AddAlert,
                if (snap.activeCameraAlert != null) Red600 else Graphite750
            ) { AutoRadarScreen(carContext, bridge) },
            MenuTile(
                "Parking",
                if (snap.parkedCar != null) "Prowadź do auta" else "Zapisz miejsce",
                Icons.Default.LocalParking
            ) { AutoParkingScreen(carContext, bridge) },
            MenuTile(
                "Grupa",
                when {
                    snap.groupSosActive -> "Alarm SOS"
                    else -> snap.groupSnapshot?.info?.name ?: "Połącz na telefonie"
                },
                Icons.Default.Groups,
                if (snap.groupSosActive) Red600 else Graphite750
            ) { AutoGroupScreen(carContext, bridge) },
            MenuTile("Historia", "Zapisane dni: ${snap.allSessions.size}", Icons.Default.History) { AutoHistoryScreen(carContext, bridge) },
            MenuTile("Garaż", snap.defaultVehicle?.name ?: "Brak pojazdu", Icons.Default.DirectionsCar) { AutoGarageScreen(carContext, bridge) },
            MenuTile(
                "Kierowcy",
                if (snap.driverLoggedIn) "Ranking" else "Zaloguj na telefonie",
                Icons.Default.EmojiEvents
            ) { AutoDriversScreen(carContext, bridge) }
        )
    }
}
