package com.rovyn.car.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.ColumnInfo
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(point: LocationPointEntity): Long

    @Query("SELECT * FROM location_points ORDER BY timeMillis DESC LIMIT 1")
    fun latest(): Flow<LocationPointEntity?>

    @Query("SELECT * FROM location_points ORDER BY timeMillis DESC LIMIT 1")
    suspend fun latestOnce(): LocationPointEntity?

    @Query("SELECT * FROM location_points WHERE timeMillis >= :sinceMillis ORDER BY timeMillis ASC")
    suspend fun since(sinceMillis: Long): List<LocationPointEntity>

    @Query("DELETE FROM location_points WHERE timeMillis < :beforeMillis")
    suspend fun deleteBefore(beforeMillis: Long): Int
}

@Dao
interface TripDao {
    @Query("SELECT * FROM trips ORDER BY startTimeMillis DESC")
    fun observeTrips(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips ORDER BY startTimeMillis DESC LIMIT 500")
    suspend fun latestTrips(): List<TripEntity>

    @Query("SELECT tripStartMillis, MIN(speedMps) AS minSpeedMps FROM trip_points WHERE tripStartMillis IN (:starts) AND speedMps IS NOT NULL GROUP BY tripStartMillis")
    suspend fun minimumSpeeds(starts: List<Long>): List<TripSpeedSummary>

    @Query("SELECT * FROM trips WHERE startTimeMillis = :start")
    suspend fun trip(start: Long): TripEntity?

    @Query("SELECT * FROM trip_points WHERE tripStartMillis = :start ORDER BY timeMillis ASC")
    suspend fun points(start: Long): List<TripPointEntity>

    @Query("SELECT * FROM trip_points WHERE tripStartMillis = :start ORDER BY timeMillis ASC")
    fun observePoints(start: Long): Flow<List<TripPointEntity>>

    /** Replaces a trip and its points atomically. Re-running detection yields the same rows. */
    @Transaction
    suspend fun upsertTrip(trip: TripEntity, points: List<TripPointEntity>) {
        insertTripRow(trip)
        deletePoints(trip.startTimeMillis)
        insertPoints(points)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTripRow(trip: TripEntity)

    @Query("DELETE FROM trip_points WHERE tripStartMillis = :start")
    suspend fun deletePoints(start: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoints(points: List<TripPointEntity>)

    @Query("DELETE FROM trips WHERE endTimeMillis < :beforeMillis")
    suspend fun deleteOlderThan(beforeMillis: Long): Int

    @Query("DELETE FROM trips WHERE endUncertain = 1")
    suspend fun deleteUncertainTrips()

    @Query("DELETE FROM trips")
    suspend fun deleteAll()
}

data class TripSpeedSummary(
    @ColumnInfo(name = "tripStartMillis") val tripStartMillis: Long,
    @ColumnInfo(name = "minSpeedMps") val minSpeedMps: Double?
)

@Dao
interface TrustedOwnerDao {
    @Query("SELECT * FROM trusted_owners WHERE revoked = 0")
    fun observeActive(): Flow<List<TrustedOwnerEntity>>

    @Query("SELECT * FROM trusted_owners WHERE keyId = :keyId AND revoked = 0 LIMIT 1")
    suspend fun byKeyId(keyId: String): TrustedOwnerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(owner: TrustedOwnerEntity)

    @Query("UPDATE trusted_owners SET revoked = 1 WHERE ownerId = :ownerId")
    suspend fun revoke(ownerId: String)
}

@Dao
interface SecurityDao {
    @Query("SELECT * FROM geofences ORDER BY name") suspend fun fences(): List<GeofenceEntity>
    @Query("SELECT * FROM geofences ORDER BY name") fun observeFences(): Flow<List<GeofenceEntity>>
    @Query("SELECT * FROM geofences WHERE active = 1") suspend fun activeFences(): List<GeofenceEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertFence(fence: GeofenceEntity)
    @Query("DELETE FROM geofences WHERE id = :id") suspend fun deleteFence(id: String): Int
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertEvent(event: SecurityEventEntity): Long
    @Query("SELECT * FROM security_events ORDER BY timeMillis DESC LIMIT 100") suspend fun recentEvents(): List<SecurityEventEntity>
    @Query("SELECT * FROM security_events ORDER BY timeMillis DESC LIMIT 100") fun observeEvents(): Flow<List<SecurityEventEntity>>
    @Query("DELETE FROM security_events WHERE timeMillis < :beforeMillis") suspend fun deleteOldEvents(beforeMillis: Long): Int
}

@Dao
interface CommandResultDao {
    @Query("SELECT * FROM command_results WHERE commandId = :commandId LIMIT 1") suspend fun byId(commandId: String): CommandResultEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(result: CommandResultEntity): Long
    @Query("DELETE FROM command_results WHERE completedAtMillis < :beforeMillis") suspend fun deleteBefore(beforeMillis: Long): Int
}
