package co.sanaa.agent.core.shorts

/** YouTube-only policy: source text/media for other platforms is never mutated. */
internal object YouTubeLinkPolicy {
    const val ARTWORK_REVISION = "youtube-link-free-v2"
    private const val ROOT = "https://soko24.co"
    private val url = Regex(
        """(?i)(?:[a-z][a-z0-9+.-]*://|www\.)[^\s<>]+|(?:[0-9]{1,3}\.){3}[0-9]{1,3}(?::[0-9]+)?(?:[/?#][^\s<>]*)?|(?:[\p{L}\p{N}](?:[\p{L}\p{N}-]*[\p{L}\p{N}])?\.)+(?:[\p{L}]{2,63}|xn--[\p{L}\p{N}-]+)(?::[0-9]+)?(?:[/?#][^\s<>]*)?""")
    enum class Surface { TITLE, DESCRIPTION, SHORTS_CAPTION, PINNED_COMMENT, COMMENT }

    fun clean(text: String, surface: Surface, linksEnabled: Boolean = false): String {
        val hadLink = url.containsMatchIn(text)
        val stripped = text.replace(url, "").lines()
            .filterNot { it.trim().matches(Regex("(?i)(?:book|product details|shop|link)\\s*:\\s*")) }
            .joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
        val description = surface == Surface.DESCRIPTION || surface == Surface.SHORTS_CAPTION
        val cta = if (description && !stripped.contains("search Soko 24", true)) "Search Soko 24 for details." else ""
        return listOf(stripped, cta, if (description && linksEnabled && hadLink) ROOT else "")
            .filter { it.isNotBlank() }.joinToString("\n")
    }

    /** Only generated text is sanitized; image pixels still need independent media review. */
    fun artwork(ad:co.sanaa.agent.modules.AmaraAdSpec):co.sanaa.agent.modules.AmaraAdSpec {
        fun text(value:String)=clean(value,Surface.TITLE)
        val motion=requireNotNull(ad.motion) { "Current portrait artwork required" }
        require(motion.version==co.sanaa.agent.modules.AmaraMotionPlan.CONVERSION_VERSION && ad.aspect=="portrait")
        val headline=text(ad.headline);val brand=text(ad.brand)
        require(headline.isNotBlank() && brand.isNotBlank()) { "Artwork identity is missing after URL removal" }
        val price = if (ad.studio?.optBoolean("showPrice", true) == false) ""
            else text(ad.price).ifBlank { "Ask for a quote" }
        return ad.copy(headline=headline,brand=brand,price=price,
            motion=motion.copy(hook=text(motion.hook).ifBlank { headline },
                detail=text(motion.detail).ifBlank { "Ask us for details." },
                question=text(motion.question).ifBlank { "What would you like to know?" }),youtubeLinkFree=true)
    }

    fun allowed(title: String, description: String, linksEnabled: Boolean, comment: String = ""): Boolean {
        if (url.containsMatchIn(title) || url.containsMatchIn(comment)) return false
        val links = url.findAll(description).map { it.value }.toList()
        return if (!linksEnabled) links.isEmpty() else links.size <= 1 && links.all { it == ROOT }
    }
}
