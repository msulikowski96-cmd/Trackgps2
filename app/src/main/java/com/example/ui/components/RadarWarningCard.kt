package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.AddAlert
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.safety.ActiveCameraAlert
import com.example.data.safety.AlertLevel
import com.example.ui.theme.HazardColors
import com.example.ui.theme.appColors
import java.util.Locale

private val pl = Locale("pl", "PL")

/**
 * Znak ograniczenia prędkości w europejskim standardzie (białe koło z czerwoną obwódką i czarnym tekstem).
 */
@Composable
fun EuropeanSpeedLimitSign(
    speedLimit: Int,
    modifier: Modifier = Modifier,
    sizeDp: Int = 44
) {
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color.White)
            .border(width = (sizeDp * 0.14f).dp, color = HazardColors.speedCamera, shape = CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "$speedLimit",
            fontWeight = FontWeight.ExtraBold,
            fontSize = (sizeDp * 0.40f).sp,
            color = Color.Black
        )
    }
}

/**
 * Karta ostrzeżeń drogowych na ekranie głównym.
 * W stanie spoczynku: informacja o aktywnym asystencie i liczbie fotoradarów w bazie + przycisk zgłoszenia.
 * W stanie wykrycia fotoradaru: pulsujący baner alarmowy ze znakiem prędkości, odległością i prędkością kierowcy.
 */
@Composable
fun RadarWarningCard(
    modifier: Modifier = Modifier,
    activeAlert: ActiveCameraAlert?,
    totalHazardsCount: Int,
    onReportClick: () -> Unit,
    onOpenRadarMap: () -> Unit = {}
) {
    val appColors = MaterialTheme.appColors

    if (activeAlert != null) {
        // --- AKTYWNY ALARM RADAROWY ---
        val infiniteTransition = rememberInfiniteTransition(label = "pulse_radar")
        val pulseAlpha by infiniteTransition.animateFloat(
            initialValue = 0.85f,
            targetValue = 0.2f,
            animationSpec = infiniteRepeatable(
                animation = tween(800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_alpha"
        )

        val isCritical = activeAlert.alertLevel == AlertLevel.CRITICAL
        val isSpeeding = activeAlert.isSpeeding

        val bannerBg = when {
            isSpeeding -> HazardColors.alertSpeeding
            isCritical -> HazardColors.alertCritical
            else -> HazardColors.alertNormal
        }

        val borderColor = when {
            isSpeeding -> HazardColors.alertSpeedingBorder.copy(alpha = pulseAlpha)
            isCritical -> HazardColors.alertCriticalBorder.copy(alpha = pulseAlpha)
            else -> HazardColors.alertNormalBorder
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = bannerBg,
            border = androidx.compose.foundation.BorderStroke(2.dp, borderColor),
            modifier = modifier
                .fillMaxWidth()
                .testTag("radar_alert_card")
                .clickable { onOpenRadarMap() }
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    EuropeanSpeedLimitSign(
                        speedLimit = activeAlert.speedLimit,
                        sizeDp = 48
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "🚨 ${activeAlert.hazard.displayLabel.uppercase()}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isSpeeding) HazardColors.alertSpeedingBorder else HazardColors.alertCriticalBorder
                            )
                        }

                        Text(
                            text = activeAlert.hazard.description,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = if (isSpeeding) {
                                "Zwolnij! Twoja prędkość: ${String.format(pl, "%.0f km/h", activeAlert.currentSpeedKmh)} (limit: ${activeAlert.speedLimit})"
                            } else {
                                "Prawidłowa prędkość: ${String.format(pl, "%.0f km/h", activeAlert.currentSpeedKmh)}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSpeeding) HazardColors.alertSpeedingBorder else MaterialTheme.appColors.heroSuccess,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // Odległość do fotoradaru
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSpeeding) HazardColors.speedCamera else HazardColors.alertDistance,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.3f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = String.format(pl, "%.0f", activeAlert.distanceMeters),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = "metrów",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
        }
    } else {
        // --- STAN SPOCZYNKU RADARU ---
        AppCard(
            modifier = modifier
                .fillMaxWidth()
                .testTag("radar_idle_card")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconBadge(
                    icon = Icons.Default.Security,
                    tint = appColors.success
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(appColors.success)
                        )
                        Text(
                            text = "Radar drogowy: Aktywny",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "$totalHazardsCount fotoradarów i stref OPP w bazie · Ostrzeganie na bieżąco",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalButton(
                    onClick = onReportClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("report_hazard_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AddAlert,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("+ Zgłoś", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
