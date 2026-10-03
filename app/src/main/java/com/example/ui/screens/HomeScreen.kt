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
    onOpenExternalMap: (Double, Double, String) -> Unit = { _, _, _ -> }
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
    var isMapExpanded by remember { mutableStateOf(false) }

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

    // Pulse animation when tracking is active
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (liveState.isTrackingActive) 1.08f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val startButtonBgColor by animateColorAsState(
        targetValue = if (liveState.isTrackingActive) Color(0xFFDC2626) else Color(0xFF059669),
        label = "buttonColor"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Status Badge Header
        val statusText = when {
            !liveState.isTrackingActive -> "Śledzenie zatrzymane"
            liveState.isPaused -> "Trasa wstrzymana (PAUZA)"
            else -> "Śledzenie aktywne (W trasie)"
        }
        val statusBgColor = when {
            !liveState.isTrackingActive -> MaterialTheme.colorScheme.surfaceVariant
            liveState.isPaused -> Color(0xFFF59E0B).copy(alpha = 0.16f)
            else -> Color(0xFF059669).copy(alpha = 0.12f)
        }
        val statusDotColor = when {
            !liveState.isTrackingActive -> Color(0xFF9CA3AF)
            liveState.isPaused -> Color(0xFFF59E0B)
            else -> Color(0xFF10B981)
        }
        val statusTextColor = when {
            !liveState.isTrackingActive -> MaterialTheme.colorScheme.onSurfaceVariant
            liveState.isPaused -> Color(0xFFB45309)
            else -> Color(0xFF047857)
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = statusBgColor,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .scale(if (liveState.isTrackingActive) pulseScale else 1.0f)
                        .background(statusDotColor, CircleShape)
                )
                Text(
                    text = statusText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = statusTextColor
                )
            }
        }

        // Panel Aktywnego Prowadzenia Punkt po Punkcie (Turn-by-turn guidance HUD)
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

        // BIG START / STOP BUTTON
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 4.dp)
        ) {
            if (liveState.isTrackingActive) {
                Box(
                    modifier = Modifier
                        .size(160.dp)
                        .scale(pulseScale)
                        .background(
                            Color(0xFFDC2626).copy(alpha = 0.15f),
                            CircleShape
                        )
                )
            }

            Button(
                onClick = {
                    if (liveState.isTrackingActive) {
                        if (activeSession?.endOdometerKm == null) {
                            showStopPromptDialog = true
                        } else {
                            onStopClick()
                        }
                    } else {
                        if (activeSession?.startOdometerKm == null) {
                            showStartPromptDialog = true
                        } else {
                            onStartClick()
                        }
                    }
                },
                modifier = Modifier
                    .size(140.dp)
                    .testTag("start_stop_button"),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = startButtonBgColor),
                elevation = ButtonDefaults.buttonElevation(
                    defaultElevation = 8.dp,
                    pressedElevation = 2.dp
                )
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (liveState.isTrackingActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = if (liveState.isTrackingActive) "STOP" else "START",
                        modifier = Modifier.size(48.dp),
                        tint = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (liveState.isTrackingActive) "STOP" else "START",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = 1.sp
                    )
                }
            }
        }

        // Dedykowany panel Pauzy i Oznaczania punktu na trasie
        if (liveState.isTrackingActive) {
            if (liveState.isPaused) {
                // Karta Aktywnej Pauzy z przyciskami "WZNÓW TRASĘ" i "ZAPISZ PUNKT"
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFFEF3C7),
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, Color(0xFFF59E0B)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pause_status_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PauseCircle,
                                contentDescription = null,
                                tint = Color(0xFFD97706),
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = "TRASA WSTRZYMANA (POSTÓJ)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color(0xFF92400E)
                            )
                        }
                        Text(
                            text = "Lokalizator jest na pauzie. Kilometry i czas jazdy nie są naliczane.",
                            fontSize = 12.sp,
                            color = Color(0xFF78350F),
                            textAlign = TextAlign.Center
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onResumeClick,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(48.dp)
                                    .testTag("resume_route_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("WZNÓW TRASĘ", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }

                            FilledTonalButton(
                                onClick = { showCheckpointDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("save_point_during_pause_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PinDrop,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Zapisz punkt", fontSize = 13.sp)
                            }
                        }
                    }
                }
            } else {
                // Przyciski w trakcie jazdy: PAUZA oraz JESTEM NA PUNKCIE
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { showPausePromptDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("pause_route_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("PAUZA", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }

                    Button(
                        onClick = { showCheckpointDialog = true },
                        modifier = Modifier
                            .weight(1.3f)
                            .height(50.dp)
                            .testTag("checkpoint_quick_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5)),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddLocationAlt,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("JESTEM NA PUNKCIE", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Karta: Pływający mini-pasek nad innymi aplikacjami (np. Mapy Google)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("floating_bar_card"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isFloatingBarActive) Color(0xFF0F172A) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .background(
                                if (isFloatingBarActive) Color(0xFF38BDF8).copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = null,
                            tint = if (isFloatingBarActive) Color(0xFF38BDF8) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Pływający mini-pasek",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isFloatingBarActive) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                            if (isFloatingBarActive) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = Color(0xFF10B981)
                                ) {
                                    Text(
                                        text = "WŁĄCZONY",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Mały widget z prędkością, pauzą i punktem unoszący się nad Mapami Google",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            color = if (isFloatingBarActive) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Switch(
                    checked = isFloatingBarActive,
                    onCheckedChange = {
                        val hasPermission = Settings.canDrawOverlays(context)
                        if (hasPermission) {
                            onToggleFloatingBar()
                        } else {
                            showOverlayPermissionDialog = true
                        }
                    },
                    modifier = Modifier.testTag("floating_bar_switch")
                )
            }
        }

        // Current Location Banner
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = "Lokalizacja",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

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
                            "Oczekiwanie na pozycję GPS..."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Karta Licznika Kilometrów (Odometer)
        ElevatedCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showOdometerDialog = true }
                .testTag("odometer_card"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.DirectionsCar,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Licznik kilometrów",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Stan początkowy i końcowy pojazdu",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showOdometerDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("edit_odometer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Wpisz", fontSize = 12.sp)
                    }
                }

                // Kafelek Start i Koniec
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Start Box
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "START LICZNIKA",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = activeSession?.startOdometerKm?.let { String.format(Locale.getDefault(), "%.1f km", it) } ?: "Brak wpisu",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (activeSession?.startOdometerKm != null) FontWeight.Bold else FontWeight.Normal,
                                color = if (activeSession?.startOdometerKm != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
                            )
                        }
                    }

                    // End Box
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "KONIEC LICZNIKA",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = activeSession?.endOdometerKm?.let { String.format(Locale.getDefault(), "%.1f km", it) } ?: "Brak wpisu",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (activeSession?.endOdometerKm != null) FontWeight.Bold else FontWeight.Normal,
                                color = if (activeSession?.endOdometerKm != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }

                // Dystans wg licznika oraz porównanie z GPS
                val odoDiff = activeSession?.odometerDistanceKm
                if (odoDiff != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF10B981).copy(alpha = 0.12f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Przejechano wg licznika:",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF047857)
                            )
                            Text(
                                text = String.format(Locale.getDefault(), "%.1f km", odoDiff),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF047857)
                            )
                        }
                    }
                }
            }
        }

        // Szybki punkt POI / Notatka na trasie
        OutlinedButton(
            onClick = { showAddWaypointDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_waypoint_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AddLocationAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Dodaj punkt / notatkę na trasie", fontWeight = FontWeight.SemiBold)
        }

        // Podsumowanie ruchu dnia (Daily Movement Summary Card)
        DayMovementSummaryCard(
            liveState = liveState,
            recentPoints = recentPoints,
            todayTrips = todayTrips,
            todayPlaces = todayPlaces,
            session = activeSession
        )

        // 6 Metrics Grid
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Czas trwania & Dystans
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Czas trwania",
                    value = durationFormatted,
                    icon = Icons.Default.HourglassTop,
                    accentColor = Color(0xFF3B82F6)
                )
                MetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Przebyty dystans",
                    value = distanceFormatted,
                    icon = Icons.Default.Route,
                    accentColor = Color(0xFF10B981)
                )
            }

            // Row 2: Aktualna prędkość & Odwiedzone miejsca
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Aktualna prędkość",
                    value = speedFormatted,
                    icon = Icons.Default.Speed,
                    accentColor = Color(0xFFF59E0B)
                )
                MetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Odwiedzone miejsca",
                    value = "${liveState.visitedPlacesCount}",
                    icon = Icons.Default.Place,
                    accentColor = Color(0xFF8B5CF6)
                )
            }

            // Row 3: Godzina rozpoczęcia & Ostatnia aktualizacja
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Rozpoczęto o",
                    value = startTimeFormatted,
                    icon = Icons.Default.Schedule,
                    accentColor = Color(0xFF06B6D4)
                )
                MetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Ostatnia aktualizacja",
                    value = lastUpdateFormatted,
                    icon = Icons.Default.Update,
                    accentColor = Color(0xFFEC4899)
                )
            }
        }

        // Test Movement Simulator Buttons (Convenient for testing in emulator)
        AnimatedVisibility(visible = liveState.isTrackingActive) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (recentPoints.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Navigation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "W emulatorze brak fizycznego ruchu GPS. Włącz symulację poniżej, aby rejestrować trasę!",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onSimulateClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("simulate_step_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AltRoute,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Krok (+35m)", fontSize = 13.sp)
                    }

                    Button(
                        onClick = onToggleAutoSimulate,
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("toggle_auto_simulate_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (liveState.isAutoSimulating) Color(0xFF16A34A) else MaterialTheme.colorScheme.secondary
                        )
                    ) {
                        Icon(
                            imageVector = if (liveState.isAutoSimulating) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (liveState.isAutoSimulating) "Symulacja: WŁ" else "Auto-symulacja",
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        // Map Section Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Mapa na żywo",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = "${recentPoints.size} punktów",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
            ) {
                IconButton(
                    onClick = { isMapExpanded = !isMapExpanded },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (isMapExpanded) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = if (isMapExpanded) "Zmniejsz mapę" else "Powiększ mapę",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Interactive Map
        TrackingMap(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isMapExpanded) 460.dp else 290.dp),
            points = recentPoints,
            places = todayPlaces,
            currentLatitude = liveState.currentLatitude,
            currentLongitude = liveState.currentLongitude,
            currentBearing = liveState.currentBearing,
            isTrackingActive = liveState.isTrackingActive,
            autoCenterOnCurrent = true,
            activeTargetPlaceId = navigationState.currentTargetPlace?.id,
            onUpdatePlaceName = onUpdatePlaceName
        )

        // Super Feature: HUD Cockpit Dashboard & Drive Telemetry Bar
        AnimatedVisibility(visible = liveState.isTrackingActive) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF0F172A)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.Start) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "KOKPIT TRASY NA ŻYWO",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF38BDF8),
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (liveState.isPaused) Color(0xFFD97706) else Color(0xFF16A34A)
                            ) {
                                Text(
                                    text = if (liveState.isPaused) "PAUZA" else "JAZDA",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = String.format(Locale.getDefault(), "%.0f", liveState.currentSpeedKmh),
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "km/h",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF94A3B8),
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "DYSTANS",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp
                            )
                            Text(
                                text = distanceFormatted,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF4ADE80)
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "CZAS JAZDY",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp
                            )
                            Text(
                                text = durationFormatted,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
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
                        tint = Color(0xFFD97706)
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
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5))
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
                    "Aby mały pasek z prędkością, pauzą i punktem mógł unosić się nad Mapami Google lub innymi aplikacjami, Android wymaga uprawnienia 'Wyświetlanie nad innymi aplikacjami'.\n\nKliknij 'Otwórz ustawienia', znajdź aplikację Dziennik Tras i włącz zezwolenie."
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
            text = { Text("Czy chcesz wpisać początkowy stan licznika kilometrów przed startem?") },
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
}

@Composable
fun MetricCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    icon: ImageVector,
    accentColor: Color
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
