package co.sanaa.agent.core.market

/** Prioritize evidence gaps and least recently tried offerings rather than one
 * time-modulo catalogue item. A failed query does not monopolize the next cycle. */
internal object MarketResearchPlan {
    data class Candidate(val id: String,val title: String,val comparableOffers: Int,val lastAttemptAt: Long)
    fun select(candidates: List<Candidate>, limit: Int=2): List<Candidate> = candidates
        .distinctBy { it.id }.filter { it.title.isNotBlank() }
        .sortedWith(compareBy<Candidate> { if(it.comparableOffers<3) 0 else 1 }.thenBy { it.lastAttemptAt }.thenBy { it.id })
        .take(limit.coerceIn(1,2))
    fun query(title: String): String = title.trim().take(120).trim()
}
