package co.sanaa.agent.core.work

/** Only owner-visible choices are accepted; invalid stored values fall back to a safe window. */
object WhatsAppReplyTiming {
    fun normalize(seconds: Int): Int = if (seconds in setOf(0, 30, 60)) seconds else 30

    fun eligibleAt(observedAt: Long, seconds: Int, bypass: Boolean = false): Long {
        if (bypass) return observedAt
        val delayMillis = normalize(seconds) * 1_000L
        return if (observedAt > Long.MAX_VALUE - delayMillis) Long.MAX_VALUE
            else observedAt + delayMillis
    }
}
