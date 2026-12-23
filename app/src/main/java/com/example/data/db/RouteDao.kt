package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.RouteGroupEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.StopVisitEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RouteDao {

    // Trasy
    @Insert
    suspend fun insertGroup(group: RouteGroupEntity): Long

    @Update
    suspend fun updateGroup(group: RouteGroupEntity)

    @Query("SELECT * FROM route_groups ORDER BY name COLLATE NOCASE ASC, id ASC")
    fun observeGroups(): Flow<List<RouteGroupEntity>>

    @Query("SELECT * FROM route_groups ORDER BY id ASC")
    suspend fun getGroups(): List<RouteGroupEntity>

    @Query("SELECT * FROM route_groups WHERE id = :id")
    suspend fun getGroup(id: Long): RouteGroupEntity?

    @Query("DELETE FROM route_groups WHERE id = :id")
    suspend fun deleteGroup(id: Long)

    // Punkty
    @Insert
    suspend fun insertStops(stops: List<RouteStopEntity>): List<Long>

    @Update
    suspend fun updateStop(stop: RouteStopEntity)

    @Query("SELECT * FROM route_stops ORDER BY groupId ASC, orderIndex ASC, id ASC")
    fun observeAllStops(): Flow<List<RouteStopEntity>>

    @Query("SELECT * FROM route_stops WHERE groupId = :groupId ORDER BY orderIndex ASC, id ASC")
    fun observeStops(groupId: Long): Flow<List<RouteStopEntity>>

    @Query("SELECT * FROM route_stops WHERE groupId = :groupId ORDER BY orderIndex ASC, id ASC")
    suspend fun getStops(groupId: Long): List<RouteStopEntity>

    @Query("SELECT * FROM route_stops WHERE id = :id")
    suspend fun getStop(id: Long): RouteStopEntity?

    @Query("SELECT * FROM route_stops WHERE latitude IS NULL AND geocodeFailed = 0 ORDER BY id ASC")
    suspend fun getStopsToGeocode(): List<RouteStopEntity>

    @Query("SELECT COALESCE(MAX(orderIndex), -1) FROM route_stops WHERE groupId = :groupId")
    suspend fun maxOrderIndex(groupId: Long): Int

    @Query("UPDATE route_stops SET groupId = :groupId, orderIndex = :orderIndex WHERE id = :stopId")
    suspend fun moveStop(stopId: Long, groupId: Long, orderIndex: Int)

    @Query("UPDATE route_stops SET geocodeFailed = 0 WHERE latitude IS NULL")
    suspend fun resetFailedGeocodes()

    @Query("DELETE FROM route_stops WHERE id = :id")
    suspend fun deleteStop(id: Long)

    @Query("DELETE FROM route_stops WHERE groupId = :groupId")
    suspend fun deleteStopsOfGroup(groupId: Long)

    // Odwiedziny
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVisit(visit: StopVisitEntity): Long

    @Query("SELECT * FROM stop_visits WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun observeVisitsForSession(sessionId: Long): Flow<List<StopVisitEntity>>

    @Query("SELECT stopId FROM stop_visits WHERE sessionId = :sessionId")
    suspend fun getVisitedStopIds(sessionId: Long): List<Long>

    @Query("SELECT * FROM stop_visits WHERE stopId = :stopId AND sessionId = :sessionId LIMIT 1")
    suspend fun getVisit(stopId: Long, sessionId: Long): StopVisitEntity?

    @Query("UPDATE stop_visits SET timestamp = :timestamp, automatic = 0 WHERE stopId = :stopId AND sessionId = :sessionId")
    suspend fun updateVisitTimestamp(stopId: Long, sessionId: Long, timestamp: Long)

    /** Zmiana godziny punktu w Historii: ta sama wizyta ma dokładnie ten sam czas zapisu. */
    @Query("UPDATE stop_visits SET timestamp = :newTimestamp, automatic = 0 WHERE sessionId = :sessionId AND timestamp = :oldTimestamp")
    suspend fun shiftVisit(sessionId: Long, oldTimestamp: Long, newTimestamp: Long)

    @Query("DELETE FROM stop_visits WHERE stopId = :stopId AND sessionId = :sessionId")
    suspend fun deleteVisit(stopId: Long, sessionId: Long)

    @Query("DELETE FROM stop_visits WHERE stopId = :stopId")
    suspend fun deleteVisitsOfStop(stopId: Long)

    @Query("DELETE FROM stop_visits WHERE groupId = :groupId")
    suspend fun deleteVisitsOfGroup(groupId: Long)

    /** Punkt zaliczony w obu wpisach zostaje raz (indeks stopId + sessionId). */
    @Query("UPDATE OR IGNORE stop_visits SET sessionId = :to WHERE sessionId = :from")
    suspend fun moveVisits(from: Long, to: Long)

    @Query("DELETE FROM stop_visits WHERE sessionId = :sessionId")
    suspend fun deleteVisitsOfSession(sessionId: Long)
}
