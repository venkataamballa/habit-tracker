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
)

@Dao
abstract class HabitDao {
    @Query("SELECT * FROM habit WHERE id = 1")
    abstract fun habit(): Flow<HabitEntity?>

    @Query("SELECT * FROM beat_log ORDER BY date ASC")
    abstract fun logs(): Flow<List<BeatLogEntity>>

    @Upsert
    abstract suspend fun upsertHabit(habit: HabitEntity)

    /** Returns -1 when the day was already logged (row kept as is). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertLog(log: BeatLogEntity): Long

    /** Returns the number of rows removed (0 or 1). */
    @Query("DELETE FROM beat_log WHERE date = :date")
    abstract suspend fun deleteLog(date: Long): Int

    @Query("DELETE FROM beat_log")
    abstract suspend fun deleteAllLogs()

    @Query("UPDATE habit SET start_date = :startDate WHERE id = 1")
    abstract suspend fun setStartDate(startDate: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM beat_log WHERE date = :date)")
    abstract suspend fun isLogged(date: Long): Boolean

    @Transaction
    open suspend fun restart(startDate: Long) {
        deleteAllLogs()
        setStartDate(startDate)
    }
}

@Database(entities = [HabitEntity::class, BeatLogEntity::class], version = 1, exportSchema = false)
abstract class HabitDatabase : RoomDatabase() {
    abstract fun habitDao(): HabitDao

    companion object {
        private const val NAME = "heartbeat.db"

        fun build(context: Context): HabitDatabase =
            Room.databaseBuilder(context.applicationContext, HabitDatabase::class.java, NAME).build()
    }
}
