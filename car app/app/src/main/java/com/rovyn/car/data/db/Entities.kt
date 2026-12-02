package com.rovyn.car.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Raw GNSS observations. [id] is a stable key: the sample time, so retries never duplicate rows. */
@Entity(
    tableName = "location_points",
    indices = [Index(value = ["timeMillis"], unique = true)]
)
data class LocationPointEntity(
    @PrimaryKey val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val speedMps: Float?,
    val altitudeMeters: Double? = null
)

/** A detected trip. The id is derived from the start time, so re-detecting the same trip is idempotent. */
@Entity(
    tableName = "trips",
    indices = [Index(value = ["startTimeMillis"], unique = true)]
)
data class TripEntity(
    @PrimaryKey val startTimeMillis: Long,
    val endTimeMillis: Long,
    val distanceMeters: Double,
    val durationMillis: Long,
    val movingMillis: Long,
    val maxSpeedMps: Double,
    val pointCount: Int,
    val startUncertain: Boolean,
    val endUncertain: Boolean
)

@Entity(
    tableName = "trip_points",
    primaryKeys = ["tripStartMillis", "timeMillis"],
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["startTimeMillis"],
            childColumns = ["tripStartMillis"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("tripStartMillis")]
)
data class TripPointEntity(
    val tripStartMillis: Long,
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val speedMps: Float? = null,
    val altitudeMeters: Double? = null
)

/**
 * Trusted owner devices. [keyId] is a public identifier sent in request headers.
 * [hmacKeyB64] is an AES-GCM envelope encrypted by the non-exportable Android Keystore key in
 * [com.rovyn.car.api.AndroidSecretVault]; the database stores ciphertext rather than the HMAC secret.
 */
@Entity(tableName = "trusted_owners")
data class TrustedOwnerEntity(
    @PrimaryKey val ownerId: String,
    val displayName: String,
    val keyId: String,
    val hmacKeyB64: String,
    val pairedAtMillis: Long,
    val revoked: Boolean
)

@Entity(tableName = "geofences")
data class GeofenceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double,
    val active: Boolean,
    val inside: Boolean?
)

@Entity(tableName = "security_events", indices = [Index("timeMillis")])
data class SecurityEventEntity(
    @PrimaryKey val id: String,
    val geofenceId: String,
    val kind: String,
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val observed: Boolean
)

@Entity(tableName = "command_results", indices = [Index("completedAtMillis")])
data class CommandResultEntity(
    @PrimaryKey val commandId: String,
    val ownerId: String,
    val resultJson: String,
    val completedAtMillis: Long
)
