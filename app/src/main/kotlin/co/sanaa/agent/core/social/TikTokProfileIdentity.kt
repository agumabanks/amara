package co.sanaa.agent.core.social

/** Own-profile evidence must include owner-only controls and a unique handle. */
object TikTokProfileIdentity {
    private val handlePattern = Regex("@[A-Za-z0-9._]{2,40}")

    /** Discovery excludes even possible self matches. Own-ad replies must additionally
     * reject an explicit conflicting handle, even when it resembles our display name. */
    fun matchesOwnPost(creator: String, displayName: String, handle: String): Boolean {
        if (!handlePattern.matches(handle)) return false
        val author = creator.trim()
        if (author.startsWith("@")) return handlePattern.matches(author) && author.equals(handle, ignoreCase = true)
        return isOwnCreator(author, displayName, handle)
    }

    /** Feed creators can expose the display name or the handle, with or without @. */
    fun isOwnCreator(creator: String, displayName: String, handle: String): Boolean {
        fun clean(value: String) = java.text.Normalizer.normalize(value.trim(), java.text.Normalizer.Form.NFC)
            .removePrefix("@").trim()
        val actual = clean(creator)
        return actual.isNotBlank() && listOf(displayName, handle).any {
            clean(it).isNotBlank() && actual.equals(clean(it), ignoreCase = true)
        }
    }

    fun hasOwnerControls(labels: List<String>): Boolean =
        (labels.any { it.equals("Edit", true) || it.equals("Edit profile", true) || it.equals("Business Suite", true) } ||
                (labels.any { it.equals("TikTok Studio",true) } && labels.any { it.equals("Profile menu",true) })) &&
            labels.any { it.equals("Followers", true) }

    fun handle(labels: List<String>): String? = handle(labels, emptyList())

    fun handle(labels: List<String>, observedHeaderHandles: List<String>): String? {
        if(!hasOwnerControls(labels)) return null
        val headers = observedHeaderHandles.filter { it.matches(handlePattern) }.distinct()
        // Multiple full header identities are a conflict, never a reason to fall back.
        if (headers.isNotEmpty()) return headers.singleOrNull()
        return labels.distinct().singleOrNull { it.matches(handlePattern) }
    }
}
