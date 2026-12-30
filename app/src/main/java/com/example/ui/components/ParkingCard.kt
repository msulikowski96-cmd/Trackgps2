package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.location.TripAndPlaceDetector
import com.example.data.parking.ParkedCar
import com.example.data.parking.ParkingStore
import com.example.ui.theme.appColors
import kotlinx.coroutines.launch
import java.util.Locale

/** Karta „Twoje auto”: gdzie zostało auto i prowadzenie do niego. */
@Composable
fun ParkingCard(
    myLat: Double?,
    myLon: Double?,
    modifier: Modifier = Modifier,
    /** Do podglądów i testów – zamiast zapisanego miejsca. */
    previewCar: ParkedCar? = null,
    nowMillis: Long = System.currentTimeMillis(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { if (previewCar == null) ParkingStore.load(context) }
    val stored by ParkingStore.parked.collectAsState()
    val car = previewCar ?: stored
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val appColors = MaterialTheme.appColors

    fun saveHere() {
        saving = true
        message = null
        scope.launch {
            val saved = ParkingStore.saveCurrentPosition(context, automatic = false)
            saving = false
            if (saved == null) message = "Nie znamy jeszcze Twojej pozycji – włącz lokalizację i spróbuj ponownie."
        }
    }

    AppCard(modifier = modifier.testTag("parking_card")) {
        if (car == null) {
            CardHeader(
                title = "Gdzie stoi auto?",
                subtitle = "Zapiszemy je samo po rozłączeniu z Bluetooth auta albo dotknij „Zapisz tutaj”",
                icon = Icons.Default.LocalParking,
                iconTint = appColors.info
            )
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = { saveHere() }, enabled = !saving, modifier = Modifier.fillMaxWidth().testTag("parking_save")) {
                Icon(Icons.Default.PushPin, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (saving) "Zapisuję…" else "Zapisz tutaj")
            }
        } else {
            val distance = if (myLat != null && myLon != null) {
                val d = TripAndPlaceDetector.calculateDistance(myLat, myLon, car.latitude, car.longitude)
                if (d < 1000) String.format(Locale("pl", "PL"), "%.0f m od Ciebie", d)
                else String.format(Locale("pl", "PL"), "%.1f km od Ciebie", d / 1000)
            } else null
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(icon = Icons.Default.DirectionsCar, tint = appColors.info)
                Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                    Text("Twoje auto", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        car.address ?: String.format(Locale.US, "%.5f, %.5f", car.latitude, car.longitude),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        listOfNotNull(
                            ago(nowMillis - car.savedAt) + if (car.automatic) " · zapisane samo" else "",
                            distance
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { openNavigation(context, car.latitude, car.longitude, "Twoje auto", walking = true) },
                    modifier = Modifier.weight(1f).testTag("parking_navigate")
                ) {
                    Icon(Icons.Default.DirectionsWalk, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Prowadź do auta")
                }
                TextButton(onClick = { saveHere() }, enabled = !saving, modifier = Modifier.testTag("parking_save")) {
                    Text(if (saving) "…" else "Tutaj")
                }
                TextButton(onClick = { ParkingStore.clear(context) }, modifier = Modifier.testTag("parking_clear")) {
                    Text("Usuń")
                }
            }
        }
        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = appColors.warning, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

private fun ago(ms: Long): String {
    val min = (ms / 60_000).coerceAtLeast(0)
    return when {
        min < 1 -> "przed chwilą"
        min < 60 -> "$min min temu"
        min < 24 * 60 -> "${min / 60} h temu"
        else -> "${min / (24 * 60)} d temu"
    }
}
