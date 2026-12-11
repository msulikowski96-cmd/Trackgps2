package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.DaySessionEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import com.example.data.stats.PeriodStats
import com.example.data.stats.StatsPeriod
import com.example.data.stats.TravelStats
import com.example.ui.theme.appColors
import java.time.LocalDate
import java.util.Locale

/**
 * Statystyki tygodnia / miesiąca / roku: dystans (z porównaniem do poprzedniego okresu), czas w ruchu,
 * aktywne dni, średnie, prędkość, postoje, wykres kilometrów, pora dnia, dni tygodnia,
 * styl jazdy, koszt paliwa, środki transportu i najczęstsze miejsca.
 *
 * [loadTripsAndPlaces] pobiera przejazdy i miejsca dla podanych dni (null = tylko dane z dni).
 */
@Composable
fun TravelStatsCard(
    sessions: List<DaySessionEntity>,
    loadTripsAndPlaces: (suspend (List<Long>) -> Pair<List<TripEntity>, List<PlaceEntity>>)?,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now(),
    /** Łączna ocena stylu jazdy z podanych dni (null = bez tej sekcji). */
    loadDrivingScore: (suspend (List<Long>) -> com.example.data.stats.DrivingScore?)? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var fuel by remember { mutableStateOf(com.example.data.stats.FuelCosts.load(context)) }
    var showFuelDialog by remember { mutableStateOf(false) }
    var drivingScore by remember { mutableStateOf<com.example.data.stats.DrivingScore?>(null) }
    if (showFuelDialog) {
        FuelSettingsDialog(
            initial = fuel,
            onDismiss = { showFuelDialog = false },
            onSave = { settings ->
                showFuelDialog = false
                fuel = settings
                com.example.data.stats.FuelCosts.save(context, settings)
            }
        )
    }
    val appColors = MaterialTheme.appColors
    var period by remember { mutableStateOf(StatsPeriod.WEEK) }
    var offset by remember { mutableIntStateOf(0) }
    var selectedDay by remember { mutableStateOf<Int?>(null) }
    var details by remember { mutableStateOf<Pair<List<TripEntity>, List<PlaceEntity>>>(emptyList<TripEntity>() to emptyList()) }

    val range = TravelStats.range(period, today, offset)
    val sessionIds = TravelStats.sessionsIn(range, sessions).map { it.id }
    LaunchedEffect(sessionIds, loadTripsAndPlaces) {
        selectedDay = null
        details = if (loadTripsAndPlaces == null || sessionIds.isEmpty()) emptyList<TripEntity>() to emptyList()
        else try {
            loadTripsAndPlaces(sessionIds)
        } catch (_: Exception) {
            emptyList<TripEntity>() to emptyList()
        }
    }
    val stats = TravelStats.compute(period, today, offset, sessions, details.first, details.second)
    LaunchedEffect(sessionIds, loadDrivingScore) {
        drivingScore = if (loadDrivingScore == null || sessionIds.isEmpty()) null
        else try {
            loadDrivingScore(sessionIds)
        } catch (_: Exception) {
            null
        }
    }

    AppCard(modifier = modifier.testTag("travel_stats_card")) {
        CardHeader(
            title = "Statystyki",
            subtitle = "Dystans, czas, pory dnia i miejsca",
            icon = Icons.Default.Insights,
            iconTint = appColors.info
        )
        Spacer(Modifier.height(10.dp))

        // Tydzień / miesiąc / rok
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(StatsPeriod.WEEK to "Tydzień", StatsPeriod.MONTH to "Miesiąc", StatsPeriod.YEAR to "Rok").forEach { (p, label) ->
                FilterChip(
                    selected = period == p,
                    onClick = { period = p; offset = 0 },
                    label = { Text(label) },
                    modifier = Modifier.testTag("stats_period_${p.name.lowercase()}")
                )
            }
        }

        // Wybór okresu: ‹ Ten tydzień ›
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { offset -= 1 }, modifier = Modifier.testTag("stats_prev")) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "Poprzedni okres")
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stats.range.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "${shortDate(stats.range.start)} – ${shortDate(stats.range.end)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { offset += 1 }, enabled = offset < 0, modifier = Modifier.testTag("stats_next")) {
                Icon(Icons.Default.ChevronRight, contentDescription = "Następny okres")
            }
        }

        // Najważniejsze liczby (kafelki równej wysokości, także gdy któryś nie ma opisu)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)
        ) {
            StatTile(
                label = "Dystans",
                value = "${km(stats.totalKm)} km",
                icon = Icons.Default.Route,
                accent = MaterialTheme.colorScheme.primary,
                caption = changeCaption(stats),
                modifier = Modifier.weight(1.05f).fillMaxHeight()
            )
            StatTile(
                label = "W ruchu",
                value = shortDuration(stats.movingMillis),
                icon = Icons.Default.Schedule,
                accent = appColors.info,
                caption = "${stats.tripCount} ${tripsLabel(stats.tripCount)}",
                modifier = Modifier.weight(1.1f).fillMaxHeight()
            )
            StatTile(
                label = "Dni",
                value = "${stats.activeDays}",
                icon = Icons.Default.Today,
                accent = appColors.success,
                caption = "z ${totalDays(stats, today)}",
                modifier = Modifier.weight(0.7f).fillMaxHeight()
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.testTag("stats_more_tiles")) {
            MiniStat(
                label = "Na dzień",
                value = "${km(stats.avgKmPerActiveDay)} km",
                caption = "średnio",
                icon = Icons.Default.CalendarMonth,
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            MiniStat(
                label = "Prędkość",
                value = String.format(plLocale, "%.0f km/h", stats.avgMovingKmh),
                caption = if (stats.maxSpeedKmh > 0) String.format(plLocale, "maks. %.0f", stats.maxSpeedKmh) else "średnia",
                icon = Icons.Default.Speed,
                accent = appColors.warning,
                modifier = Modifier.weight(1f)
            )
            MiniStat(
                label = "Postoje",
                value = shortDuration(stats.stopMillis),
                caption = "${stats.placeVisits} ${visitsLabel(stats.placeVisits)}",
                icon = Icons.Default.PauseCircle,
                accent = appColors.place,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(14.dp))
        DailyKmChart(stats = stats, selected = selectedDay, onSelect = { selectedDay = it })

        stats.longestTrip?.let { t ->
            Spacer(Modifier.height(8.dp))
            FactRow(
                icon = modeIcon(t.mode),
                tint = modeColor(t.mode),
                label = "Najdłuższy przejazd",
                detail = listOfNotNull(t.date?.let { dayName(it) }, durationText(t.millis)).joinToString(" · "),
                value = kmText(t.km),
                modifier = Modifier.testTag("stats_longest_trip")
            )
        }

        // Kiedy jesteś w ruchu: rozkład godzinowy
        if (stats.tripCount > 0) {
            SectionDivider()
            StatsSectionLabel(
                "Pora dnia",
                trailing = if (stats.typicalStartMinute != null && stats.typicalEndMinute != null)
                    "zwykle ${clockFromMinutes(stats.typicalStartMinute)} – ${clockFromMinutes(stats.typicalEndMinute)}"
                else null
            )
            Spacer(Modifier.height(6.dp))
            HourlyActivityChart(minutes = stats.hourlyMinutes, perDayDivisor = stats.activeDays)
        }

        // Dni tygodnia (w miesiącu i roku)
        if (stats.period != StatsPeriod.WEEK && stats.activeDays > 0) {
            SectionDivider()
            StatsSectionLabel("Dni tygodnia", trailing = "średnio km")
            Spacer(Modifier.height(8.dp))
            WeekdayBars(stats.weekdayAvgKm)
        }

        // Styl jazdy w tym okresie
        drivingScore?.let { ds ->
            SectionDivider()
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("stats_driving_score")) {
                ScoreRing(ds.score, size = 52.dp, stroke = 6.dp)
                Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                    Text("Styl jazdy: ${ds.label}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "${ds.harshBrakings} gwałt. hamowań · ${ds.harshAccelerations} gwałt. przyspieszeń",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Koszt paliwa
        SectionDivider()
        val fuelSettings = fuel
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("stats_fuel")) {
            Icon(Icons.Default.LocalGasStation, contentDescription = null, tint = appColors.warning, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                if (fuelSettings == null) {
                    Text("Koszt paliwa", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text("Podaj spalanie i cenę, a policzymy koszt każdego tygodnia i miesiąca.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val c = com.example.data.stats.FuelCosts.cost(com.example.data.stats.FuelCosts.carKm(stats), fuelSettings)
                    Text(
                        String.format(plLocale, "Paliwo: %.1f l · %.2f zł", c.liters, c.cost),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        String.format(plLocale, "%.2f zł/km · %.1f l/100 km · %.2f zł/l",
                            c.costPerKm, fuelSettings.litersPer100Km, fuelSettings.pricePerLiter),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            androidx.compose.material3.TextButton(onClick = { showFuelDialog = true }, modifier = Modifier.testTag("stats_fuel_edit")) {
                Text(if (fuelSettings == null) "Ustaw" else "Zmień")
            }
        }

        if (stats.modes.isNotEmpty()) {
            SectionDivider()
            StatsSectionLabel(
                "Czym się poruszałeś",
                trailing = if (stats.activeMillis > 0) "aktywnie ${durationText(stats.activeMillis)}" else null
            )
            Spacer(Modifier.height(8.dp))
            ModeBreakdown(stats.modes)
        }

        if (stats.topPlaces.isNotEmpty()) {
            SectionDivider()
            StatsSectionLabel(
                "Najczęstsze miejsca",
                trailing = "${stats.uniquePlaces} ${placesLabel(stats.uniquePlaces)}"
            )
            Spacer(Modifier.height(4.dp))
            stats.topPlaces.forEachIndexed { i, p ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${i + 1}",
                        style = MaterialTheme.typography.labelLarge,
                        color = appColors.place,
                        modifier = Modifier.width(18.dp)
                    )
                    Column(modifier = Modifier.padding(start = 6.dp).weight(1f)) {
                        Text(
                            p.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        Text(
                            "${p.visits} ${visitsLabel(p.visits)} · łącznie ${duration(p.totalMinutes * 60_000)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** Mniejsza statystyka w rzędzie: ikona z etykietą, wartość i opis. */
@Composable
private fun MiniStat(
    label: String,
    value: String,
    caption: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
            Text(
                label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = com.example.ui.theme.TabularNumbers),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable
private fun SectionDivider() {
    Spacer(Modifier.height(12.dp))
    HorizontalDivider(color = MaterialTheme.appColors.cardBorder.copy(alpha = 0.6f))
    Spacer(Modifier.height(10.dp))
}

/** Liczba dni w okresie, które już minęły (dla bieżącego okresu) albo wszystkich. */
private fun totalDays(stats: PeriodStats, today: LocalDate): Int {
    val end = if (stats.range.end.isAfter(today)) today else stats.range.end
    return if (end.isBefore(stats.range.start)) 0
    else (java.time.temporal.ChronoUnit.DAYS.between(stats.range.start, end) + 1).toInt()
}

private fun placesLabel(n: Int) = when {
    n == 1 -> "miejsce"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "miejsca"
    else -> "miejsc"
}

/** Słupki: kilometry dzień po dniu. Dotknięcie słupka pokazuje jego wartość. */
@Composable
private fun DailyKmChart(stats: PeriodStats, selected: Int?, onSelect: (Int?) -> Unit) {
    val barColor = MaterialTheme.colorScheme.primary
    val emptyColor = MaterialTheme.colorScheme.outlineVariant
    val baseline = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textColor = MaterialTheme.colorScheme.onSurface
    val days = stats.days
    val maxKm = days.maxOfOrNull { it.km }?.takeIf { it > 0 } ?: 1.0
    val best = stats.bestDay
    val showAll = days.size <= 12

    // Podpis nad wykresem: wybrany dzień albo najlepszy dzień
    val isYear = stats.period == StatsPeriod.YEAR
    val barName: (LocalDate) -> String = { if (isYear) monthName(it) else dayName(it) }
    val caption = selected?.let { i -> days.getOrNull(i) }?.let { "${barName(it.date)}: ${km(it.km)} km" }
        ?: best?.let { "Najwięcej: ${barName(it.date)} – ${km(it.km)} km" }
        ?: "Brak przejazdów w tym okresie"
    Text(caption, style = MaterialTheme.typography.bodySmall, color = labelColor, modifier = Modifier.testTag("stats_chart_caption"))
    Spacer(Modifier.height(6.dp))

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(130.dp)
            .testTag("stats_chart")
            .pointerInput(days.size) {
                detectTapGestures { tap ->
                    val slot = size.width / days.size.toFloat()
                    val i = (tap.x / slot).toInt().coerceIn(0, days.size - 1)
                    onSelect(if (selected == i) null else i)
                }
            }
    ) {
        val labelH = 18.dp.toPx()
        val valueH = 16.dp.toPx()
        val chartH = size.height - labelH - valueH
        val slot = size.width / days.size
        // Odstęp między słupkami co najmniej 2 dp; słupek najwyżej 22 dp szerokości
        val barW = (slot - 2.dp.toPx()).coerceAtMost(22.dp.toPx()).coerceAtLeast(2.dp.toPx())
        val radius = minOf(4.dp.toPx(), barW / 2)
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = 11.dp.toPx()
        }
        val baseY = valueH + chartH

        days.forEachIndexed { i, d ->
            val cx = slot * i + slot / 2
            val h = if (d.km > 0) (d.km / maxKm * chartH).toFloat().coerceAtLeast(3.dp.toPx()) else 2.dp.toPx()
            val color = when {
                d.km <= 0 -> emptyColor
                selected != null && selected != i -> barColor.copy(alpha = 0.45f)
                else -> barColor
            }
            // Zaokrąglona góra, płaski dół przy osi
            val left = cx - barW / 2
            val top = baseY - h
            val path = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = left, top = top, right = left + barW, bottom = baseY,
                        topLeftCornerRadius = CornerRadius(radius), topRightCornerRadius = CornerRadius(radius),
                        bottomLeftCornerRadius = CornerRadius.Zero, bottomRightCornerRadius = CornerRadius.Zero
                    )
                )
            }
            drawPath(path, color)

            // Wartość nad słupkiem: tylko najlepszy albo wybrany dzień
            if ((selected == i || (selected == null && best?.date == d.date)) && d.km > 0) {
                paint.color = textColor.toArgbInt()
                paint.isFakeBoldText = true
                drawContext.canvas.nativeCanvas.drawText(km(d.km), cx, top - 4.dp.toPx(), paint)
                paint.isFakeBoldText = false
            }
            // Etykiety osi X: wszystkie dni tygodnia; w miesiącu co 5. dzień
            val dayNum = d.date.dayOfMonth
            if (showAll || dayNum == 1 || dayNum % 5 == 0) {
                paint.color = labelColor.toArgbInt()
                drawContext.canvas.nativeCanvas.drawText(d.label, cx, size.height - 4.dp.toPx(), paint)
            }
        }
        // Linia bazowa
        drawLine(baseline, Offset(0f, baseY), Offset(size.width, baseY), strokeWidth = 1.dp.toPx())
    }
}

private fun androidx.compose.ui.graphics.Color.toArgbInt(): Int = android.graphics.Color.argb(
    (alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt()
)

private val plLocale = Locale("pl", "PL")

private fun km(v: Double): String =
    if (v >= 100) String.format(plLocale, "%.0f", v) else String.format(plLocale, "%.1f", v)

private fun duration(ms: Long): String {
    val totalMin = ms / 60_000
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h == 0L -> "$m min"
        m == 0L -> "$h h"
        else -> "$h h $m min"
    }
}

/** Krótko: zmiana względem poprzedniego okresu. */
private fun changeCaption(stats: PeriodStats): String? {
    val p = stats.changePercent ?: return null
    return when {
        p > 0 -> "▲ $p% vs poprz."
        p < 0 -> "▼ ${-p}% vs poprz."
        else -> "= poprz."
    }
}

/** Czas do kafelka: „35 min” albo „4,2 h”. */
private fun shortDuration(ms: Long): String {
    val min = ms / 60_000
    return if (min < 60) "$min min" else String.format(plLocale, "%.1f h", min / 60.0)
}

private fun tripsLabel(n: Int) = when {
    n == 1 -> "przejazd"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "przejazdy"
    else -> "przejazdów"
}

private fun visitsLabel(n: Int) = when {
    n == 1 -> "wizyta"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "wizyty"
    else -> "wizyt"
}

private fun shortDate(d: LocalDate): String =
    "${d.dayOfMonth} ${d.month.getDisplayName(java.time.format.TextStyle.SHORT, plLocale).trimEnd('.')}"

private fun monthName(d: LocalDate): String =
    "${d.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, plLocale).replaceFirstChar { it.uppercase(plLocale) }} ${d.year}"

private fun dayName(d: LocalDate): String =
    "${d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, plLocale).replaceFirstChar { it.uppercase(plLocale) }}, ${shortDate(d)}"

/** Ustawienia paliwa: spalanie (l/100 km) i cena (zł/l). */
@Composable
private fun FuelSettingsDialog(
    initial: com.example.data.stats.FuelSettings?,
    onDismiss: () -> Unit,
    onSave: (com.example.data.stats.FuelSettings?) -> Unit,
) {
    val pl = java.util.Locale("pl", "PL")
    var consumption by remember { mutableStateOf(initial?.let { String.format(pl, "%.1f", it.litersPer100Km) } ?: "") }
    var price by remember { mutableStateOf(initial?.let { String.format(pl, "%.2f", it.pricePerLiter) } ?: "") }
    val parsed = com.example.data.stats.FuelSettings(
        com.example.data.stats.FuelCosts.parse(consumption) ?: 0.0,
        com.example.data.stats.FuelCosts.parse(price) ?: 0.0
    )
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Koszt paliwa") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Liczymy koszt z przejechanych kilometrów samochodem.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.material3.OutlinedTextField(
                    value = consumption, onValueChange = { consumption = it.take(5) },
                    label = { Text("Średnie spalanie (l/100 km)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    modifier = Modifier.testTag("fuel_consumption")
                )
                androidx.compose.material3.OutlinedTextField(
                    value = price, onValueChange = { price = it.take(6) },
                    label = { Text("Cena paliwa (zł/l)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    modifier = Modifier.testTag("fuel_price")
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { onSave(parsed) }, enabled = parsed.isValid,
                modifier = Modifier.testTag("fuel_save")) { Text("Zapisz") }
        },
        dismissButton = {
            Row {
                if (initial != null) androidx.compose.material3.TextButton(onClick = { onSave(null) }) { Text("Wyłącz") }
                androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Anuluj") }
            }
        }
    )
}
