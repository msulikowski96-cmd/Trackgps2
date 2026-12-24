package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.appColors
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.viewmodel.NavigationGuidanceState
import java.util.Locale

/**
 * Dedykowany panel nawigacji punkt po punkcie (Turn-by-turn waypoint guidance HUD).
 * Prowadzi kierowcę lub kuriera po najbardziej optymalnej trasie, informuje o odległości,
 * czasie dojazdu (ETA), kierunku azymutu oraz umożliwia płynne przechodzenie do kolejnych punktów
 * lub uruchomienie nawigacji w aplikacji OpenStreetMap (OsmAnd / Organic Maps).
 */
@Composable
fun PointByPointNavigationCard(
    modifier: Modifier = Modifier,
    navigationState: NavigationGuidanceState,
    currentBearing: Float = 0f,
    onNextStop: () -> Unit,
    onPrevStop: () -> Unit,
    onSelectStop: (Int) -> Unit,
    onStopRouteGuidance: () -> Unit,
    onReoptimizeRoute: () -> Unit,
    onOpenExternalMap: (Double, Double, String) -> Unit
) {
    if (!navigationState.isNavigating || navigationState.allStops.isEmpty()) return

    var isItineraryExpanded by remember { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "navPulse")
    val beaconScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beaconScale"
    )

    val currentTarget = navigationState.currentTargetPlace
    val distance = navigationState.distanceToTargetMeters
    val isArrived = distance != null && distance < 45.0

    val distanceText = when {
        distance == null -> "—"
        distance >= 1000 -> String.format(Locale.getDefault(), "%.1f km", distance / 1000.0)
        else -> "${distance.toInt()} m"
    }

    // Obliczenie względnego kąta strzałki względem aktualnego kierunku telefonu/pojazdu
    val relativeBearing = (navigationState.bearingToTarget - currentBearing + 360f) % 360f

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("point_by_point_navigation_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.hero),
        border = BorderStroke(1.5.dp, if (isArrived) MaterialTheme.appColors.heroSuccess else MaterialTheme.appColors.heroAccent.copy(alpha = 0.8f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Nagłówek statusu nawigacji
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .scale(if (isArrived) beaconScale else 1f)
                            .background(
                                if (isArrived) MaterialTheme.appColors.heroSuccess.copy(alpha = 0.25f) else MaterialTheme.appColors.heroAccent.copy(alpha = 0.25f),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Navigation,
                            contentDescription = null,
                            tint = if (isArrived) MaterialTheme.appColors.heroSuccess else MaterialTheme.appColors.heroAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Column {
                        Text(
                            text = "PROWADZENIE PUNKT PO PUNKCIE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.heroAccent,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = "Punkt ${navigationState.currentStopIndex + 1} z ${navigationState.totalStops}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.appColors.heroContent
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.appColors.heroControl
                ) {
                    Row(
                        modifier = Modifier
                            .clickable { onStopRouteGuidance() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Zakończ",
                            tint = MaterialTheme.appColors.heroDanger,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Zakończ",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.heroDanger
                        )
                    }
                }
            }

            // Karta Aktywnego Celu
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.appColors.heroControl,
                border = BorderStroke(1.dp, if (isArrived) MaterialTheme.appColors.heroSuccess else MaterialTheme.appColors.heroLine)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isArrived) MaterialTheme.appColors.heroSuccess.copy(alpha = 0.3f) else MaterialTheme.appColors.heroAccent.copy(alpha = 0.3f)
                        ) {
                            Text(
                                text = if (isArrived) "JESTEŚ U CELU" else "AKTYWNY CEL",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.appColors.heroContent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.appColors.heroContentMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (distance == null) "Czekam na GPS" else "ETA: ok. ${navigationState.trafficEta?.minutesToNext() ?: navigationState.estimatedTimeMinutes} min",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.heroContentMuted
                            )
                        }
                    }

                    // Nazwa punktu i adres
                    Text(
                        text = currentTarget?.placeName ?: "Punkt docelowy",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.heroContent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!currentTarget?.addressDetails.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Place,
                                contentDescription = null,
                                tint = MaterialTheme.appColors.heroContentMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = currentTarget?.addressDetails ?: "",
                                fontSize = 12.sp,
                                color = MaterialTheme.appColors.heroContent.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Telemetria: Dystans, Kierunek i Postęp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "DYSTANS",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.heroContentMuted
                            )
                            Text(
                                text = distanceText,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Black,
                                color = if (isArrived) MaterialTheme.appColors.heroSuccess else MaterialTheme.appColors.heroAccent
                            )
                        }

                        // Strzałka kierunkowa azymutu
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "KIERUNEK",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.heroContentMuted
                            )
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(MaterialTheme.appColors.hero, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Navigation,
                                    contentDescription = "Azymut celu",
                                    tint = MaterialTheme.appColors.heroAccent,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .rotate(relativeBearing)
                                )
                            }
                        }

                        // Odwiedzone punkty
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "ODWIEDZONE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.heroContentMuted
                            )
                            Text(
                                text = "${navigationState.completedStopIds.size} / ${navigationState.totalStops}",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.heroSuccess
                            )
                        }
                    }

                    if (!isArrived) navigationState.trafficEta?.let { TrafficEtaLines(it, onHero = true) }

                    if (isArrived) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.appColors.heroSuccess.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, MaterialTheme.appColors.heroSuccess),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.appColors.heroSuccess,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Dotarłeś do punktu! Kliknij poniżej, aby zatwierdzić.",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.appColors.heroSuccess
                                )
                            }
                        }
                    }
                }
            }

            // Wybrany punkt początkowy i końcowy; koniec można otworzyć w nawigacji
            navigationState.start?.let { EndpointLine("Początek", it.label, "nav_route_start") }
            navigationState.end?.let { end ->
                EndpointLine("Koniec", end.label, "nav_route_end") { onOpenExternalMap(end.latitude, end.longitude, end.label) }
            }

            // Główne przyciski nawigacyjne kierowcy
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Przycisk "ODWIEDZONO / NASTĘPNY PUNKT"
                Button(
                    onClick = onNextStop,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("nav_next_stop_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.appColors.heroSuccess, contentColor = MaterialTheme.appColors.hero),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (navigationState.currentStopIndex >= navigationState.totalStops - 1) "KONIEC TRASY" else "ODWIEDZONO",
                        maxLines = 1,
                        softWrap = false,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Otwórz w aplikacji OSM (turn-by-turn głosowa nawigacja zewnętrzna)
                Button(
                    onClick = {
                        if (currentTarget != null) {
                            onOpenExternalMap(currentTarget.latitude, currentTarget.longitude, currentTarget.placeName)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("nav_external_map_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.appColors.heroContent, contentColor = MaterialTheme.appColors.hero),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DirectionsCar,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Nawiguj", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                // Poprzedni punkt
                FilledTonalButton(
                    onClick = onPrevStop,
                    enabled = navigationState.currentStopIndex > 0,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nav_prev_stop_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Poprzedni",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Pasek narzędzi: Optymalizacja TSP oraz Harmonogram punktów
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Przycisk ponownej optymalizacji z bieżącej pozycji GPS
                OutlinedButton(
                    onClick = onReoptimizeRoute,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, MaterialTheme.appColors.heroAccent.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag("nav_reoptimize_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Route,
                        contentDescription = null,
                        tint = MaterialTheme.appColors.heroAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Ułóż od mojej pozycji",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.heroAccent
                    )
                }

                // Toggle harmonogramu
                Row(
                    modifier = Modifier
                        .clickable { isItineraryExpanded = !isItineraryExpanded }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Wszystkie punkty (${navigationState.allStops.size})",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.appColors.heroContentMuted
                    )
                    Icon(
                        imageVector = if (isItineraryExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.appColors.heroContentMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Rozwijana lista wszystkich punktów trasy z możliwością wyboru
            AnimatedVisibility(visible = isItineraryExpanded) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.appColors.heroControl,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Text(
                            text = "Kolejność przejazdu (dotknij punktu, aby go wybrać):",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.heroContentMuted,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            itemsIndexed(navigationState.allStops) { index, place ->
                                val isCurrent = (index == navigationState.currentStopIndex)
                                val isCompleted = navigationState.completedStopIds.contains(place.id)

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            when {
                                                isCurrent -> MaterialTheme.appColors.heroAccent.copy(alpha = 0.35f)
                                                isCompleted -> MaterialTheme.appColors.heroSuccess.copy(alpha = 0.3f).copy(alpha = 0.25f)
                                                else -> Color.Transparent
                                            }
                                        )
                                        .clickable { onSelectStop(index) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // Znacznik statusu punktu
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .background(
                                                when {
                                                    isCompleted -> MaterialTheme.appColors.heroSuccess
                                                    isCurrent -> MaterialTheme.appColors.heroAccent
                                                    else -> MaterialTheme.appColors.heroLine
                                                },
                                                CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isCompleted) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.appColors.heroContent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        } else {
                                            Text(
                                                text = "${index + 1}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.appColors.heroContent
                                            )
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = place.placeName,
                                            fontSize = 12.sp,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isCompleted) MaterialTheme.appColors.heroContentMuted else MaterialTheme.appColors.heroContent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!place.addressDetails.isNullOrBlank()) {
                                            Text(
                                                text = place.addressDetails,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.appColors.heroContentMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    if (isCurrent) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = MaterialTheme.appColors.heroAccent
                                        ) {
                                            Text(
                                                text = "CEL",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.appColors.heroContent,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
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
    }
}

@Composable
private fun EndpointLine(title: String, label: String, tag: String, onNavigate: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, fontSize = 12.sp, color = MaterialTheme.appColors.heroContentMuted, modifier = Modifier.width(64.dp))
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.appColors.heroContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (onNavigate != null) {
            TextButton(onClick = onNavigate, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.testTag("${tag}_navigate")) {
                Text("Nawiguj", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.appColors.heroAccent)
            }
        }
    }
}
