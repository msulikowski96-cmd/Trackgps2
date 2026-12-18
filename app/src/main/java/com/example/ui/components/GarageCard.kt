package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.VehicleEntity
import com.example.data.repository.FuelConsumptionStats
import com.example.ui.theme.appColors
import java.util.Locale

private val pl = Locale("pl", "PL")

@Composable
fun GarageCard(
    vehicle: VehicleEntity?,
    stats: FuelConsumptionStats?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (vehicle == null) return
    val appColors = MaterialTheme.appColors

    val daysInsp = vehicle.daysUntilInspection()
    val daysIns = vehicle.daysUntilInsurance()
    val kmOil = vehicle.kmUntilOilChange()

    val deadlineInfo = when {
        daysInsp != null && daysInsp <= 30 -> "Przegląd za $daysInsp dni" to if (daysInsp <= 14) appColors.danger else appColors.warning
        daysIns != null && daysIns <= 30 -> "OC za $daysIns dni" to if (daysIns <= 14) appColors.danger else appColors.warning
        kmOil != null && kmOil <= 1500 -> "Olej za ${String.format(pl, "%.0f km", kmOil)}" to appColors.warning
        daysInsp != null -> "Przegląd za $daysInsp dni" to appColors.success
        else -> "Auto gotowe do drogi" to appColors.success
    }

    AppCard(
        onClick = onClick,
        modifier = modifier.testTag("garage_summary_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconBadge(icon = Icons.Default.DirectionsCar, tint = MaterialTheme.colorScheme.primary)

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = vehicle.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Pill(text = deadlineInfo.first, color = deadlineInfo.second)
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "${vehicle.licensePlate} · ${String.format(pl, "%,.0f km", vehicle.odometerKm)}${if (stats?.averageLitersPer100Km != null) " · ${String.format(pl, "%.1f l/100km", stats.averageLitersPer100Km)}" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                Icons.Default.ChevronRight,
                contentDescription = "Otwórz garaż",
                tint = MaterialTheme.colorScheme.outline
            )
        }
    }
}
