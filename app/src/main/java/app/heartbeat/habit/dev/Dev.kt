package app.heartbeat.habit.dev

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.heartbeat.core.PulseCharacter
import app.heartbeat.core.PulseLanding
import app.heartbeat.core.Ritual

/**
 * Developer mode hook. The real tools live in the `debug` source set only (see DevToolsFactory there); the
 * release build gets [NoDevTools], so the Play Store app contains none of it. In a debug build it is still
 * off until turned on (tap the version in Settings 7 times), and off means every override is ignored.
 */
interface DevTools {
    /** True only in debug builds. */
    val available: Boolean

    /** Developer mode switched on (debug builds only). */
    fun isOn(context: Context): Boolean

    /** Turns developer mode on or off and restarts the app (dev data lives in its own files). */
    fun setOn(context: Context, on: Boolean)

    fun install(app: Application) {}

    /** The floating dev button and its panels, drawn over every screen while developer mode is on. */
    @Composable
    fun Overlay(host: DevHost)
}

object NoDevTools : DevTools {
    override val available: Boolean = false
    override fun isOn(context: Context): Boolean = false
    override fun setOn(context: Context, on: Boolean) {}

    @Composable
    override fun Overlay(host: DevHost) {}
}

object Dev {
    @Volatile
    var tools: DevTools = NoDevTools
}

/** What the dev panels can do to the app (implemented over the view model). */
interface DevHost {
    val screenName: String
    fun stateSummary(): Map<String, String>
    fun fillHistory(pattern: String, lengthDays: Int?)
    fun clockChanged()
    fun replayPulse()

    /** Plays every interaction one after the other (auto show). */
    fun startShow()

    fun stopShow()

    /** Step-by-step tour: sets up each interaction's situation and waits for the tester to do it. */
    fun startTour()
    fun tourMove(delta: Int)
    fun tourGo()
    fun stopTour()
    fun openRitual()
    fun resetFirstTime()
    fun setLook(palette: String, mode: String)
    fun setBeatScale(scale: Float)
    fun trigger(moment: String)
    fun sendReminder()
    fun refreshWidgets()
    fun resetDevData()
}

/** Test overrides set from the dev panels. Read only while developer mode is on. */
object DevOverrides {
    /** How strongly the daily pulse styles are drawn, 0.25 (quiet) to 1 (bold). The user app uses the default. */
    var pulseStrength by mutableStateOf(DEFAULT_PULSE_STRENGTH)
    const val DEFAULT_PULSE_STRENGTH = 0.5f

    var character by mutableStateOf<PulseCharacter?>(null)
    var landing by mutableStateOf<PulseLanding?>(null)
    var ritual by mutableStateOf<Ritual?>(null)
    var slowMotion by mutableStateOf(false)
    var reducedMotion by mutableStateOf(false)
    var showSeed by mutableStateOf(false)

    /** Bumped by "replay" to play today's pulse again. */
    var replayTick by mutableStateOf(0)

    /** A moment the dev panel asked to show ("lubdub", "fullcircle", "check", "lastday"). */
    var moment by mutableStateOf<String?>(null)

    /** Auto show caption ("3 of 20 · Lantern") while the show runs; null when it is not running. */
    var showCaption by mutableStateOf<String?>(null)

    /** Bumped by the auto show to log today's beat as if the button was tapped. */
    var autoLogTick by mutableStateOf(0)

    val autoShow: Boolean get() = showCaption != null

    /** Step-by-step tour state: title ("5 of 21 · Lub-dub"), what to do, and whether "Go" sets it off. */
    var tourTitle by mutableStateOf<String?>(null)
    var tourHint by mutableStateOf("")
    var tourNeedsGo by mutableStateOf(false)

    /** A first-time story card is open; the dev bars step aside so "Got it" can be tapped. */
    var cardOpen by mutableStateOf(false)

    fun clear() {
        showCaption = null
        tourTitle = null
        character = null; landing = null; ritual = null
        slowMotion = false; reducedMotion = false; showSeed = false; moment = null
    }
}
