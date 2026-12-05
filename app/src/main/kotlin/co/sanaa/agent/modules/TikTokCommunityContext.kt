package co.sanaa.agent.modules

/** Local outage fallback may not assume that every shop sells printing or design. */
object TikTokCommunityContext {
    /** Standalone discovery can use current shop facts before a first publication. */
    fun catalogue(shop: String, handle: String, offerings: List<org.json.JSONObject>, step: Int): org.json.JSONObject? {
        if (shop.isBlank() || !handle.matches(Regex("@[A-Za-z0-9._]{2,40}"))) return null
        val eligible = offerings.filter {
            it.optString("shop_scope") == shop && it.optString("listing_id").isNotBlank() &&
                it.optString("offering_title").isNotBlank() && it.optString("offering_summary").isNotBlank()
        }
        if (eligible.isEmpty()) return null
        val offering = eligible[Math.floorMod(step, eligible.size)]
        return org.json.JSONObject(offering.toString()).put("posting_account", handle)
            .put("caption", offering.getString("offering_summary")).put("context_source", "verified_catalogue")
    }

    fun groundedFallback(evidence: String, offerings: List<String>): Boolean {
        if (evidence.isBlank()) return false
        val phrase=Regex("(?i)(?<![\\p{L}\\p{N}])" + Regex.escape(evidence.trim()) + "(?![\\p{L}\\p{N}])")
        return offerings.any { phrase.containsMatchIn(it) }
    }
}
