package co.sanaa.agent.actions

/** Generic avatars locate saved names only; they never establish group membership. */
internal object WhatsAppKnownGroupNames {
    fun visible(descriptions: List<String>, savedNames: Collection<String>): List<String> =
        savedNames.filter { it.isNotBlank() && !WhatsAppTargetMatching.isTruncated(it) }.distinct()
            .filter { name -> descriptions.count { WhatsAppTargetMatching.searchThumbnailMatches(it, name) } == 1 }
}
