package co.sanaa.agent.actions
/** Unrelated failure rows are observations, not evidence about this upload. */
internal object InstagramReceiptPolicy {
    fun verified(completed:Boolean,captionExact:Boolean,accountExact:Boolean,editorVisible:Boolean,afterDispatch:Boolean,
        currentUploadProgressObserved:Boolean=false,ownPublishedControls:Boolean=false)=
        (completed || (currentUploadProgressObserved && ownPublishedControls)) &&
            captionExact && accountExact && !editorVisible && afterDispatch
    fun uploading(labels:List<String>)=labels.any { label ->
        label.trim().matches(Regex("Sharing to Reels.*[0-9]+(?:\\.[0-9]+)?%")) ||
            label.trim().matches(Regex("Sharing.*[0-9]+(?:\\.[0-9]+)?%"))
    }
}
