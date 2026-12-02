package com.rovyn.car.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.RoomDatabase.JournalMode

@Database(
    entities = [
        LocationPointEntity::class,
        TripEntity::class,
        TripPointEntity::class,
        TrustedOwnerEntity::class,
        GeofenceEntity::class,
        SecurityEventEntity::class,
        CommandResultEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class RovynDatabase : RoomDatabase() {
    abstract fun locationDao(): LocationDao
    abstract fun tripDao(): TripDao
    abstract fun trustedOwnerDao(): TrustedOwnerDao
    abstract fun securityDao(): SecurityDao
    abstract fun commandResultDao(): CommandResultDao

    companion object {
        const val NAME = "rovyn_car.db"

        /** No destructive fallback: a migration gap must fail loudly rather than wipe user data. */
        fun create(context: Context): RovynDatabase =
            Room.databaseBuilder(context.applicationContext, RovynDatabase::class.java, NAME)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2)
                .addMigrations(MIGRATION_2_3)
                .addMigrations(MIGRATION_3_4)
                .build()

        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS geofences (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, latitude REAL NOT NULL, longitude REAL NOT NULL, radiusMeters REAL NOT NULL, active INTEGER NOT NULL, inside INTEGER)")
                db.execSQL("CREATE TABLE IF NOT EXISTS security_events (id TEXT NOT NULL PRIMARY KEY, geofenceId TEXT NOT NULL, kind TEXT NOT NULL, timeMillis INTEGER NOT NULL, latitude REAL NOT NULL, longitude REAL NOT NULL, observed INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_security_events_timeMillis ON security_events(timeMillis)")
            }
        }
        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS command_results (commandId TEXT NOT NULL PRIMARY KEY, ownerId TEXT NOT NULL, resultJson TEXT NOT NULL, completedAtMillis INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_command_results_completedAtMillis ON command_results(completedAtMillis)")
            }
        }
        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE location_points ADD COLUMN altitudeMeters REAL")
                db.execSQL("ALTER TABLE trip_points ADD COLUMN speedMps REAL")
                db.execSQL("ALTER TABLE trip_points ADD COLUMN altitudeMeters REAL")
            }
        }
    }
}
