package app.heartbeat.habit.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.heartbeat.core.BeatScale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.LocalDate

/**
 * Settings and the heart's small stored facts that are not in Room: CPR-saved days and how each was saved,
 * paused days, mended (Stitch) days, the daily ritual picks, first-time story cards and the look.
 * Everything else (heart state, tier, CPR held, streak) is computed from these, never stored.
 */
data class PrefsState(
    val beatScale: Float = BeatScale.DEFAULT,
    /** "amber" or "neon". */
    val palette: String = "amber",
    /** "system", "dark" or "light". */
    val mode: String = "system",
    val ritualsOn: Boolean = true,
    /** Widgets show the habit's name and cue; off hides them from people who can see the home screen. */
    val widgetName: Boolean = true,
    /** The habit picture is set as the phone's wallpaper and kept up to date. */
    val wallpaperOn: Boolean = false,
    /** WallpaperStyle key. */
    val wallpaperStyle: String = "grid",
    /** "lock", "home" or "both". */
    val wallpaperWhere: String = "lock",
    /** Print the habit name on the wallpaper (off by default: anyone can see a lock screen). */
    val wallpaperName: Boolean = false,
    val tapInsteadOfHold: Boolean = false,
    /** Hour a new day starts, 0..4 ("Day ends at"). */
    val dayEndsHour: Int = AppClock.DEFAULT_DAY_ENDS_HOUR,
    /** A CPR moment key to always use, or null for Random. */
    val cprMoment: String? = null,
    /** CPR-saved days -> the CPR moment that saved them (its mark stays on the ring). */
    val revived: Map<LocalDate, String> = emptyMap(),
    val paused: Set<LocalDate> = emptySet(),
    /** Gap days mended by the Stitch ritual (stitch marks stay). */
    val stitched: Set<LocalDate> = emptySet(),
    /** Ritual picked for each day (keeps the pick fixed for the day and avoids repeats). */
    val picks: Map<LocalDate, String> = emptyMap(),
    val lastMoment: String? = null,
    /** Story cards already shown ("ritual:pluck", "moment:kintsugi", "intro", ...). */
    val seen: Set<String> = emptySet(),
    /** Days a one-off moment was shown ("fullheart:<epoch>", "check:<epoch>" ...). */
    val shown: Set<String> = emptySet(),
    /** Heart start before the last Ember, so undo can put it back. */
    val emberUndo: String? = null,
    /** How a logged day felt ("easy" / "okay" / "hard"), from the one optional tap after logging. */
    val feels: Map<LocalDate, String> = emptyMap(),
)

/** Display settings and heart extras. Obtained with [ServiceLocator.prefs]. */
interface HeartbeatPrefs {
    val state: Flow<PrefsState>

    /** Beat strength, [BeatScale.MIN]..[BeatScale.MAX]. */
    val beatScale: Flow<Float>

    /** Days saved with a CPR (whether each counts is decided by core Heartbeat.days). */
    val revivedDays: Flow<Set<LocalDate>>

    suspend fun update(change: (PrefsState) -> PrefsState)

    suspend fun current(): PrefsState = state.first()

    suspend fun setBeatScale(scale: Float) = update { it.copy(beatScale = BeatScale.clamp(scale)) }

    suspend fun revive(date: LocalDate, moment: String = "stitch") = update { it.copy(revived = it.revived + (date to moment)) }

    suspend fun unrevive(date: LocalDate) = update { it.copy(revived = it.revived - date) }

    /** Restart / delete: forget every heart extra (keep the look). */
    suspend fun clearHeart() = update {
        it.copy(revived = emptyMap(), paused = emptySet(), stitched = emptySet(), picks = emptyMap(), shown = emptySet(), emberUndo = null, feels = emptyMap())
    }
}

/** One DataStore per process for each file name (DataStore forbids two instances on one file). */
private val Context.heartbeatPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "heartbeat_prefs")
private val Context.heartbeatDevPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "heartbeat_prefs_dev")

/** DataStore-backed [HeartbeatPrefs]. Writes end with [ServiceLocator.onDataChanged] so widgets redraw. */
class DataStoreHeartbeatPrefs(context: Context, dev: Boolean = false) : HeartbeatPrefs {
    private val appContext: Context = context.applicationContext
    private val store: DataStore<Preferences> =
        if (dev) appContext.heartbeatDevPrefsStore else appContext.heartbeatPrefsStore

    override val state: Flow<PrefsState> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { decode(it) }
        .distinctUntilChanged()

    override val beatScale: Flow<Float> = state.map { it.beatScale }.distinctUntilChanged()

    override val revivedDays: Flow<Set<LocalDate>> = state.map { it.revived.keys }.distinctUntilChanged()

    override suspend fun update(change: (PrefsState) -> PrefsState) {
        store.edit { prefs ->
            val next = change(decode(prefs))
            encode(next, prefs)
        }
        ServiceLocator.onDataChanged(appContext)
    }

    private companion object {
        val BEAT_SCALE = floatPreferencesKey("beat_scale")
        val PALETTE = stringPreferencesKey("palette")
        val MODE = stringPreferencesKey("mode")
        val RITUALS_ON = booleanPreferencesKey("rituals_on")
        val WIDGET_NAME = booleanPreferencesKey("widget_name")
        val TAP_INSTEAD = booleanPreferencesKey("tap_instead_of_hold")
        val WALL_ON = booleanPreferencesKey("wallpaper_on")
        val WALL_STYLE = stringPreferencesKey("wallpaper_style")
        val WALL_WHERE = stringPreferencesKey("wallpaper_where")
        val WALL_NAME = booleanPreferencesKey("wallpaper_name")
        val DAY_ENDS = androidx.datastore.preferences.core.intPreferencesKey("day_ends_hour")
        val CPR_MOMENT = stringPreferencesKey("cpr_moment")
        /** Version 1 kept bare epoch days here; v2 stores "epoch:moment" in REVIVED2. */
        val REVIVED_V1 = stringSetPreferencesKey("revived_days")
        val REVIVED = stringSetPreferencesKey("revived_v2")
        val PAUSED = stringSetPreferencesKey("paused_days")
        val STITCHED = stringSetPreferencesKey("stitched_days")
        val PICKS = stringSetPreferencesKey("ritual_picks")
        val LAST_MOMENT = stringPreferencesKey("last_moment")
        val SEEN = stringSetPreferencesKey("seen_cards")
        val SHOWN = stringSetPreferencesKey("shown_moments")
        val EMBER_UNDO = stringPreferencesKey("ember_undo")
        val FEELS = stringSetPreferencesKey("day_feels")

        fun day(s: String): LocalDate? = s.toLongOrNull()?.let(LocalDate::ofEpochDay)

        fun pairs(raw: Set<String>?): Map<LocalDate, String> = raw.orEmpty().mapNotNull { e ->
            val i = e.indexOf(':')
            if (i <= 0) null else day(e.substring(0, i))?.let { it to e.substring(i + 1) }
        }.toMap()

        fun decode(p: Preferences): PrefsState {
            val revived = HashMap<LocalDate, String>()
            p[REVIVED_V1].orEmpty().forEach { s -> day(s)?.let { revived[it] = "stitch" } }
            revived.putAll(pairs(p[REVIVED]))
            return PrefsState(
                beatScale = BeatScale.clamp(p[BEAT_SCALE] ?: BeatScale.DEFAULT),
                palette = p[PALETTE] ?: "amber",
                mode = p[MODE] ?: "system",
                ritualsOn = p[RITUALS_ON] ?: true,
                widgetName = p[WIDGET_NAME] ?: true,
                tapInsteadOfHold = p[TAP_INSTEAD] ?: false,
                wallpaperOn = p[WALL_ON] ?: false,
                wallpaperStyle = p[WALL_STYLE] ?: "grid",
                wallpaperWhere = p[WALL_WHERE] ?: "lock",
                wallpaperName = p[WALL_NAME] ?: false,
                dayEndsHour = (p[DAY_ENDS] ?: AppClock.DEFAULT_DAY_ENDS_HOUR).coerceIn(0, 4).also { AppClock.dayEndsHour = it },
                cprMoment = p[CPR_MOMENT],
                revived = revived,
                paused = p[PAUSED].orEmpty().mapNotNullTo(HashSet()) { day(it) },
                stitched = p[STITCHED].orEmpty().mapNotNullTo(HashSet()) { day(it) },
                picks = pairs(p[PICKS]),
                lastMoment = p[LAST_MOMENT],
                seen = p[SEEN].orEmpty(),
                shown = p[SHOWN].orEmpty(),
                emberUndo = p[EMBER_UNDO],
                feels = pairs(p[FEELS]),
            )
        }

        fun encode(s: PrefsState, p: MutablePreferences) {
            p[BEAT_SCALE] = BeatScale.clamp(s.beatScale)
            p[PALETTE] = s.palette
            p[MODE] = s.mode
            p[RITUALS_ON] = s.ritualsOn
            p[WIDGET_NAME] = s.widgetName
            p[TAP_INSTEAD] = s.tapInsteadOfHold
            p[WALL_ON] = s.wallpaperOn
            p[WALL_STYLE] = s.wallpaperStyle
            p[WALL_WHERE] = s.wallpaperWhere
            p[WALL_NAME] = s.wallpaperName
            p[DAY_ENDS] = s.dayEndsHour
            if (s.cprMoment == null) p.remove(CPR_MOMENT) else p[CPR_MOMENT] = s.cprMoment
            p.remove(REVIVED_V1)
            p[REVIVED] = s.revived.map { (d, m) -> "${d.toEpochDay()}:$m" }.toSet()
            p[PAUSED] = s.paused.map { it.toEpochDay().toString() }.toSet()
            p[STITCHED] = s.stitched.map { it.toEpochDay().toString() }.toSet()
            // Keep only the last 60 days of picks.
            val keep = s.picks.keys.sortedDescending().take(60).toSet()
            p[PICKS] = s.picks.filterKeys { it in keep }.map { (d, r) -> "${d.toEpochDay()}:$r" }.toSet()
            if (s.lastMoment == null) p.remove(LAST_MOMENT) else p[LAST_MOMENT] = s.lastMoment
            p[SEEN] = s.seen
            p[SHOWN] = s.shown
            if (s.emberUndo == null) p.remove(EMBER_UNDO) else p[EMBER_UNDO] = s.emberUndo
            val keepFeels = s.feels.keys.sortedDescending().take(120).toSet()
            p[FEELS] = s.feels.filterKeys { it in keepFeels }.map { (d, f) -> "${d.toEpochDay()}:$f" }.toSet()
        }
    }
}
