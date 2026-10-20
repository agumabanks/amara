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
    /** Captured You library exposes the display name, not the handle. Opening its
     * own channel is a read-only identity check, never publication authority. */
    fun ownLibrary(labels:List<String>):Boolean =
        listOf("View channel","Accounts","History","Your videos","You").all { wanted->labels.any{it.equals(wanted,true)} } &&
            !ShortsDispatchGuards.onDetailsScreen(labels) && PostingAccountWarning.reason(labels)==null &&
            labels.none { it in setOf("Choose account","Switch account","Add account","Upload Short","Discard","Save draft") }
    /** A current native library handle is already exact owner-channel evidence.
     * Do not detour through the channel gallery and miss a fast upload transition.
     * Call with Accessibility labels only, never OCR as account authority. */
    fun currentOwnLibrary(labels:List<String>,channel:String):Boolean =
        ownLibrary(labels) && channel.matches(Regex("@[A-Za-z0-9._-]+")) &&
            labels.any { it.equals(channel,true) } &&
            labels.filter { it.matches(Regex("@[A-Za-z0-9._-]+")) }.all { it.equals(channel,true) }

    fun canOpenOwnUploads(labels:List<String>,channel:String,observedChannel:String,observedAt:Long,now:Long):Boolean =
        ownLibrary(labels) && channel.isNotBlank() && channel.equals(observedChannel,true) && observedAt>0 &&
            now>=observedAt && now-observedAt<=180_000 &&
            labels.filter{it.matches(Regex("@[A-Za-z0-9._-]+"))}.all { it.equals(channel,true) }

}
