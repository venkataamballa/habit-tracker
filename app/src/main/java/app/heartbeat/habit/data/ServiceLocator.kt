package app.heartbeat.habit.data

import android.content.Context
import android.util.Log
import app.heartbeat.habit.dev.Dev
import java.util.concurrent.CopyOnWriteArrayList

/** Called after every write to the habit or its logs (on the writer's thread/coroutine). */
fun interface DataChangeListener {
    fun onDataChanged(context: Context)
}

/**
 * Tiny manual DI for the app, the widget and the reminder receiver.
 *
 * While developer mode is on (debug builds only) the repository and prefs use their own files, so test data
 * never mixes with real beats. Turning developer mode on or off restarts the app.
 */
object ServiceLocator {
    private const val TAG = "ServiceLocator"

    /** Everyone who wants to hear about data changes (widget refresh, reminder re-check, ...). */
    val listeners: MutableList<DataChangeListener> = CopyOnWriteArrayList()

    @Volatile
    private var repo: HabitRepository? = null

    @Volatile
    private var db: HabitDatabase? = null

    private fun devData(context: Context): Boolean = Dev.tools.isOn(context.applicationContext)

    fun repository(context: Context): HabitRepository =
        repo ?: synchronized(this) {
            repo ?: run {
                val app = context.applicationContext
                val name = if (devData(app)) HabitDatabase.DEV_NAME else HabitDatabase.NAME
                val database = HabitDatabase.build(app, name).also { db = it }
                RoomHabitRepository(app, database.habitDao()).also { repo = it }
            }
        }

    @Volatile
    private var prefs: HeartbeatPrefs? = null

    /** Settings and heart extras, DataStore-backed. */
    fun prefs(context: Context): HeartbeatPrefs =
        prefs ?: synchronized(this) {
            prefs ?: DataStoreHeartbeatPrefs(context.applicationContext, dev = devData(context)).also { prefs = it }
        }

    /** Tests only: forget cached instances so each Robolectric test gets a fresh app. */
    fun resetForTests() {
        synchronized(this) {
            try { db?.close() } catch (_: Exception) { }
            db = null; repo = null; prefs = null
        }
        listeners.clear()
    }

    /** Notify every registered listener. Safe to call from any thread. */
    fun onDataChanged(context: Context) {
        val app = context.applicationContext
        for (listener in listeners) {
            try {
                listener.onDataChanged(app)
            } catch (e: Exception) {
                Log.w(TAG, "Data change listener failed", e)
            }
        }
    }
}
