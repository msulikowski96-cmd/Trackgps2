package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.appColors
import com.example.ui.viewmodel.RouteChoice
import com.example.ui.viewmodel.RouteTodayState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Lista tras do wyboru na dziś (z opcją „Bez trasy”). */
@Composable
fun RouteChoiceList(
    choices: List<RouteChoice>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        (listOf<RouteChoice?>(null) + choices).forEach { choice ->
            val id = choice?.id
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = selectedId == id, role = Role.RadioButton) { onSelect(id) }
                    .padding(vertical = 2.dp)
                    .testTag("route_choice_${id ?: 0}")
            ) {
                RadioButton(selected = selectedId == id, onClick = null)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        choice?.name ?: "Bez trasy",
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (choice == null) "Punkty zapisujesz ręcznie" else stopsLabel(choice.stopCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Okno wyboru trasy na dziś. */
@Composable
fun RoutePickerDialog(
    choices: List<RouteChoice>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Trasa na dziś") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Punkty wybranej trasy zapiszą się same, gdy podjedziesz pod adres.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                RouteChoiceList(choices, selectedId, onSelect = { onSelect(it); onDismiss() })
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Zamknij") } }
    )
}

/** Karta na ekranie głównym: trasa na dziś i ile punktów już zaliczono. */
@Composable
fun RouteTodayCard(
    state: RouteTodayState,
    onChange: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.appColors
    val done = state.total > 0 && state.visited >= state.total
    AppCard(onClick = onOpen, modifier = modifier.testTag("route_today_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = Icons.Default.Route, tint = if (done) colors.success else MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Overline("Trasa na dziś", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    state.groupName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                "${state.visited}/${state.total}",
                style = MaterialTheme.typography.headlineSmall,
                color = if (done) colors.success else MaterialTheme.colorScheme.onSurface
            )
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
        }
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { if (state.total == 0) 0f else state.visited / state.total.toFloat() },
            modifier = Modifier.fillMaxWidth(),
            color = if (done) colors.success else MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            drawStopIndicator = {}
        )
        Spacer(Modifier.height(10.dp))
        val line = when {
            done -> "Wszystkie punkty zaliczone"
            !state.isTracking -> "Po starcie dnia punkty zapiszą się same w promieniu ${state.radiusMeters} m"
            state.nextStopName != null && state.nextStopDistanceMeters != null ->
                "Najbliższy: ${state.nextStopName} · ${formatDistance(state.nextStopDistanceMeters)}"
            else -> "Zapis automatyczny w promieniu ${state.radiusMeters} m"
        }
        Text(line, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!done) state.trafficEta?.let {
            Spacer(Modifier.height(8.dp))
            TrafficEtaLines(it, onHero = false)
        }
        if (state.pasted > 0) {
            Text(
                "W tym wklejone na dziś: ${state.pasted}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("route_today_pasted")
            )
        }
        if (state.lastVisitName != null && state.lastVisitTime != null) {
            Text(
                "Ostatnio: ${state.lastVisitName} o ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(state.lastVisitTime))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (state.withoutPosition > 0) {
            Text(
                "${state.withoutPosition} bez pozycji na mapie – nie zapiszą się same",
                style = MaterialTheme.typography.bodySmall,
                color = colors.warning
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onChange, modifier = Modifier.testTag("route_today_change")) { Text("Zmień trasę") }
        }
    }
}

fun stopsLabel(n: Int): String {
    val mod10 = n % 10
    val mod100 = n % 100
    val word = when {
        n == 1 -> "punkt"
        mod10 in 2..4 && mod100 !in 12..14 -> "punkty"
        else -> "punktów"
    }
    return "$n $word"
}

fun formatDistance(meters: Double): String =
    if (meters < 1000) "${meters.roundToInt()} m" else String.format(Locale.getDefault(), "%.1f km", meters / 1000.0)
