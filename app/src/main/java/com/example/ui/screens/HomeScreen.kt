package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PinDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.DaySessionEntity
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import com.example.ui.components.CheckpointDialog
import com.example.ui.components.DayMovementSummaryCard
import com.example.ui.components.OdometerDialog
import com.example.ui.components.PointByPointNavigationCard
import androidx.compose.ui.layout.layout
import androidx.compose.material.icons.filled.AddAlert
import com.example.ui.components.MapControlButton
import com.example.ui.components.MapSheetControl
import com.example.ui.components.MapSheetLayout
import com.example.ui.components.MapTopPanel
import com.example.ui.components.RouteBar
import com.example.ui.components.SheetChevron
import com.example.ui.components.SheetStat
import com.example.ui.components.SpeedBubble
import com.example.ui.components.StatusBarIcons
import com.example.ui.components.routeBarStops
import com.example.ui.components.TrackingMap
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import com.example.ui.components.AppCard
import com.example.ui.components.CardHeader
import com.example.ui.components.HeroDivider
import com.example.ui.components.HeroStat
import com.example.ui.components.Overline
import com.example.ui.components.PulsingDot
import com.example.ui.components.OdometerSummaryCard
import com.example.ui.components.IconBadge
import com.example.ui.components.Pill
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatTile
import com.example.ui.components.ValueWithUnit
import com.example.ui.theme.TabularNumbers
import com.example.ui.theme.appColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    liveState: LiveTrackingState,
    recentPoints: List<LocationPointEntity>,
    todayPlaces: List<PlaceEntity> = emptyList(),
    todayTrips: List<TripEntity> = emptyList(),
    activeSession: DaySessionEntity? = null,
    isFloatingBarActive: Boolean = false,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    onPauseClick: () -> Unit = {},
    onResumeClick: () -> Unit = {},
    onToggleFloatingBar: () -> Unit = {},
    /** Pełnoekranowy licznik do uchwytu w aucie. */
    onOpenDriveMode: () -> Unit = {},
    onSimulateClick: () -> Unit,
    onToggleAutoSimulate: () -> Unit = {},
    onAddWaypoint: (name: String, category: String, note: String) -> Unit = { _, _, _ -> },
    onMarkCheckpoint: (name: String, category: String, note: String, shouldPause: Boolean) -> Unit = { _, _, _, _ -> },
    onUpdateOdometers: (startKm: Double?, endKm: Double?) -> Unit = { _, _ -> },
    onUpdatePlaceName: ((placeId: Long, newName: String) -> Unit)? = null,
    navigationState: com.example.ui.viewmodel.NavigationGuidanceState = com.example.ui.viewmodel.NavigationGuidanceState(),
    onNextStop: () -> Unit = {},
    onPrevStop: () -> Unit = {},
    onSelectStop: (Int) -> Unit = {},
    onStopRouteGuidance: () -> Unit = {},
    onReoptimizeRoute: () -> Unit = {},
    onOpenExternalMap: (Double, Double, String) -> Unit = { _, _, _ -> },
    /** Trasa z bazy adresów wybrana na dziś (punkty zapisują się same po podjechaniu). */
    /** Punkty trasy wybranej w zakładce Trasy – na mapie, gdy nie ma prowadzenia po wklejonych adresach. */
    routePlaces: List<PlaceEntity> = emptyList(),
    routeToday: com.example.ui.viewmodel.RouteTodayState? = null,
    routeChoices: List<com.example.ui.viewmodel.RouteChoice> = emptyList(),
    activeRouteId: Long? = null,
    onSelectRoute: (Long?) -> Unit = {},
    onOpenRoutes: () -> Unit = {},
    /** Narzędzia testowe (symulator) – tylko w wersji debug. */
    showDebugTools: Boolean = com.example.BuildConfig.DEBUG,
    activeCameraAlert: com.example.data.safety.ActiveCameraAlert? = null,
    allHazards: List<com.example.data.model.RoadHazardEntity> = emptyList(),
    /** Zdarzenia na drodze w okolicy i najbliższe na naszej trasie (TomTom). */
    incidents: List<com.example.data.traffic.RoadIncident> = emptyList(),
    incidentAhead: com.example.data.traffic.IncidentAhead? = null,
    onDismissIncident: (String) -> Unit = {},
    defaultVehicle: com.example.data.model.VehicleEntity? = null,
    allVehicles: List<com.example.data.model.VehicleEntity> = emptyList(),
    onReportHazard: (type: String, speedLimit: Int?, description: String) -> Unit = { _, _, _ -> },
    onAddRefill: (vehicleId: Long, liters: Double, price: Double, total: Double, odometer: Double, isFull: Boolean) -> Unit = { _, _, _, _, _, _ -> },
    onDeleteRefill: (Long) -> Unit = {},
    onAddService: (vehicleId: Long, title: String, cost: Double, odometer: Double?, category: String, notes: String?) -> Unit = { _, _, _, _, _, _ -> },
    onDeleteService: (Long) -> Unit = {},
    onUpdateVehicle: (com.example.data.model.VehicleEntity) -> Unit = {},
    onAddVehicle: (name: String, plate: String, odo: Double, fuel: String, insp: Long?, ins: Long?, oil: Double?, isDef: Boolean) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onSelectVehicle: (Long) -> Unit = {},
    getRefills: suspend (Long) -> List<com.example.data.model.FuelRefillEntity> = { emptyList() },
    getServices: suspend (Long) -> List<com.example.data.model.ServiceEntryEntity> = { emptyList() },
    getFuelStats: suspend (Long) -> com.example.data.repository.FuelConsumptionStats = { com.example.data.repository.FuelConsumptionStats(null, null, 0.0, 0.0, 0.0) },
    accountHeaderButton: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var showAddWaypointDialog by remember { mutableStateOf(false) }
    var showCheckpointDialog by remember { mutableStateOf(false) }
    var showPausePromptDialog by remember { mutableStateOf(false) }
    var showOverlayPermissionDialog by remember { mutableStateOf(false) }
    var showOdometerDialog by remember { mutableStateOf(false) }
    var showStartPromptDialog by remember { mutableStateOf(false) }
    var showStopPromptDialog by remember { mutableStateOf(false) }
    var showRoutePicker by remember { mutableStateOf(false) }
    var showReportHazardDialog by remember { mutableStateOf(false) }
    var showGarageDialog by remember { mutableStateOf(false) }
    var fuelStats by remember { mutableStateOf<com.example.data.repository.FuelConsumptionStats?>(null) }

    androidx.compose.runtime.LaunchedEffect(defaultVehicle?.id) {
        defaultVehicle?.let { fuelStats = getFuelStats(it.id) }
    }

    val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    val startTimeFormatted = liveState.startTimeMillis?.let { timeFormat.format(Date(it)) } ?: "--:--:--"
    val lastUpdateFormatted = liveState.lastUpdateMillis?.let { timeFormat.format(Date(it)) } ?: "--:--:--"

    // Live duration formatted
    val durationSeconds = (liveState.trackingDurationMillis / 1000) % 60
    val durationMinutes = (liveState.trackingDurationMillis / (1000 * 60)) % 60
    val durationHours = liveState.trackingDurationMillis / (1000 * 60 * 60)
    val durationFormatted = String.format(Locale.getDefault(), "%02d:%02d:%02d", durationHours, durationMinutes, durationSeconds)

    val distanceKm = liveState.totalDistanceMeters / 1000.0
    val distanceFormatted = String.format(Locale.getDefault(), "%.2f km", distanceKm)
    val speedFormatted = String.format(Locale.getDefault(), "%.1f km/h", liveState.currentSpeedKmh)

    val appColors = MaterialTheme.appColors
    val shortTimeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val startShort = liveState.startTimeMillis?.let { shortTimeFormat.format(Date(it)) }
    val todayLabel = remember {
        SimpleDateFormat("EEEE, d MMMM", Locale("pl", "PL")).format(Date())
            .replaceFirstChar { it.uppercase() }
    }

    // START / STOP z pytaniem o stan licznika, gdy go jeszcze nie wpisano
    val onPrimaryToggle: () -> Unit = {
        if (liveState.isTrackingActive) {
            if (activeSession?.endOdometerKm == null) showStopPromptDialog = true else onStopClick()
        } else {
            // Każdy START to nowy dzień – zawsze pytamy o jego licznik
            showStartPromptDialog = true
        }
    }

    val target = com.example.ui.components.nextStopInfo(navigationState, routeToday, routePlaces, liveState)
    val mapPlaces = when {
        navigationState.isNavigating -> navigationState.allStops
        routePlaces.isNotEmpty() -> routePlaces
        else -> todayPlaces
    }
    val onRoute = navigationState.isNavigating || routePlaces.isNotEmpty()
    val missedIds = if (navigationState.isNavigating) emptySet() else routeToday?.missedStopIds.orEmpty()
    val doneIds = when {
        navigationState.isNavigating -> navigationState.completedStopIds
        onRoute -> routePlaces.filter { it.arrivalTimestamp > 0L && it.id !in missedIds }.map { it.id }.toSet()
        else -> emptySet()
    }
    val road = target?.traffic?.path
    val speedLimit = remember(road, liveState.currentLatitude, liveState.currentLongitude) {
        road?.speedLimitAt(liveState.currentLatitude, liveState.currentLongitude)
    }
    StatusBarIcons(dark = false)

    MapSheetLayout(
        modifier = modifier,
        top = { sheet ->
            Column {
                MapTopPanel(onClick = if (target != null) sheet::toggle else null) {
                    if (target != null) com.example.ui.components.NextStopContent(target, liveState.currentBearing)
                    else HomeHeader(dateLabel = todayLabel, accountButton = accountHeaderButton, onPanel = true)
                }
                // Ostrzeżenie leży nad mapą i nie przesuwa jej, więc widać je także przy rozwiniętym panelu
                if (activeCameraAlert != null) {
                    com.example.ui.components.RadarWarningCard(
                        modifier = Modifier.overlayBelow().padding(horizontal = 12.dp, vertical = 10.dp),
                        activeAlert = activeCameraAlert,
                        totalHazardsCount = allHazards.size,
                        onReportClick = { showReportHazardDialog = true },
                        onOpenRadarMap = sheet.collapse
                    )
                } else if (incidentAhead != null) {
                    com.example.ui.components.IncidentAheadCard(
                        ahead = incidentAhead,
                        modifier = Modifier.overlayBelow().padding(horizontal = 12.dp, vertical = 10.dp),
                        onDismiss = { onDismissIncident(incidentAhead.incident.id) }
                    )
                }
            }
        },
        map = { padding, sheet ->
            TrackingMap(
                modifier = Modifier.fillMaxSize(),
                points = recentPoints,
                places = mapPlaces,
                currentLatitude = liveState.currentLatitude,
                currentLongitude = liveState.currentLongitude,
                currentBearing = liveState.currentBearing,
                isTrackingActive = liveState.isTrackingActive,
                autoCenterOnCurrent = true,
                activeTargetPlaceId = navigationState.currentTargetPlace?.id ?: target?.id,
                onUpdatePlaceName = onUpdatePlaceName,
                hazards = allHazards,
                roadPath = road,
                incidents = incidents,
                liveTraffic = true,
                contentPadding = padding,
                donePlaceIds = doneIds,
                missedPlaceIds = missedIds,
                startControls = { size ->
                    MapControlButton(
                        icon = Icons.Default.AddAlert,
                        contentDescription = "Zgłoś zdarzenie na drodze",
                        size = size,
                        onClick = { showReportHazardDialog = true },
                        modifier = Modifier.testTag("map_report_button")
                    )
                },
                speedBubble = if (liveState.isTrackingActive) {
                    { com.example.ui.components.SpeedWithLimit(liveState.currentSpeedKmh, speedLimit, tooFast = activeCameraAlert?.isSpeeding == true) }
                } else null,
                endBar = if (onRoute) {
                    { barModifier ->
                        RouteBar(
                            stops = routeBarStops(mapPlaces, doneIds, missedIds),
                            nextId = target?.id,
                            level = target?.traffic?.level,
                            onClick = sheet.expand,
                            modifier = barModifier
                        )
                    }
                } else null
            )
        },
        peek = { sheet ->
            TrackingPeek(
                liveState = liveState,
                startShort = startShort,
                target = target,
                routeName = routeToday?.groupName,
                sheet = sheet,
                onPrimaryToggle = onPrimaryToggle,
                onPause = { showPausePromptDialog = true },
                onResume = onResumeClick,
                onCheckpoint = { showCheckpointDialog = true }
            )
        }
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Gdy u góry jest najbliższy punkt, data i konto są tutaj
            if (target != null) HomeHeader(dateLabel = todayLabel, accountButton = accountHeaderButton)

            // Trasa z bazy adresów na dziś
            if (routeToday != null) {
                com.example.ui.components.RouteTodayCard(
                    state = routeToday,
                    onChange = { showRoutePicker = true },
                    onOpen = onOpenRoutes
                )
            }

            // Panel prowadzenia punkt po punkcie
            if (navigationState.isNavigating) {
                PointByPointNavigationCard(
                    navigationState = navigationState,
                    currentBearing = liveState.currentBearing,
                    onNextStop = onNextStop,
                    onPrevStop = onPrevStop,
                    onSelectStop = onSelectStop,
                    onStopRouteGuidance = onStopRouteGuidance,
                    onReoptimizeRoute = onReoptimizeRoute,
                    onOpenExternalMap = onOpenExternalMap
                )
            }

            // Tryb jazdy – duży licznik
            AppCard(onClick = onOpenDriveMode, modifier = Modifier.testTag("drive_mode_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(icon = Icons.Default.Speed, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                        Text("Tryb jazdy", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Duży licznik do uchwytu w aucie · ekran nie gaśnie",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
                }
            }

            // Asystent radarowy (aktywne ostrzeżenie jest nad mapą)
            if (activeCameraAlert == null) {
                com.example.ui.components.RadarWarningCard(
                    activeAlert = null,
                    totalHazardsCount = allHazards.size,
                    onReportClick = { showReportHazardDialog = true }
                )
            }

            // Karta garażu: aktywne auto, przypomnienia o przeglądzie i spalanie
            if (defaultVehicle != null) {
                com.example.ui.components.GarageCard(
                    vehicle = defaultVehicle,
                    stats = fuelStats,
                    onClick = { showGarageDialog = true }
                )
            }

            // Aktualna lokalizacja
            AppCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconBadge(icon = Icons.Default.LocationOn, tint = appColors.info)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Aktualna lokalizacja",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = liveState.currentAddress ?: if (liveState.currentLatitude != null) {
                                String.format(Locale.getDefault(), "%.4f, %.4f", liveState.currentLatitude, liveState.currentLongitude)
                            } else {
                                "Oczekiwanie na pozycję GPS…"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (liveState.lastUpdateMillis != null) {
                            Text(
                                text = "Aktualizacja $lastUpdateFormatted · ${liveState.pointsCount} punktów",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    liveState.currentAccuracy?.let { acc ->
                        Pill(
                            text = String.format(Locale.getDefault(), "±%.0f m", acc),
                            color = if (acc <= 15f) appColors.success else appColors.warning
                        )
                    }
                }
            }

            // Podsumowanie ruchu dnia
            DayMovementSummaryCard(
                liveState = liveState,
                recentPoints = recentPoints,
                todayTrips = todayTrips,
                todayPlaces = todayPlaces,
                session = activeSession
            )

            // Licznik kilometrów
            OdometerSummaryCard(
                startKm = activeSession?.startOdometerKm,
                endKm = activeSession?.endOdometerKm,
                diffKm = activeSession?.odometerDistanceKm,
                subtitle = "Stan na początku i końcu dnia",
                editLabel = "Wpisz",
                onEdit = { showOdometerDialog = true },
                modifier = Modifier.testTag("odometer_card"),
                editButtonModifier = Modifier.testTag("edit_odometer_button")
            )

            // Szybkie akcje: notatka i pływający pasek
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppCard(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("add_waypoint_button"),
                    onClick = { showAddWaypointDialog = true }
                ) {
                    IconBadge(icon = Icons.Default.AddLocationAlt, tint = appColors.place)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Dodaj notatkę", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Punkt lub uwaga na trasie",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        minLines = 2
                    )
                }

                val toggleFloating = {
                    if (Settings.canDrawOverlays(context)) onToggleFloatingBar() else showOverlayPermissionDialog = true
                }
                AppCard(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("floating_bar_card"),
                    onClick = toggleFloating
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(icon = Icons.Default.Layers, tint = appColors.info)
                        Spacer(modifier = Modifier.weight(1f))
                        Switch(
                            checked = isFloatingBarActive,
                            onCheckedChange = { toggleFloating() },
                            modifier = Modifier
                                .height(40.dp)
                                .scale(0.8f)
                                .testTag("floating_bar_switch")
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Mini-pasek", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (isFloatingBarActive) "Włączony nad innymi aplikacjami" else "Prędkość i pauza nad nawigacją",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        minLines = 2
                    )
                }
            }

            // Gdzie stoi auto
            com.example.ui.components.ParkingCard(
                myLat = liveState.currentLatitude.takeIf { liveState.isTrackingActive },
                myLon = liveState.currentLongitude.takeIf { liveState.isTrackingActive }
            )

            // Automatyczny start dnia po połączeniu z Bluetooth auta
            com.example.ui.components.CarAutoStartCard()

            // Symulator ruchu (do testów bez GPS)
            AnimatedVisibility(visible = liveState.isTrackingActive && showDebugTools) {
                AppCard(color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)) {
                    CardHeader(
                        title = "Symulator jazdy",
                        subtitle = if (recentPoints.isEmpty()) {
                            "Brak ruchu GPS (np. w emulatorze) – włącz symulację, aby rejestrować trasę."
                        } else {
                            "Narzędzie testowe – sztuczny ruch po ulicach Warszawy."
                        },
                        icon = Icons.Outlined.AltRoute,
                        iconTint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onSimulateClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("simulate_step_button")
                        ) {
                            Text("Krok +35 m", style = MaterialTheme.typography.labelLarge)
                        }
                        Button(
                            onClick = onToggleAutoSimulate,
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("toggle_auto_simulate_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (liveState.isAutoSimulating) appColors.success else MaterialTheme.colorScheme.secondary
                            )
                        ) {
                            Icon(
                                imageVector = if (liveState.isAutoSimulating) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (liveState.isAutoSimulating) "Symulacja: wł." else "Auto-symulacja",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPausePromptDialog) {
        AlertDialog(
            onDismissRequest = { showPausePromptDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PauseCircle,
                        contentDescription = null,
                        tint = appColors.warning
                    )
                    Text("Pauza na trasie", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text("Czy chcesz oznaczyć i zapisać ten punkt jako postój na trasie przed wstrzymaniem rejestrowania?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPausePromptDialog = false
                        showCheckpointDialog = true
                    },
                    colors = ButtonDefaults.buttonColors()
                ) {
                    Text("Zapisz punkt i pauzuj")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showPausePromptDialog = false
                            onPauseClick()
                        }
                    ) {
                        Text("Tylko pauza")
                    }
                    TextButton(onClick = { showPausePromptDialog = false }) {
                        Text("Anuluj")
                    }
                }
            }
        )
    }

    if (showCheckpointDialog) {
        CheckpointDialog(
            initialAddress = liveState.currentAddress,
            isCurrentlyTracking = liveState.isTrackingActive,
            isAlreadyPaused = liveState.isPaused,
            defaultPauseCheckbox = liveState.isPaused,
            onDismiss = { showCheckpointDialog = false },
            onConfirm = { name, category, note, shouldPause ->
                onMarkCheckpoint(name, category, note, shouldPause)
                showCheckpointDialog = false
            }
        )
    }

    if (showOverlayPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showOverlayPermissionDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text("Wyświetlanie nad aplikacjami", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    "Aby mały pasek z prędkością, pauzą i punktem mógł unosić się nad nawigacją lub innymi aplikacjami, Android wymaga uprawnienia 'Wyświetlanie nad innymi aplikacjami'.\n\nKliknij 'Otwórz ustawienia', znajdź aplikację Dziennik Tras i włącz zezwolenie."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showOverlayPermissionDialog = false
                        try {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            ).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            context.startActivity(intent)
                        }
                    }
                ) {
                    Text("Otwórz ustawienia")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOverlayPermissionDialog = false }) {
                    Text("Anuluj")
                }
            }
        )
    }

    if (showAddWaypointDialog) {
        CheckpointDialog(
            initialAddress = liveState.currentAddress,
            isCurrentlyTracking = liveState.isTrackingActive,
            isAlreadyPaused = liveState.isPaused,
            defaultPauseCheckbox = false,
            onDismiss = { showAddWaypointDialog = false },
            onConfirm = { name, category, note, shouldPause ->
                onMarkCheckpoint(name, category, note, shouldPause)
                showAddWaypointDialog = false
            }
        )
    }

    if (showStartPromptDialog) {
        AlertDialog(
            onDismissRequest = { showStartPromptDialog = false },
            title = { Text("Rozpoczęcie trasy") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (routeChoices.isNotEmpty()) {
                        Text("Trasa na dziś", style = MaterialTheme.typography.titleSmall)
                        com.example.ui.components.RouteChoiceList(
                            choices = routeChoices,
                            selectedId = activeRouteId,
                            onSelect = onSelectRoute
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.appColors.cardBorder
                        )
                    }
                    Text("Czy chcesz wpisać początkowy stan licznika kilometrów przed startem?")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showStartPromptDialog = false
                        showOdometerDialog = true
                        onStartClick()
                    }
                ) {
                    Text("Wpisz licznik i start")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showStartPromptDialog = false
                        onStartClick()
                    }
                ) {
                    Text("Start bez wpisywania")
                }
            }
        )
    }

    if (showStopPromptDialog) {
        AlertDialog(
            onDismissRequest = { showStopPromptDialog = false },
            title = { Text("Zakończenie trasy") },
            text = { Text("Czy chcesz wpisać końcowy stan licznika kilometrów przed zatrzymaniem?") },
            confirmButton = {
                Button(
                    onClick = {
                        showStopPromptDialog = false
                        showOdometerDialog = true
                        onStopClick()
                    }
                ) {
                    Text("Wpisz licznik i zakończ")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showStopPromptDialog = false
                        onStopClick()
                    }
                ) {
                    Text("Zakończ bez wpisywania")
                }
            }
        )
    }

    if (showRoutePicker) {
        com.example.ui.components.RoutePickerDialog(
            choices = routeChoices,
            selectedId = activeRouteId,
            onSelect = onSelectRoute,
            onDismiss = { showRoutePicker = false }
        )
    }

    if (showOdometerDialog) {
        OdometerDialog(
            initialStartKm = activeSession?.startOdometerKm,
            initialEndKm = activeSession?.endOdometerKm,
            dayLabel = activeSession?.formattedDate ?: "Trasa dzisiejsza",
            onDismiss = { showOdometerDialog = false },
            onSave = { startKm, endKm ->
                onUpdateOdometers(startKm, endKm)
            }
        )
    }

    if (showReportHazardDialog) {
        com.example.ui.components.ReportHazardDialog(
            currentAddress = liveState.currentAddress,
            onDismiss = { showReportHazardDialog = false },
            onReport = { type, limit, desc ->
                onReportHazard(type, limit, desc)
                android.widget.Toast.makeText(context, "Zgłoszono zdarzenie na trasie!", android.widget.Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showGarageDialog && defaultVehicle != null) {
        com.example.ui.components.GarageDialog(
            vehicle = defaultVehicle,
            allVehicles = allVehicles,
            onDismiss = { showGarageDialog = false },
            onAddRefill = onAddRefill,
            onDeleteRefill = onDeleteRefill,
            onAddService = onAddService,
            onDeleteService = onDeleteService,
            onUpdateVehicle = onUpdateVehicle,
            onAddVehicle = onAddVehicle,
            onSelectVehicle = onSelectVehicle,
            getRefills = getRefills,
            getServices = getServices,
            getStats = getFuelStats
        )
    }
}

@Composable
fun MetricCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    icon: ImageVector,
    accentColor: Color
) {
    StatTile(label = title, value = value, icon = icon, accent = accentColor, modifier = modifier)
}

/** Dzisiejsza data, nazwa aplikacji i przycisk konta/kopii: na granatowym panelu albo w panelu z dołu. */
@Composable
private fun HomeHeader(
    dateLabel: String,
    accountButton: (@Composable () -> Unit)? = null,
    onPanel: Boolean = false
) {
    val c = MaterialTheme.appColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Dziennik Tras",
                style = if (onPanel) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                color = if (onPanel) c.heroContent else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = dateLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = if (onPanel) c.heroContentMuted else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        accountButton?.invoke()
    }
}

/** Rysuje element pod spodem poprzedniego, nie zajmując miejsca w układzie. */
private fun Modifier.overlayBelow() = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0))
    layout(placeable.width, 0) { placeable.place(0, 0) }
}

/**
 * Zawsze widoczna część panelu: czas, dystans i punkty oraz przyciski START/STOP, pauzy i punktu.
 */
@Composable
private fun TrackingPeek(
    liveState: LiveTrackingState,
    startShort: String?,
    target: com.example.ui.components.NextStopInfo?,
    routeName: String?,
    sheet: MapSheetControl,
    onPrimaryToggle: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCheckpoint: () -> Unit
) {
    val c = MaterialTheme.appColors
    val paused = liveState.isPaused
    val buttonShape = CircleShape
    val quiet = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface
    )
    val green = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
    val tight = PaddingValues(horizontal = 14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            .then(if (paused) Modifier.testTag("pause_status_banner") else Modifier),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!liveState.isTrackingActive) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Gotowy do drogi", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Podróże, postoje i kilometry zapiszą się same.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SheetChevron(sheet)
            }
            Button(
                onClick = onPrimaryToggle,
                modifier = Modifier.fillMaxWidth().height(54.dp).testTag("start_stop_button"),
                shape = buttonShape,
                colors = green
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "START", modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Rozpocznij dzień", style = MaterialTheme.typography.titleMedium)
            }
            return@Column
        }

        if (paused) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PulsingDot(color = c.warning, pulsing = false)
                Text(
                    "Pauza. Kilometry i czas jazdy nie są naliczane.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.warning
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val minutes = liveState.trackingDurationMillis / 60_000
            SheetStat(
                value = "%d:%02d".format(minutes / 60, minutes % 60),
                unit = "h",
                label = if (startShort != null) "od $startShort" else "w trasie",
                modifier = Modifier.weight(1f)
            )
            SheetStat(
                value = String.format(Locale.getDefault(), "%.1f", liveState.totalDistanceMeters / 1000.0),
                unit = "km",
                label = "dystans",
                modifier = Modifier.weight(1f)
            )
            if (target != null) {
                SheetStat("${target.done}/${target.total}", "", routeName ?: "punkty", Modifier.weight(1f))
            } else {
                SheetStat("${liveState.visitedPlacesCount}", "", "miejsca", Modifier.weight(1f))
            }
            SheetChevron(sheet)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            if (paused) {
                Button(
                    onClick = onCheckpoint,
                    modifier = Modifier.size(54.dp).testTag("save_point_during_pause_button"),
                    shape = buttonShape,
                    contentPadding = PaddingValues(0.dp),
                    colors = quiet
                ) { Icon(Icons.Default.AddLocationAlt, contentDescription = "Zapisz punkt", modifier = Modifier.size(24.dp)) }
                Button(
                    onClick = onResume,
                    modifier = Modifier.weight(1f).height(54.dp).testTag("resume_route_button"),
                    shape = buttonShape,
                    contentPadding = tight,
                    colors = green
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Wznów", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
            } else {
                Button(
                    onClick = onPause,
                    modifier = Modifier.size(54.dp).testTag("pause_route_button"),
                    shape = buttonShape,
                    contentPadding = PaddingValues(0.dp),
                    colors = quiet
                ) { Icon(Icons.Default.Pause, contentDescription = "Pauza", modifier = Modifier.size(24.dp)) }
                Button(
                    onClick = onCheckpoint,
                    modifier = Modifier.weight(1f).height(54.dp).testTag("checkpoint_quick_button"),
                    shape = buttonShape,
                    contentPadding = tight,
                    colors = green
                ) {
                    Icon(Icons.Default.AddLocationAlt, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Na punkcie", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
            }
            Button(
                onClick = onPrimaryToggle,
                modifier = Modifier.height(54.dp).testTag("start_stop_button"),
                shape = buttonShape,
                contentPadding = PaddingValues(horizontal = 18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.danger, contentColor = MaterialTheme.colorScheme.onError)
            ) {
                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Stop", style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
        }
    }
}
