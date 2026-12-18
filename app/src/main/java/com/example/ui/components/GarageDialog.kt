package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.OilBarrel
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.FuelRefillEntity
import com.example.data.model.ServiceEntryEntity
import com.example.data.model.VehicleEntity
import com.example.data.repository.FuelConsumptionStats
import com.example.ui.theme.appColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val pl = Locale("pl", "PL")

/**
 * Główny dialog zarządzania Garażem, pojazdami, tankowaniami i serwisem.
 */
@Composable
fun GarageDialog(
    vehicle: VehicleEntity?,
    allVehicles: List<VehicleEntity>,
    onDismiss: () -> Unit,
    onAddRefill: (vehicleId: Long, liters: Double, price: Double, total: Double, odometer: Double, isFull: Boolean) -> Unit,
    onDeleteRefill: (Long) -> Unit,
    onAddService: (vehicleId: Long, title: String, cost: Double, odometer: Double?, category: String, notes: String?) -> Unit,
    onDeleteService: (Long) -> Unit,
    onUpdateVehicle: (VehicleEntity) -> Unit,
    onAddVehicle: (name: String, plate: String, odo: Double, fuel: String, insp: Long?, ins: Long?, oil: Double?, isDef: Boolean) -> Unit,
    onSelectVehicle: (Long) -> Unit,
    getRefills: suspend (Long) -> List<FuelRefillEntity>,
    getServices: suspend (Long) -> List<ServiceEntryEntity>,
    getStats: suspend (Long) -> FuelConsumptionStats
) {
    if (vehicle == null) return

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Terminy i Auto, 1: Tankowania, 2: Serwis, 3: Flota
    var refillsList by remember { mutableStateOf<List<FuelRefillEntity>>(emptyList()) }
    var serviceList by remember { mutableStateOf<List<ServiceEntryEntity>>(emptyList()) }
    var stats by remember { mutableStateOf<FuelConsumptionStats?>(null) }

    var showAddRefillDialog by remember { mutableStateOf(false) }
    var showAddServiceDialog by remember { mutableStateOf(false) }
    var showEditVehicleDialog by remember { mutableStateOf(false) }
    var showAddVehicleDialog by remember { mutableStateOf(false) }

    LaunchedEffect(vehicle.id, selectedTab) {
        refillsList = getRefills(vehicle.id)
        serviceList = getServices(vehicle.id)
        stats = getStats(vehicle.id)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 28.dp),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.DirectionsCar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Column {
                            Text(
                                text = vehicle.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${vehicle.licensePlate} · ${String.format(pl, "%,.0f km", vehicle.odometerKm)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Zamknij")
                    }
                }

                // Tabs
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Terminy", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Paliwo", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Serwis", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    )
                    Tab(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        text = { Text("Pojazdy", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    )
                }

                // Tab Content
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(16.dp)
                ) {
                    when (selectedTab) {
                        0 -> VehicleOverviewTab(
                            vehicle = vehicle,
                            stats = stats,
                            onEditClick = { showEditVehicleDialog = true },
                            onAddRefillClick = { showAddRefillDialog = true },
                            onAddServiceClick = { showAddServiceDialog = true }
                        )
                        1 -> RefillsTab(
                            refills = refillsList,
                            stats = stats,
                            onAddRefill = { showAddRefillDialog = true },
                            onDeleteRefill = { id ->
                                onDeleteRefill(id)
                                refillsList = refillsList.filter { it.id != id }
                            }
                        )
                        2 -> ServicesTab(
                            services = serviceList,
                            onAddService = { showAddServiceDialog = true },
                            onDeleteService = { id ->
                                onDeleteService(id)
                                serviceList = serviceList.filter { it.id != id }
                            }
                        )
                        3 -> VehiclesListTab(
                            vehicles = allVehicles,
                            activeVehicleId = vehicle.id,
                            onSelect = onSelectVehicle,
                            onAddNew = { showAddVehicleDialog = true }
                        )
                    }
                }
            }
        }
    }

    if (showAddRefillDialog) {
        AddRefillDialog(
            currentOdometer = vehicle.odometerKm,
            onDismiss = { showAddRefillDialog = false },
            onSave = { liters, price, total, odo, isFull ->
                onAddRefill(vehicle.id, liters, price, total, odo, isFull)
                showAddRefillDialog = false
            }
        )
    }

    if (showAddServiceDialog) {
        AddServiceDialog(
            currentOdometer = vehicle.odometerKm,
            onDismiss = { showAddServiceDialog = false },
            onSave = { title, cost, odo, cat, notes ->
                onAddService(vehicle.id, title, cost, odo, cat, notes)
                showAddServiceDialog = false
            }
        )
    }

    if (showEditVehicleDialog) {
        EditVehicleDialog(
            vehicle = vehicle,
            onDismiss = { showEditVehicleDialog = false },
            onSave = { updated ->
                onUpdateVehicle(updated)
                showEditVehicleDialog = false
            }
        )
    }

    if (showAddVehicleDialog) {
        AddVehicleDialog(
            onDismiss = { showAddVehicleDialog = false },
            onSave = { name, plate, odo, fuel, insp, ins, oil, isDef ->
                onAddVehicle(name, plate, odo, fuel, insp, ins, oil, isDef)
                showAddVehicleDialog = false
            }
        )
    }
}

@Composable
private fun VehicleOverviewTab(
    vehicle: VehicleEntity,
    stats: FuelConsumptionStats?,
    onEditClick: () -> Unit,
    onAddRefillClick: () -> Unit,
    onAddServiceClick: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val daysInsp = vehicle.daysUntilInspection()
    val daysIns = vehicle.daysUntilInsurance()
    val kmOil = vehicle.kmUntilOilChange()

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Karta terminu badania technicznego
        item {
            DeadlineCard(
                title = "Badanie techniczne (Przegląd)",
                daysLeft = daysInsp,
                targetDateMillis = vehicle.inspectionExpiryMillis,
                icon = Icons.Default.Build
            )
        }

        // Karta terminu polisy OC/AC
        item {
            DeadlineCard(
                title = "Ubezpieczenie OC / AC",
                daysLeft = daysIns,
                targetDateMillis = vehicle.insuranceExpiryMillis,
                icon = Icons.Default.Shield
            )
        }

        // Karta wymiany oleju
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.OilBarrel,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Wymiana oleju i filtrów",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (kmOil != null) {
                                if (kmOil > 0) "za ${String.format(pl, "%,.0f km", kmOil)}" else "Wymień natychmiast!"
                            } else "Brak ustawionego limitu",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (kmOil != null && kmOil <= 1000) appColors.danger else MaterialTheme.colorScheme.onSurface
                        )
                        if (vehicle.nextOilChangeKm != null) {
                            Text(
                                text = "Planowana przy: ${String.format(pl, "%,.0f km", vehicle.nextOilChangeKm)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Karta podsumowania spalania i kosztu 1 km
        if (stats != null && stats.averageLitersPer100Km != null) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Zużycie paliwa i koszty",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = String.format(pl, "%.1f", stats.averageLitersPer100Km),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text("l / 100 km", style = MaterialTheme.typography.labelSmall)
                            }
                            if (stats.costPerKm != null) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = String.format(pl, "%.2f zł", stats.costPerKm),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Text("koszt / 1 km", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Szybkie akcje
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onAddRefillClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.LocalGasStation, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tankowanie")
                }
                OutlinedButton(
                    onClick = onAddServiceClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Serwis")
                }
                Button(
                    onClick = onEditClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edytuj")
                }
            }
        }
    }
}

@Composable
private fun DeadlineCard(
    title: String,
    daysLeft: Int?,
    targetDateMillis: Long?,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    val appColors = MaterialTheme.appColors
    val dateFormat = remember { SimpleDateFormat("d MMMM yyyy", Locale("pl", "PL")) }

    val (badgeText, badgeColor) = when {
        daysLeft == null -> "Nie ustawiono" to MaterialTheme.colorScheme.outline
        daysLeft < 0 -> "Po terminie (${-daysLeft} dni!)" to appColors.danger
        daysLeft <= 14 -> "Zaraz upływa ($daysLeft dni)" to appColors.danger
        daysLeft <= 30 -> "Za $daysLeft dni" to appColors.warning
        else -> "Za $daysLeft dni" to appColors.success
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(badgeColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = badgeColor)
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor
                )
                if (targetDateMillis != null) {
                    Text(
                        text = "Ważne do: ${dateFormat.format(Date(targetDateMillis))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RefillsTab(
    refills: List<FuelRefillEntity>,
    stats: FuelConsumptionStats?,
    onAddRefill: () -> Unit,
    onDeleteRefill: (Long) -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale("pl", "PL")) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Historia tankowań (${refills.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Button(onClick = onAddRefill) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Dodaj tankowanie")
            }
        }

        if (refills.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Brak zapisanych tankowań.\nKliknij przycisk powyżej, aby dodać pierwsze.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(refills) { refill ->
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dateFormat.format(Date(refill.dateMillis)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${String.format(pl, "%.2f l", refill.liters)} · ${String.format(pl, "%.2f zł/l", refill.pricePerLiter)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Licznik: ${String.format(pl, "%,.0f km", refill.odometerKm)} ${if (refill.isFullTank) "• Pełny bak" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = String.format(pl, "%.2f zł", refill.totalCost),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(onClick = { onDeleteRefill(refill.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Usuń", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServicesTab(
    services: List<ServiceEntryEntity>,
    onAddService: () -> Unit,
    onDeleteService: (Long) -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("d MMM yyyy", Locale("pl", "PL")) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Rejestr napraw i serwisu (${services.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Button(onClick = onAddService) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Dodaj wpis")
            }
        }

        if (services.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Brak zapisanych wpisów serwisowych.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(services) { entry ->
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dateFormat.format(Date(entry.dateMillis)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (entry.odometerKm != null) {
                                    Text(
                                        text = "Przebieg: ${String.format(pl, "%,.0f km", entry.odometerKm)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!entry.notes.isNullOrBlank()) {
                                    Text(
                                        text = entry.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = String.format(pl, "%.2f zł", entry.cost),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(onClick = { onDeleteService(entry.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Usuń", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VehiclesListTab(
    vehicles: List<VehicleEntity>,
    activeVehicleId: Long,
    onSelect: (Long) -> Unit,
    onAddNew: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Twoje pojazdy (${vehicles.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Button(onClick = onAddNew) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Nowe auto")
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vehicles) { v ->
                val isSelected = v.id == activeVehicleId
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier.clickable { onSelect(v.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DirectionsCar,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = v.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${v.licensePlate} · ${String.format(pl, "%,.0f km", v.odometerKm)} · ${v.fuelType}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = "Wybrany", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

// --- SUB-DIALOGI ---

@Composable
private fun AddRefillDialog(
    currentOdometer: Double,
    onDismiss: () -> Unit,
    onSave: (liters: Double, price: Double, total: Double, odo: Double, isFull: Boolean) -> Unit
) {
    var litersText by remember { mutableStateOf("45.0") }
    var priceText by remember { mutableStateOf("6.49") }
    var totalText by remember { mutableStateOf("292.05") }
    var odoText by remember { mutableStateOf(String.format(pl, "%.0f", currentOdometer)) }
    var isFullTank by remember { mutableStateOf(true) }

    fun updateCalculations() {
        val l = litersText.replace(',', '.').toDoubleOrNull() ?: 0.0
        val p = priceText.replace(',', '.').toDoubleOrNull() ?: 0.0
        if (l > 0 && p > 0) {
            totalText = String.format(pl, "%.2f", l * p)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dodaj tankowanie") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = litersText,
                    onValueChange = { litersText = it; updateCalculations() },
                    label = { Text("Ilość litrów") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it; updateCalculations() },
                    label = { Text("Cena za litr (zł)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = totalText,
                    onValueChange = { totalText = it },
                    label = { Text("Łączny koszt (zł)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = odoText,
                    onValueChange = { odoText = it },
                    label = { Text("Stan licznika (km)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isFullTank, onCheckedChange = { isFullTank = it })
                    Text("Tankowanie do pełna (do obliczenia spalania)")
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val l = litersText.replace(',', '.').toDoubleOrNull() ?: 0.0
                val p = priceText.replace(',', '.').toDoubleOrNull() ?: 0.0
                val t = totalText.replace(',', '.').toDoubleOrNull() ?: (l * p)
                val o = odoText.replace(',', '.').toDoubleOrNull() ?: currentOdometer
                onSave(l, p, t, o, isFullTank)
            }) {
                Text("Zapisz")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Anuluj") }
        }
    )
}

@Composable
private fun AddServiceDialog(
    currentOdometer: Double,
    onDismiss: () -> Unit,
    onSave: (title: String, cost: Double, odo: Double?, cat: String, notes: String?) -> Unit
) {
    var title by remember { mutableStateOf("Wymiana oleju i filtrów") }
    var costText by remember { mutableStateOf("350.00") }
    var odoText by remember { mutableStateOf(String.format(pl, "%.0f", currentOdometer)) }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dodaj wpis serwisowy") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Czynność / Naprawa") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = costText,
                    onValueChange = { costText = it },
                    label = { Text("Koszt (zł)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = odoText,
                    onValueChange = { odoText = it },
                    label = { Text("Przebieg (km)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notatki / Części") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val c = costText.replace(',', '.').toDoubleOrNull() ?: 0.0
                val o = odoText.replace(',', '.').toDoubleOrNull()
                onSave(title, c, o, "SERVICE", notes)
            }) {
                Text("Zapisz")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Anuluj") }
        }
    )
}

@Composable
private fun EditVehicleDialog(
    vehicle: VehicleEntity,
    onDismiss: () -> Unit,
    onSave: (VehicleEntity) -> Unit
) {
    var name by remember { mutableStateOf(vehicle.name) }
    var plate by remember { mutableStateOf(vehicle.licensePlate) }
    var odoText by remember { mutableStateOf(String.format(pl, "%.0f", vehicle.odometerKm)) }
    var oilTargetText by remember { mutableStateOf(String.format(pl, "%.0f", vehicle.nextOilChangeKm ?: (vehicle.odometerKm + 15000))) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edytuj dane pojazdu") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nazwa / Model") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = plate, onValueChange = { plate = it }, label = { Text("Tablica rejestracyjna") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = odoText, onValueChange = { odoText = it }, label = { Text("Aktualny przebieg (km)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = oilTargetText, onValueChange = { oilTargetText = it }, label = { Text("Przebieg przy wymianie oleju (km)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                val o = odoText.replace(',', '.').toDoubleOrNull() ?: vehicle.odometerKm
                val oil = oilTargetText.replace(',', '.').toDoubleOrNull()
                onSave(vehicle.copy(name = name, licensePlate = plate, odometerKm = o, nextOilChangeKm = oil))
            }) {
                Text("Zapisz")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Anuluj") }
        }
    )
}

@Composable
private fun AddVehicleDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, plate: String, odo: Double, fuel: String, insp: Long?, ins: Long?, oil: Double?, isDef: Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var plate by remember { mutableStateOf("") }
    var odoText by remember { mutableStateOf("120000") }
    var fuelType by remember { mutableStateOf("DIESEL") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dodaj nowy pojazd") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nazwa (np. Toyota Corolla)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = plate, onValueChange = { plate = it }, label = { Text("Numer rejestracyjny") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = odoText, onValueChange = { odoText = it }, label = { Text("Przebieg początkowy (km)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                val o = odoText.replace(',', '.').toDoubleOrNull() ?: 0.0
                val now = System.currentTimeMillis()
                val day = 24 * 60 * 60 * 1000L
                onSave(name.ifBlank { "Nowe auto" }, plate.ifBlank { "PL 00000" }, o, fuelType, now + (365 * day), now + (365 * day), o + 15000, true)
            }) {
                Text("Dodaj auto")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Anuluj") }
        }
    )
}
