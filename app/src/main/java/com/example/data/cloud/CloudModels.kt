package com.example.data.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String? = null,
    val email: String? = null,
    val routeCount: Long = 0L,
    val dayCount: Long = 0L,
    val vehicleCount: Long = 0L,
    val lastSyncAtMillis: Long = 0L,
    val appVersion: String = "1.00",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudRouteGroup(
    @DocumentId val id: String = "",
    val userId: String = "",
    val localId: Long = 0L,
    val name: String = "",
    val groupCreatedAt: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudRouteStop(
    @DocumentId val id: String = "",
    val userId: String = "",
    val localId: Long = 0L,
    val groupKey: String = "",
    val groupLocalId: Long = 0L,
    val name: String = "",
    val address: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val orderIndex: Long = 0L,
    val note: String? = null,
    val geocodeFailedFlag: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudDaySession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val localId: Long = 0L,
    val dateString: String = "",
    val formattedDate: String = "",
    val startTime: Long = 0L,
    val endTime: Long? = null,
    val totalDistanceMeters: Double = 0.0,
    val activeFlag: Boolean = false,
    val tripCount: Long = 0L,
    val placeCount: Long = 0L,
    val startOdometerKm: Double? = null,
    val endOdometerKm: Double? = null,
    val trips: List<Map<String, Any?>> = emptyList(),
    val places: List<Map<String, Any?>> = emptyList(),
    val stopVisits: List<Map<String, Any?>> = emptyList(),
    val points: List<Map<String, Any?>> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudVehicle(
    @DocumentId val id: String = "",
    val userId: String = "",
    val localId: Long = 0L,
    val name: String = "",
    val licensePlate: String = "",
    val odometerKm: Double = 0.0,
    val fuelType: String = "PETROL",
    val inspectionExpiryMillis: Long? = null,
    val insuranceExpiryMillis: Long? = null,
    val nextOilChangeKm: Double? = null,
    val defaultFlag: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudFuelRefill(
    @DocumentId val id: String = "",
    val userId: String = "",
    val vehicleKey: String = "",
    val dateMillis: Long = 0L,
    val liters: Double = 0.0,
    val pricePerLiter: Double = 0.0,
    val totalCost: Double = 0.0,
    val odometerKm: Double = 0.0,
    val fullTankFlag: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudServiceEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val vehicleKey: String = "",
    val dateMillis: Long = 0L,
    val title: String = "",
    val cost: Double = 0.0,
    val odometerKm: Double? = null,
    val category: String = "SERVICE",
    val notes: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudUserPreference(
    @DocumentId val id: String = "",
    val userId: String = "",
    val prefType: String = "",
    val data: Map<String, Any?> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class LocalDataSummary(
    val routeGroups: Int = 0,
    val routeStops: Int = 0,
    val daySessions: Int = 0,
    val vehicles: Int = 0
) {
    val hasAnyData: Boolean
        get() = routeGroups > 0 || routeStops > 0 || daySessions > 0 || vehicles > 0
}

data class CloudSyncStats(
    val routeGroups: Int = 0,
    val routeStops: Int = 0,
    val daySessions: Int = 0,
    val vehicles: Int = 0,
    val fuelRefills: Int = 0,
    val serviceEntries: Int = 0
)
