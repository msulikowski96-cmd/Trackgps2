package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Nazwana trasa (np. „Trasa nr 1”) – grupa punktów z bazy adresów. */
@Entity(tableName = "route_groups")
data class RouteGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Punkt z bazy adresów przypisany do trasy. Współrzędne są puste, dopóki adresu nie uda się
 * zamienić na pozycję (geokodowanie) – takiego punktu nie da się odwiedzić automatycznie.
 */
@Entity(
    tableName = "route_stops",
    indices = [Index(value = ["groupId"])]
)
data class RouteStopEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val groupId: Long,
    val name: String,
    val address: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val orderIndex: Int = 0,
    val note: String? = null,
    /** Adres nie został znaleziony na mapie (żeby nie pytać o niego w kółko). */
    val geocodeFailed: Boolean = false
) {
    val hasPosition: Boolean get() = latitude != null && longitude != null
}

/** Automatyczne (lub ręczne) zaliczenie punktu trasy w danym dniu. */
@Entity(
    tableName = "stop_visits",
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["stopId", "sessionId"], unique = true)
    ]
)
data class StopVisitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val stopId: Long,
    val groupId: Long,
    val sessionId: Long,
    val timestamp: Long,
    val latitude: Double,
    val longitude: Double,
    /** Odległość od punktu w chwili zapisu (m). */
    val distanceMeters: Double,
    val automatic: Boolean = true,
    /** Punkt oznaczony ręcznie jako „dziś go nie było” – nie liczy się jako zaliczony i nie trafia do historii. */
    val missed: Boolean = false
)
