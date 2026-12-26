package co.sanaa.agent.actions

/** Grid position is not recency: up to three pinned posts may precede a new post.
 * Read only a bounded own-account grid; a tap or unrelated caption is never proof. */
internal object TikTokPublicationSearch {
    const val MAX_CANDIDATES = 6
    /** Pinned tiles are retained, but cannot serve as evidence for a new upload. */
    fun pinned(labels:List<String>):Boolean=labels.any {
        it.trim().equals("Pinned",true) || it.trim().equals("Pinned post",true)
    }
    fun accountMatches(observed: String, expected: String): Boolean {
        fun clean(value: String) = value.trim().removePrefix("@")
        val actual = clean(observed)
        return actual.matches(Regex("[A-Za-z0-9._]{2,40}")) &&
            (expected.isBlank() || actual.equals(clean(expected), true))
    }
}

internal suspend fun findTikTokPublishedPost(
    openPost: suspend (Int) -> Boolean,
    matchesCurrent: () -> Boolean,
    navigationAllowed: () -> Boolean,
): Boolean {
    for (index in 0 until TikTokPublicationSearch.MAX_CANDIDATES) {
        if (!navigationAllowed() || !openPost(index) || !navigationAllowed()) return false
        if (matchesCurrent()) return true
    }
    return false
}
