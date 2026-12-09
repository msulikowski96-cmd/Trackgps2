package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.stats.DrivingScore
import com.example.data.stats.DrivingScoreCalculator
import com.example.ui.theme.appColors
import java.util.Locale

/** Kolor oceny: zielony ≥ 75, żółty ≥ 60, czerwony poniżej. */
@Composable
fun drivingScoreColor(score: Int): Color {
    val c = MaterialTheme.appColors
    return when {
        score >= 75 -> c.success
        score >= 60 -> c.warning
        else -> c.danger
    }
}

/** Pierścień z oceną 0–100 w środku. */
@Composable
fun ScoreRing(score: Int, size: Dp = 76.dp, stroke: Dp = 8.dp) {
    val color = drivingScoreColor(score)
    val track = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val sw = stroke.toPx()
            val arcSize = Size(this.size.width - sw, this.size.height - sw)
            val topLeft = Offset(sw / 2, sw / 2)
            drawArc(track, -90f, 360f, false, topLeft, arcSize, style = Stroke(sw))
            drawArc(color, -90f, 360f * score / 100f, false, topLeft, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
        }
        Text(
            "$score",
            style = if (size >= 64.dp) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Karta „Styl jazdy”: ocena 0–100, co ją obniżyło i jedna podpowiedź.
 * [score] null = za mało jazdy, żeby ocenić.
 */
@Composable
fun DrivingScoreCard(score: DrivingScore?, modifier: Modifier = Modifier, title: String = "Styl jazdy") {
    val appColors = MaterialTheme.appColors
    AppCard(modifier = modifier.testTag("driving_score_card")) {
        if (score == null) {
            CardHeader(
                title = title,
                subtitle = "Ocenimy jazdę po przejechaniu co najmniej 1 km",
                icon = Icons.Default.Verified,
                iconTint = appColors.success
            )
            return@AppCard
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScoreRing(score.score)
            Column(modifier = Modifier.padding(start = 16.dp).weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    score.label,
                    style = MaterialTheme.typography.titleLarge,
                    color = drivingScoreColor(score.score),
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    score.tip,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScoreFact(Icons.Default.TrendingDown, "${score.harshBrakings}", "gwałt. hamowania",
                if (score.harshBrakings > 0) appColors.danger else appColors.success, Modifier.weight(1f))
            ScoreFact(Icons.Default.TrendingUp, "${score.harshAccelerations}", "gwałt. przyspieszenia",
                if (score.harshAccelerations > 0) appColors.warning else appColors.success, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScoreFact(Icons.Default.Speed, String.format(Locale("pl", "PL"), "%.0f km/h", score.maxSpeedKmh), "najwyższa prędkość",
                if (score.maxSpeedKmh > DrivingScoreCalculator.VERY_HIGH_SPEED_KMH) appColors.danger else appColors.info,
                Modifier.weight(1f))
            ScoreFact(Icons.Default.Bedtime, minutes(score.nightSeconds), "jazdy nocą",
                MaterialTheme.colorScheme.primary, Modifier.weight(1f))
        }
        if (score.highSpeedSeconds > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Powyżej ${DrivingScoreCalculator.VERY_HIGH_SPEED_KMH} km/h: ${minutes(score.highSpeedSeconds)}",
                style = MaterialTheme.typography.bodySmall,
                color = appColors.danger
            )
        }
    }
}

@Composable
private fun ScoreFact(icon: ImageVector, value: String, label: String, tint: Color, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun minutes(seconds: Long): String {
    val m = seconds / 60
    return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
}
