package app.heartbeat.habit.data

import android.content.Context
import android.util.Log
import java.util.concurrent.CopyOnWriteArrayList

/** Called after every write to the habit or its logs (on the writer's thread/coroutine). */
fun interface DataChangeListener {
    fun onDataChanged(context: Context)
}

/**
 * Tiny manual DI for the app, the widget and the reminder receiver.
 *
 * Change hook: [RoomHabitRepository] calls [onDataChanged] after every write. Register
 * once (e.g. from `HeartbeatApp.onCreate`) with `ServiceLocator.listeners += DataChangeListener { ctx -> ... }`.
 * Listeners must be quick and must not throw; launch your own coroutine/work for slow things
 * (e.g. Glance `updateAll`).
 */
object ServiceLocator {
    private const val TAG = "ServiceLocator"

    /** Everyone who wants to hear about data changes (widget refresh, reminder re-check, ...). */
    val listeners: MutableList<DataChangeListener> = CopyOnWriteArrayList()

    @Volatile
    private var repo: HabitRepository? = null

    fun repository(context: Context): HabitRepository =
        repo ?: synchronized(this) {
            repo ?: run {
                val app = context.applicationContext
                RoomHabitRepository(app, HabitDatabase.build(app).habitDao()).also { repo = it }
            }
        }

    @Volatile
    private var prefs: HeartbeatPrefs? = null

    /** Display settings (beat strength), DataStore-backed. */
    fun prefs(context: Context): HeartbeatPrefs =
        prefs ?: synchronized(this) {
            prefs ?: DataStoreHeartbeatPrefs(context.applicationContext).also { prefs = it }
        }

    /** Tests only: forget cached instances so each Robolectric test gets a fresh app. */
    fun resetForTests() {
        synchronized(this) { repo = null; prefs = null }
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
