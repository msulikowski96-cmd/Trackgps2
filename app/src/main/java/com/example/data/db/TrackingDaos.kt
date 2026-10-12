package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.DaySessionEntity
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DaySessionDao {
    @Query("SELECT * FROM day_sessions ORDER BY id DESC")
    fun getAllSessionsFlow(): Flow<List<DaySessionEntity>>

    @Query("SELECT * FROM day_sessions WHERE dateString = :dateString LIMIT 1")
    suspend fun getSessionByDate(dateString: String): DaySessionEntity?

    @Query("SELECT * FROM day_sessions WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveSession(): DaySessionEntity?

    @Query("SELECT * FROM day_sessions WHERE id = :id")
    suspend fun getSessionById(id: Long): DaySessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: DaySessionEntity): Long

    @Update
    suspend fun updateSession(session: DaySessionEntity)

    @Query("DELETE FROM day_sessions WHERE id = :id")
    suspend fun deleteSessionById(id: Long)
}

@Dao
interface LocationPointDao {
    @Query("SELECT * FROM location_points WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun getPointsForSessionFlow(sessionId: Long): Flow<List<LocationPointEntity>>

    @Query("SELECT * FROM location_points WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getPointsForSession(sessionId: Long): List<LocationPointEntity>

    @Query("SELECT * FROM location_points WHERE sessionId = :sessionId ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentPointsForSessionFlow(sessionId: Long, limit: Int = 100): Flow<List<LocationPointEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoint(point: LocationPointEntity): Long

    @Query("DELETE FROM location_points WHERE sessionId = :sessionId")
    suspend fun deletePointsForSession(sessionId: Long)
}

@Dao
interface PlaceDao {
    @Query("SELECT * FROM places WHERE sessionId = :sessionId ORDER BY sequenceOrder ASC, arrivalTime ASC")
    fun getPlacesForSessionFlow(sessionId: Long): Flow<List<PlaceEntity>>

    @Query("SELECT * FROM places WHERE sessionId = :sessionId ORDER BY sequenceOrder ASC, arrivalTime ASC")
    suspend fun getPlacesForSession(sessionId: Long): List<PlaceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlace(place: PlaceEntity): Long

    @Update
    suspend fun updatePlace(place: PlaceEntity)

    @Query("UPDATE places SET sequenceOrder = :sequenceOrder WHERE id = :placeId")
    suspend fun updatePlaceSequence(placeId: Long, sequenceOrder: Int)

    @Query("UPDATE places SET name = :name WHERE id = :placeId")
    suspend fun updatePlaceName(placeId: Long, name: String)

    @Query("DELETE FROM places WHERE id = :placeId")
    suspend fun deletePlaceById(placeId: Long)
}

@Dao
interface TripDao {
    @Query("SELECT * FROM trips WHERE sessionId = :sessionId ORDER BY startTime ASC")
    fun getTripsForSessionFlow(sessionId: Long): Flow<List<TripEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrip(trip: TripEntity): Long

    @Query("DELETE FROM trips WHERE sessionId = :sessionId")
    suspend fun deleteTripsForSession(sessionId: Long)
}
