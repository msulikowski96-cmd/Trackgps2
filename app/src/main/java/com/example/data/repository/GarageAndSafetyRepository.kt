package com.example.data.repository

import android.content.Context
import com.example.data.db.AppDatabase
import com.example.data.db.GarageAndHazardDao
import com.example.data.model.FuelRefillEntity
import com.example.data.model.RoadHazardEntity
import com.example.data.model.ServiceEntryEntity
import com.example.data.model.VehicleEntity
import com.example.data.safety.SpeedCameraDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class FuelConsumptionStats(
    val averageLitersPer100Km: Double?,
    val costPerKm: Double?,
    val totalLiters: Double,
    val totalSpentPln: Double,
    val totalLoggedKm: Double
)

class GarageAndSafetyRepository(context: Context) {

    private val db = AppDatabase.getDatabase(context)
    val dao: GarageAndHazardDao = db.garageAndHazardDao()

    val defaultVehicle: Flow<VehicleEntity?> = dao.getDefaultVehicle()
    val allVehicles: Flow<List<VehicleEntity>> = dao.getAllVehicles()
    val allHazards: Flow<List<RoadHazardEntity>> = dao.getAllHazards()

    fun getRefills(vehicleId: Long): Flow<List<FuelRefillEntity>> = dao.getRefillsForVehicle(vehicleId)
    fun getServiceEntries(vehicleId: Long): Flow<List<ServiceEntryEntity>> = dao.getServiceEntriesForVehicle(vehicleId)

    /**
     * Inicjalizuje przykładowy pojazd oraz fotoradary, jeśli baza jest pusta.
     */
    suspend fun initializeDefaultsIfNeeded() = withContext(Dispatchers.IO) {
        val existingVehicle = dao.getDefaultVehicleSync()
        if (existingVehicle == null) {
            val now = System.currentTimeMillis()
            val dayMillis = 24 * 60 * 60 * 1000L
            val defaultCar = VehicleEntity(
                name = "Škoda Octavia Combi",
                licensePlate = "WI 24890",
                odometerKm = 145280.0,
                fuelType = "DIESEL",
                inspectionExpiryMillis = now + (45 * dayMillis), // Badanie za 45 dni
                insuranceExpiryMillis = now + (110 * dayMillis), // OC/AC za 110 dni
                nextOilChangeKm = 150000.0, // Wymiana oleju za ~4720 km
                isDefault = true
            )
            val vId = dao.insertVehicle(defaultCar)

            // Dwa przykładowe tankowania do obliczenia spalania
            val r1 = FuelRefillEntity(
                vehicleId = vId,
                dateMillis = now - (14 * dayMillis),
                liters = 50.0,
                pricePerLiter = 6.45,
                totalCost = 322.50,
                odometerKm = 144450.0,
                isFullTank = true
            )
            val r2 = FuelRefillEntity(
                vehicleId = vId,
                dateMillis = now - (2 * dayMillis),
                liters = 48.5,
                pricePerLiter = 6.49,
                totalCost = 314.76,
                odometerKm = 145280.0,
                isFullTank = true
            )
            dao.insertRefill(r1)
            dao.insertRefill(r2)

            // Przykładowe wpisy serwisowe
            val s1 = ServiceEntryEntity(
                vehicleId = vId,
                dateMillis = now - (120 * dayMillis),
                title = "Wymiana oleju Castrol Edge 5W30 + filtry",
                cost = 450.0,
                odometerKm = 135000.0,
                category = "OIL_FILTERS",
                notes = "Olej silnikowy, filtr oleju, powietrza i kabinowy"
            )
            val s2 = ServiceEntryEntity(
                vehicleId = vId,
                dateMillis = now - (60 * dayMillis),
                title = "Wymiana klocków hamulcowych przód (ATE)",
                cost = 380.0,
                odometerKm = 140000.0,
                category = "BRAKES",
                notes = "Grubość tarcz w normie"
            )
            dao.insertServiceEntry(s1)
            dao.insertServiceEntry(s2)
        }

        // Inicjalizacja bazy fotoradarów CANARD
        val existingHazards = dao.getAllHazardsSync()
        if (existingHazards.isEmpty()) {
            dao.insertHazards(SpeedCameraDatabase.BUILT_IN_CAMERAS)
        }
    }

    suspend fun addVehicle(
        name: String,
        licensePlate: String,
        odometerKm: Double,
        fuelType: String,
        inspectionExpiryMillis: Long?,
        insuranceExpiryMillis: Long?,
        nextOilChangeKm: Double?,
        isDefault: Boolean = false
    ): Long = withContext(Dispatchers.IO) {
        val vehicle = VehicleEntity(
            name = name,
            licensePlate = licensePlate,
            odometerKm = odometerKm,
            fuelType = fuelType,
            inspectionExpiryMillis = inspectionExpiryMillis,
            insuranceExpiryMillis = insuranceExpiryMillis,
            nextOilChangeKm = nextOilChangeKm,
            isDefault = isDefault
        )
        val id = dao.insertVehicle(vehicle)
        if (isDefault) {
            dao.clearOtherDefaults(id)
        }
        id
    }

    suspend fun updateVehicle(vehicle: VehicleEntity) = withContext(Dispatchers.IO) {
        dao.updateVehicle(vehicle)
        if (vehicle.isDefault) {
            dao.clearOtherDefaults(vehicle.id)
        }
    }

    suspend fun setDefaultVehicle(vehicleId: Long) = withContext(Dispatchers.IO) {
        val v = dao.getVehicleById(vehicleId) ?: return@withContext
        dao.updateVehicle(v.copy(isDefault = true))
        dao.clearOtherDefaults(vehicleId)
    }

    suspend fun updateOdometer(vehicleId: Long, newOdometerKm: Double) = withContext(Dispatchers.IO) {
        dao.updateVehicleOdometer(vehicleId, newOdometerKm)
    }

    suspend fun addRefill(
        vehicleId: Long,
        dateMillis: Long,
        liters: Double,
        pricePerLiter: Double,
        totalCost: Double,
        odometerKm: Double,
        isFullTank: Boolean = true
    ): Long = withContext(Dispatchers.IO) {
        val id = dao.insertRefill(
            FuelRefillEntity(
                vehicleId = vehicleId,
                dateMillis = dateMillis,
                liters = liters,
                pricePerLiter = pricePerLiter,
                totalCost = totalCost,
                odometerKm = odometerKm,
                isFullTank = isFullTank
            )
        )
        // Aktualizacja licznika w pojeździe, jeśli stan jest większy
        val v = dao.getVehicleById(vehicleId)
        if (v != null && odometerKm > v.odometerKm) {
            dao.updateVehicleOdometer(vehicleId, odometerKm)
        }
        id
    }

    suspend fun deleteRefill(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteRefill(id)
    }

    suspend fun addServiceEntry(
        vehicleId: Long,
        dateMillis: Long,
        title: String,
        cost: Double,
        odometerKm: Double?,
        category: String,
        notes: String?
    ): Long = withContext(Dispatchers.IO) {
        dao.insertServiceEntry(
            ServiceEntryEntity(
                vehicleId = vehicleId,
                dateMillis = dateMillis,
                title = title,
                cost = cost,
                odometerKm = odometerKm,
                category = category,
                notes = notes
            )
        )
    }

    suspend fun deleteServiceEntry(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteServiceEntry(id)
    }

    /**
     * Zgłasza nowe zdarzenie drogowe (fotoradar, kontrola policji, wypadek, korek).
     */
    suspend fun reportHazard(
        type: String,
        latitude: Double,
        longitude: Double,
        speedLimit: Int?,
        description: String
    ): Long = withContext(Dispatchers.IO) {
        dao.insertHazard(
            RoadHazardEntity(
                type = type,
                latitude = latitude,
                longitude = longitude,
                speedLimit = speedLimit,
                description = description,
                timestampMillis = System.currentTimeMillis(),
                isUserReported = true
            )
        )
    }

    suspend fun deleteHazard(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteHazard(id)
    }

    /**
     * Wylicza statystyki zużycia paliwa (l/100km, koszt za 1 km).
     */
    suspend fun calculateFuelStats(vehicleId: Long): FuelConsumptionStats = withContext(Dispatchers.IO) {
        val refills = dao.getRefillsForVehicleOrderedByKm(vehicleId)
        if (refills.size < 2) {
            val totalL = refills.sumOf { it.liters }
            val totalC = refills.sumOf { it.totalCost }
            return@withContext FuelConsumptionStats(null, null, totalL, totalC, 0.0)
        }

        var totalCalculatedLiters = 0.0
        var totalDistanceKm = 0.0
        var totalCost = 0.0

        for (i in 1 until refills.size) {
            val prev = refills[i - 1]
            val curr = refills[i]
            val dist = curr.odometerKm - prev.odometerKm
            if (dist > 0 && curr.isFullTank) {
                totalDistanceKm += dist
                totalCalculatedLiters += curr.liters
            }
            totalCost += curr.totalCost
        }
        totalCost += refills.first().totalCost

        val avgConsumption = if (totalDistanceKm > 0) {
            (totalCalculatedLiters / totalDistanceKm) * 100.0
        } else null

        val costPerKm = if (totalDistanceKm > 0) {
            totalCost / totalDistanceKm
        } else null

        FuelConsumptionStats(
            averageLitersPer100Km = avgConsumption,
            costPerKm = costPerKm,
            totalLiters = refills.sumOf { it.liters },
            totalSpentPln = totalCost,
            totalLoggedKm = totalDistanceKm
        )
    }
}
