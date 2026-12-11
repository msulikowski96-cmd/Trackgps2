package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.stats.DayActivity
import com.example.data.stats.ModeShare
import com.example.data.stats.SpeedBand
import com.example.data.stats.TimelineSegment
import com.example.ui.theme.TabularNumbers
import com.example.ui.theme.appColors
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/* Wspólne wykresy i opisy ruchu: kolory i nazwy środków transportu, rozkład godzinowy,
 * dni tygodnia, oś dnia, przedziały prędkości. */

private val plLocale = Locale("pl", "PL")

@Composable
fun modeColor(mode: String?): Color {
    val c = MaterialTheme.appColors
    return when (mode) {
        "CAR" -> c.info
        "WALK" -> c.success
        "BICYCLE" -> c.warning
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

fun modeIcon(mode: String?): ImageVector = when (mode) {
    "CAR" -> Icons.Default.DirectionsCar
    "WALK" -> Icons.Default.DirectionsWalk
    "BICYCLE" -> Icons.Default.DirectionsBike
    "STATIONARY" -> Icons.Default.PauseCircle
    else -> Icons.Default.Route
}

fun modeName(mode: String?): String = when (mode) {
    "CAR" -> "Samochód"
    "WALK" -> "Pieszo"
    "BICYCLE" -> "Rower"
    "STATIONARY" -> "Postój"
    null -> "Inne"
    else -> mode.lowercase().replaceFirstChar { it.uppercase() }
}

/** „7:05” z minut od północy. */
fun clockFromMinutes(minutes: Int): String = "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"

/** „7:05” z czasu w milisekundach. */
fun clockOf(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(millis).atZone(zone).let { clockFromMinutes(it.hour * 60 + it.minute) }

/** „45 min”, „2 h 05 min”. */
fun durationText(millis: Long): String {
    val totalMin = (millis / 60_000).coerceAtLeast(0)
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h == 0L -> "$m min"
        m == 0L -> "$h h"
        else -> "$h h ${m.toString().padStart(2, '0')} min"
    }
}

fun kmText(v: Double): String =
    if (v >= 100) String.format(plLocale, "%.0f km", v) else String.format(plLocale, "%.1f km", v)

/** Nagłówek sekcji wewnątrz karty. */
@Composable
fun StatsSectionLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Pasek z udziałami (np. środki transportu albo ruch / postój). */
@Composable
fun ShareBar(parts: List<Pair<Float, Color>>, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 8.dp) {
    val total = parts.sumOf { it.first.toDouble() }.toFloat()
    if (total <= 0f) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        parts.filter { it.first > 0f }.forEach { (value, color) ->
            Box(
                Modifier
                    .weight(value / total)
                    .height(height)
                    .background(color)
            )
        }
    }
}

/** Środki transportu: pasek udziałów i wiersze z dystansem, czasem i liczbą przejazdów. */
@Composable
fun ModeBreakdown(modes: List<ModeShare>, modifier: Modifier = Modifier) {
    if (modes.isEmpty()) return
    val total = modes.sumOf { it.km }.coerceAtLeast(0.001)
    Column(modifier = modifier.testTag("mode_breakdown"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ShareBar(modes.map { it.km.toFloat() to modeColor(it.mode) })
        modes.forEach { m ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(modeIcon(m.mode), contentDescription = null, tint = modeColor(m.mode), modifier = Modifier.size(18.dp))
                Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(modeName(m.mode), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "${durationText(m.millis)} · ${m.trips} ${tripsWord(m.trips)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "${kmText(m.km)} · ${(m.km / total * 100).toInt()}%",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TabularNumbers),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

fun tripsWord(n: Int) = when {
    n == 1 -> "przejazd"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "przejazdy"
    else -> "przejazdów"
}

/**
 * Minuty w ruchu w każdej godzinie doby. Dotknięcie słupka pokazuje jego wartość,
 * bez wyboru podpis wskazuje godzinę z największym ruchem.
 */
@Composable
fun HourlyActivityChart(minutes: List<Int>, modifier: Modifier = Modifier, perDayDivisor: Int = 1) {
    val barColor = MaterialTheme.colorScheme.primary
    val emptyColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    var selected by remember(minutes) { mutableStateOf<Int?>(null) }
    val max = minutes.maxOrNull()?.takeIf { it > 0 } ?: 1
    val busiest = minutes.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.index
    val shown = selected ?: busiest
    val caption = when {
        shown == null -> "Brak przejazdów w tym okresie"
        else -> {
            val perDay = minutes[shown] / perDayDivisor.coerceAtLeast(1)
            val prefix = if (selected == null) "Najwięcej ruchu" else "Godzina"
            "$prefix: $shown:00–${shown + 1}:00 · ${durationText(minutes[shown] * 60_000L)}" +
                if (perDayDivisor > 1) " (śr. $perDay min dziennie)" else ""
        }
    }
    Column(modifier = modifier.testTag("hourly_chart")) {
        Text(caption, style = MaterialTheme.typography.bodySmall, color = labelColor)
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .pointerInput(minutes) {
                    detectTapGestures { tap ->
                        val i = (tap.x / (size.width / 24f)).toInt().coerceIn(0, 23)
                        selected = if (selected == i) null else i
                    }
                }
        ) {
            val slot = size.width / 24f
            val barW = (slot - 2.dp.toPx()).coerceAtLeast(2.dp.toPx())
            val radius = CornerRadius(minOf(3.dp.toPx(), barW / 2))
            minutes.forEachIndexed { i, v ->
                val h = if (v > 0) (v.toFloat() / max * size.height).coerceAtLeast(3.dp.toPx()) else 2.dp.toPx()
                val color = when {
                    v <= 0 -> emptyColor
                    shown != null && shown != i -> barColor.copy(alpha = 0.45f)
                    else -> barColor
                }
                drawRoundRect(color, Offset(slot * i + (slot - barW) / 2, size.height - h), Size(barW, h), radius)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("0", "6", "12", "18").forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, color = labelColor, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Średnio km w kolejne dni tygodnia: poziome paski. */
@Composable
fun WeekdayBars(values: List<Double>, modifier: Modifier = Modifier) {
    val labels = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd")
    val max = values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    val best = values.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.index
    val bar = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(modifier = modifier.testTag("weekday_bars"), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        values.forEachIndexed { i, v ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(labels[i], style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(28.dp))
                Box(
                    Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(track)
                ) {
                    if (v > 0) {
                        Box(
                            Modifier
                                .fillMaxWidth((v / max).toFloat().coerceIn(0.02f, 1f))
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(if (i == best) bar else bar.copy(alpha = 0.55f))
                        )
                    }
                }
                Text(
                    kmText(v),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TabularNumbers),
                    color = if (i == best) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp).width(64.dp),
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Oś dnia: od początku do końca nagrywania, przejazdy w kolorze środka transportu,
 * pobyty w miejscach w kolorze miejsc, reszta neutralnie.
 */
@Composable
fun DayTimeline(activity: DayActivity, modifier: Modifier = Modifier, zone: ZoneId = ZoneId.systemDefault()) {
    val span = (activity.dayEnd - activity.dayStart).coerceAtLeast(1)
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val placeColor = MaterialTheme.appColors.place
    val carColor = modeColor("CAR")
    val walkColor = modeColor("WALK")
    val bikeColor = modeColor("BICYCLE")
    val otherColor = modeColor(null)
    val tick = MaterialTheme.colorScheme.outlineVariant
    Column(modifier = modifier.testTag("day_timeline")) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
        ) {
            val r = CornerRadius(6.dp.toPx())
            drawRoundRect(track, Offset.Zero, size, r)
            activity.segments.forEach { s ->
                val x0 = ((s.start - activity.dayStart).toFloat() / span * size.width).coerceIn(0f, size.width)
                val x1 = ((s.end - activity.dayStart).toFloat() / span * size.width).coerceIn(0f, size.width)
                val w = (x1 - x0).coerceAtLeast(2.dp.toPx())
                val color = when (s.kind) {
                    TimelineSegment.Kind.PLACE -> placeColor.copy(alpha = 0.55f)
                    TimelineSegment.Kind.TRIP -> when (s.mode) {
                        "CAR" -> carColor
                        "WALK" -> walkColor
                        "BICYCLE" -> bikeColor
                        else -> otherColor
                    }
                }
                drawRect(color, Offset(x0, 0f), Size(w, size.height))
            }
            // Pełne godziny jako cienkie kreski
            val firstHour = Instant.ofEpochMilli(activity.dayStart).atZone(zone)
                .truncatedTo(java.time.temporal.ChronoUnit.HOURS).plusHours(1)
            var h = firstHour
            while (h.toInstant().toEpochMilli() < activity.dayEnd) {
                val x = (h.toInstant().toEpochMilli() - activity.dayStart).toFloat() / span * size.width
                drawLine(tick, Offset(x, size.height - 4.dp.toPx()), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                h = h.plusHours(1)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            Text(clockOf(activity.dayStart, zone), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TabularNumbers),
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(clockOf(activity.dayStart + span / 2, zone), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TabularNumbers),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(clockOf(activity.dayEnd, zone), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TabularNumbers),
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        Spacer(Modifier.height(6.dp))
        // Legenda tylko z tym, co faktycznie było
        val usedModes = activity.segments.filter { it.kind == TimelineSegment.Kind.TRIP }.map { it.mode }.distinct()
        val hasPlaces = activity.segments.any { it.kind == TimelineSegment.Kind.PLACE }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            usedModes.forEach { LegendDot(modeColor(it), modeName(it)) }
            if (hasPlaces) LegendDot(placeColor.copy(alpha = 0.55f), "Postój")
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Czas jazdy w przedziałach prędkości. */
@Composable
fun SpeedBandsView(bands: List<SpeedBand>, modifier: Modifier = Modifier) {
    if (bands.isEmpty()) return
    val total = bands.sumOf { it.millis }.coerceAtLeast(1)
    val base = MaterialTheme.colorScheme.primary
    val alphas = listOf(0.30f, 0.55f, 0.78f, 1f)
    Column(modifier = modifier.testTag("speed_bands"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ShareBar(bands.mapIndexed { i, b -> b.millis.toFloat() to base.copy(alpha = alphas[i % alphas.size]) }, height = 10.dp)
        bands.forEachIndexed { i, b ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(base.copy(alpha = alphas[i % alphas.size]))
                )
                Text("${b.label} km/h", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp).weight(1f), maxLines = 1)
                Text(
                    "${durationText(b.millis)} · ${(b.millis * 100 / total)}%",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TabularNumbers),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

/** Wiersz „etykieta … wartość” z ikoną. */
@Composable
fun FactRow(icon: ImageVector, tint: Color, label: String, value: String, modifier: Modifier = Modifier, detail: String? = null) {
    Row(modifier = modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TabularNumbers), color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 8.dp))
    }
}
