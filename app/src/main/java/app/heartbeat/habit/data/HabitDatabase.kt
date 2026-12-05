package app.heartbeat.habit.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** The one habit, always stored as row id = [HabitEntity.SINGLE_ID]. */
@Entity(tableName = "habit")
data class HabitEntity(
    @PrimaryKey val id: Int = SINGLE_ID,
    val name: String,
    /** LocalDate.toEpochDay(). */
    @ColumnInfo(name = "start_date") val startDate: Long,
    /** Minutes after local midnight, or null for no reminder. */
    @ColumnInfo(name = "reminder_minutes") val reminderMinutes: Int?,
    /** "After I…" (the cue), optional. */
    val cue: String? = null,
    /** "On a hard day, the least that counts is…", optional. */
    val smallest: String? = null,
    /** "Why this matters", optional. */
    val why: String? = null,
    /** Habit length in days; null = no end date. */
    @ColumnInfo(name = "length_days") val lengthDays: Int? = null,
    /** Epoch day the current heart began (Ember); null = the start date. */
    @ColumnInfo(name = "heart_start") val heartStart: Long? = null,
) {
    companion object {
        const val SINGLE_ID = 1
    }
}

/** One logged day. The date (epoch day) is the key, so a day can be logged at most once. */
@Entity(tableName = "beat_log")
data class BeatLogEntity(
    /** LocalDate.toEpochDay(). */
    @PrimaryKey val date: Long,
    @ColumnInfo(name = "fixed_later") val fixedLater: Boolean,
    /** How it was logged (core BeatLog.source); null = a plain tap (rows from version 1). */
    val source: String? = null,
)

/** One automaticity check (four SRBAI answers, 1..7), keyed by the date it was answered. */
@Entity(tableName = "automaticity")
data class AutomaticityEntity(
    @PrimaryKey val date: Long,
    val a1: Int,
    val a2: Int,
    val a3: Int,
    val a4: Int,
)

@Dao
abstract class HabitDao {
    @Query("SELECT * FROM habit WHERE id = 1")
    abstract fun habit(): Flow<HabitEntity?>

    @Query("SELECT * FROM beat_log ORDER BY date ASC")
    abstract fun logs(): Flow<List<BeatLogEntity>>

    @Query("SELECT * FROM automaticity ORDER BY date ASC")
    abstract fun checks(): Flow<List<AutomaticityEntity>>

    @Upsert
    abstract suspend fun upsertHabit(habit: HabitEntity)

    /** Returns -1 when the day was already logged (row kept as is). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertLog(log: BeatLogEntity): Long

    @Upsert
    abstract suspend fun upsertCheck(check: AutomaticityEntity)

    /** Returns the number of rows removed (0 or 1). */
    @Query("DELETE FROM beat_log WHERE date = :date")
    abstract suspend fun deleteLog(date: Long): Int

    @Query("DELETE FROM beat_log")
    abstract suspend fun deleteAllLogs()

    @Query("DELETE FROM automaticity")
    abstract suspend fun deleteAllChecks()

    @Query("DELETE FROM habit")
    abstract suspend fun deleteHabitRow()

    @Query("UPDATE habit SET start_date = :startDate, heart_start = NULL WHERE id = 1")
    abstract suspend fun setStartDate(startDate: Long)

    @Query("UPDATE habit SET heart_start = :heartStart WHERE id = 1")
    abstract suspend fun setHeartStart(heartStart: Long?)

    @Query("SELECT EXISTS(SELECT 1 FROM beat_log WHERE date = :date)")
    abstract suspend fun isLogged(date: Long): Boolean

    @Transaction
    open suspend fun restart(startDate: Long) {
        deleteAllLogs()
        deleteAllChecks()
        setStartDate(startDate)
    }

    @Transaction
    open suspend fun deleteEverything() {
        deleteAllLogs()
        deleteAllChecks()
        deleteHabitRow()
    }
}

@Database(
    entities = [HabitEntity::class, BeatLogEntity::class, AutomaticityEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class HabitDatabase : RoomDatabase() {
    abstract fun habitDao(): HabitDao

    companion object {
        const val NAME = "heartbeat.db"

        /** Kept apart from real data while developer mode is on (debug builds only). */
        const val DEV_NAME = "heartbeat-dev.db"

        /** v1 (POC) -> v2: cue / smallest / why, habit length, Ember heart start, beat source, automaticity. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE habit ADD COLUMN cue TEXT")
                db.execSQL("ALTER TABLE habit ADD COLUMN smallest TEXT")
                db.execSQL("ALTER TABLE habit ADD COLUMN why TEXT")
                db.execSQL("ALTER TABLE habit ADD COLUMN length_days INTEGER")
                db.execSQL("ALTER TABLE habit ADD COLUMN heart_start INTEGER")
                // POC habits were 365-day journeys.
                db.execSQL("UPDATE habit SET length_days = 365")
                db.execSQL("ALTER TABLE beat_log ADD COLUMN source TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `automaticity` (`date` INTEGER NOT NULL, `a1` INTEGER NOT NULL, " +
                        "`a2` INTEGER NOT NULL, `a3` INTEGER NOT NULL, `a4` INTEGER NOT NULL, PRIMARY KEY(`date`))",
                )
            }
        }

        fun build(context: Context, name: String = NAME): HabitDatabase =
            Room.databaseBuilder(context.applicationContext, HabitDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
