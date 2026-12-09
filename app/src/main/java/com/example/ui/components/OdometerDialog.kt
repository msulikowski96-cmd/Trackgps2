package com.example.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.appColors
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun OdometerDialog(
    initialStartKm: Double?,
    initialEndKm: Double?,
    dayLabel: String? = null,
    onDismiss: () -> Unit,
    onSave: (startKm: Double?, endKm: Double?) -> Unit
) {
    var startText by remember {
        mutableStateOf(initialStartKm?.let { formatKmInput(it) } ?: "")
    }
    var endText by remember {
        mutableStateOf(initialEndKm?.let { formatKmInput(it) } ?: "")
    }

    val focusManager = LocalFocusManager.current

    val parsedStart = startText.replace(',', '.').trim().toDoubleOrNull()
    val parsedEnd = endText.replace(',', '.').trim().toDoubleOrNull()

    val isEndLessThanStart = parsedStart != null && parsedEnd != null && parsedEnd < parsedStart
    val calculatedDiff = if (parsedStart != null && parsedEnd != null && parsedEnd >= parsedStart) {
        parsedEnd - parsedStart
    } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = "Stan licznika kilometrów",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (!dayLabel.isNullOrBlank()) {
                        Text(
                            text = dayLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Wpisz stan licznika ze swojego samochodu lub pojazdu. Różnica wyliczy przebyty dystans.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Start Odometer Field
                OutlinedTextField(
                    value = startText,
                    onValueChange = { input ->
                        if (input.all { it.isDigit() || it == '.' || it == ',' }) {
                            startText = input
                        }
                    },
                    label = { Text("Początek dnia (Start licznika)") },
                    placeholder = { Text("np. 142500") },
                    trailingIcon = {
                        if (startText.isNotEmpty()) {
                            IconButton(onClick = { startText = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Wyczyść start")
                            }
                        } else {
                            Text(
                                text = "km",
                                modifier = Modifier.padding(end = 12.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("odometer_start_input")
                )

                // End Odometer Field
                OutlinedTextField(
                    value = endText,
                    onValueChange = { input ->
                        if (input.all { it.isDigit() || it == '.' || it == ',' }) {
                            endText = input
                        }
                    },
                    label = { Text("Koniec dnia (Koniec licznika)") },
                    placeholder = { Text("np. 142620") },
                    isError = isEndLessThanStart,
                    trailingIcon = {
                        if (endText.isNotEmpty()) {
                            IconButton(onClick = { endText = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Wyczyść koniec")
                            }
                        } else {
                            Text(
                                text = "km",
                                modifier = Modifier.padding(end = 12.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("odometer_end_input")
                )

                // Warning if End < Start
                if (isEndLessThanStart) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Stan końcowy nie może być mniejszy niż początkowy!",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                // Calculated difference preview
                if (calculatedDiff != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.appColors.successContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DirectionsCar,
                                    contentDescription = null,
                                    tint = MaterialTheme.appColors.success,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Dystans z licznika:",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.appColors.success,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Text(
                                text = String.format(Locale.getDefault(), "%.1f km", calculatedDiff),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.success
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!isEndLessThanStart) {
                        onSave(parsedStart, parsedEnd)
                        onDismiss()
                    }
                },
                enabled = !isEndLessThanStart,
                modifier = Modifier.testTag("odometer_save_button")
            ) {
                Text("Zapisz")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("odometer_cancel_button")
            ) {
                Text("Anuluj")
            }
        }
    )
}

private fun formatKmInput(value: Double): String {
    return if (value % 1.0 == 0.0) {
        String.format(Locale.US, "%.0f", value)
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}
