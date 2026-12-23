package com.example.ui.screens

import android.widget.Toast
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.DaySessionEntity
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.Speed
import com.example.ui.components.AppCard
import com.example.ui.components.IconBadge
import com.example.ui.components.Pill
import com.example.ui.components.SectionTitle
import com.example.ui.components.ValueWithUnit
import com.example.ui.theme.TabularNumbers
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.theme.appColors
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    sessions: List<DaySessionEntity>,
    viewModel: com.example.ui.viewmodel.TrackerViewModel? = null,
    onSessionClick: (Long) -> Unit,
    /** Prowadzenie ruszyło – pokaż ekran główny. */
    onGuidanceStarted: () -> Unit = {},
    onDeleteSession: (Long) -> Unit,
    onSeedSampleDay: () -> Unit,
    /** Narzędzia testowe (przykładowy dzień) – tylko w wersji debug. */
    showDebugTools: Boolean = com.example.BuildConfig.DEBUG,
    onOpenAccountSync: (() -> Unit)? = null
) {
    var sessionToDelete by remember { mutableStateOf<DaySessionEntity?>(null) }
    var showPhotoRouteDialog by remember { mutableStateOf(false) }
    var showPasteAddressesDialog by remember { mutableStateOf(false) }

    val days = remember(sessions) { sessions.filter { !it.isPlannedRoute } }
    val planned = remember(sessions) { sessions.filter { it.isPlannedRoute } }
    val hasSplitDays = remember(days) { days.filter { !it.isActive }.groupBy { it.dateString }.any { it.value.size > 1 } }
    var confirmMerge by remember { mutableStateOf(false) }
    if (confirmMerge) {
        AlertDialog(
            onDismissRequest = { confirmMerge = false },
            title = { Text("Połączyć wpisy?") },
            text = { Text("Wpisy z tą samą datą staną się jednym dniem: ślad, przejazdy, miejsca i kilometry zostaną zsumowane. Tego nie da się cofnąć.") },
            confirmButton = {
                TextButton(onClick = { confirmMerge = false; viewModel?.mergeSameDaySessions() }, modifier = Modifier.testTag("history_merge_confirm")) { Text("Połącz") }
            },
            dismissButton = { TextButton(onClick = { confirmMerge = false }) { Text("Anuluj") } }
        )
    }

    if (showPasteAddressesDialog) {
        val dateFormat = java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale("pl", "PL"))
        com.example.ui.components.PasteAddressesDialog(
            initialRouteName = "Trasa z adresów (${dateFormat.format(java.util.Date())})",
            isCreatingNewRoute = true,
            titleText = "Wklej adresy na dziś",
            onDismiss = { showPasteAddressesDialog = false },
            onGeocodeAddress = { addr ->
                viewModel?.searchAddress(addr)
            },
            onConfirmPoints = { points, name, startNavigation, order ->
                showPasteAddressesDialog = false
                if (startNavigation) {
                    viewModel?.startPastedRoute(points, order) { onGuidanceStarted() }
                } else {
                    viewModel?.saveToRoutes(name, points, order)
                }
            }
        )
    }

    if (sessionToDelete != null) {
        AlertDialog(
            onDismissRequest = { sessionToDelete = null },
            title = { Text("Usunąć ten dzień?") },
            text = { Text("Czy na pewno chcesz usunąć zapis z dnia ${sessionToDelete?.formattedDate}?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        sessionToDelete?.id?.let { onDeleteSession(it) }
                        sessionToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Usuń")
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionToDelete = null }) {
                    Text("Anuluj")
                }
            }
        )
    }

    if (showPhotoRouteDialog) {
        PhotoToRouteDialog(
            viewModel = viewModel,
            onDismiss = { showPhotoRouteDialog = false },
            onRouteCreated = { sessionId, startNavigation ->
                if (startNavigation) onGuidanceStarted() else if (sessionId != null) onSessionClick(sessionId)
            }
        )
    }

    val appColors = MaterialTheme.appColors

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Nagłówek ekranu
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (days.isEmpty()) "Brak zapisanych dni" else days.distinctBy { it.dateString }.size.let { "$it ${daysLabel(it)} w dzienniku" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Historia",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onOpenAccountSync != null) {
                        FilledTonalButton(
                            onClick = onOpenAccountSync,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("history_cloud_sync_button")
                        ) {
                            Icon(imageVector = Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Kopia / GPX", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (showDebugTools) {
                        FilledTonalButton(
                            onClick = onSeedSampleDay,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("seed_sample_button")
                        ) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Przykład", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Pusty stan
        if (sessions.isEmpty()) {
            item {
                AppCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconBadge(
                            icon = Icons.Default.History,
                            tint = MaterialTheme.colorScheme.primary,
                            size = 64.dp,
                            iconSize = 32.dp
                        )
                        Text(
                            text = "Tu pojawią się Twoje dni",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Włącz śledzenie na ekranie głównym albo utwórz trasę z adresów lub zdjęć.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }

        // Szybkie tworzenie trasy
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CreateRouteTile(
                    title = "Wklej adresy",
                    subtitle = "Każda linijka to osobny punkt",
                    icon = Icons.Default.ContentPaste,
                    tint = appColors.info,
                    onClick = { showPasteAddressesDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag(if (sessions.isEmpty()) "paste_addresses_empty_card" else "paste_addresses_banner_card")
                )
                CreateRouteTile(
                    title = "Trasa ze zdjęć",
                    subtitle = "Lokalizacje z Twoich zdjęć",
                    icon = Icons.Default.AddAPhoto,
                    tint = appColors.place,
                    onClick = { showPhotoRouteDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        if (days.isNotEmpty()) {
            item {
                com.example.ui.components.TravelStatsCard(
                    sessions = days,
                    loadTripsAndPlaces = viewModel?.let { it::loadTripsAndPlaces },
                    loadDrivingScore = viewModel?.let { it::loadDrivingScore }
                )
            }

            item {
                com.example.ui.components.TravelRecordsCard(
                    sessions = days,
                    loadTripsAndPlaces = viewModel?.let { it::loadTripsAndPlaces }
                )
            }

            item {
                com.example.ui.components.MileageReportCard(sessions = days)
            }

            item {
                SectionTitle(title = "Zapisane dni", modifier = Modifier.padding(top = 8.dp))
            }

            if (hasSplitDays) {
                item {
                    AppCard(modifier = Modifier.testTag("history_merge_card")) {
                        Text("Niektóre dni mają kilka wpisów", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Powstały, gdy START był naciśnięty więcej niż raz jednego dnia. Możesz je połączyć w jeden.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { confirmMerge = true }, modifier = Modifier.testTag("history_merge")) { Text("Połącz wpisy z tego samego dnia") }
                    }
                }
            }

            items(days, key = { it.id }) { session ->
                DaySessionCard(
                    session = session,
                    onClick = { onSessionClick(session.id) },
                    onDelete = { sessionToDelete = session }
                )
            }
        }

        if (planned.isNotEmpty()) {
            item {
                Column(Modifier.padding(top = 8.dp)) {
                    SectionTitle(title = "Trasy z adresów i zdjęć")
                    Text(
                        "To ułożone trasy, a nie przejechane dni. Nie liczą się do statystyk i możesz je bezpiecznie usunąć.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(planned, key = { it.id }) { session ->
                DaySessionCard(
                    session = session,
                    onClick = { onSessionClick(session.id) },
                    onDelete = { sessionToDelete = session }
                )
            }
        }
    }
}

private fun daysLabel(n: Int): String = when {
    n == 1 -> "dzień"
    else -> "dni"
}

@Composable
private fun CreateRouteTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppCard(modifier = modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = icon, tint = tint)
            Spacer(modifier = Modifier.weight(1f))
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            minLines = 2
        )
    }
}

@Composable
fun DaySessionCard(
    session: DaySessionEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val durationMillis = session.durationMillis()
    val hours = durationMillis / (1000 * 60 * 60)
    val minutes = (durationMillis / (1000 * 60)) % 60
    val durationText = when {
        hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
        hours > 0 -> "${hours}h"
        else -> "${minutes} min"
    }
    val distanceKm = session.totalDistanceMeters / 1000.0

    // Dzień tygodnia i numer dnia z daty "yyyy-MM-dd"
    val date = remember(session.dateString) {
        runCatching { java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(session.dateString) }.getOrNull()
    }
    val dayNumber = date?.let { java.text.SimpleDateFormat("d", Locale("pl", "PL")).format(it) } ?: "–"
    val weekday = date?.let {
        java.text.SimpleDateFormat("EEE", Locale("pl", "PL")).format(it).trimEnd('.').uppercase()
    } ?: ""

    AppCard(
        modifier = Modifier.testTag("day_session_card_${session.id}"),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Kafelek daty
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(52.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = weekday,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    )
                    Text(
                        text = dayNumber,
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = TabularNumbers),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = session.formattedDate,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (session.isActive) {
                        Pill(text = "W toku", color = appColors.success, leadingDot = true, pulsing = true)
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                ValueWithUnit(
                    value = String.format(Locale.getDefault(), "%.1f", distanceKm),
                    unit = "km · $durationText",
                    color = MaterialTheme.colorScheme.onSurface,
                    unitColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    valueStyle = MaterialTheme.typography.titleLarge
                )
            }

            // Trwającego dnia nie da się usunąć – najpierw STOP
            if (!session.isActive) IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Usuń dzień",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SessionChip(Icons.Default.DirectionsCar, "${session.tripCount} ${tripsLabel(session.tripCount)}", appColors.info)
            SessionChip(Icons.Default.Place, "${session.placeCount} ${placesLabel(session.placeCount)}", appColors.place)
            val odo = session.odometerDistanceKm
            if (odo != null) {
                SessionChip(
                    Icons.Default.Speed,
                    String.format(Locale.getDefault(), "%.0f km", odo),
                    appColors.success
                )
            }
        }
    }
}

@Composable
private fun SessionChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, tint: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun tripsLabel(n: Int) = when {
    n == 1 -> "podróż"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "podróże"
    else -> "podróży"
}

private fun placesLabel(n: Int) = when {
    n == 1 -> "miejsce"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "miejsca"
    else -> "miejsc"
}

data class DialogLocalPhoto(
    val id: String = java.util.UUID.randomUUID().toString(),
    val uriString: String,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val isGeocoding: Boolean = false,
    /** false = adresu nie znaleziono / zdjęcie bez GPS; taki punkt nie trafi do trasy, dopóki nie wyszukasz adresu. */
    val located: Boolean = true
)

/**
 * Sprawdza, czy są punkty z pozycją. Punkty bez pozycji są pomijane (z komunikatem),
 * żeby nie trafiły do trasy z wymyślonymi współrzędnymi.
 */
private fun confirmLocatedOrWarn(context: android.content.Context, photos: List<DialogLocalPhoto>): Boolean {
    val missing = photos.count { !it.located }
    if (missing == photos.size) {
        Toast.makeText(context, "Żaden punkt nie ma pozycji – wpisz adresy i wyszukaj je.", Toast.LENGTH_LONG).show()
        return false
    }
    if (missing > 0) {
        Toast.makeText(context, "Pominięto punkty bez pozycji: $missing", Toast.LENGTH_LONG).show()
    }
    return true
}

fun getExifLocation(context: android.content.Context, uri: Uri): Pair<Double, Double>? {
    return try {
        context.contentResolver.openInputStream(uri)?.use { inputStream ->
            val exif = android.media.ExifInterface(inputStream)
            val latLong = FloatArray(2)
            if (exif.getLatLong(latLong)) {
                Pair(latLong[0].toDouble(), latLong[1].toDouble())
            } else {
                null
            }
        }
    } catch (e: Exception) {
        null
    }
}

/**
 * Zdjęcie/zrzut ekranu jako JPEG w base64 do skanera AI. Duże obrazy są zmniejszane (dłuższy bok do 2000 px),
 * a PNG ze zrzutów ekranu zamieniany na JPEG – zgodnie z typem `image/jpeg` wysyłanym do Gemini.
 */
fun getBase64FromUri(context: android.content.Context, uri: Uri): String? {
    return try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2000) sample *= 2
        val bitmap = android.graphics.BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        val out = java.io.ByteArrayOutputStream()
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)
        bitmap.recycle()
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
    } catch (e: Exception) {
        null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoToRouteDialog(
    viewModel: com.example.ui.viewmodel.TrackerViewModel?,
    onDismiss: () -> Unit,
    onRouteCreated: (Long?, Boolean) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var routeName by remember { mutableStateOf("") }
    var photosList by remember { mutableStateOf<List<DialogLocalPhoto>>(emptyList()) }
    var isSaving by remember { mutableStateOf(false) }
    var isAnalyzingByAi by remember { mutableStateOf(false) }
    var showPasteDialogInPhotoRoute by remember { mutableStateOf(false) }
    // Punkt początkowy i końcowy wybrane przy wklejaniu; bez nich start z GPS i koniec z zakładki Trasy
    var pastedOrder by remember { mutableStateOf<com.example.data.routes.PasteOrder?>(null) }

    if (showPasteDialogInPhotoRoute) {
        com.example.ui.components.PasteAddressesDialog(
            isCreatingNewRoute = false,
            titleText = "Wklej tekst z adresami",
            confirmButtonLabel = "Wstaw punkty do listy",
            onDismiss = { showPasteDialogInPhotoRoute = false },
            onGeocodeAddress = { addr ->
                viewModel?.searchAddress(addr)
            },
            onConfirmPoints = { points, _, _, order ->
                showPasteDialogInPhotoRoute = false
                if (order.optimize) pastedOrder = order
                val converted = points.map { p ->
                    DialogLocalPhoto(
                        uriString = if (p.photoUri.isNotBlank()) p.photoUri else "https://images.unsplash.com/photo-1524661135-423995f22d0b?w=600&auto=format&fit=crop",
                        name = p.name,
                        address = p.address,
                        latitude = p.latitude,
                        longitude = p.longitude
                    )
                }
                photosList = photosList + converted
            }
        )
    }

    // Multi-photo loader for EXIF locations
    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val newList = uris.mapIndexed { idx, uri ->
                val coords = getExifLocation(context, uri)
                DialogLocalPhoto(
                    uriString = uri.toString(),
                    name = "Zdjęcie ${idx + 1}",
                    address = if (coords != null) "Wczytano z GPS" else "",
                    latitude = coords?.first ?: 0.0,
                    longitude = coords?.second ?: 0.0,
                    located = coords != null
                )
            }
            photosList = photosList + newList
            
            // Perform reverse geocoding on any that had coordinates!
            newList.forEach { photo ->
                if (photo.located) {
                    coroutineScope.launch {
                        val realAddress = viewModel?.getAddressFromLatLng(photo.latitude, photo.longitude)
                        if (realAddress != null) {
                            photosList = photosList.map {
                                if (it.id == photo.id) it.copy(address = realAddress) else it
                            }
                        }
                    }
                }
            }
        }
    }

    // AI OCR address scanner from a single screenshot / photo
    val screenshotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                if (com.example.BuildConfig.GEMINI_API_KEY.isBlank()) {
                    Toast.makeText(context, "Skaner AI wymaga klucza GEMINI_API_KEY (plik .env).", Toast.LENGTH_LONG).show()
                    return@launch
                }
                isAnalyzingByAi = true
                val base64 = getBase64FromUri(context, uri)
                if (base64 != null) {
                    val parsed = viewModel?.parseAddressesFromImage(base64) ?: emptyList()
                    if (parsed.isNotEmpty()) {
                        var notFound = 0
                        val newList = parsed.mapIndexed { idx, item ->
                            val coords = viewModel?.searchAddress(item.address)
                            if (coords == null) notFound++
                            DialogLocalPhoto(
                                uriString = uri.toString(),
                                name = item.name,
                                address = item.address,
                                latitude = coords?.first ?: 0.0,
                                longitude = coords?.second ?: 0.0,
                                located = coords != null
                            )
                        }
                        photosList = photosList + newList
                        val msg = if (notFound == 0) {
                            "Skanowanie AI zakończone! Wykryto ${parsed.size} adresów."
                        } else {
                            "Wykryto ${parsed.size} adresów, ale $notFound nie znaleziono na mapie OSM - popraw je ręcznie."
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(context, "Nie znaleziono czytelnych adresów na zdjęciu.", Toast.LENGTH_LONG).show()
                    }
                } else {
                    Toast.makeText(context, "Nie można odczytać zdjęcia.", Toast.LENGTH_SHORT).show()
                }
                isAnalyzingByAi = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.AddAPhoto, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Utwórz trasę ze zdjęcia / AI", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Dodaj zdjęcia z lokalizacją albo zeskanuj zrzut ekranu z adresami (AI).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = routeName,
                    onValueChange = { routeName = it },
                    label = { Text("Nazwa nowej trasy") },
                    placeholder = { Text("np. Moje dostawy dzisiaj") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isAnalyzingByAi) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Text("Sztuczna Inteligencja skanuje zdjęcie i analizuje adresy...", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                // Button: Wklej tekst z adresami
                FilledTonalButton(
                    onClick = { showPasteDialogInPhotoRoute = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Wklej tekst kilku linijek z adresami", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                // Grid of four options for adding addresses/photos
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Skaner AI tylko, gdy wersja ma klucz Gemini
                        if (com.example.BuildConfig.GEMINI_API_KEY.isNotBlank()) {
                            // AI Screenshot Scanner
                            Button(
                                onClick = {
                                    screenshotLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Skanuj screen", fontSize = 10.sp)
                            }
                        }

                        if (com.example.BuildConfig.DEBUG) {
                            // Mock cargo/delivery scanner
                            FilledTonalButton(
                                onClick = {
                                    coroutineScope.launch {
                                        isAnalyzingByAi = true
                                        // Simulated high-fidelity AI courier/delivery document extraction
                                        val parsed = listOf(
                                            com.example.ui.viewmodel.ParsedAddress("Magazyn Centralny", "ul. Marszałkowska 104, Warszawa"),
                                            com.example.ui.viewmodel.ParsedAddress("Odbiorca Sukiennice", "Rynek Główny 2, Kraków"),
                                            com.example.ui.viewmodel.ParsedAddress("Sklep Świdnicka", "ul. Świdnicka 12, Wrocław"),
                                            com.example.ui.viewmodel.ParsedAddress("Punkt Długi Targ", "Długi Targ 24, Gdańsk")
                                        )
                                        val newList = parsed.mapIndexed { idx, item ->
                                            val coords = viewModel?.searchAddress(item.address)
                                            DialogLocalPhoto(
                                                uriString = "https://images.unsplash.com/photo-1586528116311-ad8dd3c8310d?w=600&auto=format&fit=crop",
                                                name = item.name,
                                                address = item.address,
                                                latitude = coords?.first ?: 0.0,
                                                longitude = coords?.second ?: 0.0,
                                                located = coords != null
                                            )
                                        }
                                        photosList = photosList + newList
                                        Toast.makeText(context, "AI Skaner: Pomyślnie przetworzono listę przewozową i wyznaczono pineski!", Toast.LENGTH_LONG).show()
                                        isAnalyzingByAi = false
                                    }
                                },
                                modifier = Modifier.weight(1.1f),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Przykładowy list", fontSize = 10.sp)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Select regular images with GPS metadata
                        OutlinedButton(
                            onClick = {
                                pickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Wgraj zdjęcia", fontSize = 10.sp)
                        }

                        if (com.example.BuildConfig.DEBUG) {
                            // Quick Poland scenic places loader
                            OutlinedButton(
                                onClick = {
                                    photosList = listOf(
                                        DialogLocalPhoto(
                                            uriString = "https://images.unsplash.com/photo-1512813583145-baaa340ef29f?w=600&auto=format&fit=crop",
                                            name = "Zamek Królewski",
                                            address = "Plac Zamkowy, Warszawa",
                                            latitude = 52.2479,
                                            longitude = 21.0136
                                        ),
                                        DialogLocalPhoto(
                                            uriString = "https://images.unsplash.com/photo-1589279003513-467d320f47eb?w=600&auto=format&fit=crop",
                                            name = "Sukiennice & Rynek",
                                            address = "Rynek Główny, Kraków",
                                            latitude = 50.0617,
                                            longitude = 19.9373
                                        ),
                                        DialogLocalPhoto(
                                            uriString = "https://images.unsplash.com/photo-1596436889106-be35e843f974?w=600&auto=format&fit=crop",
                                            name = "Katedra i Ostrów Tumski",
                                            address = "Ostrów Tumski, Wrocław",
                                            latitude = 51.1143,
                                            longitude = 17.0462
                                        ),
                                        DialogLocalPhoto(
                                            uriString = "https://images.unsplash.com/photo-1560969184-10fe8719e047?w=600&auto=format&fit=crop",
                                            name = "Żuraw & Motława",
                                            address = "Długi Targ, Gdańsk",
                                            latitude = 54.3485,
                                            longitude = 18.6532
                                        ),
                                        DialogLocalPhoto(
                                            uriString = "https://images.unsplash.com/photo-1519681393784-d120267933ba?w=600&auto=format&fit=crop",
                                            name = "Krupówki & Tatry",
                                            address = "Krupówki, Zakopane",
                                            latitude = 49.2992,
                                            longitude = 19.9495
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1.1f),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Route, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Gotowy zestaw", fontSize = 10.sp)
                            }
                        }
                    }
                }

                if (photosList.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Wykryte adresy i pineski (${photosList.size}):",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (photosList.size > 2) {
                            OutlinedButton(
                                onClick = {
                                    val unlocated = photosList.filter { !it.located }
                                    val input = photosList.filter { it.located }.map {
                                        com.example.data.repository.PhotoLocationData(
                                            photoUri = it.uriString,
                                            address = it.address,
                                            name = it.name,
                                            latitude = it.latitude,
                                            longitude = it.longitude
                                        )
                                    }
                                    val opt = com.example.data.navigation.RouteOptimizer.optimizeRoute(input)
                                    photosList = opt.orderedPoints.mapIndexed { idx, p ->
                                        DialogLocalPhoto(
                                            uriString = p.photoUri,
                                            name = p.name,
                                            address = p.address,
                                            latitude = p.latitude,
                                            longitude = p.longitude
                                        )
                                    } + unlocated
                                    val savedKm = opt.distanceSavedMeters / 1000.0
                                    Toast.makeText(context, "Zoptymalizowano trasę! Zaoszczędzono ${String.format(Locale.getDefault(), "%.1f km", savedKm)} (TSP)", Toast.LENGTH_SHORT).show()
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.Route, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Optymalizuj (TSP)", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(photosList) { photo ->
                            PhotoItemCard(
                                photo = photo,
                                onUpdateName = { newName ->
                                    photosList = photosList.map {
                                        if (it.id == photo.id) it.copy(name = newName) else it
                                    }
                                },
                                onUpdateAddress = { newAddr ->
                                    photosList = photosList.map {
                                        if (it.id == photo.id) it.copy(address = newAddr) else it
                                    }
                                },
                                onSearchAddress = {
                                    coroutineScope.launch {
                                        photosList = photosList.map {
                                            if (it.id == photo.id) it.copy(isGeocoding = true) else it
                                        }
                                        val coords = viewModel?.searchAddress(photo.address)
                                        photosList = photosList.map {
                                            if (it.id == photo.id) {
                                                if (coords != null) {
                                                    it.copy(
                                                        latitude = coords.first,
                                                        longitude = coords.second,
                                                        isGeocoding = false,
                                                        located = true
                                                    )
                                                } else {
                                                    it.copy(isGeocoding = false)
                                                }
                                            } else it
                                        }
                                        if (coords == null) {
                                            Toast.makeText(context, "Nie znaleziono adresu: ${photo.address}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                onDelete = {
                                    photosList = photosList.filter { it.id != photo.id }
                                }
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Wybierz zdjęcie, screenshot lub zestaw testowy",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Przycisk Główny: Optymalizuj i Nawiguj punkt po punkcie
                Button(
                    onClick = {
                        if (photosList.isEmpty()) {
                            Toast.makeText(context, "Dodaj przynajmniej jedno zdjęcie lub adres!", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (!confirmLocatedOrWarn(context, photosList)) return@Button
                        isSaving = true
                        val compiled = photosList.filter { it.located }.map {
                            com.example.data.repository.PhotoLocationData(
                                photoUri = it.uriString,
                                address = it.address,
                                name = it.name,
                                latitude = it.latitude,
                                longitude = it.longitude
                            )
                        }
                        val onStarted = {
                            isSaving = false
                            Toast.makeText(context, "Zoptymalizowano trasę i rozpoczęto nawigację!", Toast.LENGTH_LONG).show()
                            onRouteCreated(null, true)
                            onDismiss()
                        }
                        val order = pastedOrder
                        if (order != null) viewModel?.startPastedRoute(compiled, order, onStarted)
                        else viewModel?.startPastedRoute(compiled, onComplete = onStarted)
                    },
                    enabled = !isSaving && photosList.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isSaving) "Optymalizowanie..." else "Optymalizuj i Nawiguj punkt po punkcie", fontWeight = FontWeight.Bold)
                }

                // Przyciski poboczne
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (photosList.isEmpty()) return@FilledTonalButton
                            if (!confirmLocatedOrWarn(context, photosList)) return@FilledTonalButton
                            isSaving = true
                            val compiled = photosList.filter { it.located }.map {
                                com.example.data.repository.PhotoLocationData(
                                    photoUri = it.uriString,
                                    address = it.address,
                                    name = it.name,
                                    latitude = it.latitude,
                                    longitude = it.longitude
                                )
                            }
                            viewModel?.createRouteFromPhotos(routeName, compiled, optimize = false) { sessionId ->
                                isSaving = false
                                Toast.makeText(context, "Pomyślnie utworzono trasę w historii!", Toast.LENGTH_LONG).show()
                                onRouteCreated(sessionId, false)
                                onDismiss()
                            }
                        },
                        enabled = !isSaving && photosList.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Zapisz w historii", fontSize = 12.sp)
                    }

                    TextButton(
                        onClick = onDismiss,
                        enabled = !isSaving
                    ) {
                        Text("Anuluj", fontSize = 12.sp)
                    }
                }
            }
        },
        dismissButton = {}
    )
}

@Composable
fun PhotoItemCard(
    photo: DialogLocalPhoto,
    onUpdateName: (String) -> Unit,
    onUpdateAddress: (String) -> Unit,
    onSearchAddress: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = photo.uriString,
                contentDescription = null,
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentScale = ContentScale.Crop
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedTextField(
                    value = photo.name,
                    onValueChange = onUpdateName,
                    label = { Text("Etykieta", fontSize = 10.sp) },
                    textStyle = MaterialTheme.typography.bodySmall,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = photo.address,
                    onValueChange = onUpdateAddress,
                    label = { Text("Adres / Miasto", fontSize = 10.sp) },
                    textStyle = MaterialTheme.typography.bodySmall,
                    singleLine = true,
                    trailingIcon = {
                        if (photo.isGeocoding) {
                            androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            IconButton(onClick = onSearchAddress, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Search, contentDescription = "Szukaj", modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = if (photo.located) {
                        String.format(Locale.US, "GPS: %.4f, %.4f", photo.latitude, photo.longitude)
                    } else {
                        "Brak pozycji – wpisz adres i wyszukaj, inaczej punkt zostanie pominięty"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (photo.located) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f) else MaterialTheme.colorScheme.error,
                    fontSize = 10.sp
                )
            }

            IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Usuń", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
            }
        }
    }
}
