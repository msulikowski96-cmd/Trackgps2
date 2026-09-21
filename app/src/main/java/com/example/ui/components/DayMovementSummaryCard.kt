package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DaySessionEntity
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TransportMode
import com.example.data.model.TripEntity
import java.util.Locale
import kotlin.math.max

/**
 * Karta podsumowania aktywności i ruchu dnia na pulpicie (Dashboard).
 * Wyświetla kluczowe statystyki:
 * - Łączny przebyty dystans (GPS / Licznik km),
 * - Czas spędzony w ruchu / tranzycie (Time in transit),
 * - Czas na postojach / w odwiedzonych miejscach,
 * - Średnią i maksymalną prędkość podróży,
 * - Liczbę zarejestrowanych odcinków podróży i miejsc,
 * - Wizualny podział czasu ruchu i postoju oraz podział na środki transportu.
 */
@Composable
fun DayMovementSummaryCard(
    modifier: Modifier = Modifier,
    liveState: LiveTrackingState,
    recentPoints: List<LocationPointEntity> = emptyList(),
    todayTrips: List<TripEntity> = emptyList(),
    todayPlaces: List<PlaceEntity> = emptyList(),
    session: DaySessionEntity? = null
) {
    // 1. Łączny dystans
    val gpsDistanceMeters = when {
        liveState.totalDistanceMeters > 0 -> liveState.totalDistanceMeters
        session != null && session.totalDistanceMeters > 0 -> session.totalDistanceMeters
        todayTrips.isNotEmpty() -> todayTrips.sumOf { it.distanceMeters }
        else -> 0.0
    }
    val totalDistanceKm = gpsDistanceMeters / 1000.0
    val totalDistanceFormatted = String.format(Locale.getDefault(), "%.2f km", totalDistanceKm)

    // 2. Czas w ruchu / tranzycie (Transit time) oraz Czas postoju (Stationary time)
    val totalTrackingDurationMillis = when {
        liveState.trackingDurationMillis > 0 -> liveState.trackingDurationMillis
        session != null && session.endTime != null -> (session.endTime - session.startTime).coerceAtLeast(0)
        session != null -> (System.currentTimeMillis() - session.startTime).coerceAtLeast(0)
        else -> 0L
    }

    // Czas trwania zidentyfikowanych podróży (Trips)
    val tripsDurationMillis = todayTrips.sumOf { (it.endTime - it.startTime).coerceAtLeast(0) }
    val placesDurationMillis = todayPlaces.sumOf { (it.durationMinutes * 60 * 1000L).coerceAtLeast(0) }

    val transitDurationMillis = remember(totalTrackingDurationMillis, tripsDurationMillis, placesDurationMillis, recentPoints) {
        when {
            tripsDurationMillis > 0 -> tripsDurationMillis
            totalTrackingDurationMillis > 0 -> {
                // Jeśli brak gotowych obiektów Trip (np. trwająca sesja), szacujemy czas ruchu
                if (recentPoints.isNotEmpty()) {
                    val movingPoints = recentPoints.count { it.speed >= 1.0f }
                    val ratio = (movingPoints.toDouble() / recentPoints.size).coerceIn(0.0, 1.0)
                    (totalTrackingDurationMillis * ratio).toLong()
                } else {
                    max(0L, totalTrackingDurationMillis - placesDurationMillis)
                }
            }
            else -> 0L
        }
    }

    val stationaryDurationMillis = max(0L, totalTrackingDurationMillis - transitDurationMillis)

    // Formatowanie czasów
    val transitFormatted = formatDuration(transitDurationMillis)
    val stationaryFormatted = formatDuration(stationaryDurationMillis)
    val totalDurationFormatted = formatDuration(totalTrackingDurationMillis)

    // 3. Statystyki prędkości
    val (avgTransitSpeedKmh, maxTransitSpeedKmh) = remember(todayTrips, recentPoints, transitDurationMillis, totalDistanceKm) {
        if (todayTrips.isNotEmpty()) {
            val avg = todayTrips.map { it.avgSpeedKmh }.filter { it > 0 }.average().takeIf { !it.isNaN() } ?: 0.0
            val max = todayTrips.maxOfOrNull { it.maxSpeedKmh } ?: 0.0
            Pair(avg, max)
        } else if (recentPoints.isNotEmpty()) {
            val movingPoints = recentPoints.filter { it.speed > 0.5f }
            val avg = if (movingPoints.isNotEmpty()) {
                movingPoints.map { it.speed * 3.6 }.average()
            } else if (transitDurationMillis > 0) {
                val hours = transitDurationMillis / (1000.0 * 3600.0)
                if (hours > 0) totalDistanceKm / hours else 0.0
            } else 0.0
            val max = (recentPoints.maxOfOrNull { it.speed } ?: 0f) * 3.6
            Pair(avg, max.toDouble())
        } else {
            Pair(0.0, 0.0)
        }
    }

    // 4. Liczba odcinków podróży i miejsc
    val tripsCount = if (todayTrips.isNotEmpty()) todayTrips.size else session?.tripCount ?: 0
    val placesCount = if (todayPlaces.isNotEmpty()) todayPlaces.size else liveState.visitedPlacesCount

    // Proporcje do paska czasu
    val transitFraction = if (totalTrackingDurationMillis > 0) {
        (transitDurationMillis.toFloat() / totalTrackingDurationMillis.toFloat()).coerceIn(0.05f, 0.95f)
    } else 0.5f
    val stationaryFraction = 1f - transitFraction

    ElevatedCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("day_movement_summary_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Nagłówek karty z ikoną i odznaką statusu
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
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.DirectionsRun,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Ruch i aktywność dnia",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = session?.formattedDate ?: "Podsumowanie bieżącego dnia",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (liveState.isTrackingActive) Color(0xFF10B981).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = if (liveState.isTrackingActive) "Na żywo" else "Podsumowanie",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (liveState.isTrackingActive) Color(0xFF047857) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            // Główne kafelki kluczowych statystyk (Dystans & Czas w tranzycie)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Dystans całkowity
                SummaryHighlightTile(
                    modifier = Modifier.weight(1f),
                    title = "ŁĄCZNY DYSTANS",
                    value = totalDistanceFormatted,
                    subtitle = session?.odometerDistanceKm?.let {
                        String.format(Locale.getDefault(), "Licznik: %.1f km", it)
                    } ?: "Trasa GPS",
                    icon = Icons.Default.Route,
                    accentColor = Color(0xFF2563EB),
                    backgroundColor = Color(0xFF2563EB).copy(alpha = 0.08f)
                )

                // 2. Czas w ruchu / tranzycie
                SummaryHighlightTile(
                    modifier = Modifier.weight(1f),
                    title = "CZAS W RUCHU",
                    value = transitFormatted,
                    subtitle = "Aktywny tranzyt",
                    icon = Icons.Default.DirectionsCar,
                    accentColor = Color(0xFF059669),
                    backgroundColor = Color(0xFF059669).copy(alpha = 0.08f)
                )
            }

            // Druga linia: Czas postojów & Średnia prędkość w ruchu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Czas na postojach
                SummaryHighlightTile(
                    modifier = Modifier.weight(1f),
                    title = "CZAS NA POSTOJACH",
                    value = stationaryFormatted,
                    subtitle = "$placesCount ${if (placesCount == 1) "miejsce" else if (placesCount in 2..4) "miejsca" else "miejsc"}",
                    icon = Icons.Default.PauseCircle,
                    accentColor = Color(0xFF7C3AED),
                    backgroundColor = Color(0xFF7C3AED).copy(alpha = 0.08f)
                )

                // Średnia prędkość w ruchu
                SummaryHighlightTile(
                    modifier = Modifier.weight(1f),
                    title = "ŚREDNIA W RUCHU",
                    value = String.format(Locale.getDefault(), "%.1f km/h", avgTransitSpeedKmh),
                    subtitle = String.format(Locale.getDefault(), "Maks: %.1f km/h", maxTransitSpeedKmh),
                    icon = Icons.Default.Speed,
                    accentColor = Color(0xFFD97706),
                    backgroundColor = Color(0xFFD97706).copy(alpha = 0.08f)
                )
            }

            // Wizualny pasek proporcji czasu: Ruch vs Postój
            if (totalTrackingDurationMillis > 0) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Podział czasu dnia ($totalDurationFormatted)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Ruch ${(transitFraction * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF059669)
                            )
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                            Text(
                                text = "Postoje ${(stationaryFraction * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF7C3AED)
                            )
                        }
                    }

                    // Pasek segmentowy
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(transitFraction)
                                .height(8.dp)
                                .background(Color(0xFF059669))
                        )
                        Box(
                            modifier = Modifier
                                .weight(stationaryFraction)
                                .height(8.dp)
                                .background(Color(0xFF7C3AED))
                        )
                    }
                }
            }

            // Podział wg środków transportu (jeśli wykryto przejazdy)
            if (todayTrips.isNotEmpty()) {
                val tripsByMode = todayTrips.groupBy { TransportMode.fromString(it.transportMode) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tripsByMode.forEach { (mode, tripsList) ->
                        val modeDistKm = tripsList.sumOf { it.distanceMeters } / 1000.0
                        val modeDurationMin = tripsList.sumOf { (it.endTime - it.startTime) / (60 * 1000L) }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = when (mode) {
                                        TransportMode.WALK -> Icons.Default.DirectionsWalk
                                        TransportMode.BICYCLE -> Icons.Default.DirectionsBike
                                        TransportMode.CAR -> Icons.Default.DirectionsCar
                                        TransportMode.STATIONARY -> Icons.Default.PauseCircle
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = when (mode) {
                                        TransportMode.WALK -> Color(0xFF059669)
                                        TransportMode.BICYCLE -> Color(0xFFD97706)
                                        TransportMode.CAR -> Color(0xFF2563EB)
                                        TransportMode.STATIONARY -> Color(0xFF6B7280)
                                    }
                                )
                                Column {
                                    Text(
                                        text = String.format(Locale.getDefault(), "%.1f km", modeDistKm),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${modeDurationMin}m ${mode.labelPl.lowercase()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryHighlightTile(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    backgroundColor: Color
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = backgroundColor
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatDuration(millis: Long): String {
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes} min"
        totalSeconds > 0 -> "${totalSeconds}s"
        else -> "0 min"
    }
}
