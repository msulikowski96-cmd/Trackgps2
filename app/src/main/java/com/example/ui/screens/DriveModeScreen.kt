package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.LiveTrackingState
import com.example.data.stats.DrivingScoreCalculator
import com.example.ui.theme.HazardColors
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.appColors
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private val pl = Locale("pl", "PL")

/**
 * Tryb jazdy: pełnoekranowy licznik do uchwytu w aucie. Ekran nie gaśnie, zawsze ciemne kolory,
 * w poziomie licznik i liczby obok siebie. „Lustro” odwraca obraz do odbicia w przedniej szybie (HUD).
 */
@Composable
fun DriveModeScreen(
    liveState: LiveTrackingState,
    onClose: () -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCheckpoint: () -> Unit,
    activeAlert: com.example.data.safety.ActiveCameraAlert? = null,
    onReportHazard: () -> Unit = {},
    speedLimit: Int? = null,
    incidentAhead: com.example.data.traffic.IncidentAhead? = null
) {
    // Ekran nie gaśnie, dopóki tryb jazdy jest otwarty
    val view = LocalView.current
    DisposableEffect(Unit) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before }
    }
    BackHandler(onBack = onClose)
    var mirror by rememberSaveable { mutableStateOf(false) }

    MyApplicationTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize().testTag("drive_mode")) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(16.dp)
            ) {
                val landscape = maxWidth > maxHeight
                Column(Modifier.fillMaxSize()) {
                    TopBar(
                        state = liveState,
                        mirror = mirror,
                        onToggleMirror = { mirror = !mirror },
                        onReportHazard = onReportHazard,
                        onClose = onClose
                    )

                    // Baner ostrzegawczy o fotoradarze w trybie jazdy
                    if (activeAlert != null) {
                        Spacer(Modifier.height(8.dp))
                        DriveModeRadarAlert(activeAlert = activeAlert)
                    } else if (incidentAhead != null) {
                        Spacer(Modifier.height(8.dp))
                        com.example.ui.components.IncidentAheadCard(incidentAhead)
                    }

                    val mirrored = Modifier.graphicsLayer { scaleX = if (mirror) -1f else 1f }
                    if (landscape) {
                        Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f).fillMaxHeight().then(mirrored), contentAlignment = Alignment.Center) {
                                Speedometer(liveState, speedLimit, fitHeight = true)
                            }
                            Column(Modifier.weight(1f).then(mirrored), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                DriveStats(liveState)
                                if (!mirror) DriveButtons(liveState, onStart, onPause, onResume, onCheckpoint)
                            }
                        }
                    } else {
                        Box(Modifier.weight(1f).fillMaxWidth().then(mirrored), contentAlignment = Alignment.Center) {
                            Speedometer(liveState, speedLimit, fitHeight = false)
                        }
                        Box(mirrored) { DriveStats(liveState) }
                        Spacer(Modifier.height(16.dp))
                        if (!mirror) DriveButtons(liveState, onStart, onPause, onResume, onCheckpoint)
                    }
                }
            }
        }
    }
}

@Composable
internal fun DriveModeRadarAlert(activeAlert: com.example.data.safety.ActiveCameraAlert) {
    val isSpeeding = activeAlert.isSpeeding
    val bg = if (isSpeeding) HazardColors.alertSpeeding else HazardColors.alertNormal
    val border = if (isSpeeding) HazardColors.alertSpeedingBorder else HazardColors.alertNormalBorder

    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        color = bg,
        border = androidx.compose.foundation.BorderStroke(2.dp, border),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            com.example.ui.components.EuropeanSpeedLimitSign(
                speedLimit = activeAlert.speedLimit,
                sizeDp = 38
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "🚨 ${activeAlert.hazard.displayLabel} za ${String.format(pl, "%.0f m", activeAlert.distanceMeters)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isSpeeding) HazardColors.alertSpeedingBorder else HazardColors.alertCriticalBorder
                )
                Text(
                    text = if (isSpeeding) "Zwolnij! Limit ${activeAlert.speedLimit} km/h" else activeAlert.hazard.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TopBar(
    state: LiveTrackingState,
    mirror: Boolean,
    onToggleMirror: () -> Unit,
    onReportHazard: () -> Unit,
    onClose: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val (label, color) = when {
        state.isTrackingActive && state.isPaused -> "PAUZA" to appColors.warning
        state.isTrackingActive -> "W TRASIE" to appColors.success
        else -> "GOTOWY" to MaterialTheme.colorScheme.outline
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(color, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("drive_status"))
            }
        }
        Text(
            state.currentAddress ?: "",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp).weight(1f)
        )
        IconButton(onClick = onReportHazard, modifier = Modifier.testTag("drive_report_hazard")) {
            Icon(
                Icons.Default.AddLocationAlt,
                contentDescription = "Zgłoś zagrożenie na trasie",
                tint = MaterialTheme.colorScheme.primary
            )
        }
        IconButton(onClick = onToggleMirror, modifier = Modifier.testTag("drive_mirror")) {
            Icon(Icons.Default.Flip, contentDescription = if (mirror) "Wyłącz lustro" else "Lustro do odbicia w szybie (HUD)",
                tint = if (mirror) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onClose, modifier = Modifier.testTag("drive_close")) {
            Icon(Icons.Default.Close, contentDescription = "Zamknij tryb jazdy", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Łuk prędkościomierza 240° z podziałką, kolor zależny od prędkości. */
@Composable
private fun Speedometer(state: LiveTrackingState, limit: Int?, fitHeight: Boolean) {
    val speed = state.currentSpeedKmh.coerceAtLeast(0.0)
    val tooFast = com.example.data.traffic.RoadPath.isTooFast(speed, limit)
    val maxScale = if (speed > 150) 220.0 else 160.0
    val appColors = MaterialTheme.appColors
    val arcColor = when {
        tooFast || speed > DrivingScoreCalculator.VERY_HIGH_SPEED_KMH -> appColors.danger
        speed > 120 -> appColors.warning
        else -> MaterialTheme.colorScheme.primary
    }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    // Kwadrat dopasowany do krótszego boku: w poziomie do wysokości, w pionie do szerokości
    val square = if (fitHeight) Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true)
    else Modifier.fillMaxWidth().aspectRatio(1f)
    Box(square.padding(8.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().testTag("drive_gauge")) {
            val stroke = size.minDimension * 0.07f
            val inset = stroke / 2 + size.minDimension * 0.06f
            val arcSize = Size(size.width - 2 * inset, size.height - 2 * inset)
            val topLeft = Offset(inset, inset)
            drawArc(track, 150f, 240f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            val sweep = (240f * (speed / maxScale)).toFloat().coerceIn(0f, 240f)
            if (sweep > 0.5f) drawArc(arcColor, 150f, sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            // Podziałka co 20 km/h z liczbami
            val paint = android.graphics.Paint().apply {
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = size.minDimension * 0.045f
                color = android.graphics.Color.argb(
                    (tickColor.alpha * 255).toInt(), (tickColor.red * 255).toInt(), (tickColor.green * 255).toInt(), (tickColor.blue * 255).toInt()
                )
            }
            val c = Offset(size.width / 2, size.height / 2)
            val r = arcSize.width / 2
            var v = 0
            while (v <= maxScale) {
                val angle = Math.toRadians(150.0 + 240.0 * v / maxScale)
                val labelR = r - stroke * 1.6f
                val pos = Offset(c.x + (labelR * cos(angle)).toFloat(), c.y + (labelR * sin(angle)).toFloat())
                drawContext.canvas.nativeCanvas.drawText("$v", pos.x, pos.y + paint.textSize / 3, paint)
                v += 20
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                String.format(pl, "%.0f", speed),
                fontSize = 96.sp,
                fontWeight = FontWeight.Bold,
                color = if (tooFast || speed > DrivingScoreCalculator.VERY_HIGH_SPEED_KMH) appColors.danger else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("drive_speed")
            )
            Text("km/h", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (limit != null) com.example.ui.components.SpeedLimitSign(limit, 60, Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun DriveStats(state: LiveTrackingState) {
    val km = state.totalDistanceMeters / 1000.0
    val sec = state.trackingDurationMillis / 1000
    val hours = state.trackingDurationMillis / 3_600_000.0
    val avg = if (hours > 0.01) km / hours else 0.0
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        DriveStat(if (km >= 100) String.format(pl, "%.0f", km) else String.format(pl, "%.1f", km), "km", "Dystans")
        DriveStat(String.format(pl, "%d:%02d", sec / 3600, (sec / 60) % 60), "h", "Czas")
        DriveStat(String.format(pl, "%.0f", avg), "km/h", "Średnio")
    }
}

@Composable
private fun DriveStat(value: String, unit: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(" $unit", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DriveButtons(
    state: LiveTrackingState,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCheckpoint: () -> Unit,
) {
    val appColors = MaterialTheme.appColors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val (label, icon, action, color) = when {
            !state.isTrackingActive -> Quad("Zacznij dzień", Icons.Default.PlayArrow, onStart, appColors.success)
            state.isPaused -> Quad("Wznów", Icons.Default.PlayArrow, onResume, appColors.success)
            else -> Quad("Pauza", Icons.Default.Pause, onPause, appColors.warning)
        }
        Button(
            onClick = action,
            colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.weight(1f).height(64.dp).testTag("drive_primary")
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        FilledTonalButton(
            onClick = onCheckpoint,
            enabled = state.isTrackingActive,
            modifier = Modifier.height(64.dp).testTag("drive_checkpoint")
        ) {
            Icon(Icons.Default.AddLocationAlt, contentDescription = null, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(6.dp))
            Text("Punkt", fontSize = 18.sp)
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
