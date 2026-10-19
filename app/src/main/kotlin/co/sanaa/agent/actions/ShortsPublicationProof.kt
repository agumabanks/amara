package co.sanaa.agent.actions

/** Upload-local evidence only. Historical video metadata never certifies a new upload. */
internal class ShortsPublicationProof(
    private val title: String,
    private val channel: String,
    private val visibility: String,
) {
    private var matchingUploadObserved = false

    fun observe(labels: List<String>): Boolean {
        if (title.isBlank() || channel.isBlank() || visibility.isBlank() ||
            ShortsDispatchGuards.onDetailsScreen(labels) || PostingAccountWarning.reason(labels) != null ||
            !ShortsDispatchGuards.publicationMetadataVisible(labels, title, channel, visibility)) {
            matchingUploadObserved = false
            return false
        }
        val uploading = labels.any { it.matches(Regex("(?i)Uploading(?:\\s+[0-9]{1,3}%|\\.{3}|…)?")) }
        if (uploading) {
            matchingUploadObserved = true
            return false
        }
        // Published may describe an older row. Require the explicit upload completion
        // after matching progress observed by this verifier, without leaving its scope.
        return matchingUploadObserved && labels.any { it.equals("Upload complete", true) }
    }
}
