package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.appColors
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.location.TripAndPlaceDetector
import com.example.data.model.LocationPointEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

enum class ChartMetric {
    SPEED, ELEVATION
}

@Composable
fun RouteElevationAndSpeedChart(
    points: List<LocationPointEntity>,
    modifier: Modifier = Modifier
) {
    if (points.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Zbyt mało punktów GPS do wygenerowania wykresu",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    var selectedMetric by remember { mutableStateOf(ChartMetric.SPEED) }
    var touchFraction by remember { mutableFloatStateOf(-1f) }

    // Prepare point values
    val values: List<Float> = remember(points, selectedMetric) {
        when (selectedMetric) {
            ChartMetric.SPEED -> points.map { pt -> pt.speed * 3.6f }
            ChartMetric.ELEVATION -> points.map { pt -> (pt.altitude ?: 100.0).toFloat() }
        }
    }

    val maxVal = remember(values) { max(values.maxOrNull() ?: 10f, 1f) }
    val minVal = remember(values) {
        if (selectedMetric == ChartMetric.SPEED) 0f else min(values.minOrNull() ?: 0f, 0f)
    }
    val avgVal = remember(values) { if (values.isNotEmpty()) values.average().toFloat() else 0f }

    // Calculate cumulative distances
    val cumulativeDistances = remember(points) {
        val dists = mutableListOf(0.0)
        var total = 0.0
        for (i in 0 until points.size - 1) {
            total += TripAndPlaceDetector.calculateDistance(
                points[i].latitude, points[i].longitude,
                points[i + 1].latitude, points[i + 1].longitude
            )
            dists.add(total)
        }
        dists
    }

    // Advanced statistics calculation
    val elevationStats = remember(points) {
        var elevationGain = 0.0
        var elevationLoss = 0.0
        for (i in 0 until points.size - 1) {
            val alt1 = points[i].altitude ?: continue
            val alt2 = points[i + 1].altitude ?: continue
            val diff = alt2 - alt1
            if (diff > 0.5) elevationGain += diff
            else if (diff < -0.5) elevationLoss += -diff
        }
        Pair(elevationGain, elevationLoss)
    }

    val timeStats = remember(points) {
        var movingMillis = 0L
        var stoppedMillis = 0L
        for (i in 0 until points.size - 1) {
            val dt = points[i + 1].timestamp - points[i].timestamp
            if (dt in 1..300_000) {
                if (points[i].speed > 0.8f) {
                    movingMillis += dt
                } else {
                    stoppedMillis += dt
                }
            }
        }
        Pair(movingMillis, stoppedMillis)
    }

    val activeIndex = if (touchFraction in 0f..1f) {
        ((touchFraction * (points.size - 1)).toInt()).coerceIn(0, points.size - 1)
    } else null

    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Metric Switcher Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = selectedMetric == ChartMetric.SPEED,
                onClick = { selectedMetric = ChartMetric.SPEED },
                label = { Text("Prędkość (km/h)") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )

            FilterChip(
                selected = selectedMetric == ChartMetric.ELEVATION,
                onClick = { selectedMetric = ChartMetric.ELEVATION },
                label = { Text("Wysokość (m n.p.m.)") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Terrain,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            )
        }

        // Scrubbing Info Tooltip Card
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            if (activeIndex != null) {
                val pt = points[activeIndex]
                val currentDistKm = (cumulativeDistances.getOrNull(activeIndex) ?: 0.0) / 1000.0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Punkt na trasie: ${timeFormat.format(Date(pt.timestamp))}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Dystans: ${String.format(Locale.getDefault(), "%.2f km", currentDistKm)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        val metricText = when (selectedMetric) {
                            ChartMetric.SPEED -> String.format(Locale.getDefault(), "%.1f km/h", pt.speed * 3.6f)
                            ChartMetric.ELEVATION -> String.format(Locale.getDefault(), "%.0f m n.p.m.", pt.altitude ?: 0.0)
                        }
                        Text(
                            text = metricText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val subText = when (selectedMetric) {
                            ChartMetric.SPEED -> "Wysokość: ${String.format(Locale.getDefault(), "%.0f m", pt.altitude ?: 0.0)}"
                            ChartMetric.ELEVATION -> "Prędkość: ${String.format(Locale.getDefault(), "%.1f km/h", pt.speed * 3.6f)}"
                        }
                        Text(
                            text = subText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.TrendingUp,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Dotknij lub przeciągnij palcem po wykresie, aby sprawdzić punkt",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Custom Canvas Chart
        val lineColor = if (selectedMetric == ChartMetric.SPEED) MaterialTheme.appColors.info else MaterialTheme.appColors.success
        val surfaceColor = MaterialTheme.colorScheme.surface
        val gradientTop = lineColor.copy(alpha = 0.25f)
        val gradientBottom = lineColor.copy(alpha = 0.0f)
        val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 14.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = { offset ->
                            touchFraction = (offset.x / size.width).coerceIn(0f, 1f)
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            touchFraction = (offset.x / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = { touchFraction = -1f },
                        onDragCancel = { touchFraction = -1f }
                    ) { change, _ ->
                        touchFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val n = values.size

                if (n < 2) return@Canvas

                val range = (maxVal - minVal).coerceAtLeast(1f)

                // 1. Draw horizontal grid lines (0%, 50%, 100%)
                val gridLevels = listOf(0.0f, 0.5f, 1.0f)
                gridLevels.forEach { frac ->
                    val y = h - (h * frac)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                    )
                }

                // 2. Build smooth line path & gradient area path
                val linePath = Path()
                val fillPath = Path()

                fun getX(index: Int): Float = (index.toFloat() / (n - 1)) * w
                fun getY(index: Int): Float = h - (((values[index] - minVal) / range) * (h * 0.9f) + (h * 0.05f))

                linePath.moveTo(getX(0), getY(0))
                fillPath.moveTo(getX(0), h)
                fillPath.lineTo(getX(0), getY(0))

                for (i in 1 until n) {
                    val prevX = getX(i - 1)
                    val prevY = getY(i - 1)
                    val curX = getX(i)
                    val curY = getY(i)

                    // Cubic bezier smoothing
                    val cx1 = prevX + (curX - prevX) / 2f
                    val cy1 = prevY
                    val cx2 = prevX + (curX - prevX) / 2f
                    val cy2 = curY

                    linePath.cubicTo(cx1, cy1, cx2, cy2, curX, curY)
                    fillPath.cubicTo(cx1, cy1, cx2, cy2, curX, curY)
                }

                fillPath.lineTo(w, h)
                fillPath.close()

                // Draw gradient fill under the line
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(gradientTop, gradientBottom),
                        startY = 0f,
                        endY = h
                    )
                )

                // Draw main curve line
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )

                // 3. Draw average value dashed horizontal line
                val avgY = h - (((avgVal - minVal) / range) * (h * 0.9f) + (h * 0.05f))
                drawLine(
                    color = lineColor.copy(alpha = 0.5f),
                    start = Offset(0f, avgY),
                    end = Offset(w, avgY),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 6f), 0f)
                )

                // 4. Draw interactive cursor line if user is touching
                if (touchFraction in 0f..1f && activeIndex != null) {
                    val cursorX = getX(activeIndex)
                    val cursorY = getY(activeIndex)

                    // Vertical guideline
                    drawLine(
                        color = Color.DarkGray,
                        start = Offset(cursorX, 0f),
                        end = Offset(cursorX, h),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    )

                    // Highlight point dot with outer ring
                    drawCircle(
                        color = surfaceColor,
                        radius = 7.dp.toPx(),
                        center = Offset(cursorX, cursorY)
                    )
                    drawCircle(
                        color = lineColor,
                        radius = 5.dp.toPx(),
                        center = Offset(cursorX, cursorY)
                    )
                }
            }
        }

        // Statistics Summary Grid (4 Cards)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatMetricCard(
                modifier = Modifier.weight(1f),
                title = if (selectedMetric == ChartMetric.SPEED) "Prędkość maks" else "Wysokość maks",
                value = if (selectedMetric == ChartMetric.SPEED) {
                    String.format(Locale.getDefault(), "%.1f km/h", maxVal)
                } else {
                    String.format(Locale.getDefault(), "%.0f m n.p.m.", maxVal)
                },
                icon = if (selectedMetric == ChartMetric.SPEED) Icons.Default.Speed else Icons.Default.Terrain,
                accentColor = MaterialTheme.appColors.danger
            )

            StatMetricCard(
                modifier = Modifier.weight(1f),
                title = if (selectedMetric == ChartMetric.SPEED) "Średnia w ruchu" else "Średnia wys.",
                value = if (selectedMetric == ChartMetric.SPEED) {
                    String.format(Locale.getDefault(), "%.1f km/h", avgVal)
                } else {
                    String.format(Locale.getDefault(), "%.0f m", avgVal)
                },
                icon = Icons.Default.TrendingUp,
                accentColor = MaterialTheme.appColors.info
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val gainM = elevationStats.first
            val lossM = elevationStats.second
            StatMetricCard(
                modifier = Modifier.weight(1f),
                title = "Wznios / Spadek",
                value = "+${gainM.toInt()} m / -${lossM.toInt()} m",
                icon = Icons.Default.Landscape,
                accentColor = MaterialTheme.appColors.success
            )

            val movingMin = timeStats.first / (1000 * 60)
            val stopMin = timeStats.second / (1000 * 60)
            StatMetricCard(
                modifier = Modifier.weight(1f),
                title = "Ruch / Postój",
                value = "${movingMin} min / ${stopMin} min",
                icon = Icons.Default.PlayCircle,
                accentColor = MaterialTheme.appColors.place
            )
        }
    }
}

@Composable
private fun StatMetricCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(accentColor.copy(alpha = 0.15f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = accentColor
                )
            }

            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
