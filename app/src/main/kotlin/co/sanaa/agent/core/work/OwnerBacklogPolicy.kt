package co.sanaa.agent.core.work

object OwnerBacklogPolicy {
    fun retireWork(status: String, createdAt: Long, cutoff: Long, notBefore: Long, now: Long,
        futureSlot: Boolean, activeEffect: Boolean): Boolean =
        status in setOf("NEEDS_REVIEW", "PENDING") && createdAt < cutoff && !activeEffect &&
            (status == "NEEDS_REVIEW" || notBefore <= now && !futureSlot)
}
