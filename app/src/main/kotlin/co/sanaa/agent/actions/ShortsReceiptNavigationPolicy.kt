package co.sanaa.agent.actions

/** Native TS receipt capture: the selected You tab still contains the own-channel
 * Shorts gallery. One explicit up control may return to the library; never back
 * out of an editor/upload or use a different channel as authority. */
internal object ShortsReceiptNavigationPolicy {
    fun canLeaveOwnGallery(labels: List<String>, channel: String): Boolean =
        channel.isNotBlank() && labels.any { it.equals(channel, true) } &&
            labels.filter { it.matches(Regex("@[A-Za-z0-9._-]+")) }.all { it.equals(channel, true) } &&
            listOf("Analytics", "Edit channel", "Home", "Shorts", "Navigate up").all { it in labels } &&
            "Your videos" !in labels && !ShortsDispatchGuards.onDetailsScreen(labels) &&
            PostingAccountWarning.reason(labels) == null &&
            labels.none { it in setOf("Upload", "Upload Short", "Uploading", "Retry", "Save draft", "Discard", "Description") }
}
