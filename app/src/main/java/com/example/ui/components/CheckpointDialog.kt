package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PinDrop
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.appColors
import com.example.ui.theme.CategoryColors
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class CheckpointCategory(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val color: Color
)

val CHECKPOINT_CATEGORIES = listOf(
    CheckpointCategory("STOP", "Postój / Przerwa", Icons.Default.PauseCircle, CategoryColors.rest),
    CheckpointCategory("CLIENT", "Klient / Dostawa", Icons.Default.LocalShipping, CategoryColors.client),
    CheckpointCategory("CHECKPOINT", "Punkt trasy", Icons.Default.PinDrop, CategoryColors.checkpoint),
    CheckpointCategory("FUEL", "Stacja paliw", Icons.Default.LocalGasStation, CategoryColors.fuel),
    CheckpointCategory("FOOD", "Jedzenie / Kawa", Icons.Default.Restaurant, CategoryColors.food),
    CheckpointCategory("PHOTO", "Widok / Foto", Icons.Default.CameraAlt, CategoryColors.photo)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckpointDialog(
    initialAddress: String? = null,
    isCurrentlyTracking: Boolean = true,
    isAlreadyPaused: Boolean = false,
    defaultPauseCheckbox: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (name: String, category: String, note: String, shouldPause: Boolean) -> Unit
) {
    var selectedCategory by remember { mutableStateOf(CHECKPOINT_CATEGORIES[0]) }
    var name by remember {
        mutableStateOf(
            when {
                !initialAddress.isNullOrBlank() && !initialAddress.contains("Oczekiwanie") -> initialAddress
                else -> selectedCategory.label
            }
        )
    }
    var note by remember { mutableStateOf("") }
    var shouldPause by remember { mutableStateOf(defaultPauseCheckbox || isAlreadyPaused) }
    var showError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(selectedCategory.color.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = selectedCategory.icon,
                        contentDescription = null,
                        tint = selectedCategory.color,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column {
                    Text("Jestem na punkcie", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        text = "Zapisz bieżącą lokalizację na trasie",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Bieżąca lokalizacja informacyjnie
                if (!initialAddress.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = initialAddress,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Szybki wybór kategorii
                Text(
                    text = "Kategoria punktu:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CHECKPOINT_CATEGORIES.forEach { cat ->
                        val isSelected = selectedCategory.id == cat.id
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) cat.color.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, cat.color) else null,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    selectedCategory = cat
                                    if (name.isBlank() || CHECKPOINT_CATEGORIES.any { it.label == name }) {
                                        name = cat.label
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = cat.icon,
                                    contentDescription = null,
                                    tint = if (isSelected) cat.color else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = cat.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) cat.color else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Nazwa punktu
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (it.isNotBlank()) showError = false
                    },
                    label = { Text("Nazwa punktu *") },
                    placeholder = { Text("np. Klient Jan Kowalski, Kawiarnia...") },
                    singleLine = true,
                    isError = showError,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("checkpoint_name_input"),
                    shape = RoundedCornerShape(12.dp)
                )
                if (showError) {
                    Text(
                        text = "Wprowadź nazwę punktu",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }

                // Notatka
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Dodatkowa notatka (opcjonalnie)") },
                    placeholder = { Text("np. Przekazano przesyłkę, faktura nr...") },
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("checkpoint_note_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                // Przełącznik pauzy (jeśli trasa jest aktywna)
                if (isCurrentlyTracking) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (shouldPause) MaterialTheme.appColors.warningContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { shouldPause = !shouldPause }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PauseCircle,
                                    contentDescription = null,
                                    tint = if (shouldPause) MaterialTheme.appColors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = "Wstrzymaj trasę (Pauza)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (shouldPause) MaterialTheme.appColors.warning else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Nie naliczaj kilometrów podczas postoju w tym punkcie",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = shouldPause,
                                onCheckedChange = { shouldPause = it },
                                modifier = Modifier.testTag("checkpoint_pause_switch")
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank()) {
                        showError = true
                    } else {
                        onConfirm(name.trim(), selectedCategory.label, note.trim(), shouldPause)
                    }
                },
                modifier = Modifier.testTag("confirm_checkpoint_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = selectedCategory.color
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Zapisz punkt")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_checkpoint_button")
            ) {
                Text("Anuluj")
            }
        }
    )
}
