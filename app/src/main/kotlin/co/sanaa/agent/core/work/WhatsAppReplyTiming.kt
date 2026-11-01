package co.sanaa.agent.core.work

/** Only owner-visible choices are accepted; invalid stored values fall back to a safe window. */
object WhatsAppReplyTiming {
    /** Preparation overlaps the owner window; only dispatch must wait for it. */
    fun preparationAt(payload: org.json.JSONObject): Long {
        val sendAt = payload.optLong("owner_takeover_at", 0L)
        val observedAt = payload.optLong("inbound_observed_at", 0L)
        return if (payload.optBoolean("prepare_during_owner_window") && payload.optBoolean("inbound") &&
            observedAt > 0 && sendAt >= observedAt) observedAt else sendAt
    }

    fun remainingOwnerWindow(sendAt: Long, now: Long): Long =
        if (sendAt > now && now > 0) sendAt - now else 0L

    fun normalize(seconds: Int): Int = if (seconds in setOf(0, 30, 60)) seconds else 30

    fun eligibleAt(observedAt: Long, seconds: Int, bypass: Boolean = false): Long {
        if (bypass) return observedAt
        val delayMillis = normalize(seconds) * 1_000L
        return if (observedAt > Long.MAX_VALUE - delayMillis) Long.MAX_VALUE
            else observedAt + delayMillis
    }
}
