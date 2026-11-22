package co.sanaa.agent.core.work

import android.content.Context

/** One durable opportunity, never a new random value on every heartbeat. */
class TikTokCadence(private val context: Context) {
    private val prefs = context.getSharedPreferences("tiktok_cadence", Context.MODE_PRIVATE)

    /** Owner-configured active hours affect new opportunities, never an admitted due key. */
    @Synchronized fun setActivityWindow(startHour: Int, endHour: Int, outsideMinutes: Long, timezone: String) {
        require(startHour in 0..23 && endHour in 1..24 && startHour < endHour)
        require(outsideMinutes in 10..480)
        java.time.ZoneId.of(timezone)
        check(prefs.edit().putInt("active_start_hour",startHour).putInt("active_end_hour",endHour)
            .putLong("outside_interval_minutes",outsideMinutes).putString("activity_timezone",timezone).commit())
    }
    private fun delayMillis(interval: Long, now: Long): Long {
        val start=prefs.getInt("active_start_hour",-1)
        val end=prefs.getInt("active_end_hour",-1)
        if(start !in 0..23 || end !in 1..24 || start>=end) return randomDelayMillis(interval)
        val hour=java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.of(
            prefs.getString("activity_timezone","Africa/Kampala"))).hour
        val configuredOutside=prefs.getLong("outside_interval_minutes",interval)
        val recovery=prefs.getLong("recovery_until",0)>now
        // Recovery may use more evening opportunities, but evenings stay slower.
        val outside=if(recovery) minOf(configuredOutside,maxOf(interval+1,(interval*3+1)/2)) else configuredOutside
        return activityDelayMillis(interval,outside,hour,start,end)
    }

    fun effectiveIntervalMinutes(interval:Long,now:Long=System.currentTimeMillis()):Long = delayMillis(interval,now)/60_000L

    @Synchronized
    fun dueAt(intervalMinutes: Long, now: Long = System.currentTimeMillis()): Long {
        val previousInterval = prefs.getLong("interval", -1)
        val due = prefs.getLong("due", 0)
        if (due > 0 && previousInterval == intervalMinutes) return due
        val next = now + delayMillis(intervalMinutes,now)
        check(prefs.edit().putLong("interval", intervalMinutes).putLong("due", next).commit())
        return next
    }

    @Synchronized
    fun finishOpportunity(key: String, intervalMinutes: Long, now: Long = System.currentTimeMillis(), verified: Boolean = true, recoveryNeeded: Boolean = false, remainingTarget: Int = 0) {
        val due = prefs.getLong("due", 0)
        if (key != "tiktok-due-$due") return
        // A delayed upload still consumes an opportunity. Start the owner's
        // minimum interval at its settled result so missed slots cannot cause
        // two public posts only a few minutes apart.
        if(verified && recoveryNeeded && remainingTarget>0) {
            val zone=java.time.ZoneId.of(prefs.getString("activity_timezone","Africa/Kampala"))
            val end=java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            check(prefs.edit().putLong("recovery_until",end).commit())
            val times=org.json.JSONArray()
            var at=now+delayMillis(intervalMinutes,now)
            while(at<end && times.length()<remainingTarget) { times.put(at);at+=delayMillis(intervalMinutes,at)+180_000L }
            co.sanaa.agent.core.EvaluationJournal(context).record("fixed_posting_recovery_plan",fields=org.json.JSONObject()
                .put("platform","tiktok").put("remaining_target",remainingTarget).put("opportunities",times)
                .put("capacity_shortfall",(remainingTarget-times.length()).coerceAtLeast(0))
                .put("estimated_execution_seconds",180).put("requires_dispatch_checks",true).put("unknown_posts_replayed",false))
        } else if(!verified || remainingTarget<=0) prefs.edit().remove("recovery_until").commit()
        val next = now + delayMillis(intervalMinutes,now)
        check(prefs.edit().putLong("interval", intervalMinutes)
            .putLong("due", next)
            .putBoolean("last_verified", verified).commit())
    }

    /** Explicit owner cadence change: one future opportunity, never catch up old buckets. */
    @Synchronized fun restartInterval(intervalMinutes: Long, now: Long = System.currentTimeMillis()) {
        require(intervalMinutes in 10..480)
        check(prefs.edit().putLong("interval", intervalMinutes)
            .putLong("due", now + delayMillis(intervalMinutes,now)).commit())
    }

    /**
     * An owner-closed scheduled item is a deliberate no-send decision, not a
     * permanent cancellation of the cadence.  Move past exactly that durable
     * opportunity so its queue tombstone cannot dedupe every later schedule.
     */
    @Synchronized
    fun skipOwnerClosedOpportunity(key: String, intervalMinutes: Long, now: Long = System.currentTimeMillis()) {
        val due = prefs.getLong("due", 0)
        if (key != "tiktok-due-$due") return
        // A recovered tombstone has no new verified delivery. End any prior
        // accelerated recovery before calculating the next ordinary opportunity.
        check(prefs.edit().remove("recovery_until").commit())
        check(prefs.edit().putLong("interval", intervalMinutes)
            .putLong("due", now + delayMillis(intervalMinutes,now))
            .putBoolean("last_verified", false).commit())
    }

    companion object {
        internal fun fixedOpportunityExpiresAt(key: String, intervalMinutes: Long): Long? =
            key.removePrefix("tiktok-due-").takeIf { key.startsWith("tiktok-due-") }
                ?.toLongOrNull()?.takeIf { it > 0 }
                ?.let { due -> due + 4 * randomDelayMillis(intervalMinutes) }

        internal fun activityDelayMillis(activeMinutes: Long, outsideMinutes: Long, hour: Int, start: Int, end: Int): Long =
            randomDelayMillis(if(hour in start until end) activeMinutes else maxOf(activeMinutes,outsideMinutes))
        // The configured interval is a promise, not a hidden randomized window.
        internal fun randomDelayMillis(intervalMinutes: Long, unit: Double = 0.0): Long =
            intervalMinutes.coerceIn(10, 480) * 60_000L
    }
}
