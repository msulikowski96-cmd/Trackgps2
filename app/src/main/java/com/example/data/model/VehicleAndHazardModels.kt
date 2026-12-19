package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "vehicles"
)
data class VehicleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val licensePlate: String,
    val odometerKm: Double,
    val fuelType: String = "PETROL", // PETROL, DIESEL, LPG, HYBRID, ELECTRIC
    val inspectionExpiryMillis: Long? = null,
    val insuranceExpiryMillis: Long? = null,
    val nextOilChangeKm: Double? = null,
    val isDefault: Boolean = true
) {
    fun daysUntilInspection(now: Long = System.currentTimeMillis()): Int? {
        val expiry = inspectionExpiryMillis ?: return null
        return ((expiry - now) / (1000 * 60 * 60 * 24)).toInt()
    }

    fun daysUntilInsurance(now: Long = System.currentTimeMillis()): Int? {
        val expiry = insuranceExpiryMillis ?: return null
        return ((expiry - now) / (1000 * 60 * 60 * 24)).toInt()
    }

    fun kmUntilOilChange(): Double? {
        val target = nextOilChangeKm ?: return null
        return target - odometerKm
    }
}

@Entity(
    tableName = "fuel_refills",
    indices = [Index(value = ["vehicleId"])]
)
data class FuelRefillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val dateMillis: Long,
    val liters: Double,
    val pricePerLiter: Double,
    val totalCost: Double,
    val odometerKm: Double,
    val isFullTank: Boolean = true
)

@Entity(
    tableName = "service_entries",
    indices = [Index(value = ["vehicleId"])]
)
data class ServiceEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val dateMillis: Long,
    val title: String,
    val cost: Double,
    val odometerKm: Double? = null,
    val category: String = "SERVICE", // OIL_FILTERS, BRAKES, TIRES, INSPECTION, INSURANCE, WASH, OTHER
    val notes: String? = null
)

@Entity(
    tableName = "road_hazards"
)
data class RoadHazardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // SPEED_CAMERA, AVERAGE_SPEED_ZONE, RED_LIGHT_CAMERA, POLICE_CHECK, ACCIDENT, TRAFFIC_JAM, ROAD_DANGER
    val latitude: Double,
    val longitude: Double,
    val speedLimit: Int? = null,
    val description: String,
    val timestampMillis: Long,
    val isUserReported: Boolean = false
) {
    val isSpeedCamera: Boolean
        get() = type == "SPEED_CAMERA" || type == "AVERAGE_SPEED_ZONE" || type == "RED_LIGHT_CAMERA"

    /** Krótki napis na pasku ostrzeżenia (np. na mapie w aucie). */
    val shortLabel: String
        get() = when (type) {
            "SPEED_CAMERA", "AVERAGE_SPEED_ZONE", "RED_LIGHT_CAMERA" -> "RADAR"
            "POLICE_CHECK", "POLICE" -> "KONTROLA"
            "ACCIDENT" -> "WYPADEK"
            "TRAFFIC_JAM" -> "KOREK"
            else -> "UWAGA"
        }

    /** Pojedynczy znak w kółku na mapie dla zdarzeń innych niż fotoradar. */
    val mapGlyph: String
        get() = when (type) {
            "POLICE_CHECK", "POLICE" -> "K"
            "ACCIDENT" -> "W"
            "TRAFFIC_JAM" -> "Z"
            else -> "!"
        }

    val displayLabel: String
        get() = when (type) {
            "SPEED_CAMERA" -> "Fotoradar stacjonarny"
            "AVERAGE_SPEED_ZONE" -> "Odcinkowy pomiar prędkości"
            "RED_LIGHT_CAMERA" -> "Przejazd na czerwonym świetle"
            "POLICE_CHECK", "POLICE" -> "Kontrola drogowa"
            "ACCIDENT" -> "Wypadek / Kolizja"
            "TRAFFIC_JAM" -> "Zator / Korek"
            "ROAD_DANGER" -> "Niebezpieczeństwo na drodze"
            else -> "Zdarzenie na drodze"
        }
}
