package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DaySessionEntity
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import com.example.data.stats.DayActivityCalculator
import com.example.ui.theme.appColors
import java.util.Locale
import kotlin.math.max

/**
 * Ruch i aktywność jednego dnia (na pulpicie dla bieżącego dnia, w szczegółach dla każdego):
 * - dystans, czas w ruchu i na postojach, średnia i maksymalna prędkość,
 * - oś dnia: kiedy jechałeś (i czym), a kiedy stałeś,
 * - pierwszy i ostatni ruch, najdłuższy przejazd i najdłuższy postój,
 * - aktywność fizyczna (pieszo, rower), podział na środki transportu,
 * - czas jazdy w przedziałach prędkości (z punktów GPS).
 */
@Composable
fun DayMovementSummaryCard(
    modifier: Modifier = Modifier,
    liveState: LiveTrackingState,
    recentPoints: List<LocationPointEntity> = emptyList(),
    todayTrips: List<TripEntity> = emptyList(),
    todayPlaces: List<PlaceEntity> = emptyList(),
    session: DaySessionEntity? = null,
    title: String = "Ruch i aktywność dnia",
) {
    val pl = Locale("pl", "PL")
    val now = System.currentTimeMillis()
    val isLive = liveState.isTrackingActive && session?.endTime == null

    // Dystans
    val gpsDistanceMeters = when {
        liveState.totalDistanceMeters > 0 -> liveState.totalDistanceMeters
        session != null && session.totalDistanceMeters > 0 -> session.totalDistanceMeters
        todayTrips.isNotEmpty() -> todayTrips.sumOf { it.distanceMeters }
        else -> 0.0
    }
    val totalDistanceKm = gpsDistanceMeters / 1000.0

    // Czas nagrywania dnia
    val totalTrackingDurationMillis = when {
        liveState.trackingDurationMillis > 0 -> liveState.trackingDurationMillis
        session != null && session.endTime != null -> (session.endTime - session.startTime).coerceAtLeast(0)
        session != null -> (now - session.startTime).coerceAtLeast(0)
        else -> 0L
    }

    val activity = remember(todayTrips, todayPlaces, recentPoints, session?.startTime, session?.endTime, isLive) {
        DayActivityCalculator.compute(
            trips = todayTrips,
            places = todayPlaces,
            points = recentPoints,
            sessionStart = session?.startTime,
            sessionEnd = session?.endTime ?: if (isLive) System.currentTimeMillis() else null,
        )
    }
    val placesDurationMillis = todayPlaces.sumOf { (it.durationMinutes * 60_000L).coerceAtLeast(0) }

    val transitDurationMillis = when {
        activity.movingMillis > 0 -> activity.movingMillis
        totalTrackingDurationMillis > 0 && recentPoints.isNotEmpty() -> {
            // Bez gotowych przejazdów (np. trwający dzień) szacujemy czas ruchu z punktów
            val ratio = recentPoints.count { it.speed >= 1.0f }.toDouble() / recentPoints.size
            (totalTrackingDurationMillis * ratio.coerceIn(0.0, 1.0)).toLong()
        }
        totalTrackingDurationMillis > 0 -> max(0L, totalTrackingDurationMillis - placesDurationMillis)
        else -> 0L
    }
    val stationaryDurationMillis = max(0L, totalTrackingDurationMillis - transitDurationMillis)

    // Prędkość: średnia z dystansu i czasu przejazdów, maksimum z przejazdów albo punktów
    val avgSpeedKmh = when {
        activity.avgMovingKmh > 0 -> activity.avgMovingKmh
        transitDurationMillis > 60_000 -> totalDistanceKm / (transitDurationMillis / 3_600_000.0)
        else -> 0.0
    }
    val maxSpeedKmh = (
        todayTrips.filter { it.transportMode != "STATIONARY" }.maxOfOrNull { it.maxSpeedKmh }
            ?: ((recentPoints.maxOfOrNull { it.speed } ?: 0f) * 3.6)
        ).toDouble().takeIf { it <= DayActivityCalculator.MAX_PLAUSIBLE_KMH } ?: 0.0

    val tripsCount = if (todayTrips.isNotEmpty()) todayTrips.count { it.transportMode != "STATIONARY" } else session?.tripCount ?: 0
    val placesCount = if (todayPlaces.isNotEmpty()) todayPlaces.size else liveState.visitedPlacesCount

    val appColors = MaterialTheme.appColors

    AppCard(modifier = modifier.testTag("day_movement_summary_card")) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CardHeader(
                title = title,
                subtitle = session?.formattedDate ?: "Podsumowanie bieżącego dnia",
                icon = Icons.AutoMirrored.Filled.DirectionsRun,
                iconTint = MaterialTheme.colorScheme.primary,
                trailing = {
                    if (isLive) Pill(text = "Na żywo", color = appColors.success, leadingDot = true, pulsing = true)
                }
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SummaryHighlightTile(
                    modifier = Modifier.weight(1f),
                    title = "DYSTANS",
                    value = String.format(pl, "%.2f km", totalDistanceKm),
                    subtitle = session?.odometerDistanceKm?.let { String.format(pl, "Licznik: %.1f km", it) }
                        ?: "$tripsCount ${tripsWord(tripsCount)}",
                    icon = Icons.Default.Route,
                    accentColor = appColors.info
                )
                SummaryHighlightTile(
                    modifier = Modifier.weight(1f),
                    title = "W RUCHU",
                    value = durationText(transitDurationMillis),
                    subtitle = if (totalTrackingDurationMillis > 0) "z ${durationText(totalTrackingDurationMillis)} dnia" else "Czas jazdy i marszu",
                    icon = Icons.Default.DirectionsCar,
                    accentColor = appColors.success
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SummaryHighlightTile(
                    modifier = Modifier.weight(1f),
                    title = "POSTOJE",
                    value = durationText(stationaryDurationMillis),
                    subtitle = "$placesCount ${placesWord(placesCount)}",
                    icon = Icons.Default.PauseCircle,
                    accentColor = appColors.place
                )
                SummaryHighlightTile(
                    modifier = Modifier.weight(1f),
                    title = "ŚREDNIA W RUCHU",
                    value = String.format(pl, "%.0f km/h", avgSpeedKmh),
                    subtitle = String.format(pl, "Maks. %.0f km/h", maxSpeedKmh),
                    icon = Icons.Default.Speed,
                    accentColor = appColors.warning
                )
            }

            // Oś dnia albo (bez przejazdów i miejsc) sam podział ruch / postój
            if (activity.segments.isNotEmpty() && activity.dayEnd > activity.dayStart) {
                Column {
                    StatsSectionLabel("Oś dnia", trailing = "${clockOf(activity.dayStart)} – ${clockOf(activity.dayEnd)}")
                    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                    DayTimeline(activity)
                }
            } else if (totalTrackingDurationMillis > 0) {
                val transitPct = (transitDurationMillis * 100 / totalTrackingDurationMillis).toInt().coerceIn(0, 100)
                Column {
                    StatsSectionLabel("Podział czasu dnia", trailing = "ruch $transitPct% · postoje ${100 - transitPct}%")
                    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                    ShareBar(
                        listOf(
                            transitDurationMillis.toFloat() to appColors.success,
                            stationaryDurationMillis.toFloat() to appColors.place.copy(alpha = 0.55f)
                        )
                    )
                }
            }

            // Najważniejsze momenty dnia
            val hasFacts = activity.firstMove != null || activity.longestStop != null
            if (hasFacts) {
                Column(modifier = Modifier.testTag("day_facts")) {
                    if (activity.firstMove != null && activity.lastMove != null) {
                        FactRow(
                            Icons.Default.AccessTime, MaterialTheme.colorScheme.primary,
                            "Pierwszy i ostatni ruch",
                            "${clockOf(activity.firstMove)} – ${clockOf(activity.lastMove)}"
                        )
                    }
                    activity.longestTrip?.let { t ->
                        FactRow(
                            modeIcon(t.transportMode), modeColor(t.transportMode),
                            "Najdłuższy przejazd",
                            kmText(t.distanceMeters / 1000.0),
                            detail = "${clockOf(t.startTime)} – ${clockOf(t.endTime)} · ${durationText(t.endTime - t.startTime)}"
                        )
                    }
                    activity.longestStop?.let { p ->
                        FactRow(
                            Icons.Default.Place, appColors.place,
                            p.placeName.ifBlank { "Najdłuższy postój" },
                            durationText(p.durationMinutes * 60_000),
                            detail = "Najdłuższy postój · ${clockOf(p.arrivalTimestamp)} – ${clockOf(p.departureTimestamp)}"
                        )
                    }
                    if (activity.activeKm > 0.05) {
                        val walk = activity.modes.firstOrNull { it.mode == "WALK" }
                        val bike = activity.modes.firstOrNull { it.mode == "BICYCLE" }
                        FactRow(
                            Icons.Default.DirectionsWalk, appColors.success,
                            "Aktywność fizyczna",
                            durationText(activity.activeMillis),
                            detail = listOfNotNull(
                                walk?.let { "${kmText(it.km)} pieszo" },
                                bike?.let { "${kmText(it.km)} rowerem" }
                            ).joinToString(" · "),
                            modifier = Modifier.testTag("day_active")
                        )
                    }
                }
            }

            if (activity.modes.isNotEmpty()) {
                HorizontalDivider(color = appColors.cardBorder.copy(alpha = 0.6f))
                Column {
                    StatsSectionLabel("Czym się poruszałeś")
                    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                    ModeBreakdown(activity.modes)
                }
            }

            if (activity.speedBands.isNotEmpty()) {
                HorizontalDivider(color = appColors.cardBorder.copy(alpha = 0.6f))
                Column {
                    StatsSectionLabel("Profil prędkości", trailing = "czas jazdy")
                    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                    SpeedBandsView(activity.speedBands)
                }
            }
        }
    }
}

private fun placesWord(n: Int) = when {
    n == 1 -> "miejsce"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "miejsca"
    else -> "miejsc"
}

@Composable
private fun SummaryHighlightTile(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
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
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(imageVector = icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
            }
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
