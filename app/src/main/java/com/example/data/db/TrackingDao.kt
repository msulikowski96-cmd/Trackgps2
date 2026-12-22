package com.example.data.db

import androidx.room.Dao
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
interface TrackingDao {

    // Day Sessions
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: DaySessionEntity): Long

    @Update
    suspend fun updateSession(session: DaySessionEntity)

    @Query("SELECT * FROM day_sessions WHERE isActive = 1 ORDER BY id DESC LIMIT 1")
    suspend fun getActiveSession(): DaySessionEntity?

    @Query("SELECT * FROM day_sessions WHERE isActive = 1 ORDER BY id DESC LIMIT 1")
    fun getActiveSessionFlow(): Flow<DaySessionEntity?>

    // Bez tras ułożonych z adresów lub zdjęć (data z dopiskiem po „_”)
    @Query("SELECT * FROM day_sessions WHERE instr(dateString, '_') = 0 ORDER BY startTime DESC LIMIT 1")
    fun getLatestSessionFlow(): Flow<DaySessionEntity?>

    // Bez tras ułożonych z adresów lub zdjęć (data z dopiskiem po „_”)
    @Query("SELECT * FROM day_sessions WHERE instr(dateString, '_') = 0 ORDER BY startTime DESC LIMIT 1")
    suspend fun getLatestSessionSync(): DaySessionEntity?

    @Query("SELECT * FROM day_sessions WHERE dateString = :dateString ORDER BY id DESC LIMIT 1")
    suspend fun getSessionByDate(dateString: String): DaySessionEntity?

    @Query("UPDATE day_sessions SET startOdometerKm = :startKm, endOdometerKm = :endKm WHERE id = :sessionId")
    suspend fun updateSessionOdometers(sessionId: Long, startKm: Double?, endKm: Double?)

    @Query("UPDATE day_sessions SET startOdometerKm = :startKm WHERE id = :sessionId")
    suspend fun updateStartOdometer(sessionId: Long, startKm: Double?)

    @Query("UPDATE day_sessions SET endOdometerKm = :endKm WHERE id = :sessionId")
    suspend fun updateEndOdometer(sessionId: Long, endKm: Double?)

    @Query("SELECT * FROM day_sessions ORDER BY startTime DESC")
    fun getAllSessions(): Flow<List<DaySessionEntity>>

    @Query("SELECT * FROM day_sessions")
    suspend fun getAllSessionsSync(): List<DaySessionEntity>

    @Query("SELECT * FROM day_sessions WHERE id = :id")
    suspend fun getSessionById(id: Long): DaySessionEntity?

    @Query("UPDATE location_points SET sessionId = :to WHERE sessionId = :from")
    suspend fun movePoints(from: Long, to: Long)

    @Query("UPDATE trips SET sessionId = :to WHERE sessionId = :from")
    suspend fun moveTrips(from: Long, to: Long)

    @Query("UPDATE places SET sessionId = :to WHERE sessionId = :from")
    suspend fun movePlaces(from: Long, to: Long)

    @Query("DELETE FROM day_sessions WHERE id = :id")
    suspend fun deleteSessionById(id: Long)

    // Location Points
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoint(point: LocationPointEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoints(points: List<LocationPointEntity>)

    @Query("SELECT * FROM location_points WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun getPointsForSession(sessionId: Long): Flow<List<LocationPointEntity>>

    @Query("SELECT * FROM location_points WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getPointsForSessionSync(sessionId: Long): List<LocationPointEntity>

    @Query("SELECT * FROM location_points WHERE sessionId = :sessionId ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatestPointForSession(sessionId: Long): LocationPointEntity?

    @Query("SELECT COUNT(*) FROM location_points WHERE sessionId = :sessionId")
    suspend fun getPointCountForSession(sessionId: Long): Int

    @Query("DELETE FROM location_points WHERE sessionId = :sessionId")
    suspend fun deletePointsForSession(sessionId: Long)

    // Trips
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrip(trip: TripEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrips(trips: List<TripEntity>)

    @Query("SELECT * FROM trips WHERE sessionId = :sessionId ORDER BY startTime ASC")
    fun getTripsForSession(sessionId: Long): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE sessionId = :sessionId ORDER BY startTime ASC")
    suspend fun getTripsForSessionSync(sessionId: Long): List<TripEntity>

    @Query("SELECT * FROM trips WHERE sessionId IN (:sessionIds)")
    suspend fun getTripsForSessions(sessionIds: List<Long>): List<TripEntity>

    @Query("SELECT * FROM places WHERE sessionId IN (:sessionIds)")
    suspend fun getPlacesForSessions(sessionIds: List<Long>): List<PlaceEntity>

    @Query("DELETE FROM trips WHERE sessionId = :sessionId")
    suspend fun deleteTripsForSession(sessionId: Long)

    // Places
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlace(place: PlaceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaces(places: List<PlaceEntity>)

    @Query("SELECT * FROM places WHERE sessionId = :sessionId ORDER BY arrivalTimestamp ASC")
    fun getPlacesForSession(sessionId: Long): Flow<List<PlaceEntity>>

    @Query("SELECT * FROM places WHERE sessionId = :sessionId ORDER BY arrivalTimestamp ASC")
    suspend fun getPlacesForSessionSync(sessionId: Long): List<PlaceEntity>

    @Query("SELECT * FROM places WHERE id = :id")
    suspend fun getPlaceById(id: Long): PlaceEntity?

    @Update
    suspend fun updatePlace(place: PlaceEntity)

    @Query("DELETE FROM places WHERE id = :id")
    suspend fun deletePlaceById(id: Long)

    @Query(
        """
        UPDATE places
        SET arrivalTimestamp = :newTimestamp,
            departureTimestamp = CASE WHEN durationMinutes = 0 THEN :newTimestamp ELSE departureTimestamp END
        WHERE sessionId = :sessionId AND arrivalTimestamp = :oldTimestamp
        """
    )
    suspend fun updatePlaceArrivalTimestamp(
        sessionId: Long,
        oldTimestamp: Long,
        newTimestamp: Long
    )

    @Query("DELETE FROM places WHERE sessionId = :sessionId")
    suspend fun deletePlacesForSession(sessionId: Long)
}
