package co.sanaa.agent.core.work

import android.content.Context

/** A bounded diagnostic pause survives a process restart or in-place APK update. */
class InspectionHold(context: Context, private val now: () -> Long = System::currentTimeMillis) {
    private val prefs = context.getSharedPreferences("inspection_hold", Context.MODE_PRIVATE)
    fun pause(durationMs: Long) {
        val duration = durationMs.coerceIn(0, MAX_MS)
        val at = now()
        check(prefs.edit().putLong("started", at).putLong("until", if(duration == 0L) 0L else at + duration).commit())
    }
    fun active(): Boolean {
        val at = now()
        val started = prefs.getLong("started", 0)
        val until = prefs.getLong("until", 0)
        // A backwards wall-clock jump must not extend a five-minute inspection indefinitely.
        return at >= started && at < until && until - at <= MAX_MS
    }
    companion object { const val MAX_MS = 300_000L }
}
