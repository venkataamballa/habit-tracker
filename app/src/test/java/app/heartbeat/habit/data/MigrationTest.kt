package app.heartbeat.habit.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/** A version-1 database (the POC) opens on version 2 with every beat kept and the habit set to 365 days. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationTest {
    @Test
    fun version1To2KeepsBeats() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-test.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        val start = LocalDate.of(2026, 11, 1)
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `habit` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, " +
                    "`start_date` INTEGER NOT NULL, `reminder_minutes` INTEGER, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `beat_log` (`date` INTEGER NOT NULL, `fixed_later` INTEGER NOT NULL, PRIMARY KEY(`date`))",
            )
            db.execSQL("INSERT INTO habit VALUES (1, 'Read', ${start.toEpochDay()}, 1200)")
            db.execSQL("INSERT INTO beat_log VALUES (${start.toEpochDay()}, 0)")
            db.execSQL("INSERT INTO beat_log VALUES (${start.plusDays(1).toEpochDay()}, 1)")
            db.version = 1
        }

        val room = HabitDatabase.build(context, name)
        try {
            val repo = RoomHabitRepository(context, room.habitDao())
            runBlocking {
                val habit = repo.habit.first()!!
                assertEquals("Read", habit.name)
                assertEquals(365, habit.lengthDays)
                assertNull(habit.heartStart)
                val logs = repo.logs.first().sortedBy { it.date }
                assertEquals(2, logs.size)
                assertEquals("tap", logs[0].source)
                assertEquals(true, logs[1].fixedLater)
                assertEquals(0, repo.checks.first().size)
            }
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }
}
