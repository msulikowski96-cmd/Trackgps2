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
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    sessions: List<DaySessionEntity>,
    viewModel: com.example.ui.viewmodel.TrackerViewModel? = null,
    onSessionClick: (Long) -> Unit,
    onStartNavigatingSession: (Long) -> Unit = {},
    onDeleteSession: (Long) -> Unit,
    onSeedSampleDay: () -> Unit
) {
    var sessionToDelete by remember { mutableStateOf<DaySessionEntity?>(null) }
    var showPhotoRouteDialog by remember { mutableStateOf(false) }
    var showPasteAddressesDialog by remember { mutableStateOf(false) }

    if (showPasteAddressesDialog) {
        val dateFormat = java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale("pl", "PL"))
        com.example.ui.components.PasteAddressesDialog(
            initialRouteName = "Trasa z adresów (${dateFormat.format(java.util.Date())})",
            isCreatingNewRoute = true,
            titleText = "Nowa trasa z wklejonych adresów",
            onDismiss = { showPasteAddressesDialog = false },
            onGeocodeAddress = { addr ->
                viewModel?.searchAddress(addr)
            },
            onConfirmPoints = { points, name, startNavigation ->
                showPasteAddressesDialog = false
                if (startNavigation) {
                    viewModel?.createAndStartOptimizedRoute(name, points) { sessionId ->
                        onStartNavigatingSession(sessionId)
                    }
                } else {
                    viewModel?.createRouteFromPhotos(name, points) { sessionId ->
                        onSessionClick(sessionId)
                    }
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
                if (startNavigation) {
                    onStartNavigatingSession(sessionId)
                } else {
                    onSessionClick(sessionId)
                }
            }
        )
    }

    if (sessions.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
                Text(
                    text = "Brak zapisanych dni",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Rozpocznij śledzenie na ekranie głównym, utwórz nową trasę ze swoich zdjęć lub wygeneruj przykładowy dzień.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )

                // Wklej adresy - tekst wieloliniowy
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPasteAddressesDialog = true }
                        .testTag("paste_addresses_empty_card"),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wklej listę adresów (tekst)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("Wklej kilka linijek z adresami – aplikacja stworzy pineski", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // Elegant Photo Route card in empty state
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPhotoRouteDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddAPhoto,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Nowa trasa ze zdjęć / AI", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("Wybierz zdjęcia z telefonu lub gotowy zestaw", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onSeedSampleDay,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("seed_sample_button")
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Przykładowy dzień", fontSize = 12.sp)
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Zapisane dni (${sessions.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    FilledTonalButton(
                        onClick = onSeedSampleDay,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Dodaj przykładowy dzień", fontSize = 12.sp)
                    }
                }
            }

            // Paste addresses banner at top of history
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPasteAddressesDialog = true }
                        .testTag("paste_addresses_banner_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wklej listę adresów (tekst)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Text("Wklej kilka linijek z adresami – aplikacja sama wstawi je jako osobne punkty", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            // Photo Route banner at top of history
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPhotoRouteDialog = true },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddAPhoto,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Utwórz trasę ze zdjęć / AI", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Text("Aplikacja doda lokalizacje zdjęć do nowej trasy i stworzy pineski", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                com.example.ui.components.MileageReportCard(sessions = sessions)
            }

            items(sessions, key = { it.id }) { session ->
                DaySessionCard(
                    session = session,
                    onClick = { onSessionClick(session.id) },
                    onDelete = { sessionToDelete = session }
                )
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun DaySessionCard(
    session: DaySessionEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val durationMillis = if (session.endTime != null) {
        session.endTime - session.startTime
    } else {
        System.currentTimeMillis() - session.startTime
    }
    val hours = durationMillis / (1000 * 60 * 60)
    val minutes = (durationMillis / (1000 * 60)) % 60
    val durationText = when {
        hours > 0 && minutes > 0 -> "$hours h $minutes min"
        hours > 0 -> "$hours h"
        else -> "$minutes min"
    }

    val distanceKm = session.totalDistanceMeters / 1000.0
    val distanceText = String.format(Locale.getDefault(), "%.1f km", distanceKm)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("day_session_card_${session.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header Row: Date & Status & Delete Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarToday,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = session.formattedDate,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (session.isActive) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF10B981).copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "W toku",
                                color = Color(0xFF047857),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Usuń dzień",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Stats Row: Duration, Distance, Trips, Places
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Duration
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(imageVector = Icons.Default.HourglassBottom, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF3B82F6))
                        Text(text = "Czas", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(text = durationText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }

                // Distance
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Route, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF10B981))
                        Text(text = "Dystans", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(text = distanceText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }

                // Trips
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(imageVector = Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFFF59E0B))
                        Text(text = "Podróże", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(text = "${session.tripCount}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }

                // Places
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Place, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF8B5CF6))
                        Text(text = "Miejsca", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(text = "${session.placeCount}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }

            // Odometer info badge if present
            if (session.startOdometerKm != null || session.endOdometerKm != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            val startStr = session.startOdometerKm?.let { String.format(Locale.getDefault(), "%.0f", it) } ?: "?"
                            val endStr = session.endOdometerKm?.let { String.format(Locale.getDefault(), "%.0f", it) } ?: "?"
                            Text(
                                text = "Licznik: $startStr → $endStr km",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        session.odometerDistanceKm?.let { diff ->
                            Text(
                                text = String.format(Locale.getDefault(), "+%.1f km", diff),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF047857)
                            )
                        }
                    }
                }
            }

            // Bottom prompt to view map & timeline
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Zobacz mapę i oś czasu",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

data class DialogLocalPhoto(
    val id: String = java.util.UUID.randomUUID().toString(),
    val uriString: String,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val isGeocoding: Boolean = false
)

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

fun getBase64FromUri(context: android.content.Context, uri: Uri): String? {
    return try {
        context.contentResolver.openInputStream(uri)?.use { inputStream ->
            val bytes = inputStream.readBytes()
            android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        }
    } catch (e: Exception) {
        null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoToRouteDialog(
    viewModel: com.example.ui.viewmodel.TrackerViewModel?,
    onDismiss: () -> Unit,
    onRouteCreated: (Long, Boolean) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var routeName by remember { mutableStateOf("") }
    var photosList by remember { mutableStateOf<List<DialogLocalPhoto>>(emptyList()) }
    var isSaving by remember { mutableStateOf(false) }
    var isAnalyzingByAi by remember { mutableStateOf(false) }
    var showPasteDialogInPhotoRoute by remember { mutableStateOf(false) }

    if (showPasteDialogInPhotoRoute) {
        com.example.ui.components.PasteAddressesDialog(
            isCreatingNewRoute = false,
            titleText = "Wklej tekst z adresami",
            confirmButtonLabel = "Wstaw punkty do listy",
            onDismiss = { showPasteDialogInPhotoRoute = false },
            onGeocodeAddress = { addr ->
                viewModel?.searchAddress(addr)
            },
            onConfirmPoints = { points, _, _ ->
                showPasteDialogInPhotoRoute = false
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
                val lat = coords?.first ?: 52.2297
                val lon = coords?.second ?: 21.0122
                
                DialogLocalPhoto(
                    uriString = uri.toString(),
                    name = "Zdjęcie ${idx + 1}",
                    address = if (coords != null) "Wczytano z GPS" else "ul. Marszałkowska, Warszawa",
                    latitude = lat,
                    longitude = lon
                )
            }
            photosList = photosList + newList
            
            // Perform reverse geocoding on any that had coordinates!
            newList.forEach { photo ->
                if (photo.latitude != 52.2297 || photo.longitude != 21.0122) {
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
                            val lat = coords?.first ?: 52.2297
                            val lon = coords?.second ?: 21.0122
                            DialogLocalPhoto(
                                uriString = uri.toString(),
                                name = item.name,
                                address = item.address,
                                latitude = lat,
                                longitude = lon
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
                        Toast.makeText(context, "Nie znaleziono czytelnych adresów. Użyj opcji testowej!", Toast.LENGTH_LONG).show()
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
                    text = "Dodaj zdjęcia z koordynatami, skanuj screenshoty z adresami za pomocą sztucznej inteligencji, lub przetestuj gotowy zestaw.",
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
                                        val lat = coords?.first ?: 52.2297
                                        val lon = coords?.second ?: 21.0122
                                        DialogLocalPhoto(
                                            uriString = "https://images.unsplash.com/photo-1586528116311-ad8dd3c8310d?w=600&auto=format&fit=crop",
                                            name = item.name,
                                            address = item.address,
                                            latitude = lat,
                                            longitude = lon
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
                                    val input = photosList.map {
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
                                    }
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
                                                        isGeocoding = false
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
                        isSaving = true
                        val compiled = photosList.map {
                            com.example.data.repository.PhotoLocationData(
                                photoUri = it.uriString,
                                address = it.address,
                                name = it.name,
                                latitude = it.latitude,
                                longitude = it.longitude
                            )
                        }
                        viewModel?.createAndStartOptimizedRoute(routeName, compiled) { sessionId ->
                            isSaving = false
                            Toast.makeText(context, "Zoptymalizowano trasę i rozpoczęto nawigację!", Toast.LENGTH_LONG).show()
                            onRouteCreated(sessionId, true)
                            onDismiss()
                        }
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
                            isSaving = true
                            val compiled = photosList.map {
                                com.example.data.repository.PhotoLocationData(
                                    photoUri = it.uriString,
                                    address = it.address,
                                    name = it.name,
                                    latitude = it.latitude,
                                    longitude = it.longitude
                                )
                            }
                            viewModel?.createRouteFromPhotos(routeName, compiled) { sessionId ->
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
                    .background(Color.Gray),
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
                    text = String.format(Locale.US, "GPS: %.4f, %.4f", photo.latitude, photo.longitude),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    fontSize = 10.sp
                )
            }

            IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Usuń", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
            }
        }
    }
}
