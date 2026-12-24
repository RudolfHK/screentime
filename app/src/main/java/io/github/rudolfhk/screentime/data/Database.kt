package io.github.rudolfhk.screentime.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

// ---------------------------------------------------------------------------------------------
// Entities. Natural keys (start timestamps) make re-syncs and imports idempotent.
// ---------------------------------------------------------------------------------------------

@Entity(tableName = "screen_sessions")
data class ScreenSessionEntity(
    @PrimaryKey @ColumnInfo(name = "start_ts") val start: Long,
    @ColumnInfo(name = "end_ts", index = true) val end: Long,
    @ColumnInfo(name = "unlock_ts") val unlockAt: Long?,
)

@Entity(tableName = "unlocks")
data class UnlockEntity(
    @PrimaryKey val ts: Long,
)

@Entity(
    tableName = "app_sessions",
    primaryKeys = ["pkg", "start_ts"],
    indices = [Index("start_ts"), Index("end_ts")],
)
data class AppSessionEntity(
    @ColumnInfo(name = "pkg") val packageName: String,
    @ColumnInfo(name = "start_ts") val start: Long,
    @ColumnInfo(name = "end_ts") val end: Long,
)

/** Foreground-service time (background activity: music, navigation, …). */
@Entity(
    tableName = "service_sessions",
    primaryKeys = ["pkg", "start_ts"],
    indices = [Index("start_ts"), Index("end_ts")],
)
data class ServiceSessionEntity(
    @ColumnInfo(name = "pkg") val packageName: String,
    @ColumnInfo(name = "start_ts") val start: Long,
    @ColumnInfo(name = "end_ts") val end: Long,
)

/** User-defined app group with an optional daily limit. */
@Entity(tableName = "app_groups")
data class AppGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Index into the UI's colour series. */
    val color: Int = 0,
    @ColumnInfo(name = "goal_minutes") val goalMinutes: Int = 0,
)

@Entity(tableName = "app_group_members", primaryKeys = ["group_id", "pkg"], indices = [Index("pkg")])
data class AppGroupMemberEntity(
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "pkg") val packageName: String,
)

/** The user's own category for an app, replacing Android's. */
@Entity(tableName = "category_overrides")
data class CategoryOverrideEntity(
    @PrimaryKey @ColumnInfo(name = "pkg") val packageName: String,
    val category: Int,
)

@Entity(tableName = "notifications", primaryKeys = ["pkg", "ts"], indices = [Index("ts")])
data class NotificationEntity(
    @ColumnInfo(name = "pkg") val packageName: String,
    val ts: Long,
)

@Entity(tableName = "apps")
data class AppInfoEntity(
    @PrimaryKey @ColumnInfo(name = "pkg") val packageName: String,
    val label: String,
    val category: Int,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "tracking_periods")
data class TrackingPeriodEntity(
    @PrimaryKey @ColumnInfo(name = "start_ts") val start: Long,
    @ColumnInfo(name = "end_ts") val end: Long?,
    val backfilled: Boolean = false,
)

@Entity(tableName = "data_gaps")
data class DataGapEntity(
    @PrimaryKey @ColumnInfo(name = "start_ts") val start: Long,
    @ColumnInfo(name = "end_ts") val end: Long,
)

/**
 * Audit log of what the tracker did: start / stop, backfill, every sync, detected gaps, imports.
 * Shown under "Data quality" so coverage can be checked against real events.
 */
@Entity(tableName = "tracking_log", indices = [Index("type")])
data class TrackingLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val type: String,
    /** For SYNC: number of events read. For BACKFILL: the oldest timestamp found. */
    val value: Long = 0,
    val detail: String? = null,
)

object LogType {
    const val STARTED = "STARTED"
    const val STOPPED = "STOPPED"
    const val BACKFILL = "BACKFILL"
    const val SYNC = "SYNC"
    const val GAP = "GAP"
    const val CLEARED = "CLEARED"
    const val IMPORTED = "IMPORTED"
    const val REPAIRED = "REPAIRED"
}

data class AppSessionRow(
    @ColumnInfo(name = "pkg") val packageName: String,
    @ColumnInfo(name = "start_ts") val start: Long,
    @ColumnInfo(name = "end_ts") val end: Long,
)

// ---------------------------------------------------------------------------------------------
// DAO
// ---------------------------------------------------------------------------------------------

@Dao
interface UsageDao {

    // --- writes from sync (REPLACE: provisional sessions get their final end time) ---

    @Upsert
    suspend fun upsertScreenSessions(rows: List<ScreenSessionEntity>)

    @Upsert
    suspend fun upsertAppSessions(rows: List<AppSessionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUnlocks(rows: List<UnlockEntity>)

    // --- app groups & category overrides ---

    @Query("SELECT * FROM app_groups ORDER BY name COLLATE NOCASE")
    fun groups(): Flow<List<AppGroupEntity>>

    @Query("SELECT * FROM app_group_members")
    fun groupMembers(): Flow<List<AppGroupMemberEntity>>

    @Insert
    suspend fun insertGroup(group: AppGroupEntity): Long

    @Upsert
    suspend fun upsertGroup(group: AppGroupEntity)

    @Query("DELETE FROM app_groups WHERE id = :id") suspend fun deleteGroupRow(id: Long)
    @Query("DELETE FROM app_group_members WHERE group_id = :id") suspend fun clearGroupMembers(id: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertGroupMembers(rows: List<AppGroupMemberEntity>)

    @Transaction
    suspend fun setGroupMembers(id: Long, packages: Set<String>) {
        clearGroupMembers(id)
        insertGroupMembers(packages.map { AppGroupMemberEntity(id, it) })
    }

    @Transaction
    suspend fun deleteGroup(id: Long) {
        clearGroupMembers(id)
        deleteGroupRow(id)
    }

    @Query("SELECT * FROM app_groups") suspend fun allGroups(): List<AppGroupEntity>
    @Query("SELECT * FROM app_group_members") suspend fun allGroupMembers(): List<AppGroupMemberEntity>

    @Query("SELECT * FROM category_overrides")
    fun categoryOverrides(): Flow<List<CategoryOverrideEntity>>

    @Query("SELECT * FROM category_overrides") suspend fun allCategoryOverrides(): List<CategoryOverrideEntity>
    @Upsert suspend fun upsertCategoryOverride(row: CategoryOverrideEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun importCategoryOverrides(rows: List<CategoryOverrideEntity>)
    @Query("DELETE FROM category_overrides WHERE pkg = :pkg") suspend fun deleteCategoryOverride(pkg: String)

    @Upsert
    suspend fun upsertServiceSessions(rows: List<ServiceSessionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun importServiceSessions(rows: List<ServiceSessionEntity>): List<Long>

    @Query("SELECT pkg, start_ts, end_ts FROM service_sessions WHERE end_ts > :from AND start_ts < :to ORDER BY start_ts")
    fun serviceSessions(from: Long, to: Long): Flow<List<AppSessionRow>>

    @Query("SELECT * FROM service_sessions ORDER BY start_ts") suspend fun allServiceSessions(): List<ServiceSessionEntity>
    @Query("DELETE FROM service_sessions WHERE end_ts < :before") suspend fun pruneServices(before: Long)
    @Query("DELETE FROM service_sessions") suspend fun clearServices()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNotification(row: NotificationEntity)

    @Upsert
    suspend fun upsertApps(rows: List<AppInfoEntity>)

    @Upsert
    suspend fun upsertTrackingPeriod(row: TrackingPeriodEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGap(row: DataGapEntity)

    @Query("DELETE FROM tracking_periods WHERE start_ts = :start")
    suspend fun deletePeriod(start: Long)

    @Insert
    suspend fun insertLog(row: TrackingLogEntity)

    @Query("SELECT * FROM tracking_log ORDER BY ts DESC, id DESC LIMIT :limit")
    fun recentLog(limit: Int): Flow<List<TrackingLogEntity>>

    /** All non-sync entries (start, stop, backfill, gaps, …) plus syncs since [syncsSince]. */
    @Query("SELECT * FROM tracking_log WHERE type != 'SYNC' OR ts >= :syncsSince ORDER BY ts DESC, id DESC")
    fun log(syncsSince: Long): Flow<List<TrackingLogEntity>>

    @Query("DELETE FROM tracking_log WHERE type = 'SYNC' AND ts < :before")
    suspend fun pruneSyncLog(before: Long)

    @Query("SELECT MIN(start_ts) FROM screen_sessions WHERE start_ts >= :from")
    suspend fun firstScreenSessionSince(from: Long): Long?

    @Query("SELECT * FROM tracking_periods WHERE backfilled = 1 ORDER BY start_ts LIMIT 1")
    suspend fun firstBackfilledPeriod(): TrackingPeriodEntity?

    // --- import (IGNORE: never overwrite what is already on this device) ---

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun importScreenSessions(rows: List<ScreenSessionEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun importAppSessions(rows: List<AppSessionEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun importUnlocks(rows: List<UnlockEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun importNotifications(rows: List<NotificationEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun importApps(rows: List<AppInfoEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun importTrackingPeriods(rows: List<TrackingPeriodEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun importGaps(rows: List<DataGapEntity>): List<Long>

    // --- range reads (overlap semantics) ---

    @Query("SELECT * FROM screen_sessions WHERE end_ts > :from AND start_ts < :to ORDER BY start_ts")
    fun screenSessions(from: Long, to: Long): Flow<List<ScreenSessionEntity>>

    @Query("SELECT pkg, start_ts, end_ts FROM app_sessions WHERE end_ts > :from AND start_ts < :to ORDER BY start_ts")
    fun appSessions(from: Long, to: Long): Flow<List<AppSessionRow>>

    @Query("SELECT ts FROM unlocks WHERE ts >= :from AND ts < :to ORDER BY ts")
    fun unlocks(from: Long, to: Long): Flow<List<Long>>

    @Query("SELECT * FROM notifications WHERE ts >= :from AND ts < :to")
    fun notifications(from: Long, to: Long): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM tracking_periods ORDER BY start_ts")
    fun trackingPeriods(): Flow<List<TrackingPeriodEntity>>

    @Query("SELECT * FROM data_gaps ORDER BY start_ts")
    fun gaps(): Flow<List<DataGapEntity>>

    @Query("SELECT * FROM apps")
    fun apps(): Flow<List<AppInfoEntity>>

    @Query("SELECT * FROM tracking_periods WHERE end_ts IS NULL ORDER BY start_ts DESC LIMIT 1")
    suspend fun openTrackingPeriod(): TrackingPeriodEntity?

    @Query("SELECT MIN(start_ts) FROM tracking_periods")
    fun firstTrackedAt(): Flow<Long?>

    @Query("SELECT DISTINCT pkg FROM app_sessions")
    suspend fun knownPackages(): List<String>

    @Query("SELECT pkg FROM apps")
    suspend fun resolvedPackages(): List<String>

    /** Apps known only from background activity or notifications (they need a label too). */
    @Query("SELECT DISTINCT pkg FROM service_sessions UNION SELECT DISTINCT pkg FROM notifications")
    suspend fun nonForegroundPackages(): List<String>

    // --- full dumps for export ---

    @Query("SELECT * FROM screen_sessions ORDER BY start_ts") suspend fun allScreenSessions(): List<ScreenSessionEntity>
    @Query("SELECT * FROM app_sessions ORDER BY start_ts") suspend fun allAppSessions(): List<AppSessionEntity>
    @Query("SELECT ts FROM unlocks ORDER BY ts") suspend fun allUnlocks(): List<Long>
    @Query("SELECT * FROM notifications ORDER BY ts") suspend fun allNotifications(): List<NotificationEntity>
    @Query("SELECT * FROM apps") suspend fun allApps(): List<AppInfoEntity>
    @Query("SELECT * FROM tracking_periods ORDER BY start_ts") suspend fun allTrackingPeriods(): List<TrackingPeriodEntity>
    @Query("SELECT * FROM data_gaps ORDER BY start_ts") suspend fun allGaps(): List<DataGapEntity>

    // --- retention ---

    @Query("DELETE FROM screen_sessions WHERE end_ts < :before") suspend fun pruneScreen(before: Long)
    @Query("DELETE FROM app_sessions WHERE end_ts < :before") suspend fun pruneApps(before: Long)
    @Query("DELETE FROM unlocks WHERE ts < :before") suspend fun pruneUnlocks(before: Long)
    @Query("DELETE FROM notifications WHERE ts < :before") suspend fun pruneNotifications(before: Long)
    @Query("DELETE FROM data_gaps WHERE end_ts < :before") suspend fun pruneGaps(before: Long)
    @Query("UPDATE tracking_periods SET start_ts = :before WHERE start_ts < :before AND (end_ts IS NULL OR end_ts >= :before)")
    suspend fun clampPeriods(before: Long)
    @Query("DELETE FROM tracking_periods WHERE end_ts IS NOT NULL AND end_ts < :before") suspend fun prunePeriods(before: Long)

    @Transaction
    suspend fun prune(before: Long) {
        pruneScreen(before); pruneApps(before); pruneUnlocks(before)
        pruneNotifications(before); pruneGaps(before); prunePeriods(before); clampPeriods(before); pruneServices(before)
    }

    @Query("DELETE FROM screen_sessions") suspend fun clearScreen()
    @Query("DELETE FROM app_sessions") suspend fun clearApps()
    @Query("DELETE FROM unlocks") suspend fun clearUnlocks()
    @Query("DELETE FROM notifications") suspend fun clearNotifications()
    @Query("DELETE FROM tracking_periods") suspend fun clearPeriods()
    @Query("DELETE FROM data_gaps") suspend fun clearGaps()
    @Query("DELETE FROM tracking_log") suspend fun clearLog()

    @Transaction
    suspend fun clearAll() {
        clearScreen(); clearApps(); clearUnlocks(); clearNotifications(); clearPeriods(); clearGaps(); clearLog(); clearServices()
    }
}

@Database(
    entities = [
        ScreenSessionEntity::class, UnlockEntity::class, AppSessionEntity::class, NotificationEntity::class,
        AppInfoEntity::class, TrackingPeriodEntity::class, DataGapEntity::class, TrackingLogEntity::class,
        ServiceSessionEntity::class, AppGroupEntity::class, AppGroupMemberEntity::class, CategoryOverrideEntity::class,
    ],
    version = 4,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun usageDao(): UsageDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "screentime.db").build()
    }
}
