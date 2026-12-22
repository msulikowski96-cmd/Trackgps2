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
import com.example.ui.components.AddWaypointDialog
import com.example.ui.components.CheckpointDialog
import com.example.ui.components.DayMovementSummaryCard
import com.example.ui.components.OdometerDialog
import com.example.ui.components.PointByPointNavigationCard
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
    var isMapExpanded by remember { mutableStateOf(false) }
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HomeHeader(
            dateLabel = todayLabel,
            accountButton = accountHeaderButton
        )

        TrackingHeroCard(
            liveState = liveState,
            durationFormatted = durationFormatted,
            distanceKm = distanceKm,
            startShort = startShort,
            onPrimaryToggle = onPrimaryToggle,
            onPause = { showPausePromptDialog = true },
            onResume = onResumeClick,
            onCheckpoint = { showCheckpointDialog = true }
        )

        // Asystent radarowy fotoradarów CANARD i ostrzeżeń drogowych
        com.example.ui.components.RadarWarningCard(
            activeAlert = activeCameraAlert,
            totalHazardsCount = allHazards.size,
            onReportClick = { showReportHazardDialog = true },
            onOpenRadarMap = { isMapExpanded = true }
        )

        // Karta garażu: aktywne auto, przypomnienia o przeglądzie i spalanie
        if (defaultVehicle != null) {
            com.example.ui.components.GarageCard(
                vehicle = defaultVehicle,
                stats = fuelStats,
                onClick = { showGarageDialog = true }
            )
        }

        // Trasa z bazy adresów na dziś
        if (routeToday != null) {
            com.example.ui.components.RouteTodayCard(
                state = routeToday,
                onChange = { showRoutePicker = true },
                onOpen = onOpenRoutes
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

        // Mapa
        SectionTitle(title = "Mapa na żywo") {
            Pill(text = "${recentPoints.size} pkt", color = MaterialTheme.colorScheme.primary)
            Surface(
                onClick = { isMapExpanded = !isMapExpanded },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isMapExpanded) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = if (isMapExpanded) "Zmniejsz mapę" else "Powiększ mapę",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        TrackingMap(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isMapExpanded) 460.dp else 300.dp),
            points = recentPoints,
            places = when {
                navigationState.isNavigating -> navigationState.allStops
                routePlaces.isNotEmpty() -> routePlaces
                else -> todayPlaces
            },
            currentLatitude = liveState.currentLatitude,
            currentLongitude = liveState.currentLongitude,
            currentBearing = liveState.currentBearing,
            isTrackingActive = liveState.isTrackingActive,
            autoCenterOnCurrent = true,
            activeTargetPlaceId = navigationState.currentTargetPlace?.id,
            onUpdatePlaceName = onUpdatePlaceName,
            hazards = allHazards
        )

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

/** Nagłówek ekranu: dzisiejsza data, nazwa aplikacji i przycisk konta/kopii. */
@Composable
private fun HomeHeader(
    dateLabel: String,
    accountButton: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Overline(text = dateLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = "Dziennik Tras",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        accountButton?.invoke()
    }
}

/**
 * Główna karta ekranu: stan śledzenia, czas trasy, dystans, prędkość
 * oraz przyciski START/STOP, pauzy i punktu. Ciemny panel jak deska rozdzielcza.
 */
@Composable
private fun TrackingHeroCard(
    liveState: LiveTrackingState,
    durationFormatted: String,
    distanceKm: Double,
    startShort: String?,
    onPrimaryToggle: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCheckpoint: () -> Unit
) {
    val c = MaterialTheme.appColors
    val active = liveState.isTrackingActive
    val paused = liveState.isPaused
    val heroOutline = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(brush = SolidColor(c.heroLine))

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(c.hero)
            .then(if (paused) Modifier.testTag("pause_status_banner") else Modifier)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (!active) {
                StatusLine(text = "Gotowy do drogi", color = c.heroContentMuted, pulsing = false)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Zacznij rejestrować dzień",
                        style = MaterialTheme.typography.headlineMedium,
                        color = c.heroContent
                    )
                    Text(
                        text = "Podróże, postoje i kilometry zapiszą się same.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.heroContentMuted
                    )
                }
                Button(
                    onClick = onPrimaryToggle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("start_stop_button"),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "START", modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Rozpocznij dzień", style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatusLine(
                        text = if (paused) "Pauza" else "W trasie",
                        color = if (paused) c.heroWarning else c.heroAccent,
                        pulsing = !paused
                    )
                    if (startShort != null) {
                        Overline(text = "Start $startShort", color = c.heroContentMuted)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Overline(text = "Czas trasy", color = c.heroContentMuted)
                        Text(
                            text = durationFormatted,
                            style = MaterialTheme.typography.displayLarge,
                            color = c.heroContent,
                            maxLines = 1
                        )
                        if (paused) {
                            Text(
                                text = "Kilometry i czas jazdy nie są naliczane.",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.heroContentMuted
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    StopButton(onClick = onPrimaryToggle)
                }

                Column {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.heroLine))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HeroStat(
                            label = "Dystans",
                            value = String.format(Locale.getDefault(), "%.1f", distanceKm),
                            unit = "km",
                            modifier = Modifier.weight(1f)
                        )
                        HeroDivider()
                        HeroStat(
                            label = "Prędkość",
                            value = String.format(Locale.getDefault(), "%.0f", liveState.currentSpeedKmh),
                            unit = "km/h",
                            modifier = Modifier.weight(1f)
                        )
                        HeroDivider()
                        HeroStat(
                            label = "Miejsca",
                            value = "${liveState.visitedPlacesCount}",
                            unit = "",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.heroLine))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (paused) {
                        Button(
                            onClick = onResume,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("resume_route_button"),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Wznów", style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(
                            onClick = onCheckpoint,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_point_during_pause_button"),
                            shape = MaterialTheme.shapes.medium,
                            border = heroOutline,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = c.heroContent)
                        ) {
                            Icon(Icons.Default.PinDrop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Zapisz punkt", style = MaterialTheme.typography.labelLarge)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onPause,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pause_route_button"),
                            shape = MaterialTheme.shapes.medium,
                            border = heroOutline,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = c.heroContent)
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pauza", style = MaterialTheme.typography.labelLarge)
                        }
                        Button(
                            onClick = onCheckpoint,
                            modifier = Modifier
                                .weight(1.4f)
                                .height(48.dp)
                                .testTag("checkpoint_quick_button"),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(containerColor = c.heroContent, contentColor = c.hero)
                        ) {
                            Icon(Icons.Default.AddLocationAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Na punkcie", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** Stan trasy: kropka i napis wielkimi literami. */
@Composable
private fun StatusLine(text: String, color: Color, pulsing: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PulsingDot(color = color, pulsing = pulsing)
        Overline(text = text, color = color)
    }
}

/** Przycisk STOP: kwadrat z zaokrąglonymi rogami, w kolorze ostrzegawczym, bez efektów. */
@Composable
private fun StopButton(onClick: () -> Unit) {
    val c = MaterialTheme.appColors
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = c.danger,
        modifier = Modifier
            .size(68.dp)
            .testTag("start_stop_button")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Stop,
                contentDescription = "STOP",
                tint = MaterialTheme.colorScheme.onError,
                modifier = Modifier.size(26.dp)
            )
            Text(text = "STOP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onError)
        }
    }
}
