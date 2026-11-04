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
import androidx.compose.foundation.layout.height
import com.example.ui.theme.appColors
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

    AppCard(modifier = modifier.testTag("mileage_report_card")) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CardHeader(
                title = "Kilometrówka",
                subtitle = "Miesięczny raport z licznika i GPS – eksport do Excela",
                icon = Icons.Default.Description,
                iconTint = MaterialTheme.appColors.success
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f), CircleShape),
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
                    text = MileageReportBuilder.monthLabel(month).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatTile(label = "Dni", value = report.daysCount.toString(), modifier = Modifier.weight(0.7f))
                StatTile(
                    label = "Z licznika",
                    value = if (report.daysWithOdometer > 0) MileageReportBuilder.formatKm(report.totalOdometerKm) else "–",
                    caption = "km",
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = "Z GPS",
                    value = MileageReportBuilder.formatKm(report.totalGpsKm),
                    caption = "km",
                    modifier = Modifier.weight(1f)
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
                    .height(48.dp)
                    .testTag("mileage_report_export_button")
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Eksportuj raport (CSV)", style = MaterialTheme.typography.labelLarge)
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
