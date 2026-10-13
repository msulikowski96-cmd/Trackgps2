package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.export.MileageReportBuilder
import com.example.data.export.RouteExporter
import com.example.data.model.DaySessionEntity

/**
 * Miesięczny raport przebiegu (kilometrówka): podsumowanie dni z licznika pojazdu i z GPS
 * oraz eksport do pliku CSV, który otwiera się w Excelu / Arkuszach Google.
 */
@Composable
fun MileageReportCard(
    sessions: List<DaySessionEntity>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val months = remember(sessions) { MileageReportBuilder.availableMonths(sessions) }
    var selectedMonth by remember { mutableStateOf<String?>(null) }

    if (months.isEmpty()) return

    val month = selectedMonth?.takeIf { it in months } ?: months.first()
    val monthIndex = months.indexOf(month)
    val report = remember(sessions, month) { MileageReportBuilder.build(sessions, month) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("mileage_report_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.3f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Raport przebiegu (kilometrówka)",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        "Miesięczne podsumowanie km z licznika i GPS – eksport do Excela",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Starsze miesiące mają wyższy indeks na liście (lista jest od najnowszego).
                IconButton(
                    onClick = { selectedMonth = months[monthIndex + 1] },
                    enabled = monthIndex < months.lastIndex
                ) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Poprzedni miesiąc")
                }
                Text(
                    text = MileageReportBuilder.monthLabel(month),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                IconButton(
                    onClick = { selectedMonth = months[monthIndex - 1] },
                    enabled = monthIndex > 0
                ) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Następny miesiąc")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MileageStat(label = "Dni", value = report.daysCount.toString())
                MileageStat(
                    label = "Z licznika",
                    value = if (report.daysWithOdometer > 0) {
                        MileageReportBuilder.formatKm(report.totalOdometerKm) + " km"
                    } else "brak"
                )
                MileageStat(
                    label = "Z GPS",
                    value = MileageReportBuilder.formatKm(report.totalGpsKm) + " km"
                )
            }

            if (report.daysWithOdometer < report.daysCount) {
                Text(
                    "Stan licznika uzupełniono w ${report.daysWithOdometer} z ${report.daysCount} dni – " +
                        "uzupełnij go w szczegółach dnia, aby przebieg z licznika był pełny.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = {
                    try {
                        RouteExporter.shareExportFile(
                            context = context,
                            fileName = MileageReportBuilder.fileName(month),
                            content = MileageReportBuilder.toCsv(report),
                            mimeType = "text/csv"
                        )
                    } catch (e: Exception) {
                        Toast.makeText(context, "Nie udało się wyeksportować raportu", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mileage_report_export_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Eksportuj raport (CSV)", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MileageStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
