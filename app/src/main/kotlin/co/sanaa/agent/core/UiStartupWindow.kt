package co.sanaa.agent.core

/** Let the owner interface draw before starting competing background screen work.
 * Monotonic and bounded; never changes owner power, schedules or permissions. */
object UiStartupWindow {
    @Volatile private var untilElapsed=0L
    fun begin(now: Long = android.os.SystemClock.elapsedRealtime()) { untilElapsed=now+20_000L }
    fun active(now: Long = android.os.SystemClock.elapsedRealtime()): Boolean = now<untilElapsed && untilElapsed-now<=20_000L
}
