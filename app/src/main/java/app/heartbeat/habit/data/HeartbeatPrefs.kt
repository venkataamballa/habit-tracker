package app.heartbeat.habit.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.heartbeat.core.BeatScale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.LocalDate

/** Small display settings (not part of the habit record). Obtained with [ServiceLocator.prefs]. */
interface HeartbeatPrefs {
    /** Beat strength, [BeatScale.MIN]..[BeatScale.MAX]; [BeatScale.DEFAULT] until changed. */
    val beatScale: Flow<Float>

    suspend fun setBeatScale(scale: Float)

    /**
     * Days saved with a CPR (docs/HEART.md). Stored as-is; whether each one is honoured is decided by
     * core `Heartbeat.days` (needs a banked CPR at that point of the journey).
     */
    val revivedDays: Flow<Set<LocalDate>>

    suspend fun revive(date: LocalDate)

    suspend fun unrevive(date: LocalDate)

    /** Restart the journey: forget every revived day. */
    suspend fun clearRevived()
}

/** One DataStore per process for this file name (DataStore forbids two instances on one file). */
private val Context.heartbeatPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "heartbeat_prefs")

/**
 * DataStore-backed [HeartbeatPrefs]. No Room schema change, so no migration. Writes end with
 * [ServiceLocator.onDataChanged] so the widget redraws with the new strength.
 */
class DataStoreHeartbeatPrefs(context: Context) : HeartbeatPrefs {
    private val appContext: Context = context.applicationContext
    private val store: DataStore<Preferences> = appContext.heartbeatPrefsStore

    override val beatScale: Flow<Float> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> BeatScale.clamp(prefs[KEY_BEAT_SCALE] ?: BeatScale.DEFAULT) }
        .distinctUntilChanged()

    override suspend fun setBeatScale(scale: Float) {
        val v = BeatScale.clamp(scale)
        store.edit { it[KEY_BEAT_SCALE] = v }
        ServiceLocator.onDataChanged(appContext)
    }

    override val revivedDays: Flow<Set<LocalDate>> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> decode(prefs[KEY_REVIVED].orEmpty()) }
        .distinctUntilChanged()

    override suspend fun revive(date: LocalDate) = editRevived { it + date.toEpochDay().toString() }

    override suspend fun unrevive(date: LocalDate) = editRevived { it - date.toEpochDay().toString() }

    override suspend fun clearRevived() = editRevived { emptySet() }

    private suspend fun editRevived(change: (Set<String>) -> Set<String>) {
        store.edit { prefs ->
            val next = change(prefs[KEY_REVIVED].orEmpty())
            if (next.isEmpty()) prefs.remove(KEY_REVIVED) else prefs[KEY_REVIVED] = next
        }
        ServiceLocator.onDataChanged(appContext)
    }

    private companion object {
        val KEY_BEAT_SCALE = floatPreferencesKey("beat_scale")

        /** Epoch days as decimal strings. */
        val KEY_REVIVED = stringSetPreferencesKey("revived_days")

        fun decode(raw: Set<String>): Set<LocalDate> =
            raw.mapNotNullTo(HashSet()) { it.toLongOrNull()?.let(LocalDate::ofEpochDay) }
    }
}
