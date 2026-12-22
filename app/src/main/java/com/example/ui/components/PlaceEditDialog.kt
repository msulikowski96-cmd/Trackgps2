package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.routes.RouteRepository
import com.example.ui.screens.ArrivalTimePickerDialog
import com.example.ui.theme.CategoryColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class WaypointCategory(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val color: Color
)

val WAYPOINT_CATEGORIES = listOf(
    WaypointCategory("VIEW", "Widok / Foto", Icons.Default.CameraAlt, CategoryColors.photo),
    WaypointCategory("FOOD", "Jedzenie / Kawa", Icons.Default.Restaurant, CategoryColors.food),
    WaypointCategory("REST", "Postój / Przerwa", Icons.Default.PauseCircle, CategoryColors.rest),
    WaypointCategory("FUEL", "Stacja / Sklep", Icons.Default.LocalGasStation, CategoryColors.fuel),
    WaypointCategory("NOTE", "Ważna notatka", Icons.Default.PushPin, CategoryColors.note)
)

/**
 * Dodawanie i poprawianie punktu dnia w Historii: nazwa, godziny, kategoria, notatka i miejsce.
 * [place] = null oznacza nowy punkt.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceEditDialog(
    place: PlaceEntity?,
    defaultTime: Long,
    points: List<LocationPointEntity>,
    onFindAddress: (suspend (String) -> Pair<Double, Double>?)?,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (PlaceEntity) -> Unit
) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        PlaceEditForm(place, defaultTime, points, onFindAddress, onDismiss, onDelete, onSave)
    }
}

/** Zawartość okna edycji – osobno, bo testy nie radzą sobie z polami tekstowymi w oknie dialogowym. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaceEditForm(
    place: PlaceEntity?,
    /** Godzina podpowiadana dla nowego punktu (wyznacza też datę dnia). */
    defaultTime: Long,
    /** Ślad GPS dnia: nowy punkt bez adresu trafia tam, gdzie auto było o wybranej godzinie. */
    points: List<LocationPointEntity>,
    onFindAddress: (suspend (String) -> Pair<Double, Double>?)?,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (PlaceEntity) -> Unit
) {
    var name by remember { mutableStateOf(place?.placeName.orEmpty()) }
    var tag by remember { mutableStateOf(if (place == null) WAYPOINT_CATEGORIES.last().label else place.tag) }
    var note by remember { mutableStateOf(place?.note.orEmpty()) }
    var address by remember { mutableStateOf("") }
    var arrival by remember { mutableLongStateOf(place?.arrivalTimestamp ?: defaultTime) }
    var departure by remember { mutableLongStateOf(place?.departureTimestamp ?: defaultTime) }
    var pickArrival by remember { mutableStateOf(false) }
    var pickDeparture by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val isStay = place?.isStay == true
    val isPhoto = place?.tag?.startsWith("Zdjęcie:") == true
    val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Usunąć punkt?") },
            text = { Text("„${place?.placeName}” zniknie z historii tego dnia. Trasa zapisana w zakładce Trasy się nie zmieni.") },
            confirmButton = {
                TextButton(onClick = onDelete, modifier = Modifier.testTag("place_delete_confirm")) {
                    Text("Usuń", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Anuluj") } }
        )
    }
    if (pickArrival || pickDeparture) {
        val forArrival = pickArrival
        ArrivalTimePickerDialog(
            stopName = name,
            initialMillis = if (forArrival) arrival else departure,
            title = if (!isStay) "Godzina" else if (forArrival) "Godzina przyjazdu" else "Godzina odjazdu",
            onDismiss = { pickArrival = false; pickDeparture = false },
            onConfirm = { hour, minute ->
                if (forArrival) arrival = RouteRepository.mergeHourMinuteIntoDay(arrival, hour, minute)
                else departure = RouteRepository.mergeHourMinuteIntoDay(departure, hour, minute)
                error = null
                pickArrival = false
                pickDeparture = false
            }
        )
    }

    fun save() {
        if (name.isBlank()) { error = "Podaj nazwę punktu"; return }
        if (isStay && departure < arrival) { error = "Odjazd nie może być przed przyjazdem"; return }
        error = null
        scope.launch {
            val position = if (address.isNotBlank()) {
                searching = true
                val found = try { onFindAddress?.invoke(address.trim()) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                searching = false
                if (found == null) { error = "Nie znaleziono tego adresu. Sprawdź pisownię i internet."; return@launch }
                found
            } else if (place != null) {
                place.latitude to place.longitude
            } else {
                points.minByOrNull { abs(it.timestamp - arrival) }?.let { it.latitude to it.longitude }
            }
            if (position == null) { error = "Podaj adres – w tym dniu nie ma śladu GPS"; return@launch }
            onSave(
                (place ?: PlaceEntity(sessionId = 0, latitude = 0.0, longitude = 0.0, arrivalTimestamp = arrival, departureTimestamp = arrival, durationMinutes = 0, placeName = name)).copy(
                    placeName = name.trim(), latitude = position.first, longitude = position.second,
                    arrivalTimestamp = arrival, departureTimestamp = if (isStay) departure else arrival,
                    addressDetails = PlaceEntity.details(tag, note)
                )
            )
        }
    }

    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (place == null) "Dodaj punkt" else "Edytuj punkt", style = MaterialTheme.typography.headlineSmall)
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("Nazwa punktu") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("place_name")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickArrival = true }, modifier = Modifier.weight(1f).testTag("place_arrival")) {
                        Text(if (isStay) "Od ${clock.format(Date(arrival))}" else "Godzina ${clock.format(Date(arrival))}")
                    }
                    if (isStay) {
                        OutlinedButton(onClick = { pickDeparture = true }, modifier = Modifier.weight(1f).testTag("place_departure")) {
                            Text("Do ${clock.format(Date(departure))}")
                        }
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Notatka") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("place_note")
                )
                if (onFindAddress != null) {
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it; error = null },
                        label = { Text(if (place == null) "Adres" else "Nowy adres") },
                        supportingText = {
                            Text(
                                if (place != null) "Wpisz tylko wtedy, gdy punkt jest w złym miejscu na mapie."
                                else if (points.isNotEmpty()) "Bez adresu punkt trafi tam, gdzie byłeś o tej godzinie."
                                else "Ulica, numer i miejscowość"
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("place_address")
                    )
                }
                if (!isPhoto) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WAYPOINT_CATEGORIES.forEach { cat ->
                            FilterChip(
                                selected = tag == cat.label,
                                onClick = { tag = cat.label },
                                label = { Text(cat.label) },
                                leadingIcon = { Icon(cat.icon, contentDescription = null, tint = cat.color, modifier = Modifier.size(16.dp)) }
                            )
                        }
                    }
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("place_error"))
                }
                if (onDelete != null) {
                    TextButton(onClick = { confirmDelete = true }, modifier = Modifier.testTag("place_delete")) {
                        Text("Usuń punkt", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) { Text("Anuluj") }
                Button(onClick = ::save, enabled = !searching, modifier = Modifier.testTag("place_save")) {
                    Text(if (searching) "Szukam adresu…" else "Zapisz")
                }
            }
        }
    }
}
