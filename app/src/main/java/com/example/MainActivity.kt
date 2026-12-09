package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.DayDetailScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.TrackerViewModel

enum class MainTab {
    HOME,
    ROUTES,
    GROUP,
    HISTORY,
    DRIVERS
}

class MainActivity : ComponentActivity() {

    private val trackerViewModel: TrackerViewModel by viewModels()

    /** Licznik próśb o otwarcie zakładki Grupa (np. z powiadomienia SOS). */
    private val openGroupRequests = androidx.compose.runtime.mutableIntStateOf(0)

    private fun handleOpenTab(intent: Intent?) {
        if (intent?.getStringExtra(com.example.data.share.GroupNotifier.EXTRA_OPEN_TAB) ==
            com.example.data.share.GroupNotifier.TAB_GROUP
        ) {
            openGroupRequests.intValue += 1
            intent.removeExtra(com.example.data.share.GroupNotifier.EXTRA_OPEN_TAB)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpenTab(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleOpenTab(intent)

        setContent {
            MyApplicationTheme {
                MainAppContent(
                    viewModel = trackerViewModel,
                    onRequestBackgroundPermission = {
                        requestBackgroundLocationExplicitly()
                    },
                    openGroupRequest = openGroupRequests.intValue
                )
            }
        }
    }

    private fun requestBackgroundLocationExplicitly() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasBg = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            if (!hasBg) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    // Direct user to app details settings to select "Allow all the time"
                    try {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", packageName, null)
                        }
                        startActivity(intent)
                        Toast.makeText(
                            this,
                            "Wybierz Uprawnienia -> Lokalizacja -> Zezwalaj zawsze",
                            Toast.LENGTH_LONG
                        ).show()
                    } catch (e: Exception) {
                        // Fallback
                    }
                }
            }
        }
    }
}

@Composable
fun MainAppContent(
    viewModel: TrackerViewModel,
    onRequestBackgroundPermission: () -> Unit,
    openGroupRequest: Int = 0
) {
    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    LaunchedEffect(openGroupRequest) {
        if (openGroupRequest > 0) currentTab = MainTab.GROUP
    }
    var showBgLocationDialog by remember { mutableStateOf(false) }
    var showLocationDisclosure by remember { mutableStateOf(false) }
    var showDriveMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    val liveState by viewModel.liveState.collectAsStateWithLifecycle()
    val recentPoints by viewModel.recentPoints.collectAsStateWithLifecycle()
    val sessions by viewModel.allSessions.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val latestSession by viewModel.latestSession.collectAsStateWithLifecycle()
    val currentTodaySession = activeSession ?: latestSession
    val todayPlaces by viewModel.todayPlaces.collectAsStateWithLifecycle()
    val todayTrips by viewModel.todayTrips.collectAsStateWithLifecycle()

    val selectedSession by viewModel.selectedSession.collectAsStateWithLifecycle()
    val selectedPoints by viewModel.selectedPoints.collectAsStateWithLifecycle()
    val selectedTrips by viewModel.selectedTrips.collectAsStateWithLifecycle()
    val selectedPlaces by viewModel.selectedPlaces.collectAsStateWithLifecycle()
    val timelineEvents by viewModel.timelineEvents.collectAsStateWithLifecycle()
    val isFloatingBarActive by viewModel.isFloatingBarRunning.collectAsStateWithLifecycle()
    val navigationState by viewModel.navigationState.collectAsStateWithLifecycle()

    // Baza adresów i trasa na dziś (wspólne dla ekranu głównego i zakładki Trasy)
    val routesViewModel: com.example.ui.viewmodel.RoutesViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val routeToday by routesViewModel.today.collectAsStateWithLifecycle()
    val routeChoices by routesViewModel.choices.collectAsStateWithLifecycle()
    val routePlan by routesViewModel.plan.collectAsStateWithLifecycle()

    // Permissions launcher
    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val fineGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = results[Manifest.permission.ACCESS_COARSE_LOCATION] == true

        if (fineGranted || coarseGranted) {
            viewModel.startTracking()
            // Check if background location might be requested
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                showBgLocationDialog = true
            }
        }
    }

    val backgroundPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        // Background permission result
    }

    if (showBgLocationDialog) {
        AlertDialog(
            onDismissRequest = { showBgLocationDialog = false },
            title = { Text("Lokalizacja w tle") },
            text = {
                Text(
                    "Dziennik Tras zbiera dane o lokalizacji, aby rejestrować trasę, wykrywać postoje i liczyć kilometry, " +
                        "także gdy aplikacja jest zamknięta lub nieużywana (np. przy wygaszonym ekranie). " +
                        "Do tego Android wymaga ustawienia uprawnienia lokalizacji na „Zezwalaj zawsze”."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBgLocationDialog = false
                        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                            backgroundPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        } else {
                            onRequestBackgroundPermission()
                        }
                    }
                ) {
                    Text("Ustaw „Zezwalaj zawsze”")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBgLocationDialog = false }) {
                    Text("Pomiń")
                }
            }
        )
    }

    val context = LocalContext.current
    val onStartTrackingClick = {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (hasFine || hasCoarse) {
            viewModel.startTracking()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val hasBg = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_BACKGROUND_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                if (!hasBg) {
                    showBgLocationDialog = true
                }
            }
        } else {
            // Wymóg Google Play: najpierw wyraźna informacja, potem systemowa prośba o uprawnienie
            showLocationDisclosure = true
        }
    }

    if (showLocationDisclosure) {
        AlertDialog(
            onDismissRequest = { showLocationDisclosure = false },
            icon = { Icon(Icons.Filled.MyLocation, contentDescription = null) },
            title = { Text("Dostęp do lokalizacji") },
            text = {
                Text(
                    "Dziennik Tras zbiera dane o lokalizacji, aby rejestrować przejechaną trasę, wykrywać postoje " +
                        "i odwiedzone miejsca oraz liczyć kilometry – także gdy aplikacja jest zamknięta lub nieużywana, " +
                        "dopóki śledzenie dnia jest włączone.\n\n" +
                        "Trasa jest zapisywana tylko na Twoim telefonie. Jeśli dołączysz do grupy i włączysz udostępnianie, " +
                        "Twoja bieżąca pozycja będzie widoczna dla osób z tej grupy.\n\n" +
                        "Śledzenie możesz zatrzymać w każdej chwili przyciskiem STOP."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLocationDisclosure = false
                        val permissions = mutableListOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        permissionsLauncher.launch(permissions.toTypedArray())
                    },
                    modifier = Modifier.testTag("location_disclosure_accept")
                ) { Text("Rozumiem, dalej") }
            },
            dismissButton = {
                TextButton(onClick = { showLocationDisclosure = false }) { Text("Nie teraz") }
            }
        )
    }

    // Tryb jazdy zajmuje cały ekran
    if (showDriveMode) {
        com.example.ui.screens.DriveModeScreen(
            liveState = liveState,
            onClose = { showDriveMode = false },
            onStart = onStartTrackingClick,
            onPause = { viewModel.pauseTracking() },
            onResume = { viewModel.resumeTracking() },
            onCheckpoint = {
                viewModel.markCurrentPoint(liveState.currentAddress ?: "Punkt na trasie", "Punkt na trasie", "Zapisano w trybie jazdy")
            }
        )
        return
    }

    // Detail Screen takes over if a session is selected
    if (selectedSession != null) {
        DayDetailScreen(
            session = selectedSession!!,
            points = selectedPoints,
            trips = selectedTrips,
            places = selectedPlaces,
            timelineEvents = timelineEvents,
            onBackClick = { viewModel.selectSession(null) },
            onAddWaypoint = { sessionId, name, category, note, lat, lon ->
                viewModel.addWaypointToSession(sessionId, name, category, note, lat, lon)
            },
            onUpdateOdometers = { sessionId, startKm, endKm ->
                viewModel.updateSessionOdometers(sessionId, startKm, endKm)
            },
            onUpdatePlaceName = { placeId, newName ->
                viewModel.updatePlaceName(placeId, newName)
            },
            onStartRoute = { sessionId ->
                viewModel.activateRoute(sessionId)
                viewModel.selectSession(null)
                currentTab = MainTab.HOME
            },
            onAddBatchWaypoints = { sessionId, points ->
                viewModel.addBatchWaypoints(sessionId, points)
            },
            onGeocodeAddress = { query ->
                viewModel.searchAddress(query)
            }
        )
    } else {
        val navItemColors = androidx.compose.material3.NavigationBarItemDefaults.colors(
            selectedIconColor = androidx.compose.material3.MaterialTheme.colorScheme.primary,
            selectedTextColor = androidx.compose.material3.MaterialTheme.colorScheme.primary,
            indicatorColor = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer,
            unselectedIconColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
        )
        Scaffold(
            bottomBar = { androidx.compose.foundation.layout.Column {
                androidx.compose.material3.HorizontalDivider(
                    color = com.example.ui.theme.LocalAppColors.current.cardBorder.copy(alpha = 0.7f)
                )
                NavigationBar(
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                    containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = currentTab == MainTab.HOME,
                        onClick = { currentTab = MainTab.HOME },
                        icon = {
                            Icon(
                                imageVector = if (currentTab == MainTab.HOME) Icons.Filled.MyLocation else Icons.Outlined.MyLocation,
                                contentDescription = "Śledzenie"
                            )
                        },
                        label = { Text("Śledzenie") },
                        modifier = Modifier.testTag("nav_home"),
                        colors = navItemColors
                    )

                    NavigationBarItem(
                        selected = currentTab == MainTab.ROUTES,
                        onClick = { currentTab = MainTab.ROUTES },
                        icon = {
                            Icon(
                                imageVector = if (currentTab == MainTab.ROUTES) Icons.Filled.Route else Icons.Outlined.Route,
                                contentDescription = "Trasy"
                            )
                        },
                        label = { Text("Trasy") },
                        modifier = Modifier.testTag("nav_routes"),
                        colors = navItemColors
                    )

                    NavigationBarItem(
                        selected = currentTab == MainTab.GROUP,
                        onClick = { currentTab = MainTab.GROUP },
                        icon = {
                            Icon(
                                imageVector = if (currentTab == MainTab.GROUP) Icons.Filled.Groups else Icons.Outlined.Groups,
                                contentDescription = "Grupa"
                            )
                        },
                        label = { Text("Grupa") },
                        modifier = Modifier.testTag("nav_group"),
                        colors = navItemColors
                    )

                    NavigationBarItem(
                        selected = currentTab == MainTab.HISTORY,
                        onClick = { currentTab = MainTab.HISTORY },
                        icon = {
                            Icon(
                                imageVector = if (currentTab == MainTab.HISTORY) Icons.Filled.History else Icons.Outlined.History,
                                contentDescription = "Historia"
                            )
                        },
                        label = { Text("Historia") },
                        modifier = Modifier.testTag("nav_history"),
                        colors = navItemColors
                    )

                    NavigationBarItem(
                        selected = currentTab == MainTab.DRIVERS,
                        onClick = { currentTab = MainTab.DRIVERS },
                        icon = {
                            Icon(
                                imageVector = if (currentTab == MainTab.DRIVERS) Icons.Filled.EmojiEvents else Icons.Outlined.EmojiEvents,
                                contentDescription = "Kierowcy"
                            )
                        },
                        label = { Text("Kierowcy") },
                        modifier = Modifier.testTag("nav_drivers"),
                        colors = navItemColors
                    )
                }
            } }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (currentTab) {
                    MainTab.HOME -> {
                        HomeScreen(
                            liveState = liveState,
                            recentPoints = recentPoints,
                            todayPlaces = todayPlaces,
                            todayTrips = todayTrips,
                            activeSession = currentTodaySession,
                            isFloatingBarActive = isFloatingBarActive,
                            navigationState = navigationState,
                            onStartClick = onStartTrackingClick,
                            onStopClick = { viewModel.stopTracking() },
                            onPauseClick = { viewModel.pauseTracking() },
                            onResumeClick = { viewModel.resumeTracking() },
                            onToggleFloatingBar = { viewModel.toggleFloatingBar() },
                            onOpenDriveMode = { showDriveMode = true },
                            onSimulateClick = { viewModel.simulateMovementStep() },
                            onToggleAutoSimulate = { viewModel.toggleAutoSimulation() },
                            onAddWaypoint = { name, category, note ->
                                viewModel.markCurrentPoint(name, category, note, pauseAfterSaving = false)
                            },
                            onMarkCheckpoint = { name, category, note, shouldPause ->
                                viewModel.markCurrentPoint(name, category, note, pauseAfterSaving = shouldPause)
                            },
                            onUpdateOdometers = { startKm, endKm ->
                                viewModel.updateTodayOdometers(startKm, endKm)
                            },
                            onUpdatePlaceName = { placeId, newName ->
                                viewModel.updatePlaceName(placeId, newName)
                            },
                            onNextStop = { viewModel.nextStop() },
                            onPrevStop = { viewModel.prevStop() },
                            onSelectStop = { viewModel.selectStop(it) },
                            onStopRouteGuidance = { viewModel.stopRouteGuidance() },
                            onReoptimizeRoute = {
                                viewModel.reoptimizeRemainingStops { res ->
                                    if (res != null) {
                                        android.widget.Toast.makeText(context, "Zoptymalizowano trasę! Zaoszczędzono ${String.format(java.util.Locale.getDefault(), "%.1f km", res.distanceSavedMeters / 1000.0)}", android.widget.Toast.LENGTH_SHORT).show()
                                    } else {
                                        android.widget.Toast.makeText(context, "Trasa jest już optymalna.", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onOpenExternalMap = { lat, lon, label ->
                                com.example.ui.components.openNavigationInExternalApp(context, lat, lon, label)
                            },
                            routeToday = routeToday,
                            routeChoices = routeChoices,
                            activeRouteId = routePlan.activeGroupId,
                            onSelectRoute = { routesViewModel.selectForToday(it) },
                            onOpenRoutes = { currentTab = MainTab.ROUTES }
                        )
                    }
                    MainTab.ROUTES -> {
                        com.example.ui.screens.RoutesScreen(viewModel = routesViewModel)
                    }
                    MainTab.GROUP -> {
                        val groupViewModel: com.example.ui.viewmodel.GroupViewModel =
                            androidx.lifecycle.viewmodel.compose.viewModel()
                        com.example.ui.screens.GroupScreen(
                            viewModel = groupViewModel,
                            liveState = liveState,
                            onGoToTracking = { currentTab = MainTab.HOME }
                        )
                    }
                    MainTab.HISTORY -> {
                        HistoryScreen(
                            sessions = sessions,
                            viewModel = viewModel,
                            onSessionClick = { sessionId ->
                                viewModel.selectSession(sessionId)
                            },
                            onStartNavigatingSession = { sessionId ->
                                viewModel.activateRoute(sessionId)
                                viewModel.selectSession(null)
                                currentTab = MainTab.HOME
                            },
                            onDeleteSession = { sessionId ->
                                viewModel.deleteSession(sessionId)
                            },
                            onSeedSampleDay = {
                                viewModel.seedSampleDay()
                            }
                        )
                    }
                    MainTab.DRIVERS -> {
                        val driversViewModel: com.example.ui.viewmodel.DriversViewModel =
                            androidx.lifecycle.viewmodel.compose.viewModel()
                        com.example.ui.screens.DriversScreen(viewModel = driversViewModel)
                    }
                }
            }
        }
    }
}
