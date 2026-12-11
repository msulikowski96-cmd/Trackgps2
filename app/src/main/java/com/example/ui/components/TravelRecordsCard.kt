package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.DaySessionEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import com.example.data.stats.TravelRecordsCalculator
import com.example.ui.theme.appColors
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Rekordy i podsumowanie wszystkich zapisanych dni. */
@Composable
fun TravelRecordsCard(
    sessions: List<DaySessionEntity>,
    loadTripsAndPlaces: (suspend (List<Long>) -> Pair<List<TripEntity>, List<PlaceEntity>>)?,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now(),
) {
    var details by remember { mutableStateOf<Pair<List<TripEntity>, List<PlaceEntity>>>(emptyList<TripEntity>() to emptyList()) }
    val ids = sessions.map { it.id }
    LaunchedEffect(ids, loadTripsAndPlaces) {
        details = if (loadTripsAndPlaces == null || ids.isEmpty()) emptyList<TripEntity>() to emptyList()
        else try {
            loadTripsAndPlaces(ids)
        } catch (_: Exception) {
            emptyList<TripEntity>() to emptyList()
        }
    }
    val r = TravelRecordsCalculator.compute(sessions, details.first, details.second, today)
    if (r.activeDays == 0) return
    val c = MaterialTheme.appColors

    AppCard(modifier = modifier.testTag("travel_records_card")) {
        CardHeader(
            title = "Rekordy",
            subtitle = r.firstDay?.let { "Od ${date(it)}" } ?: "Wszystkie zapisane dni",
            icon = Icons.Default.EmojiEvents,
            iconTint = c.accent
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                label = "Łącznie",
                value = kmText(r.totalKm),
                icon = Icons.Default.Route,
                accent = MaterialTheme.colorScheme.primary,
                caption = "${r.tripCount} ${tripsWord(r.tripCount)}",
                modifier = Modifier.weight(1.2f)
            )
            StatTile(
                label = "Dni",
                value = "${r.activeDays}",
                icon = Icons.Default.Today,
                accent = c.success,
                caption = "z jazdą",
                modifier = Modifier.weight(0.8f)
            )
            StatTile(
                label = "Seria",
                value = "${r.currentStreak}",
                icon = Icons.Default.LocalFireDepartment,
                accent = c.accent,
                caption = "${daysWord(r.currentStreak)} z rzędu",
                modifier = Modifier
                    .weight(0.9f)
                    .testTag("records_current_streak")
            )
        }
        Spacer(Modifier.height(10.dp))
        r.longestDay?.let {
            FactRow(Icons.Default.Today, MaterialTheme.colorScheme.primary, "Najdłuższy dzień", kmText(it.km), detail = date(it.date))
        }
        r.longestTrip?.let { t ->
            FactRow(
                modeIcon(t.mode), modeColor(t.mode), "Najdłuższy przejazd", kmText(t.km),
                detail = listOfNotNull(t.date?.let { date(it) }, durationText(t.millis), modeName(t.mode).lowercase()).joinToString(" · "),
                modifier = Modifier.testTag("records_longest_trip")
            )
        }
        if (r.topSpeedKmh > 0) {
            FactRow(
                Icons.Default.Speed, c.warning, "Najwyższa prędkość",
                String.format(Locale("pl", "PL"), "%.0f km/h", r.topSpeedKmh),
                detail = r.topSpeedDate?.let { date(it) }
            )
        }
        if (r.longestStreak > 1) {
            FactRow(
                Icons.Default.LocalFireDepartment, c.accent, "Najdłuższa seria",
                "${r.longestStreak} ${daysWord(r.longestStreak)}",
                detail = r.longestStreakEnd?.let { "do ${date(it)}" }
            )
        }
        r.favouritePlace?.let { p ->
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = c.cardBorder.copy(alpha = 0.6f))
            Spacer(Modifier.height(6.dp))
            FactRow(
                Icons.Default.Place, c.place, p.name, "${p.visits}×",
                detail = "Ulubione miejsce · łącznie ${durationText(p.totalMinutes * 60_000)}"
            )
        }
    }
}

private val pl = Locale("pl", "PL")

private fun date(d: LocalDate): String =
    "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, pl).trimEnd('.')} ${d.year}"

private fun daysWord(n: Int) = if (n == 1) "dzień" else "dni"
