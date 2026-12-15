package co.sanaa.agent.modules

/** Reserve time for a decision on slow devices, without extending the 180s executor deadline. */
internal class TikTokCommunityBudget(private val startedAt:Long) {
    private var readyAt:Long?=null
    /** Preserve 30 seconds for a decision and 40 for staging/verification. */
    fun discoveryAllowance(now:Long, slow:Boolean):Long =
        (110_000L-(now-startedAt).coerceAtLeast(0L)).coerceIn(0L,if(slow) 80_000L else 55_000L)
    // Claiming a reconciliation starts its six-hour cooldown. Only take it
    // when the full 45s read still leaves 45s for fresh discovery.
    fun canReconcile(now:Long) = (now-startedAt).coerceAtLeast(0L)<=20_000L
    fun discoveryReady(now:Long) { if(readyAt==null) readyAt=now }
    fun remaining(now:Long):Long = minOf(
        (140_000L-(now-startedAt).coerceAtLeast(0L)).coerceAtLeast(0L),
        readyAt?.let { (60_000L-(now-it).coerceAtLeast(0L)).coerceAtLeast(0L) } ?: 60_000L)
    fun exhausted(now:Long)=remaining(now)==0L
    fun modelAllowance(now:Long)=minOf(20_000L,remaining(now))
}
