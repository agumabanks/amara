package co.sanaa.agent.modules

/** Reserve time for a decision on slow devices, without extending the 180s executor deadline. */
internal class TikTokCommunityBudget(private val startedAt:Long) {
    private var readyAt:Long?=null
    fun discoveryReady(now:Long) { if(readyAt==null) readyAt=now }
    fun remaining(now:Long):Long = minOf(
        (140_000L-(now-startedAt).coerceAtLeast(0L)).coerceAtLeast(0L),
        readyAt?.let { (60_000L-(now-it).coerceAtLeast(0L)).coerceAtLeast(0L) } ?: 60_000L)
    fun exhausted(now:Long)=remaining(now)==0L
    fun modelAllowance(now:Long)=minOf(20_000L,remaining(now))
}
