package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.HazardColors
import com.example.ui.theme.appColors

data class HazardTypeChoice(
    val type: String,
    val title: String,
    val icon: ImageVector,
    val color: Color
)

@Composable
fun ReportHazardDialog(
    currentAddress: String?,
    onDismiss: () -> Unit,
    onReport: (type: String, speedLimit: Int?, description: String) -> Unit
) {
    val choices = listOf(
        HazardTypeChoice("POLICE_CHECK", "Kontrola drogowa / Patrol", Icons.Default.LocalPolice, HazardColors.police),
        HazardTypeChoice("SPEED_CAMERA", "Fotoradar", Icons.Default.CameraAlt, HazardColors.speedCamera),
        HazardTypeChoice("ACCIDENT", "Wypadek / Kolizja", Icons.Default.CarCrash, HazardColors.accident),
        HazardTypeChoice("TRAFFIC_JAM", "Zator drogowy / Korek", Icons.Default.Traffic, HazardColors.trafficJam),
        HazardTypeChoice("ROAD_DANGER", "Zagrożenie na drodze", Icons.Default.ReportProblem, HazardColors.roadDanger)
    )

    var selectedType by remember { mutableStateOf(choices.first().type) }
    var selectedSpeedLimit by remember { mutableIntStateOf(50) }
    var description by remember { mutableStateOf("") }
    val speedLimits = listOf(50, 60, 70, 80, 90, 100, 120, 140)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Zgłoś zdarzenie na trasie",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Zamknij")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!currentAddress.isNullOrBlank()) {
                    Text(
                        text = "📍 $currentAddress",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = "Wybierz rodzaj zdarzenia:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )

                choices.forEach { choice ->
                    val isSelected = selectedType == choice.type
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) choice.color.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = if (isSelected) androidx.compose.foundation.BorderStroke(2.dp, choice.color) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedType = choice.type }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(choice.color.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = choice.icon,
                                    contentDescription = null,
                                    tint = choice.color,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Text(
                                text = choice.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (selectedType == "SPEED_CAMERA" || selectedType == "POLICE_CHECK") {
                    Text(
                        text = "Ograniczenie prędkości (km/h):",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        speedLimits.take(4).forEach { limit ->
                            SpeedChip(
                                limit = limit,
                                isSelected = selectedSpeedLimit == limit,
                                onClick = { selectedSpeedLimit = limit },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        speedLimits.takeLast(4).forEach { limit ->
                            SpeedChip(
                                limit = limit,
                                isSelected = selectedSpeedLimit == limit,
                                onClick = { selectedSpeedLimit = limit },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Krótki opis (opcjonalnie)") },
                    placeholder = { Text("np. radiowóz z suszarką, prawy pas zablokowany") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val defaultTitle = choices.firstOrNull { it.type == selectedType }?.title ?: "Zdarzenie"
                    val desc = description.ifBlank { defaultTitle }
                    val limit = if (selectedType == "SPEED_CAMERA" || selectedType == "POLICE_CHECK") selectedSpeedLimit else null
                    onReport(selectedType, limit, desc)
                    onDismiss()
                },
                modifier = Modifier.testTag("confirm_report_hazard_button")
            ) {
                Text("Zgłoś zdarzenie")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Anuluj")
            }
        }
    )
}

@Composable
private fun SpeedChip(
    limit: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier.clickable { onClick() }
    ) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$limit",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
