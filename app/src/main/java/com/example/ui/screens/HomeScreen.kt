package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DaySessionEntity
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.ui.components.DayMovementSummaryCard
import com.example.ui.components.PointByPointNavigationCard
import com.example.ui.components.TrackingMap
import com.example.ui.viewmodel.NavigationGuidanceState
import java.util.Locale

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    liveState: LiveTrackingState,
    recentPoints: List<LocationPointEntity>,
    todayPlaces: List<PlaceEntity>,
    activeSession: DaySessionEntity?,
    isFloatingBarActive: Boolean,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onToggleFloatingBar: () -> Unit = {},
    onSimulateClick: () -> Unit = {},
    onToggleAutoSimulate: () -> Unit = {},
    onAddWaypoint: (name: String, category: String, note: String) -> Unit = { _, _, _ -> },
    onMarkCheckpoint: (name: String, category: String, note: String, shouldPause: Boolean) -> Unit = { _, _, _, _ -> },
    onUpdateOdometers: (startKm: Double?, endKm: Double?) -> Unit = { _, _ -> },
    onUpdatePlaceName: ((placeId: Long, newName: String) -> Unit)? = null,
    navigationState: NavigationGuidanceState = NavigationGuidanceState(),
    onNextStop: () -> Unit = {},
    onPrevStop: () -> Unit = {},
    onSelectStop: (Int) -> Unit = {},
    onStopRouteGuidance: () -> Unit = {},
    onReoptimizeRoute: () -> Unit = {},
    onOpenExternalMap: (Double, Double, String) -> Unit = { _, _, _ -> },
    onShareLiveLink: () -> Unit = {}
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var isMapExpanded by remember { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val distKm = liveState.totalDistanceMeters / 1000.0

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .verticalScroll(scrollState)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Map Container
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isMapExpanded) 400.dp else 220.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                TrackingMap(
                    modifier = Modifier.fillMaxSize(),
                    points = recentPoints,
                    places = todayPlaces,
                    currentLatitude = liveState.currentLatitude,
                    currentLongitude = liveState.currentLongitude,
                    activeTargetPlaceId = navigationState.currentTargetPlace?.id
                )

                IconButton(
                    onClick = { isMapExpanded = !isMapExpanded },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(Color(0xBB000000), CircleShape)
                ) {
                    Icon(
                        imageVector = if (isMapExpanded) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = "Powiększ mapę",
                        tint = Color.White
                    )
                }
            }
        }

        // Navigation Card if active
        if (navigationState.isNavigating) {
            PointByPointNavigationCard(
                navigationState = navigationState,
                currentBearing = liveState.currentBearing,
                onNextStop = onNextStop,
                onPrevStop = onPrevStop,
                onSelectStop = onSelectStop,
                onStopRouteGuidance = onStopRouteGuidance,
                onReoptimizeRoute = onReoptimizeRoute,
                onOpenExternalMap = onOpenExternalMap,
                onShareLiveLink = onShareLiveLink
            )
        }

        // Big Start / Stop Button
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 4.dp)
        ) {
            if (liveState.isTrackingActive) {
                Box(
                    modifier = Modifier
                        .size(160.dp)
                        .scale(pulseScale)
                        .background(Color(0xFFDC2626).copy(alpha = 0.15f), CircleShape)
                )
            }

            Button(
                onClick = {
                    if (liveState.isTrackingActive) {
                        onStopClick()
                    } else {
                        onStartClick()
                    }
                },
                modifier = Modifier
                    .size(140.dp)
                    .testTag("start_stop_button"),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (liveState.isTrackingActive) Color(0xFFDC2626) else Color(0xFF16A34A)
                )
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (liveState.isTrackingActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (liveState.isTrackingActive) "STOP" else "START",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        // Share Live Location Button
        OutlinedButton(
            onClick = onShareLiveLink,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFF0F172A)),
            border = BorderStroke(1.5.dp, Color(0xFF10B981)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .testTag("home_share_live_button")
        ) {
            Icon(
                imageVector = Icons.Default.Share,
                contentDescription = null,
                tint = Color(0xFF10B981),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "🌐 Udostępnij lokalizację na żywo",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF10B981)
            )
        }

        // Active Metrics Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = String.format(Locale.getDefault(), "%.1f km", distKm),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF38BDF8)
                    )
                    Text(text = "Dystans", fontSize = 12.sp, color = Color.Gray)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = String.format(Locale.getDefault(), "%.0f km/h", liveState.currentSpeedKmh),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF10B981)
                    )
                    Text(text = "Prędkość", fontSize = 12.sp, color = Color.Gray)
                }
            }
        }

        // Summary Card
        DayMovementSummaryCard(session = activeSession)
    }
}
