package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.CarRepair
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.traffic.IncidentAhead
import com.example.data.traffic.RoadIncident
import com.example.data.traffic.RoadPath
import com.example.ui.theme.HazardColors
import kotlin.math.roundToInt

internal fun incidentIcon(kind: RoadIncident.Kind): ImageVector = when (kind) {
    RoadIncident.Kind.ACCIDENT -> Icons.Default.CarCrash
    RoadIncident.Kind.LANE_CLOSED, RoadIncident.Kind.ROAD_CLOSED -> Icons.Default.Block
    RoadIncident.Kind.ROAD_WORKS -> Icons.Default.Construction
    RoadIncident.Kind.FLOODING -> Icons.Default.WaterDrop
    RoadIncident.Kind.BROKEN_VEHICLE -> Icons.Default.CarRepair
    RoadIncident.Kind.DANGER -> Icons.Default.ReportProblem
}

/** Odległość zaokrąglona, żeby napis nie migał podczas jazdy. */
internal fun incidentHeadline(ahead: IncidentAhead): String {
    val rounded = (ahead.meters / 50.0).roundToInt() * 50
    return if (rounded < 50) ahead.incident.kind.label else "${ahead.incident.kind.label} za ${formatDistance(rounded.toDouble())}"
}

/** Ostrzeżenie o zdarzeniu na naszej trasie; wygląda jak ostrzeżenie o fotoradarze. */
@Composable
fun IncidentAheadCard(ahead: IncidentAhead, modifier: Modifier = Modifier, onDismiss: (() -> Unit)? = null) {
    val kind = ahead.incident.kind
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (kind.major) HazardColors.alertCritical else HazardColors.alertNormal,
        border = BorderStroke(2.dp, if (kind.major) HazardColors.alertCriticalBorder else HazardColors.alertNormalBorder),
        modifier = modifier.fillMaxWidth().testTag("incident_ahead_card")
    ) {
        Row(
            Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = if (onDismiss != null) 4.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.size(44.dp).background(HazardColors.forIncident(kind), CircleShape), contentAlignment = Alignment.Center) {
                Icon(incidentIcon(kind), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(incidentHeadline(ahead), style = MaterialTheme.typography.titleMedium, color = Color.White)
                ahead.incident.details.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f),
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("incident_dismiss")) {
                    Icon(Icons.Default.Close, contentDescription = "Ukryj ostrzeżenie", tint = Color.White)
                }
            }
        }
    }
}

/** Prędkość, a obok znak z ograniczeniem, gdy jest znane. */
@Composable
fun SpeedWithLimit(speedKmh: Double, limit: Int?, tooFast: Boolean) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SpeedBubble(speedKmh, tooFast = tooFast || RoadPath.isTooFast(speedKmh, limit))
        if (limit != null) SpeedLimitSign(limit, 46)
    }
}

@Composable
fun SpeedLimitSign(limit: Int, sizeDp: Int, modifier: Modifier = Modifier) = EuropeanSpeedLimitSign(
    speedLimit = limit,
    sizeDp = sizeDp,
    modifier = modifier.testTag("speed_limit_sign").semantics { contentDescription = "Ograniczenie prędkości $limit" }
)
