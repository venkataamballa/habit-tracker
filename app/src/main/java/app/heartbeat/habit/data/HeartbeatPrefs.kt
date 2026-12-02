package app.heartbeat.habit.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.heartbeat.core.BeatScale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Small display settings (not part of the habit record). Obtained with [ServiceLocator.prefs]. */
interface HeartbeatPrefs {
    /** Beat strength, [BeatScale.MIN]..[BeatScale.MAX]; [BeatScale.DEFAULT] until changed. */
    val beatScale: Flow<Float>

    suspend fun setBeatScale(scale: Float)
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

    private companion object {
        val KEY_BEAT_SCALE = floatPreferencesKey("beat_scale")
    }
}
