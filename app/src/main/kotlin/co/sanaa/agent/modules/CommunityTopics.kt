package co.sanaa.agent.modules

import org.json.JSONObject

/** Search suggestions are derived from the published offering; they are research, not commercial claims. */
object CommunityTopics {
    fun topics(context: JSONObject): List<String> {
        val title = context.optString("offering_title").replace(Regex("\\s+"), " ").trim()
        if (title.isBlank()) return emptyList()
        // Generic catalogue copy can mention unrelated services. The verified
        // offering title determines the audience; match words rather than "sign" in "design".
        fun named(pattern: String)=Regex("\\b(?:$pattern)\\b",RegexOption.IGNORE_CASE).containsMatchIn(title)
        val concise=title.split(Regex("\\s+")).take(4).joinToString(" ").take(60).trim()
        val related = when {
            named("tabards?|uniforms?|workwear") -> listOf("staff uniforms small business", "team workwear branding", "branded uniforms local businesses")
            named("annual reports?") -> listOf("annual report layout", "business report design", "company publication design")
            named("stamps?") -> listOf("business paperwork stamps", "small business packaging stamps", "office document organisation")
            named("business cards?|branding|logos?") -> listOf("small business branding", "business networking cards", "brand identity design")
            named("signs?|signage|banners?|posters?") -> listOf("shop signage design", "retail shop displays", "business event branding")
            named("printing|brochures?|flyers?") -> listOf("small business print design", "business flyers", "product packaging design")
            else -> listOf(concise, "$concise business")
        }
        return (listOf(title) + related).map { it.take(80).trim() }.filter { it.isNotBlank() }.distinct().take(4)
    }
    fun scopeMatches(context: JSONObject, shop: String, handle: String): Boolean =
        context.optString("shop_scope") == shop && context.optString("posting_account").equals(handle, true) &&
            context.optString("listing_id").isNotBlank() && context.optString("caption").isNotBlank()
    fun fixedImminent(enabled: Boolean, mode: String, due: Long, now: Long): Boolean =
        enabled && mode == "fixed" && due > 0 && due in (now - 240_000L)..(now + 240_000L)
}
