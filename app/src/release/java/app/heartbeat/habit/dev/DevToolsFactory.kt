package app.heartbeat.habit.dev

/** Release builds: no developer tools at all. */
object DevToolsFactory {
    fun create(): DevTools = NoDevTools
}
