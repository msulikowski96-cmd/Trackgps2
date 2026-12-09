package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShareLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.location.TripAndPlaceDetector
import com.example.data.model.LiveTrackingState
import com.example.data.share.GroupMember
import com.example.ui.components.AppCard
import com.example.ui.components.CardHeader
import com.example.ui.components.GroupMap
import com.example.ui.components.HeroDivider
import com.example.ui.components.HeroStat
import com.example.ui.components.HeroSurface
import com.example.ui.components.MapMember
import com.example.ui.components.MapPlace
import com.example.ui.components.Pill
import com.example.ui.components.SectionTitle
import com.example.ui.theme.appColors
import com.example.ui.theme.MemberColors
import com.example.ui.viewmodel.GroupViewModel
import java.util.Locale

/** Pozycja starsza niż tyle sekund jest pokazywana jako nieaktualna. */
private const val STALE_AFTER_S = 5 * 60

/**
 * Ekran "Grupa": wspólna mapa osób z grupy, które udostępniają swoją lokalizację.
 */
@Composable
fun GroupScreen(
    viewModel: GroupViewModel,
    liveState: LiveTrackingState,
    onGoToTracking: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(Unit) { viewModel.autoRefresh() }
    GroupScreenContent(
        state = state,
        liveState = liveState,
        actions = GroupActions(
            saveName = viewModel::saveName,
            createGroup = viewModel::createGroup,
            joinGroup = viewModel::joinGroup,
            leaveGroup = viewModel::leaveGroup,
            setSharing = viewModel::setSharing,
            deleteMyData = viewModel::deleteMyData,
            clearError = viewModel::clearError,
            sendSos = viewModel::sendSos,
            cancelSos = viewModel::cancelSos,
            addPlace = viewModel::addPlace,
            deletePlace = viewModel::deletePlace,
        ),
        onGoToTracking = onGoToTracking,
        modifier = modifier,
    )
}

/** Akcje ekranu Grupa (oddzielone od ViewModelu, żeby ekran dało się podejrzeć z przykładowymi danymi). */
data class GroupActions(
    val saveName: (String) -> Unit = {},
    val createGroup: (String) -> Unit = {},
    val joinGroup: (String) -> Unit = {},
    val leaveGroup: () -> Unit = {},
    val setSharing: (Boolean) -> Unit = {},
    val deleteMyData: () -> Unit = {},
    val clearError: () -> Unit = {},
    val sendSos: () -> Unit = {},
    val cancelSos: () -> Unit = {},
    val addPlace: (name: String, latitude: Double, longitude: Double, radiusMeters: Int) -> Unit = { _, _, _, _ -> },
    val deletePlace: (String) -> Unit = {},
)

@Composable
fun GroupScreenContent(
    state: com.example.ui.viewmodel.GroupUiState,
    liveState: LiveTrackingState,
    actions: GroupActions,
    onGoToTracking: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors

    var focusId by remember { mutableStateOf<String?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Usunąć dane z serwera?") },
            text = {
                Text(
                    "Trwale usuniemy z serwera Twoje imię, ostatnią pozycję i członkostwo we wszystkich grupach. " +
                        "Trasy zapisane w telefonie zostaną bez zmian."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { confirmDelete = false; actions.deleteMyData() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("group_delete_confirm")
                ) { Text("Usuń") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Anuluj") } }
        )
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Opuścić grupę?") },
            text = { Text("Przestaniesz widzieć pozostałe osoby, a one przestaną widzieć Ciebie. Możesz dołączyć ponownie tym samym kodem.") },
            confirmButton = {
                TextButton(
                    onClick = { confirmLeave = false; actions.leaveGroup() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Opuść") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Anuluj") } }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column {
            Text(
                text = "Wspólna mapa",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = state.group?.name ?: "Grupa",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        state.error?.let { err ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = appColors.dangerContainer,
                onClick = { actions.clearError() },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("group_error")
            ) {
                Text(err, color = appColors.danger, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
            }
        }

        when {
            state.displayName.isBlank() -> NameCard(onSave = actions.saveName)
            state.group == null -> NoGroupContent(
                busy = state.busy,
                displayName = state.displayName,
                onCreate = actions.createGroup,
                onJoin = actions.joinGroup,
                onEditName = { actions.saveName("") }
            )
            else -> {
                val group = state.group!!
                val sharingCount = state.members.count { it.sharing && it.hasLocation && !it.isMe }
                val me = state.members.firstOrNull { it.isMe }
                val myLat = liveState.currentLatitude.takeIf { liveState.isTrackingActive } ?: me?.latitude
                val myLon = liveState.currentLongitude.takeIf { liveState.isTrackingActive } ?: me?.longitude

                // Alarmy SOS innych osób – zawsze na samej górze
                state.members.filter { it.sos && !it.isMe }.forEach { m ->
                    SosAlertCard(
                        member = m,
                        myLat = myLat,
                        myLon = myLon,
                        onShow = { focusId = m.deviceId },
                        onNavigate = {
                            if (m.latitude != null && m.longitude != null) {
                                com.example.ui.components.openNavigationInExternalApp(context, m.latitude, m.longitude, m.name)
                            }
                        }
                    )
                }

                // Karta grupy z kodem zaproszenia
                HeroSurface {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("KOD GRUPY", style = MaterialTheme.typography.labelSmall, color = appColors.heroContentMuted)
                            Text(
                                text = group.joinCode,
                                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = 4.sp),
                                color = appColors.heroContent,
                                modifier = Modifier.testTag("group_code")
                            )
                        }
                        Button(
                            onClick = {
                                val text = "Dołącz do mojej grupy „${group.name}” w Dzienniku Tras.\n" +
                                    "Otwórz zakładkę Grupa → Dołącz i wpisz kod: ${group.joinCode}"
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                                context.startActivity(Intent.createChooser(send, "Zaproś do grupy"))
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.appColors.heroContent, contentColor = MaterialTheme.appColors.hero),
                            modifier = Modifier.testTag("group_invite_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Zaproś", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.appColors.heroControl) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HeroStat("Osoby", "${state.members.size}", "", Modifier.weight(1f))
                            HeroDivider()
                            HeroStat("Na mapie", "$sharingCount", "", Modifier.weight(1f))
                            HeroDivider()
                            HeroStat("Ty", if (state.sharingEnabled) "wł." else "wył.", "", Modifier.weight(1f))
                        }
                    }
                }

                // Mój przycisk SOS
                SosControlCard(
                    active = state.sosActive,
                    busy = state.busy,
                    isTracking = liveState.isTrackingActive,
                    onSend = actions.sendSos,
                    onCancel = actions.cancelSos
                )

                // Udostępnianie własnej pozycji
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.weight(1f)) {
                            CardHeader(
                                title = "Udostępniam moją pozycję",
                                subtitle = if (state.sharingEnabled) "Grupa widzi Cię na mapie" else "Grupa Cię nie widzi",
                                icon = Icons.Default.ShareLocation,
                                iconTint = if (state.sharingEnabled) appColors.success else MaterialTheme.colorScheme.outline
                            )
                        }
                        Switch(
                            checked = state.sharingEnabled,
                            onCheckedChange = { actions.setSharing(it) },
                            modifier = Modifier.testTag("group_sharing_switch")
                        )
                    }
                    if (state.sharingEnabled && !liveState.isTrackingActive) {
                        Spacer(Modifier.height(12.dp))
                        Surface(shape = MaterialTheme.shapes.small, color = appColors.warningContainer) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Pozycja jest wysyłana, gdy śledzenie jest włączone.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = appColors.warning,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onGoToTracking) { Text("Włącz") }
                            }
                        }
                    }
                }

                // Mapa grupy
                // Kolory w kolejności dołączenia – pierwsze 8 osób ma zawsze różne kolory
                val colors = state.members.mapIndexed { i, m -> m.deviceId to MemberColors[i % MemberColors.size] }.toMap()
                val mapMembers = state.members.mapNotNull { m ->
                    val lat = if (m.isMe) myLat else m.latitude
                    val lon = if (m.isMe) myLon else m.longitude
                    if (lat == null || lon == null || (m.isMe && !state.sharingEnabled && !liveState.isTrackingActive)) null
                    else MapMember(
                        id = m.deviceId,
                        name = m.name,
                        latitude = lat,
                        longitude = lon,
                        color = colors[m.deviceId] ?: MemberColors[0],
                        isMe = m.isMe,
                        stale = !m.isMe && (m.locationAgeSeconds ?: 0) > STALE_AFTER_S,
                        ageLabel = if (m.isMe) null else shortAge(m.locationAgeSeconds),
                        sos = m.sos
                    )
                }

                SectionTitle(title = "Mapa grupy") {
                    if (state.busy) Pill("Odświeżanie…", MaterialTheme.colorScheme.primary)
                    else Pill("na żywo", appColors.success, leadingDot = true, pulsing = true)
                }
                if (mapMembers.isEmpty()) {
                    AppCard {
                        Text(
                            "Nikt z grupy nie udostępnia jeszcze pozycji. Gdy ktoś włączy śledzenie, pojawi się tutaj.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    GroupMap(
                        members = mapMembers,
                        places = state.places.map { MapPlace(it.id, it.name, it.latitude, it.longitude, it.radiusMeters) },
                        focusMemberId = focusId,
                        onMemberClick = { focusId = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                    )
                }

                // Lista osób
                SectionTitle(title = "Osoby (${state.members.size})")
                state.members.sortedWith(compareByDescending<GroupMember> { it.sos }.thenByDescending { it.isMe }).forEach { m ->
                    MemberRow(
                        member = m,
                        color = colors[m.deviceId] ?: MemberColors[0],
                        myLat = myLat,
                        myLon = myLon,
                        onClick = { if (m.hasLocation || m.isMe) focusId = m.deviceId }
                    )
                }

                // Przyjazdy, wyjazdy, niska bateria
                GroupEventsCard(events = state.events)

                // Miejsca grupy
                GroupPlacesCard(
                    places = state.places,
                    members = state.members,
                    myLat = myLat,
                    myLon = myLon,
                    busy = state.busy,
                    onAdd = { name, radius ->
                        if (myLat != null && myLon != null) actions.addPlace(name, myLat, myLon, radius)
                    },
                    onDelete = actions.deletePlace,
                    onShow = { place ->
                        // Pokaż osobę, która jest w tym miejscu, albo po prostu wróć do mapy
                        state.members.firstOrNull { it.atPlace == place.name }?.let { focusId = it.deviceId }
                    }
                )

                TextButton(
                    onClick = { confirmLeave = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .testTag("group_leave_button")
                ) { Text("Opuść grupę") }
            }
        }

        // Prywatność: polityka i usuwanie danych z serwera
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = {
                try {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(com.example.data.share.GroupShareRepository.PRIVACY_POLICY_URL))
                    )
                } catch (_: Exception) {
                }
            }) { Text("Polityka prywatności", style = MaterialTheme.typography.labelMedium) }
            if (state.displayName.isNotBlank() || state.group != null) {
                Text("·", color = MaterialTheme.colorScheme.outline)
                TextButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.testTag("group_delete_data")
                ) {
                    Text(
                        "Usuń moje dane z serwera",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun NameCard(onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AppCard(modifier = Modifier.testTag("group_name_card")) {
        CardHeader(
            title = "Jak masz na imię?",
            subtitle = "Tak zobaczą Cię inne osoby z grupy.",
            icon = Icons.Default.Person
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(40) },
            label = { Text("Imię lub pseudonim") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("group_name_field")
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { onSave(name) },
            enabled = name.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("group_name_save")
        ) { Text("Dalej", style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
private fun NoGroupContent(
    busy: Boolean,
    displayName: String,
    onCreate: (String) -> Unit,
    onJoin: (String) -> Unit,
    onEditName: () -> Unit,
) {
    var groupName by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Cześć, $displayName! Utwórz grupę albo dołącz do istniejącej kodem od znajomego.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onEditName) { Text("Zmień imię") }
        }
    }

    AppCard(modifier = Modifier.testTag("group_create_card")) {
        CardHeader(
            title = "Utwórz grupę",
            subtitle = "Dostaniesz kod do wysłania rodzinie lub znajomym.",
            icon = Icons.Default.GroupAdd,
            iconTint = MaterialTheme.appColors.place
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = groupName,
            onValueChange = { groupName = it.take(60) },
            label = { Text("Nazwa grupy, np. Rodzina") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("group_create_name")
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { onCreate(groupName) },
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("group_create_button")
        ) { Text("Utwórz grupę", style = MaterialTheme.typography.labelLarge) }
    }

    AppCard(modifier = Modifier.testTag("group_join_card")) {
        CardHeader(
            title = "Dołącz do grupy",
            subtitle = "Wpisz 6-znakowy kod, który ktoś Ci wysłał.",
            icon = Icons.Default.Login,
            iconTint = MaterialTheme.appColors.info
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { v -> code = v.filter { it.isLetterOrDigit() }.uppercase().take(6) },
            label = { Text("Kod grupy") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("group_join_code")
        )
        Spacer(Modifier.height(12.dp))
        FilledTonalButton(
            onClick = { onJoin(code) },
            enabled = !busy && code.length == 6,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("group_join_button")
        ) { Text("Dołącz", style = MaterialTheme.typography.labelLarge) }
    }

    AppCard(color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)) {
        CardHeader(
            title = "Jak to działa?",
            subtitle = "Każda osoba z grupy widzi pozostałe na mapie w swoim telefonie. " +
                "Pozycja jest wysyłana co ok. 15 s przy włączonym śledzeniu. Udostępnianie możesz w każdej chwili wyłączyć.",
            icon = Icons.Default.Group,
            iconTint = MaterialTheme.colorScheme.secondary
        )
    }
}

@Composable
private fun MemberRow(member: GroupMember, color: Color, myLat: Double?, myLon: Double?, onClick: () -> Unit) {
    val appColors = MaterialTheme.appColors
    val age = member.locationAgeSeconds

    val (status, statusColor) = when {
        member.sos && member.isMe -> "Wysłałeś SOS" to appColors.danger
        member.sos -> "SOS! Potrzebuje pomocy" to appColors.danger
        member.isMe -> "To Ty" to MaterialTheme.colorScheme.onSurfaceVariant
        !member.sharing -> "Nie udostępnia pozycji" to MaterialTheme.colorScheme.outline
        !member.hasLocation || age == null -> "Brak pozycji" to MaterialTheme.colorScheme.outline
        age < 60 -> "Teraz" to appColors.success
        age < STALE_AFTER_S -> "${age / 60} min temu" to appColors.success
        age < 3600 -> "${age / 60} min temu" to appColors.warning
        age < 86_400 -> "${age / 3600} h temu" to MaterialTheme.colorScheme.outline
        else -> "ponad dobę temu" to MaterialTheme.colorScheme.outline
    }
    val distanceText = if (!member.isMe && member.atPlace == null && member.hasLocation && myLat != null && myLon != null) {
        val d = TripAndPlaceDetector.calculateDistance(myLat, myLon, member.latitude!!, member.longitude!!)
        if (d < 1000) String.format(Locale.getDefault(), "%.0f m od Ciebie", d)
        else String.format(Locale.getDefault(), "%.1f km od Ciebie", d / 1000)
    } else null
    val placeText = member.atPlace?.takeIf { !member.sos }?.let { if (member.isMe) "Jesteś w: $it" else "W miejscu: $it" }
    val speedText = member.speedKmh?.takeIf { it >= 3 && (age ?: Int.MAX_VALUE) < STALE_AFTER_S }
        ?.let { String.format(Locale.getDefault(), "%.0f km/h", it) }

    AppCard(
        onClick = onClick,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = Modifier.testTag("group_member_${member.name}")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(color, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    member.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (member.isMe) "${member.name} (Ty)" else member.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOfNotNull(placeText, status, distanceText).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (speedText != null) Pill(speedText, appColors.info)
                BatteryBadge(member)
            }
        }
    }
}

/** Krótki opis, jak dawno przyszła pozycja (etykieta na mapie). */
private fun shortAge(ageSeconds: Int?): String? = when {
    ageSeconds == null -> null
    ageSeconds < 60 -> "teraz"
    ageSeconds < 3600 -> "${ageSeconds / 60} min"
    ageSeconds < 86_400 -> "${ageSeconds / 3600} h"
    else -> "> 1 d"
}

/** Czerwony baner: ktoś z grupy wysłał SOS. Pulsuje, żeby nie dało się go przeoczyć. */
@Composable
private fun SosAlertCard(
    member: GroupMember,
    myLat: Double?,
    myLon: Double?,
    onShow: () -> Unit,
    onNavigate: () -> Unit,
) {
    val appColors = MaterialTheme.appColors
    val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "sosCard").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(650),
            androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "sosBorder"
    )
    val distance = if (member.latitude != null && member.longitude != null && myLat != null && myLon != null) {
        val d = TripAndPlaceDetector.calculateDistance(myLat, myLon, member.latitude, member.longitude)
        if (d < 1000) String.format(Locale.getDefault(), "%.0f m od Ciebie", d)
        else String.format(Locale.getDefault(), "%.1f km od Ciebie", d / 1000)
    } else null
    Surface(
        shape = MaterialTheme.shapes.large,
        color = appColors.dangerContainer,
        border = androidx.compose.foundation.BorderStroke(2.dp, appColors.danger.copy(alpha = pulse)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("group_sos_alert_${member.name}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(appColors.danger.copy(alpha = 0.5f + pulse / 2), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("SOS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onError)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "${member.name} potrzebuje pomocy!",
                        style = MaterialTheme.typography.titleMedium,
                        color = appColors.danger
                    )
                    Text(
                        listOfNotNull(
                            member.sosAgeSeconds?.let { "SOS " + (shortAge(it)?.let { a -> if (a == "teraz") "przed chwilą" else "$a temu" } ?: "") },
                            distance
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors.danger
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onShow,
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.danger, contentColor = MaterialTheme.colorScheme.onError),
                    modifier = Modifier.weight(1f)
                ) { Text("Pokaż na mapie", style = MaterialTheme.typography.labelLarge) }
                if (member.hasLocation) {
                    FilledTonalButton(onClick = onNavigate, modifier = Modifier.weight(1f)) {
                        Text("Nawiguj", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

/** Mój przycisk SOS (z potwierdzeniem) albo informacja o wysłanym alarmie z przyciskiem odwołania. */
@Composable
private fun SosControlCard(
    active: Boolean,
    busy: Boolean,
    isTracking: Boolean,
    onSend: () -> Unit,
    onCancel: () -> Unit,
) {
    val appColors = MaterialTheme.appColors
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Wysłać SOS do grupy?") },
            text = {
                Text(
                    "Wszyscy w grupie zobaczą migający alarm przy Twojej pozycji i dostaną powiadomienie. " +
                        "Twoja pozycja będzie wysyłana co kilka sekund. Alarm odwołasz w każdej chwili." +
                        if (!isTracking) "\n\nWłącz też śledzenie (START), żeby grupa widziała Twoją aktualną pozycję." else ""
                )
            },
            confirmButton = {
                Button(
                    onClick = { confirm = false; onSend() },
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.danger, contentColor = MaterialTheme.colorScheme.onError),
                    modifier = Modifier.testTag("group_sos_confirm")
                ) { Text("Wyślij SOS") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Anuluj") } }
        )
    }

    if (active) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = appColors.danger,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("group_sos_active")
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("SOS wysłany", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onError)
                    Text(
                        "Grupa widzi migający alarm przy Twojej pozycji.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onError.copy(alpha = 0.9f)
                    )
                }
                Button(
                    onClick = onCancel,
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onError, contentColor = appColors.danger),
                    modifier = Modifier.testTag("group_sos_cancel")
                ) { Text("Odwołaj", style = MaterialTheme.typography.labelLarge) }
            }
        }
    } else {
        Button(
            onClick = { confirm = true },
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = appColors.dangerContainer, contentColor = appColors.danger),
            border = androidx.compose.foundation.BorderStroke(1.5.dp, appColors.danger.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("group_sos_button")
        ) {
            Text("SOS – wezwij pomoc grupy", style = MaterialTheme.typography.titleSmall)
        }
    }
}
