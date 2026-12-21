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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoDesign
import com.example.ui.theme.Graphite750
import com.example.ui.theme.Green600
import com.example.ui.theme.Red600
import com.example.ui.theme.Signal600
import com.example.androidauto.AutoNavTarget
import com.example.data.model.DaySessionEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import com.example.data.stats.DrivingScore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/** Garaż i dane aktywnego auta: przebieg, spalanie, przegląd i olej. */
class AutoGarageScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge)
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val vehicle = snap.defaultVehicle
        val stats = snap.fuelStats
        val pane = Pane.Builder()

        if (vehicle == null) {
            pane.addRow(
                Row.Builder()
                    .setTitle("Brak pojazdu w garażu")
                    .setImage(AutoDesign.badge(Icons.Default.DirectionsCar))
                    .addText("Dodaj pojazd w aplikacji na telefonie.")
                    .build()
            )
        } else {
            pane.addRow(
                Row.Builder()
                    .setTitle("${vehicle.name} · ${vehicle.licensePlate}")
                    .setImage(AutoDesign.badge(Icons.Default.DirectionsCar))
                    .addText("Przebieg: ${vehicle.odometerKm.roundToInt()} km · Paliwo: ${vehicle.fuelType}")
                    .build()
            )
            val fuelText = if (stats?.averageLitersPer100Km != null) {
                String.format(
                    Locale.getDefault(),
                    "Średnie: %.1f l/100 km · Koszt: %.2f zł/km",
                    stats.averageLitersPer100Km,
                    stats.costPerKm ?: 0.0
                )
            } else {
                "Dodaj min. 2 pełne tankowania na telefonie"
            }
            pane.addRow(
                Row.Builder()
                    .setTitle("Spalanie i koszty")
                    .setImage(AutoDesign.badge(Icons.Default.LocalGasStation))
                    .addText(fuelText)
                    .build()
            )

            val dayMs = 24 * 60 * 60 * 1000L
            val now = System.currentTimeMillis()
            val inspDays = vehicle.inspectionExpiryMillis?.let { ((it - now) / dayMs).toInt() }
            val oilKm = vehicle.nextOilChangeKm?.let { (it - vehicle.odometerKm).roundToInt() }
            val reminders = buildString {
                append(inspDays?.let { "Przegląd za $it dni" } ?: "Przegląd: brak daty")
                append(" · ")
                append(oilKm?.let { "Olej za $it km" } ?: "Olej: brak limitu")
            }
            pane.addRow(
                Row.Builder()
                    .setTitle("Serwis i przeglądy")
                    .setImage(AutoDesign.badge(Icons.Default.Build))
                    .addText(reminders)
                    .build()
            )

            if (snap.allVehicles.size > 1) {
                pane.addAction(
                    Action.Builder()
                        .setTitle("Przełącz auto")
                        .setBackgroundColor(CarColor.PRIMARY)
                        .setOnClickListener {
                            val idx = snap.allVehicles.indexOfFirst { it.id == vehicle.id }
                            val next = snap.allVehicles[(idx + 1) % snap.allVehicles.size]
                            bridge.switchDefaultVehicle(next.id)
                        }
                        .build()
                )
            }
        }

        return PaneTemplate.Builder(pane.build())
            .setTitle("Garaż")
            .setHeaderAction(backAction())
            .build()
    }
}

/** Grupa na żywo i alarm SOS z poziomu ekranu samochodu. */
class AutoGroupScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge) { bridge.refreshGroupNow() }
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val group = snap.groupSnapshot
        val limit = safeListLimit()
        val list = ItemList.Builder()

        if (group == null) {
            list.addItem(
                Row.Builder()
                    .setTitle("Nie należysz do żadnej grupy")
                    .setImage(AutoDesign.badge(Icons.Default.Groups))
                    .addText("Utwórz grupę lub wpisz 6-znakowy kod w aplikacji na telefonie.")
                    .build()
            )
            return ListTemplate.Builder()
                .setSingleList(list.build())
                .setTitle("Grupa i SOS")
                .setHeaderAction(backAction())
                .build()
        }

        list.addItem(
            Row.Builder()
                .setTitle(if (snap.groupSharingEnabled) "Udostępniasz pozycję" else "Pozycja ukryta")
                .setImage(
                    AutoDesign.badge(
                        if (snap.groupSharingEnabled) Icons.Default.LocationOn else Icons.Default.LocationOff,
                        background = if (snap.groupSharingEnabled) Green600 else Graphite750
                    )
                )
                .addText("Kod grupy ${group.info.joinCode} · dotknij, aby przełączyć")
                .setOnClickListener { bridge.toggleGroupSharing() }
                .build()
        )

        group.members.take((limit - 1).coerceAtLeast(1)).forEach { m ->
            val desc = buildString {
                if (m.sos) append("ALARM SOS! · ")
                m.atPlace?.let { append("W miejscu: $it · ") }
                m.speedKmh?.let { append("${it.roundToInt()} km/h · ") }
                append(if (m.hasLocation) "dotknij, aby prowadzić" else "brak pozycji")
            }
            val rowBuilder = Row.Builder()
                .setTitle(if (m.isMe) "${m.name} (Ty)" else m.name)
                .setImage(AutoDesign.badge(Icons.Default.Person, background = if (m.sos) Red600 else Graphite750))
                .addText(desc)
            if (m.hasLocation && !m.isMe) {
                rowBuilder.setOnClickListener {
                    bridge.startNavigation(
                        AutoNavTarget(
                            title = m.name,
                            subtitle = m.atPlace ?: "Członek grupy",
                            latitude = m.latitude!!,
                            longitude = m.longitude!!
                        )
                    )
                    screenManager.popToRoot()
                }
            }
            list.addItem(rowBuilder.build())
        }

        val strip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle(if (snap.groupSosActive) "Odwołaj SOS" else "SOS")
                    .setOnClickListener { bridge.toggleGroupSos() }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(AutoDesign.actionIcon(Icons.Default.Refresh))
                    .setOnClickListener { bridge.refreshGroupNow() }
                    .build()
            )
            .build()

        return ListTemplate.Builder()
            .setSingleList(list.build())
            .setTitle(group.info.name)
            .setHeaderAction(backAction())
            .setActionStrip(strip)
            .build()
    }
}

/** Lista zapisanych dni podróży w Android Auto. */
class AutoHistoryScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge)
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val limit = safeListLimit()
        val list = ItemList.Builder()

        if (snap.allSessions.isEmpty()) {
            list.addItem(
                Row.Builder()
                    .setTitle("Brak zapisanych dni")
                    .setImage(AutoDesign.badge(Icons.Default.History))
                    .addText("Rozpocznij pierwszy dzień, aby zapisać historię tras.")
                    .build()
            )
        } else {
            snap.allSessions.take(limit).forEach { session ->
                val distKm = session.totalDistanceMeters / 1000.0
                val status = if (session.isActive) "W trakcie · " else ""
                list.addItem(
                    Row.Builder()
                        .setTitle(session.formattedDate)
                        .setImage(AutoDesign.badge(Icons.Default.CalendarMonth))
                        .addText(
                            String.format(
                                Locale.getDefault(),
                                "%s%.1f km · Przejazdy: %d · Miejsca: %d",
                                status,
                                distKm,
                                session.tripCount,
                                session.placeCount
                            )
                        )
                        .setBrowsable(true)
                        .setOnClickListener {
                            screenManager.push(AutoDayDetailScreen(carContext, bridge, session))
                        }
                        .build()
                )
            }
        }

        return ListTemplate.Builder()
            .setSingleList(list.build())
            .setTitle("Historia dni")
            .setHeaderAction(backAction())
            .build()
    }
}

/** Szczegóły wybranego dnia z historii w Android Auto. */
class AutoDayDetailScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge,
    private val session: DaySessionEntity
) : Screen(carContext) {

    private var trips: List<TripEntity> = emptyList()
    private var places: List<PlaceEntity> = emptyList()
    private var score: DrivingScore? = null
    private var loaded: Boolean = false
    private val screenScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        screenScope.launch {
            val (t, p, s) = bridge.loadSessionDetails(session.id)
            trips = t
            places = p
            score = s
            loaded = true
            invalidate()
        }
        lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onDestroy(owner: androidx.lifecycle.LifecycleOwner) {
                screenScope.cancel()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val pane = Pane.Builder()
        if (!loaded) {
            pane.setLoading(true)
        } else {
            val distKm = session.totalDistanceMeters / 1000.0
            val odoText = session.odometerDistanceKm?.let { " · Licznik: ${it.roundToInt()} km" } ?: ""
            pane.addRow(
                Row.Builder()
                    .setTitle(session.formattedDate)
                        .setImage(AutoDesign.badge(Icons.Default.CalendarMonth))
                    .addText(String.format(Locale.getDefault(), "Dystans GPS: %.2f km%s", distKm, odoText))
                    .build()
            )
            pane.addRow(
                Row.Builder()
                    .setTitle("Aktywność")
                    .setImage(AutoDesign.badge(Icons.Default.Route))
                    .addText("Przejazdy: ${trips.size} · Odwiedzone miejsca: ${places.size}")
                    .build()
            )
            pane.addRow(
                Row.Builder()
                    .setTitle("Styl jazdy")
                    .setImage(AutoDesign.badge(Icons.Default.Speed))
                    .addText(
                        score?.let { "${it.score}/100 (${it.label}) · Maks. ${it.maxSpeedKmh.roundToInt()} km/h" }
                            ?: "Brak oceny (za krótka trasa)"
                    )
                    .build()
            )
            val firstPlace = places.firstOrNull()
            if (firstPlace != null) {
                pane.addAction(
                    Action.Builder()
                        .setTitle("Prowadź do: ${firstPlace.placeName.take(16)}")
                        .setBackgroundColor(CarColor.PRIMARY)
                        .setOnClickListener {
                            bridge.startNavigation(
                                AutoNavTarget(
                                    title = firstPlace.placeName,
                                    subtitle = firstPlace.addressDetails ?: session.formattedDate,
                                    latitude = firstPlace.latitude,
                                    longitude = firstPlace.longitude
                                )
                            )
                            screenManager.popToRoot()
                        }
                        .build()
                )
            }
        }

        return PaneTemplate.Builder(pane.build())
            .setTitle("Szczegóły dnia")
            .setHeaderAction(backAction())
            .build()
    }
}

/** Ranking kierowców z modułu „Oceń Kierowcę” na ekranie Android Auto. */
class AutoDriversScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : Screen(carContext) {

    init {
        bindBridgeLifecycle(bridge) { bridge.refreshDriversNow() }
    }

    override fun onGetTemplate(): Template {
        val snap = bridge.snapshot.value
        val limit = safeListLimit()
        val list = ItemList.Builder()

        if (!snap.driverLoggedIn) {
            list.addItem(
                Row.Builder()
                    .setTitle("Wymagane logowanie na telefonie")
                    .setImage(AutoDesign.badge(Icons.Default.EmojiEvents))
                    .addText("Zaloguj się w zakładce Kierowcy w aplikacji na telefonie.")
                    .build()
            )
        } else if (snap.driverRanking.isEmpty()) {
            list.addItem(
                Row.Builder()
                    .setTitle("Brak wpisów w rankingu")
                    .setImage(AutoDesign.badge(Icons.Default.EmojiEvents))
                    .addText("Kliknij Odśwież, aby pobrać listę kierowców.")
                    .build()
            )
        } else {
            snap.driverRanking.take(limit).forEachIndexed { idx, entry ->
                list.addItem(
                    Row.Builder()
                        .setTitle(entry.plate)
                        .setImage(AutoDesign.stopBadge(carContext, if (idx < 3) Signal600 else Graphite750, number = idx + 1))
                        .addText(
                            String.format(
                                Locale.getDefault(),
                                "Średnia: %.1f ★ (%d ocen)",
                                entry.avg,
                                entry.votes
                            )
                        )
                        .build()
                )
            }
        }

        val strip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("Odśwież")
                    .setOnClickListener { bridge.refreshDriversNow() }
                    .build()
            )
            .build()

        return ListTemplate.Builder()
            .setSingleList(list.build())
            .setTitle("Ranking kierowców")
            .setHeaderAction(backAction())
            .setActionStrip(strip)
            .build()
    }
}
