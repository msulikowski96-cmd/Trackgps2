package com.example.ui.screens

import androidx.compose.material3.ButtonDefaults
import com.example.ui.components.HeroDivider
import com.example.ui.components.HeroStat
import com.example.ui.components.HeroSurface
import com.example.ui.components.OdometerSummaryCard
import com.example.ui.components.Pill
import com.example.ui.components.ValueWithUnit
import com.example.ui.theme.appColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.example.data.export.RouteExporter
import com.example.data.model.DaySessionEntity
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TimelineEvent
import com.example.data.model.TransportMode
import com.example.data.model.TripEntity
import com.example.ui.components.AddWaypointDialog
import com.example.ui.components.OdometerDialog
import com.example.ui.components.RouteElevationAndSpeedChart
import com.example.ui.components.TrackingMap
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun extractPhotoUri(addressDetails: String?): String? {
    if (addressDetails == null) return null
    if (addressDetails.startsWith("[Zdjęcie: ")) {
        val endIndex = addressDetails.indexOf("]")
        if (endIndex != -1) {
            return addressDetails.substring(10, endIndex)
        }
    }
    return null
}

fun cleanAddressDetails(addressDetails: String?): String? {
    if (addressDetails == null) return null
    if (addressDetails.startsWith("[Zdjęcie: ")) {
        val endIndex = addressDetails.indexOf("]")
        if (endIndex != -1) {
            return addressDetails.substring(endIndex + 1).trim()
        }
    }
    return addressDetails
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayDetailScreen(
    session: DaySessionEntity,
    points: List<LocationPointEntity>,
    trips: List<TripEntity>,
    places: List<PlaceEntity>,
    timelineEvents: List<TimelineEvent>,
    onBackClick: () -> Unit,
    onAddWaypoint: (sessionId: Long, name: String, category: String, note: String, lat: Double, lon: Double) -> Unit = { _, _, _, _, _, _ -> },
    onUpdateOdometers: (sessionId: Long, startKm: Double?, endKm: Double?) -> Unit = { _, _, _ -> },
    onUpdatePlaceName: ((placeId: Long, newName: String) -> Unit)? = null,
    onStartRoute: (Long) -> Unit = {},
    onAddBatchWaypoints: ((sessionId: Long, points: List<com.example.data.repository.PhotoLocationData>, optimize: Boolean) -> Unit)? = null,
    /** Prowadzenie tylko po wklejonych adresach (bez miejsc już zapisanych w tym dniu). */
    onStartPastedRoute: (name: String, points: List<com.example.data.repository.PhotoLocationData>, optimize: Boolean) -> Unit = { _, _, _ -> },
    onGeocodeAddress: (suspend (String) -> Pair<Double, Double>?)? = null,
    onOptimizeRoute: ((sessionId: Long) -> Unit)? = null
) {
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showAddWaypointDialog by remember { mutableStateOf(false) }
    var showPasteAddressesDialog by remember { mutableStateOf(false) }
    var showOdometerDialog by remember { mutableStateOf(false) }

    if (showPasteAddressesDialog) {
        com.example.ui.components.PasteAddressesDialog(
            isCreatingNewRoute = false,
            titleText = "Wklej adresy do tego dnia",
            confirmButtonLabel = "Wstaw punkty do dnia",
            onDismiss = { showPasteAddressesDialog = false },
            onGeocodeAddress = { addr ->
                onGeocodeAddress?.invoke(addr)
            },
            onConfirmPoints = { points, name, startNavigation, optimize ->
                showPasteAddressesDialog = false
                if (startNavigation) onStartPastedRoute(name, points, optimize)
                else onAddBatchWaypoints?.invoke(session.id, points, optimize)
            }
        )
    }

    val tabs = listOf("Oś czasu", "Wykres", "Podróże ${trips.size}", "Miejsca ${places.size}")

    val durationMillis = if (session.endTime != null) {
        session.endTime - session.startTime
    } else {
        System.currentTimeMillis() - session.startTime
    }
    val hours = durationMillis / (1000 * 60 * 60)
    val minutes = (durationMillis / (1000 * 60)) % 60
    val durationFormatted = when {
        hours > 0 && minutes > 0 -> "$hours h $minutes min"
        hours > 0 -> "$hours h"
        else -> "$minutes min"
    }
    val distanceKm = session.totalDistanceMeters / 1000.0
    val distanceFormatted = String.format(Locale.getDefault(), "%.1f km", distanceKm)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = session.formattedDate,
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "$distanceFormatted • $durationFormatted",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Wróć"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showExportDialog = true },
                        modifier = Modifier.testTag("export_route_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Eksportuj i udostępnij trasę"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Podsumowanie dnia + uruchomienie nawigacji
            item {
                val c = MaterialTheme.appColors
                val hm = remember { java.text.SimpleDateFormat("HH:mm", Locale.getDefault()) }
                val timeRange = hm.format(java.util.Date(session.startTime)) +
                    (session.endTime?.let { " – " + hm.format(java.util.Date(it)) } ?: "")
                HeroSurface(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val statusColor = if (session.isActive) c.heroAccent else c.heroContentMuted
                            com.example.ui.components.PulsingDot(color = statusColor, pulsing = session.isActive)
                            com.example.ui.components.Overline(text = if (session.isActive) "W toku" else "Zakończony", color = statusColor)
                        }
                        com.example.ui.components.Overline(text = timeRange, color = c.heroContentMuted)
                    }
                    Column {
                        com.example.ui.components.Overline(text = "Dystans dnia", color = c.heroContentMuted)
                        ValueWithUnit(
                            value = String.format(Locale.getDefault(), "%.1f", distanceKm),
                            unit = "km · $durationFormatted",
                            color = c.heroContent,
                            unitColor = c.heroContentMuted,
                            valueStyle = MaterialTheme.typography.displayLarge
                        )
                    }
                    Column {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.heroLine))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HeroStat(label = "Podróże", value = "${trips.size}", unit = "", modifier = Modifier.weight(1f))
                            HeroDivider()
                            HeroStat(label = "Miejsca", value = "${places.size}", unit = "", modifier = Modifier.weight(1f))
                            HeroDivider()
                            HeroStat(
                                label = "Licznik",
                                value = session.odometerDistanceKm?.let { String.format(Locale.getDefault(), "%.0f", it) } ?: "–",
                                unit = if (session.odometerDistanceKm != null) "km" else "",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.heroLine))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onStartRoute(session.id) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = c.heroContent,
                                contentColor = c.hero
                            )
                        ) {
                            Icon(
                                imageVector = androidx.compose.material.icons.Icons.Default.PlayArrow,
                                contentDescription = "Rozpocznij",
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Nawiguj trasą", style = MaterialTheme.typography.labelLarge)
                        }
                        if (places.size > 2) {
                            Button(
                                onClick = { onOptimizeRoute?.invoke(session.id) },
                                modifier = Modifier.height(48.dp),
                                shape = MaterialTheme.shapes.medium,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = c.heroControl,
                                    contentColor = c.heroContent
                                )
                            ) {
                                Icon(Icons.Default.Route, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Optymalizuj", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            // Full Day Map
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    TrackingMap(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp),
                        points = points,
                        places = places,
                        isTrackingActive = session.isActive,
                        autoCenterOnCurrent = true,
                        onUpdatePlaceName = onUpdatePlaceName
                    )
                }
            }

            // Ruch i aktywność: oś dnia, najdłuższy przejazd i postój, prędkości
            item {
                com.example.ui.components.DayMovementSummaryCard(
                    liveState = com.example.data.model.LiveTrackingState(),
                    recentPoints = points,
                    todayTrips = trips,
                    todayPlaces = places,
                    session = session,
                    title = "Ruch i aktywność",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            // Licznik kilometrów
            item {
                OdometerSummaryCard(
                    startKm = session.startOdometerKm,
                    endKm = session.endOdometerKm,
                    diffKm = session.odometerDistanceKm,
                    subtitle = "Stan licznika pojazdu z tego dnia",
                    editLabel = "Edytuj",
                    onEdit = { showOdometerDialog = true },
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("detail_odometer_card"),
                    editButtonModifier = Modifier.testTag("detail_edit_odometer_button")
                )
            }

            // Styl jazdy (liczony w tle z punktów GPS)
            item {
                val drivingScore by androidx.compose.runtime.produceState<com.example.data.stats.DrivingScore?>(null, points) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        com.example.data.stats.DrivingScoreCalculator.calculate(points)
                    }
                }
                com.example.ui.components.DrivingScoreCard(
                    score = drivingScore,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            // Tabs Header
            item {
                SecondaryTabRow(
                    selectedTabIndex = selectedTabIndex,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTabIndex == index,
                            onClick = { selectedTabIndex = index },
                            text = {
                                Text(
                                    text = title,
                                    fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 13.sp
                                )
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Tab Content
            when (selectedTabIndex) {
                0 -> {
                    // Timeline Tab
                    if (timelineEvents.isEmpty()) {
                        item {
                            EmptyState(message = "Brak zarejestrowanych zdarzeń na osi czasu.")
                        }
                    } else {
                        items(timelineEvents) { event ->
                            TimelineEventRow(event = event)
                        }
                    }
                }
                1 -> {
                    // Route Speed & Elevation Profile Chart
                    item {
                        RouteElevationAndSpeedChart(
                            points = points,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
                2 -> {
                    // Trips Tab
                    if (trips.isEmpty()) {
                        item {
                            EmptyState(message = "Nie wykryto żadnych podróży w tym dniu.")
                        }
                    } else {
                        items(trips) { trip ->
                            TripCard(trip = trip)
                        }
                    }
                }
                3 -> {
                    // Places & Waypoints Tab
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showAddWaypointDialog = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("add_place_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AddLocationAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Dodaj punkt", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                }

                                Button(
                                    onClick = { showPasteAddressesDialog = true },
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .testTag("paste_places_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentPaste,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Wklej listę adresów", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                }
                            }

                            if (places.size > 2) {
                                FilledTonalButton(
                                    onClick = { onOptimizeRoute?.invoke(session.id) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Route,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Optymalizuj kolejność punktów (najkrótsza trasa)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    if (places.isEmpty()) {
                        item {
                            EmptyState(message = "Brak zapisanych miejsc i punktów. Użyj przycisku powyżej, aby dodać punkt!")
                        }
                    } else {
                        items(places) { place ->
                            PlaceCard(place = place)
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    // Export & Share Dialog
    if (showExportDialog) {
        val context = LocalContext.current
        val clipboardManager = LocalClipboardManager.current
        val cleanDate = session.formattedDate.replace(" ", "_").replace(".", "_")

        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text("Eksportuj i udostępnij", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Wybierz format eksportu trasy z dnia ${session.formattedDate}:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Format GPX
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showExportDialog = false
                                val gpx = RouteExporter.generateGpx(session, points, places)
                                RouteExporter.shareExportFile(
                                    context = context,
                                    fileName = "trasa_$cleanDate.gpx",
                                    content = gpx,
                                    mimeType = "application/gpx+xml"
                                )
                            },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Route, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("Format GPX (.gpx)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text("Strava, Garmin Connect, Komoot, OsmAnd", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // Format KML
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showExportDialog = false
                                val kml = RouteExporter.generateKml(session, points, places)
                                RouteExporter.shareExportFile(
                                    context = context,
                                    fileName = "trasa_$cleanDate.kml",
                                    content = kml,
                                    mimeType = "application/vnd.google-earth.kml+xml"
                                )
                            },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Public, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("Format KML (.kml)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text("OsmAnd, Organic Maps, uMap", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // Raport tekstowy
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showExportDialog = false
                                val summary = RouteExporter.generateSummaryText(session, points, trips, places)
                                RouteExporter.shareTextSummary(context, summary)
                            },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Notes, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("Raport tekstowy", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text("WhatsApp, SMS, Messenger, e-mail", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // Kopiuj do schowka
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showExportDialog = false
                                val summary = RouteExporter.generateSummaryText(session, points, trips, places)
                                clipboardManager.setText(AnnotatedString(summary))
                                Toast.makeText(context, "Skopiowano raport trasy do schowka!", Toast.LENGTH_SHORT).show()
                            },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("Kopiuj do schowka", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text("Zapisz w notatkach telefonu", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text("Zamknij")
                }
            }
        )
    }

    // Add Waypoint Dialog
    if (showAddWaypointDialog) {
        val lastPt = points.lastOrNull()
        val lat = lastPt?.latitude ?: 52.2297
        val lon = lastPt?.longitude ?: 21.0122
        AddWaypointDialog(
            onDismiss = { showAddWaypointDialog = false },
            onConfirm = { name, category, note ->
                onAddWaypoint(session.id, name, category, note, lat, lon)
                showAddWaypointDialog = false
            }
        )
    }

    // Odometer Edit Dialog
    if (showOdometerDialog) {
        OdometerDialog(
            initialStartKm = session.startOdometerKm,
            initialEndKm = session.endOdometerKm,
            dayLabel = session.formattedDate,
            onDismiss = { showOdometerDialog = false },
            onSave = { startKm, endKm ->
                onUpdateOdometers(session.id, startKm, endKm)
            }
        )
    }
}

@Composable
fun TimelineEventRow(event: TimelineEvent) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Timeline dot & vertical connector
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(32.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(
                        when (event) {
                            is TimelineEvent.DayStart -> MaterialTheme.appColors.success
                            is TimelineEvent.DayEnd -> MaterialTheme.appColors.danger
                            is TimelineEvent.PlaceEvent -> MaterialTheme.appColors.place
                            is TimelineEvent.TripEvent -> when (event.mode) {
                                TransportMode.WALK -> MaterialTheme.appColors.success
                                TransportMode.BICYCLE -> MaterialTheme.appColors.warning
                                TransportMode.CAR -> MaterialTheme.appColors.info
                                TransportMode.STATIONARY -> MaterialTheme.appColors.neutral
                            }
                        },
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (event) {
                        is TimelineEvent.DayStart -> Icons.Default.Flag
                        is TimelineEvent.DayEnd -> Icons.Default.StopCircle
                        is TimelineEvent.PlaceEvent -> Icons.Default.Place
                        is TimelineEvent.TripEvent -> when (event.mode) {
                            TransportMode.WALK -> Icons.Default.DirectionsWalk
                            TransportMode.BICYCLE -> Icons.Default.DirectionsBike
                            TransportMode.CAR -> Icons.Default.DirectionsCar
                            TransportMode.STATIONARY -> Icons.Default.PauseCircle
                        }
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Timeline details card
        Card(
            modifier = Modifier.weight(1f),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.appColors.cardBorder.copy(alpha = 0.7f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                when (event) {
                    is TimelineEvent.DayStart -> {
                        Text(
                            text = "${event.timeFormatted} — Rozpoczęcie dnia",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.success
                        )
                        Text(
                            text = "Rozpoczęto rejestrację trasy GPS",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is TimelineEvent.TripEvent -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${event.startFormatted}–${event.endFormatted} — ${event.mode.labelPl}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = event.distanceFormatted,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Czas: ${event.durationFormatted} • Śr: ${event.avgSpeedFormatted} • Max: ${event.maxSpeedFormatted}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is TimelineEvent.PlaceEvent -> {
                        val photoUri = extractPhotoUri(event.place.addressDetails)
                        val cleanAddress = cleanAddressDetails(event.place.addressDetails)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${event.arrivalFormatted}–${event.departureFormatted} — Pobyt w miejscu",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.place
                            )
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.appColors.placeContainer
                            ) {
                                Text(
                                    text = event.durationFormatted,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.appColors.place,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (!photoUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = photoUri,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = event.place.placeName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                if (!cleanAddress.isNullOrBlank()) {
                                    Text(
                                        text = cleanAddress,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    is TimelineEvent.DayEnd -> {
                        Text(
                            text = "${event.timeFormatted} — Zakończenie dnia",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.danger
                        )
                        Text(
                            text = "Śledzenie lokalizacji zostało zatrzymane",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TripCard(trip: TripEntity) {
    val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    val startStr = timeFormat.format(Date(trip.startTime))
    val endStr = timeFormat.format(Date(trip.endTime))
    val durationMin = ((trip.endTime - trip.startTime) / (60 * 1000L)).coerceAtLeast(1)
    val durationStr = if (durationMin >= 60) "${durationMin / 60}h ${durationMin % 60}m" else "$durationMin min"
    val distKm = trip.distanceMeters / 1000.0
    val distStr = String.format(Locale.getDefault(), "%.1f km", distKm)
    val avgSpeedStr = String.format(Locale.getDefault(), "%.1f km/h", trip.avgSpeedKmh)
    val maxSpeedStr = String.format(Locale.getDefault(), "%.1f km/h", trip.maxSpeedKmh)

    val mode = TransportMode.fromString(trip.transportMode)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.appColors.cardBorder.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = when (mode) {
                            TransportMode.WALK -> MaterialTheme.appColors.successContainer
                            TransportMode.BICYCLE -> MaterialTheme.appColors.warningContainer
                            TransportMode.CAR -> MaterialTheme.appColors.infoContainer
                            TransportMode.STATIONARY -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when (mode) {
                                    TransportMode.WALK -> Icons.Default.DirectionsWalk
                                    TransportMode.BICYCLE -> Icons.Default.DirectionsBike
                                    TransportMode.CAR -> Icons.Default.DirectionsCar
                                    TransportMode.STATIONARY -> Icons.Default.PauseCircle
                                },
                                contentDescription = null,
                                tint = when (mode) {
                                    TransportMode.WALK -> MaterialTheme.appColors.success
                                    TransportMode.BICYCLE -> MaterialTheme.appColors.warning
                                    TransportMode.CAR -> MaterialTheme.appColors.info
                                    TransportMode.STATIONARY -> MaterialTheme.appColors.neutral
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column {
                        Text(
                            text = mode.labelPl,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$startStr – $endStr ($durationStr)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = distStr,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Speed & Stats breakdown
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "Śr. prędkość", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = avgSpeedStr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "Maks. prędkość", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = maxSpeedStr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "Czas trwania", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = durationStr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun PlaceCard(place: PlaceEntity) {
    val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    val arrivalStr = timeFormat.format(Date(place.arrivalTimestamp))
    val departureStr = timeFormat.format(Date(place.departureTimestamp))
    val durationStr = if (place.durationMinutes >= 60) "${place.durationMinutes / 60}h ${place.durationMinutes % 60}m" else "${place.durationMinutes} min"

    val photoUri = extractPhotoUri(place.addressDetails)
    val cleanAddress = cleanAddressDetails(place.addressDetails)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.appColors.cardBorder.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!photoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = photoUri,
                            contentDescription = null,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.appColors.placeContainer,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Place,
                                    contentDescription = null,
                                    tint = MaterialTheme.appColors.place,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Column {
                        Text(
                            text = place.placeName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!cleanAddress.isNullOrBlank()) {
                            Text(
                                text = cleanAddress,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = String.format(Locale.getDefault(), "Współrzędne: %.4f, %.4f", place.latitude, place.longitude),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.appColors.placeContainer
                ) {
                    Text(
                        text = durationStr,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.place,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (!photoUri.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                AsyncImage(
                    model = photoUri,
                    contentDescription = "Zdjęcie z miejsca",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentScale = ContentScale.Crop
                )
            }

            // Time range
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "Godzina przyjazdu", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = arrivalStr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "Godzina opuszczenia", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = departureStr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "Czas pobytu", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = durationStr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun EmptyState(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}
