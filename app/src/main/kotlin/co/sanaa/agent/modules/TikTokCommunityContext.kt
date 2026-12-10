package co.sanaa.agent.modules

/** Local outage fallback may not assume that every shop sells printing or design. */
object TikTokCommunityContext {
    fun groundedFallback(evidence: String, offerings: List<String>): Boolean {
        if (evidence.isBlank()) return false
        val phrase=Regex("(?i)(?<![\\p{L}\\p{N}])" + Regex.escape(evidence.trim()) + "(?![\\p{L}\\p{N}])")
        return offerings.any { phrase.containsMatchIn(it) }
    }
}
