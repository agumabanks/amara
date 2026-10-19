package co.sanaa.agent.modules

/** A success toast alone cannot identify the published Story, its account, or its content. */
object TikTokStoryPublicationRule {
    fun matches(pkg: String, labels: List<String>, caption: String, account: String,
                editable: Boolean, attemptedAt: Long, now: Long): Boolean {
        if (pkg != "com.zhiliaoapp.musically" || editable || caption.isBlank() ||
            !account.matches(Regex("@[A-Za-z0-9._-]{2,100}")) || attemptedAt<=0 ||
            now<attemptedAt || now-attemptedAt>120_000) return false
        val normalized=labels.map { co.sanaa.agent.core.ContentHashing.normalize(it) }
        val own=normalized.any { it in setOf("your story","my story") }
        val handle=labels.any { it.trim().equals(account,true) }
        val content=normalized.any { it.contains(co.sanaa.agent.core.ContentHashing.normalize(caption)) }
        val composer=normalized.any { it in setOf("next","post","add sound") }
        return own && handle && content && !composer
    }
}
