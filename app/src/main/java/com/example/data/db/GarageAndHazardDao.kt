package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.FuelRefillEntity
import com.example.data.model.RoadHazardEntity
import com.example.data.model.ServiceEntryEntity
import com.example.data.model.VehicleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GarageAndHazardDao {

    // --- Vehicles ---
    @Query("SELECT * FROM vehicles ORDER BY isDefault DESC, id ASC")
    fun getAllVehicles(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicles WHERE isDefault = 1 LIMIT 1")
    fun getDefaultVehicle(): Flow<VehicleEntity?>

    @Query("SELECT * FROM vehicles WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultVehicleSync(): VehicleEntity?

    @Query("SELECT * FROM vehicles WHERE id = :id")
    suspend fun getVehicleById(id: Long): VehicleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVehicle(vehicle: VehicleEntity): Long

    @Update
    suspend fun updateVehicle(vehicle: VehicleEntity)

    @Query("UPDATE vehicles SET isDefault = 0 WHERE id != :defaultId")
    suspend fun clearOtherDefaults(defaultId: Long)

    @Query("UPDATE vehicles SET odometerKm = :odometerKm WHERE id = :vehicleId")
    suspend fun updateVehicleOdometer(vehicleId: Long, odometerKm: Double)

    @Query("DELETE FROM vehicles WHERE id = :id")
    suspend fun deleteVehicle(id: Long)

    // --- Fuel Refills ---
    @Query("SELECT * FROM fuel_refills WHERE vehicleId = :vehicleId ORDER BY dateMillis DESC")
    fun getRefillsForVehicle(vehicleId: Long): Flow<List<FuelRefillEntity>>

    @Query("SELECT * FROM fuel_refills WHERE vehicleId = :vehicleId ORDER BY odometerKm ASC")
    suspend fun getRefillsForVehicleOrderedByKm(vehicleId: Long): List<FuelRefillEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRefill(refill: FuelRefillEntity): Long

    @Query("DELETE FROM fuel_refills WHERE id = :id")
    suspend fun deleteRefill(id: Long)

    // --- Service Entries ---
    @Query("SELECT * FROM service_entries WHERE vehicleId = :vehicleId ORDER BY dateMillis DESC")
    fun getServiceEntriesForVehicle(vehicleId: Long): Flow<List<ServiceEntryEntity>>

    @Query("SELECT * FROM service_entries WHERE vehicleId = :vehicleId ORDER BY dateMillis DESC")
    suspend fun getServiceEntriesForVehicleSync(vehicleId: Long): List<ServiceEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertServiceEntry(entry: ServiceEntryEntity): Long

    @Query("DELETE FROM service_entries WHERE id = :id")
    suspend fun deleteServiceEntry(id: Long)

    // --- Road Hazards & Speed Cameras ---
    @Query("SELECT * FROM road_hazards ORDER BY id ASC")
    fun getAllHazards(): Flow<List<RoadHazardEntity>>

    @Query("SELECT * FROM road_hazards ORDER BY id ASC")
    suspend fun getAllHazardsSync(): List<RoadHazardEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHazard(hazard: RoadHazardEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHazards(hazards: List<RoadHazardEntity>)

    @Query("DELETE FROM road_hazards WHERE id = :id")
    suspend fun deleteHazard(id: Long)

    @Query("DELETE FROM road_hazards WHERE isUserReported = 1 AND timestampMillis < :beforeMillis")
    suspend fun deleteOldUserHazards(beforeMillis: Long)
}
