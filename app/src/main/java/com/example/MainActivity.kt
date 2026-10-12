package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.export.RouteExporter
import com.example.ui.screens.DayDetailScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.GeoTrackerTheme
import com.example.ui.viewmodel.TrackerViewModel

enum class MainTab {
    HOME,
    HISTORY
}

class MainActivity : ComponentActivity() {

    private val viewModel: TrackerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GeoTrackerTheme {
                MainAppScreen(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun MainAppScreen(viewModel: TrackerViewModel) {
    val context = LocalContext.current
    var currentTab by remember { mutableStateOf(MainTab.HOME) }

    val liveState by viewModel.liveState.collectAsState()
    val recentPoints by viewModel.recentPoints.collectAsState()
    val todayPlaces by viewModel.todayPlaces.collectAsState()
    val todayTrips by viewModel.todayTrips.collectAsState()
    val currentTodaySession by viewModel.currentTodaySession.collectAsState()
    val sessions by viewModel.allSessions.collectAsState()
    val selectedSessionId by viewModel.selectedSessionId.collectAsState()
    val navigationState by viewModel.navigationState.collectAsState()
    val isFloatingBarActive by viewModel.isFloatingBarActive.collectAsState()

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF0F172A),
                contentColor = Color.White,
                tonalElevation = 8.dp
            ) {
                NavigationBarItem(
                    selected = currentTab == MainTab.HOME && selectedSessionId == null,
                    onClick = {
                        viewModel.selectSession(null)
                        currentTab = MainTab.HOME
                    },
                    icon = { Icon(imageVector = Icons.Default.Home, contentDescription = "Główny") },
                    label = { Text("Główny") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color(0xFF38BDF8),
                        selectedTextColor = Color(0xFF38BDF8),
                        unselectedIconColor = Color(0xFF94A3B8),
                        unselectedTextColor = Color(0xFF94A3B8)
                    )
                )
                NavigationBarItem(
                    selected = currentTab == MainTab.HISTORY || selectedSessionId != null,
                    onClick = { currentTab = MainTab.HISTORY },
                    icon = { Icon(imageVector = Icons.Default.History, contentDescription = "Historia") },
                    label = { Text("Historia") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color(0xFF38BDF8),
                        selectedTextColor = Color(0xFF38BDF8),
                        unselectedIconColor = Color(0xFF94A3B8),
                        unselectedTextColor = Color(0xFF94A3B8)
                    )
                )
            }
        }
    ) { innerPadding ->
        SurfaceContainer(
            modifier = Modifier.padding(innerPadding)
        ) {
            if (selectedSessionId != null) {
                DayDetailScreen(
                    viewModel = viewModel,
                    onBackClick = { viewModel.selectSession(null) },
                    onStartRoute = { sessionId ->
                        viewModel.activateRoute(sessionId)
                        viewModel.selectSession(null)
                        currentTab = MainTab.HOME
                    }
                )
            } else {
                when (currentTab) {
                    MainTab.HOME -> {
                        HomeScreen(
                            liveState = liveState,
                            recentPoints = recentPoints,
                            todayPlaces = todayPlaces,
                            activeSession = currentTodaySession,
                            isFloatingBarActive = isFloatingBarActive,
                            navigationState = navigationState,
                            onStartClick = { viewModel.startTracking() },
                            onStopClick = { viewModel.stopTracking() },
                            onPauseClick = { viewModel.pauseTracking() },
                            onResumeClick = { viewModel.resumeTracking() },
                            onToggleFloatingBar = { viewModel.toggleFloatingBar() },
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
                                viewModel.reoptimizeRemainingStops()
                            },
                            onOpenExternalMap = { lat, lon, label ->
                                try {
                                    val uri = Uri.parse("google.navigation:q=$lat,$lon&mode=d")
                                    val mapIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                                        setPackage("com.google.android.apps.maps")
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    context.startActivity(mapIntent)
                                } catch (_: Exception) {
                                    val fallbackUri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(label)})")
                                    context.startActivity(Intent(Intent.ACTION_VIEW, fallbackUri).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    })
                                }
                            },
                            onShareLiveLink = {
                                val currentLat = liveState.currentLatitude ?: 52.2297
                                val currentLon = liveState.currentLongitude ?: 21.0122
                                val routeName = currentTodaySession?.formattedDate ?: "Moja Trasa GPS"
                                val shareText = "🛰️ Śledź moją trasę na żywo ($routeName) w czasie rzeczywistym!\nOtwórz w przeglądarce telefonu lub PC:\nhttps://maps.google.com/?q=$currentLat,$currentLon\nAktualna pozycja: $currentLat, $currentLon"
                                RouteExporter.shareTextSummary(context, shareText)
                            }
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
                                viewModel.selectSession(null)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SurfaceContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxSize(),
        color = Color(0xFF0F172A),
        content = content
    )
}
