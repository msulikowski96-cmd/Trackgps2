package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.location.TripAndPlaceDetector
import com.example.data.share.GroupEvent
import com.example.data.share.GroupMember
import com.example.data.share.GroupPlace
import com.example.ui.components.AppCard
import com.example.ui.components.CardHeader
import com.example.ui.components.IconBadge
import com.example.ui.theme.appColors
import java.util.Locale

/** Mała plakietka baterii członka grupy, np. „45%” (czerwona przy niskim poziomie). */
@Composable
internal fun BatteryBadge(member: GroupMember, modifier: Modifier = Modifier) {
    val level = member.battery ?: return
    val appColors = MaterialTheme.appColors
    val (icon, color) = when {
        member.charging == true -> Icons.Default.BatteryChargingFull to appColors.success
        member.batteryLow -> Icons.Default.BatteryAlert to appColors.danger
        else -> Icons.Default.BatteryStd to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier.testTag("group_battery_${member.name}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = "Bateria", tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(2.dp))
        Text("$level%", style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** Ostatnie zdarzenia w grupie: przyjazdy, wyjazdy, niska bateria. */
@Composable
internal fun GroupEventsCard(events: List<GroupEvent>) {
    if (events.isEmpty()) return
    val appColors = MaterialTheme.appColors
    var expanded by remember { mutableStateOf(false) }
    val shown = if (expanded) events else events.take(5)
    AppCard(modifier = Modifier.testTag("group_events_card")) {
        CardHeader(
            title = "Ostatnie zdarzenia",
            subtitle = "Z ostatnich 24 godzin",
            icon = Icons.Default.NotificationsActive,
            iconTint = appColors.info
        )
        Spacer(Modifier.height(8.dp))
        shown.forEachIndexed { i, e ->
            if (i > 0) HorizontalDivider(color = appColors.cardBorder.copy(alpha = 0.6f))
            val (icon, tint) = when (e.kind) {
                GroupEvent.Kind.ARRIVE -> Icons.Default.Place to appColors.success
                GroupEvent.Kind.LEAVE -> Icons.Default.Logout to appColors.info
                GroupEvent.Kind.BATTERY_LOW -> Icons.Default.BatteryAlert to appColors.danger
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconBadge(icon = icon, tint = tint, size = 32.dp, iconSize = 16.dp)
                Text(
                    e.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    eventAge(e.ageSeconds),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (events.size > 5) {
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(if (expanded) "Pokaż mniej" else "Pokaż wszystkie (${events.size})")
            }
        }
    }
}

private fun eventAge(s: Int): String = when {
    s < 60 -> "teraz"
    s < 3600 -> "${s / 60} min temu"
    else -> "${s / 3600} h temu"
}

/** Miejsca grupy (Dom, Praca…) – dodawanie i usuwanie. */
@Composable
internal fun GroupPlacesCard(
    places: List<GroupPlace>,
    members: List<GroupMember>,
    myLat: Double?,
    myLon: Double?,
    busy: Boolean,
    onAdd: (name: String, radius: Int) -> Unit,
    onDelete: (String) -> Unit,
    onShow: (GroupPlace) -> Unit,
) {
    val appColors = MaterialTheme.appColors
    var showAdd by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<GroupPlace?>(null) }

    if (showAdd) {
        AddPlaceDialog(
            existingNames = places.map { it.name },
            onDismiss = { showAdd = false },
            onSave = { name, radius -> showAdd = false; onAdd(name, radius) }
        )
    }
    toDelete?.let { place ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Usunąć miejsce „${place.name}”?") },
            text = { Text("Grupa przestanie dostawać powiadomienia o przyjazdach i wyjazdach z tego miejsca.") },
            confirmButton = {
                TextButton(
                    onClick = { toDelete = null; onDelete(place.id) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("group_place_delete_confirm")
                ) { Text("Usuń") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Anuluj") } }
        )
    }

    AppCard(modifier = Modifier.testTag("group_places_card")) {
        CardHeader(
            title = "Miejsca grupy",
            subtitle = "Powiadomimy grupę, gdy ktoś przyjedzie lub wyjedzie",
            icon = Icons.Default.Home,
            iconTint = appColors.place
        )
        Spacer(Modifier.height(8.dp))
        if (places.isEmpty()) {
            Text(
                "Dodaj np. Dom, Pracę albo Szkołę. Gdy ktoś z grupy tam dotrze albo wyjedzie, wszyscy dostaną powiadomienie.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        places.forEachIndexed { i, place ->
            if (i > 0) HorizontalDivider(color = appColors.cardBorder.copy(alpha = 0.6f))
            val here = members.filter { it.atPlace == place.name }.map { if (it.isMe) "Ty" else it.name }
            val distance = if (myLat != null && myLon != null) {
                val d = TripAndPlaceDetector.calculateDistance(myLat, myLon, place.latitude, place.longitude)
                if (d < 1000) String.format(Locale.getDefault(), "%.0f m od Ciebie", d)
                else String.format(Locale.getDefault(), "%.1f km od Ciebie", d / 1000)
            } else null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconBadge(icon = Icons.Default.Place, tint = appColors.place, size = 32.dp, iconSize = 16.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        place.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.clickable { onShow(place) }
                    )
                    Text(
                        listOfNotNull("promień ${place.radiusMeters} m", distance).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (here.isNotEmpty()) {
                        Text(
                            "Teraz: ${here.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = appColors.success
                        )
                    }
                }
                IconButton(onClick = { toDelete = place }, modifier = Modifier.testTag("group_place_delete_${place.name}")) {
                    Icon(Icons.Default.Delete, contentDescription = "Usuń miejsce", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        FilledTonalButton(
            onClick = { showAdd = true },
            enabled = !busy && myLat != null && myLon != null && places.size < 20,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("group_place_add")
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Dodaj miejsce w mojej pozycji")
        }
        if (myLat == null || myLon == null) {
            Text(
                "Włącz śledzenie, żeby dodać miejsce tam, gdzie teraz jesteś.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

@Composable
private fun AddPlaceDialog(existingNames: List<String>, onDismiss: () -> Unit, onSave: (String, Int) -> Unit) {
    val suggestions = listOf("Dom", "Praca", "Szkoła").filter { it !in existingNames }
    var name by remember { mutableStateOf(suggestions.firstOrNull() ?: "") }
    var radius by remember { mutableIntStateOf(150) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nowe miejsce") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Miejsce zapiszemy w Twojej obecnej pozycji.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Nazwa") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_place_name")
                )
                if (suggestions.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        suggestions.forEach { s ->
                            FilterChip(selected = name == s, onClick = { name = s }, label = { Text(s) })
                        }
                    }
                }
                Text("Zasięg", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(100, 150, 300, 500).forEach { r ->
                        FilterChip(selected = radius == r, onClick = { radius = r }, label = { Text("$r m") })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name.trim(), radius) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("group_place_save")
            ) { Text("Zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } }
    )
}
