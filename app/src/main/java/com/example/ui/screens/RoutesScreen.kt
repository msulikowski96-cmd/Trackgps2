package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.RouteGroupEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.StopVisitEntity
import com.example.data.routes.RouteEndpoint
import com.example.data.routes.RoutePlan
import com.example.data.routes.RoutePlanStore
import com.example.ui.components.AppCard
import com.example.ui.components.IconBadge
import com.example.ui.components.MapStop
import com.example.ui.components.Overline
import com.example.ui.components.Pill
import com.example.ui.components.MapControlButton
import com.example.ui.components.MapFloatingBar
import com.example.ui.components.MapSheetLayout
import com.example.ui.components.MapStatusBarScrim
import com.example.ui.components.SheetHeading
import com.example.ui.components.StatusBarIcons
import androidx.compose.foundation.layout.statusBarsPadding
import com.example.ui.components.RouteStopsMap
import com.example.ui.components.RouteTodayCard
import com.example.ui.components.SectionTitle
import com.example.ui.components.openNavigationInExternalApp
import com.example.ui.components.stopsLabel
import com.example.ui.theme.MapColors
import com.example.ui.theme.MemberColors
import com.example.ui.theme.appColors
import com.example.ui.viewmodel.GeocodeProgress
import com.example.ui.viewmodel.ImportPreview
import com.example.ui.viewmodel.RouteTodayState
import com.example.ui.viewmodel.RoutesViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Kolor trasy na mapie i liście (stały dla danej trasy). */
private fun groupColor(groups: List<RouteGroupEntity>, groupId: Long): Color {
    val idx = groups.sortedBy { it.id }.indexOfFirst { it.id == groupId }.coerceAtLeast(0)
    return MemberColors[idx % MemberColors.size]
}

/**
 * Baza adresów: import listy adresów (tekst, CSV, Excel), trasy z punktami na mapie,
 * wybór trasy na dziś i ustawienia automatycznego zapisu punktu po podjechaniu.
 */
@Composable
fun RoutesScreen(
    viewModel: RoutesViewModel,
    modifier: Modifier = Modifier,
    pasted: com.example.data.routes.PastedProgress = com.example.data.routes.PastedProgress()
) {
    val context = LocalContext.current
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val stops by viewModel.stops.collectAsStateWithLifecycle()
    val plan by viewModel.plan.collectAsStateWithLifecycle()
    val routeToday by viewModel.today.collectAsStateWithLifecycle()
    val today = routeToday?.withPasted(pasted)
    val visits by viewModel.todayVisits.collectAsStateWithLifecycle()
    val geocode by viewModel.geocode.collectAsStateWithLifecycle()
    val live by viewModel.liveState.collectAsStateWithLifecycle()

    var openGroupId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showImport by rememberSaveable { mutableStateOf(false) }
    var showNewGroup by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    // Trasa usunięta lub połączona – wracamy do listy
    LaunchedEffect(groups, openGroupId) {
        if (openGroupId != null && groups.none { it.id == openGroupId }) openGroupId = null
    }

    val openGroup = groups.firstOrNull { it.id == openGroupId }
    if (openGroup != null) {
        BackHandler { openGroupId = null }
        RouteGroupDetail(
            group = openGroup,
            groups = groups,
            stops = stops.filter { it.groupId == openGroup.id },
            visits = visits,
            plan = plan,
            today = today?.takeIf { it.groupId == openGroup.id },
            geocode = geocode,
            myLatitude = live.currentLatitude.takeIf { live.lastUpdateMillis != null },
            myLongitude = live.currentLongitude.takeIf { live.lastUpdateMillis != null },
            isTracking = live.isTrackingActive,
            viewModel = viewModel,
            onBack = { openGroupId = null },
            onImport = { showImport = true },
            modifier = modifier
        )
    } else {
        RoutesOverview(
            groups = groups,
            stops = stops,
            visits = visits,
            plan = plan,
            today = today,
            geocode = geocode,
            myLatitude = live.currentLatitude.takeIf { live.lastUpdateMillis != null },
            myLongitude = live.currentLongitude.takeIf { live.lastUpdateMillis != null },
            viewModel = viewModel,
            onOpenGroup = { openGroupId = it },
            onImport = { showImport = true },
            onNewGroup = { showNewGroup = true },
            modifier = modifier
        )
    }

    if (showImport) {
        ImportAddressesDialog(
            viewModel = viewModel,
            groups = groups,
            preselectedGroupId = openGroupId,
            onDismiss = { showImport = false },
            onImported = { groupId ->
                showImport = false
                if (groupId != null && openGroupId == null) openGroupId = groupId
            }
        )
    }
    if (showNewGroup) {
        NameDialog(
            title = "Nowa trasa",
            initial = "Trasa nr ${groups.size + 1}",
            confirm = "Utwórz",
            onDismiss = { showNewGroup = false },
            onConfirm = { name ->
                showNewGroup = false
                viewModel.createGroup(name) { openGroupId = it }
            }
        )
    }
}

@Composable
private fun RoutesOverview(
    groups: List<RouteGroupEntity>,
    stops: List<RouteStopEntity>,
    visits: List<StopVisitEntity>,
    plan: RoutePlan,
    today: RouteTodayState?,
    geocode: GeocodeProgress?,
    myLatitude: Double?,
    myLongitude: Double?,
    viewModel: RoutesViewModel,
    onOpenGroup: (Long) -> Unit,
    onImport: () -> Unit,
    onNewGroup: () -> Unit,
    modifier: Modifier
) {
    val colors = MaterialTheme.appColors
    val visitedIds = visits.filter { !it.missed }.map { it.stopId }.toSet()
    var showPicker by remember { mutableStateOf(false) }

    if (groups.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Trasy", style = MaterialTheme.typography.headlineMedium)
            EmptyRoutesCard(onImport = onImport, onNewGroup = onNewGroup)
        }
        return
    }

    val mapStops = stops.filter { it.hasPosition }.map { s ->
        MapStop(
            id = s.id,
            label = "",
            name = s.name,
            latitude = s.latitude!!,
            longitude = s.longitude!!,
            color = groupColor(groups, s.groupId),
            visited = s.id in visitedIds,
            missed = visits.any { it.stopId == s.id && it.missed }
        )
    }
    StatusBarIcons(dark = true)
    MapSheetLayout(
        modifier = modifier,
        peekFraction = 0.46f,
        top = { MapStatusBarScrim() },
        map = { padding, _ ->
            RouteStopsMap(
                stops = mapStops,
                myLatitude = myLatitude,
                myLongitude = myLongitude,
                radiusMeters = plan.radiusMeters,
                startPoint = plan.start?.let { it.latitude to it.longitude },
                endPoint = plan.end?.let { it.latitude to it.longitude },
                onStopClick = { id -> stops.firstOrNull { it.id == id }?.let { onOpenGroup(it.groupId) } },
                contentPadding = padding,
                modifier = Modifier.fillMaxSize()
            )
        },
        peek = { sheet ->
            SheetHeading(
                title = "Trasy",
                subtitle = "${stopsLabel(stops.size)} w bazie adresów",
                sheet = sheet
            )
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onImport,
                        modifier = Modifier.weight(1f).testTag("routes_import"),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                    ) {
                        Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Importuj", maxLines = 1)
                    }
                    OutlinedButton(onClick = onNewGroup, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Nowa trasa")
                    }
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (today != null) {
                RouteTodayCard(state = today, onChange = { showPicker = true }, onOpen = { onOpenGroup(today.groupId) })
            } else {
                AppCard(onClick = { showPicker = true }, modifier = Modifier.testTag("route_pick_today")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Default.Route, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text("Nie wybrano trasy na dziś", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Wybierz trasę, a jej punkty zapiszą się same po podjechaniu",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            SectionTitle(title = "Twoje trasy") {
                Pill(text = "${groups.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            groups.forEach { g ->
                val groupStops = stops.filter { it.groupId == g.id }
                val isToday = plan.activeGroupId == g.id
                AppCard(onClick = { onOpenGroup(g.id) }, modifier = Modifier.testTag("route_group_${g.id}")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(groupColor(groups, g.id), CircleShape))
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(g.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val missing = groupStops.count { !it.hasPosition }
                            Text(
                                buildString {
                                    append(stopsLabel(groupStops.size))
                                    if (missing > 0) append(" · $missing bez pozycji")
                                    if (isToday && visitedIds.isNotEmpty()) {
                                        append(" · zaliczone ${groupStops.count { it.id in visitedIds }}")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isToday) Pill(text = "Na dziś", color = colors.accent, leadingDot = true)
                    }
                }
            }

            geocode?.let { GeocodeCard(it) }
            val notFound = stops.count { !it.hasPosition && it.geocodeFailed }
            if (geocode == null && notFound > 0) {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Default.LocationOff, tint = colors.warning)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text("Nie znaleziono: ${stopsLabel(notFound)}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Popraw adres albo ustaw pozycję na miejscu („Ustaw w mojej pozycji”)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { viewModel.retryNotFound() }) { Text("Szukaj") }
                    }
                }
            }

            RouteEndpointsCard(plan = plan, viewModel = viewModel)

            AutoSaveSettingsCard(plan = plan, viewModel = viewModel)

        }
    }

    if (showPicker) {
        com.example.ui.components.RoutePickerDialog(
            choices = groups.map { g -> com.example.ui.viewmodel.RouteChoice(g.id, g.name, stops.count { it.groupId == g.id }) },
            selectedId = plan.activeGroupId,
            onSelect = { viewModel.selectForToday(it) },
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
private fun EmptyRoutesCard(onImport: () -> Unit, onNewGroup: () -> Unit) {
    val colors = MaterialTheme.appColors
    AppCard {
        IconBadge(Icons.Default.Route, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text("Wgraj bazę adresów", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "Wklej listę adresów albo wybierz plik (Excel, CSV, TXT). Aplikacja zaznaczy je na mapie, " +
                "a Ty pogrupujesz je w trasy, np. „Trasa nr 1”. Przed startem dnia wybierasz trasę – " +
                "gdy podjedziesz pod adres (±20 m), punkt zapisze się sam.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onImport,
            modifier = Modifier.fillMaxWidth().testTag("routes_import"),
            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
        ) {
            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Importuj adresy")
        }
        OutlinedButton(onClick = onNewGroup, modifier = Modifier.fillMaxWidth()) { Text("Utwórz pustą trasę") }
    }
}

/** Adres początkowy i końcowy trasy: od niego i do niego układa się kolejność punktów. */
@Composable
private fun RouteEndpointsCard(plan: RoutePlan, viewModel: RoutesViewModel) {
    // true = edytujemy adres początkowy, false = końcowy, null = okno zamknięte
    var editing by rememberSaveable { mutableStateOf<Boolean?>(null) }
    AppCard(modifier = Modifier.testTag("route_endpoints_card")) {
        Text("Start i koniec trasy", style = MaterialTheme.typography.titleSmall)
        Text(
            "Układając kolejność, aplikacja zaczyna od adresu początkowego i kończy przy końcowym.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        EndpointRow(
            icon = Icons.Default.Home,
            title = "Adres początkowy",
            endpoint = plan.start,
            emptyText = "Nie ustawiono · start z pozycji GPS",
            tag = "route_start",
            onEdit = { editing = true },
            onClear = { viewModel.clearEndpoint(true) }
        )
        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.appColors.cardBorder)
        EndpointRow(
            icon = Icons.Default.Flag,
            title = "Adres końcowy",
            endpoint = plan.end,
            emptyText = "Nie ustawiono · koniec w ostatnim punkcie",
            tag = "route_end",
            onEdit = { editing = false },
            onClear = { viewModel.clearEndpoint(false) }
        )
    }
    editing?.let { isStart ->
        EndpointDialog(
            isStart = isStart,
            canCopyStart = !isStart && plan.start != null,
            viewModel = viewModel,
            onDismiss = { editing = null }
        )
    }
}

@Composable
private fun EndpointRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    endpoint: RouteEndpoint?,
    emptyText: String,
    tag: String,
    onEdit: () -> Unit,
    onClear: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().testTag(tag)) {
        IconBadge(icon, tint = if (endpoint != null) MaterialTheme.appColors.accent else MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                endpoint?.label ?: emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (endpoint != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = onEdit, modifier = Modifier.testTag("${tag}_edit")) { Text(if (endpoint != null) "Zmień" else "Ustaw") }
        if (endpoint != null) {
            IconButton(onClick = onClear, modifier = Modifier.testTag("${tag}_clear")) {
                Icon(Icons.Default.Close, contentDescription = "Usuń adres")
            }
        }
    }
}

@Composable
private fun EndpointDialog(isStart: Boolean, canCopyStart: Boolean, viewModel: RoutesViewModel, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (isStart) "Adres początkowy" else "Adres końcowy") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Ulica, numer, miasto") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("endpoint_input")
                )
                TextButton(
                    onClick = { viewModel.setEndpointFromCurrentLocation(isStart); onDismiss() },
                    enabled = !busy,
                    modifier = Modifier.testTag("endpoint_current")
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Użyj mojej pozycji")
                }
                if (canCopyStart) {
                    TextButton(
                        onClick = { viewModel.setEndSameAsStart(); onDismiss() },
                        enabled = !busy,
                        modifier = Modifier.testTag("endpoint_same")
                    ) { Text("Taki sam jak początek") }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    busy = true
                    viewModel.setEndpointFromAddress(isStart, text) { ok ->
                        busy = false
                        if (ok) onDismiss()
                    }
                },
                enabled = text.isNotBlank() && !busy,
                modifier = Modifier.testTag("endpoint_save")
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Zapisz")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Anuluj") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoSaveSettingsCard(plan: RoutePlan, viewModel: RoutesViewModel) {
    AppCard {
        Text("Zapis automatyczny", style = MaterialTheme.typography.titleSmall)
        Text(
            "Punkt zapisuje się, gdy będziesz bliżej niż:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RoutePlanStore.RADIUS_OPTIONS.forEach { r ->
                FilterChip(
                    selected = plan.radiusMeters == r,
                    onClick = { viewModel.setRadius(r) },
                    label = { Text("$r m") },
                    modifier = Modifier.testTag("route_radius_$r")
                )
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.appColors.cardBorder)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Tylko po zatrzymaniu", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Przejazd obok adresu bez zatrzymania nie zaliczy punktu",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = plan.requireStop, onCheckedChange = { viewModel.setRequireStop(it) })
        }
    }
}

@Composable
private fun GeocodeCard(progress: GeocodeProgress) {
    AppCard(modifier = Modifier.testTag("route_geocode_progress")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Default.Search, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text("Szukam adresów na mapie…", style = MaterialTheme.typography.titleSmall)
                Text(
                    "${progress.done} z ${progress.total} · znaleziono ${progress.found}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { if (progress.total == 0) 0f else progress.done / progress.total.toFloat() },
            modifier = Modifier.fillMaxWidth(),
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            drawStopIndicator = {}
        )
        Text(
            "Ok. 1 adres na sekundę (zasady serwera OpenStreetMap). Możesz w tym czasie korzystać z aplikacji.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun RouteGroupDetail(
    group: RouteGroupEntity,
    groups: List<RouteGroupEntity>,
    stops: List<RouteStopEntity>,
    visits: List<StopVisitEntity>,
    plan: RoutePlan,
    today: RouteTodayState?,
    geocode: GeocodeProgress?,
    myLatitude: Double?,
    myLongitude: Double?,
    isTracking: Boolean,
    viewModel: RoutesViewModel,
    onBack: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier
) {
    val context = LocalContext.current
    val colors = MaterialTheme.appColors
    val visitByStop = visits.associateBy { it.stopId }
    val isToday = plan.activeGroupId == group.id
    val canEditArrivalTime = isToday && isTracking
    val color = groupColor(groups, group.id)
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var addStop by remember { mutableStateOf(false) }
    var pickedPoint by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var split by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var selectedStopId by remember { mutableStateOf<Long?>(null) }
    var editStopId by remember { mutableStateOf<Long?>(null) }
    var timeEditStopId by remember { mutableStateOf<Long?>(null) }
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    val numbered = stops.mapIndexed { i, s -> s to (i + 1) }
    StatusBarIcons(dark = true)
    MapSheetLayout(
        modifier = modifier,
        peekFraction = 0.46f,
        top = {
            MapFloatingBar(onBack = onBack, backTag = "route_back") {
                Box {
                    MapControlButton(Icons.Default.MoreVert, "Więcej", { menu = true }, Modifier.testTag("route_menu"))
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Zmień nazwę") }, onClick = { menu = false; rename = true })
                        DropdownMenuItem(text = { Text("Dodaj adres") }, onClick = { menu = false; addStop = true })
                        DropdownMenuItem(text = { Text("Importuj do tej trasy") }, onClick = { menu = false; onImport() })
                        DropdownMenuItem(text = { Text("Ułóż kolejność trasy") }, onClick = { menu = false; viewModel.optimizeOrder(group.id) })
                        DropdownMenuItem(text = { Text("Podziel na kilka tras") }, onClick = { menu = false; split = true })
                        DropdownMenuItem(
                            text = { Text("Usuń trasę", color = colors.danger) },
                            onClick = { menu = false; confirmDelete = true }
                        )
                    }
                }
            }
        },
        map = { padding, _ ->
            RouteStopsMap(
                stops = numbered.filter { it.first.hasPosition }.map { (s, n) ->
                    MapStop(s.id, n.toString(), s.name, s.latitude!!, s.longitude!!, color, visitByStop[s.id]?.missed == false, visitByStop[s.id]?.missed == true)
                },
                myLatitude = myLatitude,
                myLongitude = myLongitude,
                radiusMeters = plan.radiusMeters,
                startPoint = plan.start?.let { it.latitude to it.longitude },
                endPoint = plan.end?.let { it.latitude to it.longitude },
                selectedStopId = selectedStopId,
                onStopClick = { selectedStopId = it; editStopId = it },
                onMapLongPress = { lat, lon -> pickedPoint = lat to lon },
                contentPadding = padding,
                modifier = Modifier.fillMaxSize()
            )
        },
        peek = { sheet ->
            SheetHeading(
                title = group.name,
                subtitle = stopsLabel(stops.size) + if (isToday) ", trasa na dziś" else "",
                sheet = sheet
            )
        }
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isToday) {
                if (today != null && isTracking) {
                    RouteTodayCard(state = today, onChange = { viewModel.selectForToday(null) }, onOpen = {})
                } else {
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(Icons.Default.CheckCircle, tint = colors.accent)
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text("Trasa na dziś", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Po starcie dnia punkty zapiszą się same (±${plan.radiusMeters} m)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { viewModel.selectForToday(null) }) { Text("Odznacz") }
                        }
                    }
                }
            } else {
                Button(
                    onClick = { viewModel.selectForToday(group.id) },
                    modifier = Modifier.fillMaxWidth().testTag("route_select_today"),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                ) {
                    Icon(Icons.Default.Route, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Wybierz na dziś")
                }
            }

            geocode?.let { GeocodeCard(it) }

            if (stops.isEmpty()) {
                Text(
                    "Ta trasa nie ma jeszcze punktów. Dodaj adres albo zaimportuj listę.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Importuj adresy") }
            }
            AppCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp)) {
                numbered.forEachIndexed { index, (s, n) ->
                    val visit = visitByStop[s.id]?.takeIf { !it.missed }
                    val missed = visitByStop[s.id]?.missed == true
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = selectedStopId == s.id, role = Role.Button) {
                                selectedStopId = s.id
                                editStopId = s.id
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("route_stop_${s.id}")
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = when {
                                visit != null -> MapColors.routeStopVisited
                                missed -> colors.danger
                                !s.hasPosition -> MapColors.routeStopMissing
                                else -> color
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    when {
                                        visit != null -> "✓"
                                        missed -> "✕"
                                        else -> n.toString()
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                            }
                        }
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (s.address != s.name) {
                                Text(
                                    s.address,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            when {
                                visit != null -> Text(
                                    "Zapisano o ${timeFormat.format(Date(visit.timestamp))}" +
                                        if (visit.automatic) " · automatycznie" else " · ręcznie",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.success
                                )
                                missed -> Text(
                                    "Dziś go nie było",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.danger
                                )
                                !s.hasPosition && s.geocodeFailed -> Text(
                                    "Nie znaleziono adresu na mapie",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.warning
                                )
                                !s.hasPosition -> Text(
                                    "Szukam na mapie…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (canEditArrivalTime && visit != null) {
                            IconButton(
                                onClick = { timeEditStopId = s.id },
                                modifier = Modifier.testTag("stop_row_edit_time_${s.id}")
                            ) {
                                Icon(
                                    Icons.Default.Schedule,
                                    contentDescription = "Edytuj godzinę przyjazdu",
                                    tint = colors.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    if (index < numbered.lastIndex) {
                        HorizontalDivider(Modifier.padding(start = 56.dp), color = colors.cardBorder)
                    }
                }
            }

            Text(
                "Brakuje punktu? Przytrzymaj palec na mapie, żeby dodać go ręcznie albo przesunąć istniejący.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    val editStop = stops.firstOrNull { it.id == editStopId }
    if (editStop != null) {
        StopDialog(
            stop = editStop,
            visit = visitByStop[editStop.id]?.takeIf { !it.missed },
            missed = visitByStop[editStop.id]?.missed == true,
            groups = groups,
            onToggleMissed = { viewModel.toggleMissed(editStop); editStopId = null },
            isTracking = isTracking,
            isRouteActiveToday = isToday,
            onDismiss = { editStopId = null },
            onSave = { name, address, note -> viewModel.updateStop(editStop, name, address, note); editStopId = null },
            onToggleVisit = { viewModel.toggleVisit(editStop); editStopId = null },
            onEditArrivalTime = {
                val targetId = editStop.id
                editStopId = null
                timeEditStopId = targetId
            },
            onSetHere = { viewModel.setStopToCurrentLocation(editStop.id); editStopId = null },
            onMove = { gid -> viewModel.moveStop(editStop.id, gid); editStopId = null },
            onNavigate = {
                openNavigationInExternalApp(context, editStop.latitude!!, editStop.longitude!!, editStop.name)
            },
            onDelete = { viewModel.deleteStop(editStop.id); editStopId = null }
        )
    }
    val timeEditStop = stops.firstOrNull { it.id == timeEditStopId }
    if (timeEditStop != null && canEditArrivalTime) {
        ArrivalTimePickerDialog(
            stopName = timeEditStop.name,
            initialMillis = visitByStop[timeEditStop.id]?.timestamp ?: System.currentTimeMillis(),
            onDismiss = { timeEditStopId = null },
            onConfirm = { hour, minute ->
                viewModel.updateVisitArrivalTime(timeEditStop, hour, minute)
                timeEditStopId = null
            }
        )
    }
    if (rename) {
        NameDialog("Nazwa trasy", group.name, "Zapisz", onDismiss = { rename = false }) {
            viewModel.renameGroup(group.id, it); rename = false
        }
    }
    pickedPoint?.let { (lat, lon) ->
        PickedPointDialog(
            stops = stops,
            latitude = lat,
            longitude = lon,
            onDismiss = { pickedPoint = null },
            onAdd = { name -> viewModel.addStopAt(group.id, name, lat, lon); pickedPoint = null },
            onMove = { stopId -> viewModel.setStopPosition(stopId, lat, lon); pickedPoint = null }
        )
    }
    if (addStop) {
        AddStopDialog(onDismiss = { addStop = false }) { name, address ->
            viewModel.addStop(group.id, name, address); addStop = false
        }
    }
    if (split) {
        SplitDialog(
            located = stops.count { it.hasPosition },
            onDismiss = { split = false },
            onConfirm = { parts -> viewModel.splitGroup(group.id, parts); split = false }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Usunąć trasę?") },
            text = { Text("Trasa „${group.name}” i jej ${stopsLabel(stops.size)} zostaną usunięte. Historia dni zostaje.") },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteGroup(group.id); confirmDelete = false; onBack() }) {
                    Text("Usuń", color = colors.danger)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Anuluj") } }
        )
    }
}

@Composable
private fun StopDialog(
    stop: RouteStopEntity,
    visit: StopVisitEntity?,
    missed: Boolean,
    onToggleMissed: () -> Unit,
    groups: List<RouteGroupEntity>,
    isTracking: Boolean,
    isRouteActiveToday: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String?) -> Unit,
    onToggleVisit: () -> Unit,
    onEditArrivalTime: () -> Unit,
    onSetHere: () -> Unit,
    onMove: (Long) -> Unit,
    onNavigate: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.appColors
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    var name by remember(stop.id) { mutableStateOf(stop.name) }
    var address by remember(stop.id) { mutableStateOf(stop.address) }
    var note by remember(stop.id) { mutableStateOf(stop.note ?: "") }
    var moveMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Punkt trasy") },
        text = {
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(name, { name = it }, label = { Text("Nazwa") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(address, { address = it }, label = { Text("Adres") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("Uwagi") }, modifier = Modifier.fillMaxWidth())
                Text(
                    when {
                        stop.hasPosition -> String.format(Locale.US, "Pozycja: %.5f, %.5f", stop.latitude, stop.longitude)
                        stop.geocodeFailed -> "Adresu nie znaleziono – popraw go albo ustaw pozycję na miejscu"
                        else -> "Szukam adresu na mapie…"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!stop.hasPosition && stop.geocodeFailed) colors.warning else MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(color = colors.cardBorder)
                if (isTracking && isRouteActiveToday) {
                    if (visit != null) {
                        Text(
                            "Godzina przyjazdu: ${timeFormat.format(Date(visit.timestamp))}" +
                                if (visit.automatic) " (automatycznie)" else " (ręcznie)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.success
                        )
                        FilledTonalButton(
                            onClick = onEditArrivalTime,
                            modifier = Modifier.fillMaxWidth().testTag("stop_edit_arrival_time")
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Edytuj godzinę przyjazdu")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onEditArrivalTime,
                            modifier = Modifier.fillMaxWidth().testTag("stop_pick_arrival_time")
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Ustaw godzinę przyjazdu")
                        }
                    }
                }
                if (isTracking) {
                    FilledTonalButton(
                        onClick = onToggleMissed,
                        modifier = Modifier.fillMaxWidth().testTag("stop_toggle_missed"),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            contentColor = colors.danger
                        )
                    ) {
                        Text(if (missed) "Cofnij „Nie było go dziś”" else "Nie było go dziś")
                    }
                    TextButton(onClick = onToggleVisit, modifier = Modifier.testTag("stop_toggle_visit")) {
                        Text(if (visit != null) "Cofnij zaliczenie" else "Zalicz teraz ręcznie")
                    }
                }
                TextButton(onClick = onSetHere) { Text("Ustaw w mojej pozycji") }
                if (stop.hasPosition) TextButton(onClick = onNavigate) { Text("Nawiguj") }
                if (groups.size > 1) {
                    Box {
                        TextButton(onClick = { moveMenu = true }) { Text("Przenieś do innej trasy") }
                        DropdownMenu(expanded = moveMenu, onDismissRequest = { moveMenu = false }) {
                            groups.filter { it.id != stop.groupId }.forEach { g ->
                                DropdownMenuItem(text = { Text(g.name) }, onClick = { moveMenu = false; onMove(g.id) })
                            }
                        }
                    }
                }
                TextButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = colors.danger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Usuń punkt", color = colors.danger)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, address, note) }) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Zapisz")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Zamknij") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArrivalTimePickerDialog(
    stopName: String,
    initialMillis: Long,
    onDismiss: () -> Unit,
    title: String = "Godzina przyjazdu",
    onConfirm: (hour: Int, minute: Int) -> Unit
) {
    val initialCal = remember(initialMillis) {
        Calendar.getInstance().apply { timeInMillis = initialMillis }
    }
    val timeState = rememberTimePickerState(
        initialHour = initialCal.get(Calendar.HOUR_OF_DAY),
        initialMinute = initialCal.get(Calendar.MINUTE),
        is24Hour = true
    )
    var useInputMode by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title)
                Text(
                    stopName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (useInputMode) {
                    TimeInput(state = timeState)
                } else {
                    TimePicker(state = timeState)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (useInputMode) "Widok zegara" else "Wpisz ręcznie",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    IconButton(
                        onClick = { useInputMode = !useInputMode },
                        modifier = Modifier.testTag("arrival_time_mode_toggle")
                    ) {
                        Icon(
                            imageVector = if (useInputMode) Icons.Default.Schedule else Icons.Default.Keyboard,
                            contentDescription = if (useInputMode) "Przełącz na zegar" else "Wpisz godzinę z klawiatury"
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(timeState.hour, timeState.minute) },
                modifier = Modifier.testTag("arrival_time_confirm")
            ) {
                Text("Zapisz")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("arrival_time_cancel")
            ) {
                Text("Anuluj")
            }
        }
    )
}

@Composable
private fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                name, { name = it }, singleLine = true, label = { Text("Nazwa") },
                modifier = Modifier.fillMaxWidth().testTag("route_name_field")
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } }
    )
}

@Composable
private fun PickedPointDialog(
    stops: List<RouteStopEntity>,
    latitude: Double,
    longitude: Double,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
    onMove: (Long) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var moveMenu by remember { mutableStateOf(false) }
    // Najpierw punkty bez pozycji (nie znaleziono adresu) – to je zwykle trzeba ustawić ręcznie
    val sorted = remember(stops) { stops.sortedBy { it.hasPosition } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wskazane miejsce") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    String.format(Locale.US, "%.5f, %.5f", latitude, longitude),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    name, { name = it },
                    label = { Text("Nazwa nowego punktu") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("picked_point_name")
                )
                if (sorted.isNotEmpty()) {
                    Box {
                        TextButton(onClick = { moveMenu = true }, modifier = Modifier.testTag("picked_point_move")) {
                            Text("Ustaw tu istniejący punkt…")
                        }
                        DropdownMenu(expanded = moveMenu, onDismissRequest = { moveMenu = false }) {
                            sorted.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(if (s.hasPosition) s.name else "${s.name} (bez pozycji)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    onClick = { moveMenu = false; onMove(s.id) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(name) }, modifier = Modifier.testTag("picked_point_add")) { Text("Dodaj punkt") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } }
    )
}

@Composable
private fun AddStopDialog(onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dodaj adres") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nazwa (np. klient)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(address, { address = it }, label = { Text("Adres") }, placeholder = { Text("ul. Długa 5, Kraków") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(name, address) }, enabled = address.isNotBlank()) { Text("Dodaj") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplitDialog(located: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var parts by remember { mutableIntStateOf(2) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Podziel na trasy") },
        text = {
            Column {
                Text(
                    "Punkty zostaną podzielone według położenia – bliskie adresy trafią do tej samej trasy.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (2..6).forEach { n ->
                        FilterChip(selected = parts == n, onClick = { parts = n }, label = { Text("$n") }, enabled = n <= located)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(parts) }, enabled = located >= 2) { Text("Podziel") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } }
    )
}

private const val IMPORT_EXAMPLE = "Trasa 1:\nSklep Kowalski; ul. Długa 5, Kraków\nPiekarnia; Rynek 3, Wieliczka\n\nTrasa 2:\nul. Polna 12, Skawina"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportAddressesDialog(
    viewModel: RoutesViewModel,
    groups: List<RouteGroupEntity>,
    preselectedGroupId: Long?,
    onDismiss: () -> Unit,
    onImported: (Long?) -> Unit
) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf(preselectedGroupId ?: -1L) } // -1 = nowa trasa
    var newName by rememberSaveable { mutableStateOf("Trasa nr ${groups.size + 1}") }
    var splitInto by rememberSaveable { mutableIntStateOf(1) }
    var reading by remember { mutableStateOf(false) }
    val preview: ImportPreview = remember(text) { viewModel.preview(text) }

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            reading = true
            viewModel.readFile(uri) { result ->
                reading = false
                result.onSuccess { text = it }
                    .onFailure { Toast.makeText(context, it.message ?: "Nie udało się odczytać pliku", Toast.LENGTH_LONG).show() }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import adresów") },
        text = {
            Column(
                Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        fileLauncher.launch(
                            arrayOf(
                                "text/*",
                                "text/csv",
                                "text/comma-separated-values",
                                "application/csv",
                                "application/vnd.ms-excel",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/octet-stream"
                            )
                        )
                    },
                    enabled = !reading,
                    modifier = Modifier.fillMaxWidth().testTag("import_pick_file")
                ) {
                    Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (reading) "Wczytuję…" else "Wybierz plik (Excel, CSV, TXT)")
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("…albo wklej adresy") },
                    placeholder = { Text(IMPORT_EXAMPLE, style = MaterialTheme.typography.bodySmall) },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth().testTag("import_text")
                )
                Text(
                    "Każdy adres w osobnym wierszu: „nazwa; adres” albo sam adres. Wiersz „Trasa 2:” zaczyna nową trasę. " +
                        "W pliku Excel/CSV rozpoznawane są kolumny: Nazwa, Adres (lub Ulica, Kod, Miasto), Trasa, Lat, Lon.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (preview.items.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.appColors.cardBorder)
                    Text(
                        "Odczytano: ${preview.items.size} ${if (preview.items.size == 1) "adres" else "adresów"}" +
                            if (preview.withCoordinates > 0) " (${preview.withCoordinates} ze współrzędnymi)" else "",
                        style = MaterialTheme.typography.titleSmall
                    )
                    preview.groupsInFile.entries.take(8).forEach { (g, n) ->
                        Text("• $g – ${stopsLabel(n)}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (preview.withoutGroup > 0) {
                        Text(
                            if (preview.groupsInFile.isEmpty()) "Dodaj do:" else "Adresy bez trasy (${preview.withoutGroup}) dodaj do:",
                            style = MaterialTheme.typography.labelLarge
                        )
                        (groups.map { it.id to it.name } + (-1L to "Nowa trasa")).forEach { (id, label) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(selected = target == id, role = Role.RadioButton) { target = id }
                            ) {
                                RadioButton(selected = target == id, onClick = null)
                                Spacer(Modifier.width(8.dp))
                                Text(label, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (target == -1L) {
                            OutlinedTextField(
                                newName, { newName = it }, singleLine = true, label = { Text("Nazwa nowej trasy") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("Podziel automatycznie według położenia na:", style = MaterialTheme.typography.labelLarge)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                (1..5).forEach { n ->
                                    FilterChip(
                                        selected = splitInto == n,
                                        onClick = { splitInto = n },
                                        label = { Text(if (n == 1) "1 trasa" else "$n trasy") },
                                        enabled = n <= preview.withoutGroup
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    viewModel.import(
                        preview = preview,
                        targetGroupId = target.takeIf { it > 0 },
                        newGroupName = newName,
                        splitInto = if (target == -1L) splitInto else 1,
                        onDone = onImported
                    )
                },
                enabled = preview.items.isNotEmpty(),
                modifier = Modifier.testTag("import_confirm")
            ) { Text(if (preview.items.isEmpty()) "Dodaj" else "Dodaj ${preview.items.size}") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } }
    )
}
