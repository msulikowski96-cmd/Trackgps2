package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.service.CarAutoStart
import com.example.service.PairedDevice
import com.example.ui.theme.appColors

/**
 * „Start z samochodem”: dzień zaczyna się sam, gdy telefon połączy się z Bluetooth wybranego auta.
 * Karta pokazuje też, czego jeszcze brakuje, żeby start działał niezawodnie przy zamkniętej aplikacji.
 */
@Composable
fun CarAutoStartCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors

    // Odświeżanie stanu po powrocie z ustawień systemu
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }

    var enabled by remember { mutableStateOf(CarAutoStart.isEnabled(context)) }
    var selected by remember { mutableStateOf(CarAutoStart.selectedDevices(context)) }
    var showPicker by remember { mutableStateOf(false) }

    val hasBt = remember(refresh) { CarAutoStart.hasBluetoothPermission(context) }
    val hasBgLocation = remember(refresh) { CarAutoStart.hasBackgroundLocation(context) }
    val batteryOk = remember(refresh) { CarAutoStart.isIgnoringBatteryOptimizations(context) }

    val btPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refresh++
        if (granted) showPicker = true
    }

    fun openPicker() {
        if (!CarAutoStart.hasBluetoothPermission(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            showPicker = true
        }
    }

    fun setEnabled(on: Boolean) {
        enabled = on
        CarAutoStart.setEnabled(context, on)
        if (on && selected.isEmpty()) openPicker()
    }

    if (showPicker) {
        CarPickerDialog(
            devices = remember(refresh) { CarAutoStart.pairedDevices(context) },
            initiallySelected = selected,
            onDismiss = { showPicker = false },
            onSave = { chosen ->
                showPicker = false
                selected = chosen
                CarAutoStart.setSelectedDevices(context, chosen)
                if (chosen.isEmpty()) {
                    enabled = false
                    CarAutoStart.setEnabled(context, false)
                }
            }
        )
    }

    AppCard(modifier = modifier.testTag("car_autostart_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(icon = Icons.Default.DirectionsCar, tint = appColors.success)
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Text("Start z samochodem", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        when {
                            enabled && selected.isNotEmpty() -> "Dzień zacznie się sam po połączeniu z: ${selected.values.joinToString(", ")}"
                            else -> "Dzień zacznie się sam, gdy telefon połączy się z Bluetooth auta"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Switch(
                checked = enabled && selected.isNotEmpty(),
                onCheckedChange = { setEnabled(it) },
                modifier = Modifier.testTag("car_autostart_switch")
            )
        }

        if (enabled && selected.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            // Czego brakuje do niezawodnego startu przy zamkniętej aplikacji
            if (!hasBt) {
                FixRow(Icons.Default.Bluetooth, "Zezwól na „Urządzenia w pobliżu”, żeby aplikacja wiedziała o połączeniu z autem.") {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }
            if (!hasBgLocation) {
                FixRow(Icons.Default.LocationOn, "Ustaw lokalizację na „Zezwalaj zawsze”, żeby trasa zapisywała się bez otwierania aplikacji.") {
                    openAppSettings(context)
                }
            }
            if (!batteryOk) {
                FixRow(Icons.Default.BatteryAlert, "Wyłącz oszczędzanie baterii dla aplikacji – inaczej Android może nie pozwolić jej wystartować sama.") {
                    openBatterySettings(context)
                }
            }
            if (hasBt && hasBgLocation && batteryOk) {
                Text(
                    "Wszystko gotowe. Po wejściu do auta zapis dnia ruszy sam.",
                    style = MaterialTheme.typography.bodySmall,
                    color = appColors.success
                )
            }
            TextButton(onClick = { openPicker() }, modifier = Modifier.testTag("car_autostart_change")) {
                Text("Zmień samochód")
            }
        }
    }
}

@Composable
private fun FixRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = MaterialTheme.shapes.small,
        color = appColors.warningContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = appColors.warning, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = appColors.warning, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text("Ustaw", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun CarPickerDialog(
    devices: List<PairedDevice>,
    initiallySelected: Map<String, String>,
    onDismiss: () -> Unit,
    onSave: (Map<String, String>) -> Unit,
) {
    val appColors = MaterialTheme.appColors
    var chosen by remember {
        mutableStateOf(
            initiallySelected.ifEmpty {
                // Podpowiedź: jedno urządzenie wyglądające na samochód – zaznacz od razu
                devices.filter { it.looksLikeCar }.takeIf { it.size == 1 }?.associate { it.address to it.name } ?: emptyMap()
            }
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wybierz samochód") },
        text = {
            if (devices.isEmpty()) {
                Text(
                    "Nie widzę sparowanych urządzeń Bluetooth. Sparuj telefon z autem w ustawieniach Bluetooth " +
                        "i wróć tutaj.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "Gdy telefon połączy się z zaznaczonym urządzeniem, aplikacja sama zacznie zapis dnia.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    devices.forEach { d ->
                        val isChecked = d.address in chosen
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    chosen = if (isChecked) chosen - d.address else chosen + (d.address to d.name)
                                }
                                .testTag("car_device_${d.name}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = isChecked, onCheckedChange = null)
                            Icon(
                                if (d.looksLikeCar) Icons.Default.DirectionsCar else Icons.Default.Bluetooth,
                                contentDescription = null,
                                tint = if (d.looksLikeCar) appColors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .size(20.dp)
                            )
                            Column(modifier = Modifier.padding(start = 10.dp)) {
                                Text(d.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                if (d.looksLikeCar) {
                                    Text("Wygląda na samochód", style = MaterialTheme.typography.labelSmall, color = appColors.success)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(chosen) },
                enabled = devices.isNotEmpty(),
                modifier = Modifier.testTag("car_picker_save")
            ) { Text("Zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } }
    )
}

private fun openAppSettings(context: android.content.Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
    }
}

/** Lista aplikacji z optymalizacją baterii (bez specjalnych uprawnień); w razie braku – ustawienia aplikacji. */
private fun openBatterySettings(context: android.content.Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        openAppSettings(context)
    }
}
