package lu.fisch.canze.telemetry

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "telemetry_samples")
data class TelemetrySampleEntity(
    @PrimaryKey val id: String,
    val timestampMs: Long,
    val soc: Double?,
    val realSoc: Double?,
    val soh: Double?,
    val odometerKm: Double?,
    val rangeKm: Double?,
    val speedKmh: Double?,
    val powerKw: Double?,
    val availEnergyKwh: Double?,
    val batteryTempAvg: Double?,
    val outsideTemp: Double? = null,
    val hvVoltage: Double?,
    val hvCurrent: Double?,
    val aux12V: Double?,
    val avgConsumptionKwh100: Double?,
    val chargingStatus: Int?,
    val plugConnected: Int?,
    val chargingPowerKw: Double?,
    val synced: Boolean = false
)

@Entity(tableName = "trip_sessions")
data class TripSessionEntity(
    @PrimaryKey val id: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val startOdometerKm: Double,
    val endOdometerKm: Double,
    val distanceKm: Double,
    val startSoc: Double,
    val endSoc: Double,
    val energyUsedKwh: Double,
    val avgConsumptionKwh100: Double,
    val avgSpeedKmh: Double,
    val avgBatteryTemp: Double,
    val avgOutsideTemp: Double? = null,
    val startLat: Double? = null,
    val startLon: Double? = null,
    val endLat: Double? = null,
    val endLon: Double? = null,
    val synced: Boolean = false
)

@Entity(tableName = "charge_sessions")
data class ChargeSessionEntity(
    @PrimaryKey val id: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val startSoc: Double,
    val endSoc: Double,
    val chargedKwh: Double,
    val maxPowerKw: Double,
    val avgPowerKw: Double,
    val maxBatteryTemp: Double,
    val odometerKm: Double?,
    val lat: Double? = null,
    val lon: Double? = null,
    val synced: Boolean = false
)

@Entity(tableName = "health_snapshots")
data class BatteryHealthSnapshotEntity(
    @PrimaryKey val id: String,
    val timestampMs: Long,
    val odometerKm: Double?,
    val soh: Double?,
    val availEnergyKwh: Double?,
    val cellVoltageMin: Double?,
    val cellVoltageMax: Double?,
    val cellImbalanceMv: Double?,
    val aux12V: Double?,
    val cellVoltagesJson: String,
    val moduleTempsJson: String,
    val activeDtcsJson: String,
    val synced: Boolean = false
)

@Entity(tableName = "dtc_events")
data class DtcEventEntity(
    @PrimaryKey val id: String,
    val timestampMs: Long,
    val ecu: String,
    val code: String,
    val rawId: String,
    val eventType: String,
    val severity: String,
    val titleCs: String,
    val flags: String = "",
    val odometerKm: Double? = null,
    val carMileageKm: Int? = null,
    val carOccurrenceCount: Int? = null,
    val timesDetected: Int = 1,
    val timesCleared: Int = 0,
    val isRecurring: Boolean = false,
    val note: String? = null,
    val synced: Boolean = false
)

@Dao
interface TelemetryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSample(sample: TelemetrySampleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrip(trip: TripSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCharge(charge: ChargeSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSnapshot(snapshot: BatteryHealthSnapshotEntity)

    @Query("SELECT * FROM telemetry_samples WHERE synced = 0 ORDER BY timestampMs ASC LIMIT :limit")
    suspend fun getUnsyncedSamples(limit: Int = 200): List<TelemetrySampleEntity>

    @Query("SELECT * FROM trip_sessions WHERE synced = 0 ORDER BY startTimeMs ASC LIMIT :limit")
    suspend fun getUnsyncedTrips(limit: Int = 100): List<TripSessionEntity>

    @Query("SELECT * FROM charge_sessions WHERE synced = 0 ORDER BY startTimeMs ASC LIMIT :limit")
    suspend fun getUnsyncedCharges(limit: Int = 100): List<ChargeSessionEntity>

    @Query("SELECT * FROM health_snapshots WHERE synced = 0 ORDER BY timestampMs ASC LIMIT :limit")
    suspend fun getUnsyncedSnapshots(limit: Int = 50): List<BatteryHealthSnapshotEntity>

    @Query("UPDATE telemetry_samples SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSamplesSynced(ids: List<String>)

    @Query("UPDATE trip_sessions SET synced = 1 WHERE id IN (:ids)")
    suspend fun markTripsSynced(ids: List<String>)

    @Query("UPDATE charge_sessions SET synced = 1 WHERE id IN (:ids)")
    suspend fun markChargesSynced(ids: List<String>)

    @Query("UPDATE health_snapshots SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSnapshotsSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM telemetry_samples WHERE synced = 0")
    suspend fun countUnsyncedSamples(): Int

    @Query("SELECT COUNT(*) FROM trip_sessions WHERE synced = 0")
    suspend fun countUnsyncedTrips(): Int

    @Query("SELECT COUNT(*) FROM charge_sessions WHERE synced = 0")
    suspend fun countUnsyncedCharges(): Int

    @Query("SELECT COUNT(*) FROM health_snapshots WHERE synced = 0")
    suspend fun countUnsyncedSnapshots(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDtcEvents(events: List<DtcEventEntity>)

    @Query("SELECT * FROM dtc_events WHERE synced = 0 ORDER BY timestampMs ASC LIMIT :limit")
    suspend fun getUnsyncedDtcEvents(limit: Int = 100): List<DtcEventEntity>

    @Query("UPDATE dtc_events SET synced = 1 WHERE id IN (:ids)")
    suspend fun markDtcEventsSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM dtc_events WHERE synced = 0")
    suspend fun countUnsyncedDtcEvents(): Int

    @Query("UPDATE dtc_events SET note = :note, synced = 0 WHERE id = :id")
    suspend fun updateDtcEventNote(id: String, note: String?)

    @Query("DELETE FROM telemetry_samples WHERE synced = 1 AND timestampMs < :olderThanMs")
    suspend fun pruneSyncedSamples(olderThanMs: Long)
}

@Database(
    entities = [
        TelemetrySampleEntity::class,
        TripSessionEntity::class,
        ChargeSessionEntity::class,
        BatteryHealthSnapshotEntity::class,
        DtcEventEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class TelemetryDatabase : RoomDatabase() {
    abstract fun telemetryDao(): TelemetryDao

    companion object {
        @Volatile
        private var instance: TelemetryDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trip_sessions ADD COLUMN startLat REAL")
                db.execSQL("ALTER TABLE trip_sessions ADD COLUMN startLon REAL")
                db.execSQL("ALTER TABLE trip_sessions ADD COLUMN endLat REAL")
                db.execSQL("ALTER TABLE trip_sessions ADD COLUMN endLon REAL")
                db.execSQL("ALTER TABLE charge_sessions ADD COLUMN lat REAL")
                db.execSQL("ALTER TABLE charge_sessions ADD COLUMN lon REAL")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE telemetry_samples ADD COLUMN outsideTemp REAL")
                db.execSQL("ALTER TABLE trip_sessions ADD COLUMN avgOutsideTemp REAL")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `dtc_events` (
                        `id` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        `ecu` TEXT NOT NULL,
                        `code` TEXT NOT NULL,
                        `rawId` TEXT NOT NULL,
                        `eventType` TEXT NOT NULL,
                        `severity` TEXT NOT NULL,
                        `titleCs` TEXT NOT NULL,
                        `flags` TEXT NOT NULL,
                        `odometerKm` REAL,
                        `carMileageKm` INTEGER,
                        `carOccurrenceCount` INTEGER,
                        `timesDetected` INTEGER NOT NULL,
                        `timesCleared` INTEGER NOT NULL,
                        `isRecurring` INTEGER NOT NULL,
                        `note` TEXT,
                        `synced` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): TelemetryDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TelemetryDatabase::class.java,
                    "canze_zoe_telemetry.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
            }
        }
    }
}
