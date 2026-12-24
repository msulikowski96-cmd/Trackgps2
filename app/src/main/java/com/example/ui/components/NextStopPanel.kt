package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.LiveTrackingState
import com.example.data.model.PlaceEntity
import com.example.data.navigation.RouteOptimizer
import com.example.data.traffic.TrafficEta
import com.example.ui.theme.appColors
import com.example.ui.viewmodel.NavigationGuidanceState
import com.example.ui.viewmodel.RouteTodayState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Najbliższy punkt dla górnego panelu: z wklejonych adresów albo z trasy wybranej na dziś. */
data class NextStopInfo(
    val id: Long?,
    /** null = wszystkie punkty zaliczone. */
    val name: String?,
    val distanceMeters: Double?,
    /** Kierunek do punktu względem północy. */
    val bearing: Float?,
    /** Szacunek bez ruchu na żywo. */
    val minutes: Int? = null,
    val traffic: TrafficEta? = null,
    val done: Int = 0,
    val total: Int = 0
)

internal fun nextStopInfo(
    navigation: NavigationGuidanceState,
    route: RouteTodayState?,
    routePlaces: List<PlaceEntity>,
    live: LiveTrackingState
): NextStopInfo? {
    if (navigation.isNavigating) {
        val target = navigation.currentTargetPlace
        return NextStopInfo(
            id = target?.id,
            name = target?.placeName,
            distanceMeters = navigation.distanceToTargetMeters,
            bearing = navigation.bearingToTarget.takeIf { navigation.distanceToTargetMeters != null },
            minutes = navigation.estimatedTimeMinutes.takeIf { it > 0 },
            traffic = navigation.trafficEta,
            done = navigation.completedStopIds.size,
            total = navigation.totalStops
        )
    }
    if (route == null || route.total == 0) return null
    val place = routePlaces.firstOrNull { it.id == route.nextStopId }
    val lat = live.currentLatitude
    val lon = live.currentLongitude
    return NextStopInfo(
        id = route.nextStopId,
        name = route.nextStopName,
        distanceMeters = route.nextStopDistanceMeters,
        bearing = if (place != null && lat != null && lon != null && route.nextStopDistanceMeters != null) {
            RouteOptimizer.calculateBearing(lat, lon, place.latitude, place.longitude)
        } else null,
        traffic = route.trafficEta,
        done = route.visited,
        total = route.total
    )
}

/** Najbliższy punkt na granatowym panelu: kierunek, odległość, nazwa i godzina dojazdu. */
@Composable
fun NextStopContent(info: NextStopInfo, currentBearing: Float) {
    val c = MaterialTheme.appColors
    val time = remember { SimpleDateFormat("H:mm", Locale.getDefault()) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.testTag("next_stop_panel")
    ) {
        Icon(
            imageVector = when {
                info.name == null -> Icons.Default.CheckCircle
                info.bearing == null -> Icons.Default.Place
                else -> Icons.Default.Navigation
            },
            contentDescription = null,
            tint = c.heroAccent,
            modifier = Modifier.size(40.dp).then(
                if (info.name != null && info.bearing != null) Modifier.rotate(info.bearing - currentBearing) else Modifier
            )
        )
        Column(Modifier.weight(1f)) {
            val distance = info.distanceMeters?.takeIf { info.name != null }
            Text(
                text = when {
                    info.name == null -> "Trasa zrobiona"
                    distance != null -> formatDistance(distance)
                    else -> "Najbliższy punkt"
                },
                style = if (distance != null) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleMedium,
                color = c.heroContent,
                maxLines = 1
            )
            Text(
                text = info.name ?: "Zaliczone ${info.done} z ${info.total}",
                style = MaterialTheme.typography.bodyLarge,
                color = c.heroContentMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        val eta = info.traffic?.takeIf { info.name != null }
        if (eta != null) {
            Column(horizontalAlignment = Alignment.End) {
                Text(time.format(Date(eta.arrivalAt)), style = MaterialTheme.typography.titleLarge, color = c.heroContent, maxLines = 1)
                Text(
                    text = if (eta.delayToNextMinutes > 0) "ruch +${formatDriving(eta.delayToNextMinutes)}" else "droga wolna",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (eta.delayToNextMinutes > 0) c.heroWarning else c.heroSuccess,
                    maxLines = 1
                )
            }
        } else if (info.minutes != null && info.name != null) {
            Text("ok. ${formatDriving(info.minutes)}", style = MaterialTheme.typography.titleMedium, color = c.heroContent, maxLines = 1)
        }
    }
}
