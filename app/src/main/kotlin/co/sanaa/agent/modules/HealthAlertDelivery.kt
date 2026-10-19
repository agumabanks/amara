package co.sanaa.agent.modules

import android.content.Context
import co.sanaa.agent.core.ContentHashing

/** Acknowledgement never claims repair. Failed admission can retry; admitted episodes cannot create duplicate alerts. */
class HealthAlertDelivery(context: Context) {
    private val prefs = context.getSharedPreferences("health_alert_delivery_v2", Context.MODE_PRIVATE)
    private fun key(reason: String) = ContentHashing.hash(reason.replace(Regex("\\d+"), "#").trim())
    @Synchronized fun unseen(reasons: List<String>): List<String> = reasons.distinctBy(::key).filter { !prefs.contains(key(it)) }
    @Synchronized fun due(reasons: List<String>, now: Long, intervalMs: Long): List<String> =
        unseen(reasons).filterNot { prefs.getBoolean("admitted:"+key(it),false) }.filter {
            val last = prefs.getLong("attempt:" + key(it), 0L)
            last == 0L || now < last || now - last >= intervalMs
        }
    @Synchronized fun recordAttempt(reasons: List<String>, now: Long) {
        check(prefs.edit().apply { reasons.forEach { putLong("attempt:" + key(it), now) } }.commit())
    }
    /** Admission suppresses duplicate jobs for this unresolved episode. It is
     * never delivery evidence; the original queue retains its outcome/retry. */
    @Synchronized fun recordAdmitted(reasons:List<String>) {
        check(prefs.edit().apply { reasons.forEach { putBoolean("admitted:"+key(it),true) } }.commit())
    }
    @Synchronized fun record(reasons: List<String>) {
        check(prefs.edit().apply { reasons.forEach { putBoolean(key(it), true) } }.commit())
    }
    @Synchronized fun reconcile(current: List<String>) {
        val keys = current.map(::key).toSet()
        check(prefs.edit().apply { prefs.all.keys.filterNot { it.removePrefix("attempt:").removePrefix("admitted:") in keys }.forEach(::remove) }.commit())
    }
}
