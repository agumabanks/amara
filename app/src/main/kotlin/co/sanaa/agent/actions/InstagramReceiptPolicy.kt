package co.sanaa.agent.actions
/** Unrelated failure rows are observations, not evidence about this upload. */
internal object InstagramReceiptPolicy {
    fun verified(completed:Boolean,captionExact:Boolean,accountExact:Boolean,editorVisible:Boolean,afterDispatch:Boolean,
        currentUploadProgressObserved:Boolean=false,ownPublishedControls:Boolean=false,uploadingNow:Boolean=false)=
        !uploadingNow && (completed || (currentUploadProgressObserved && ownPublishedControls)) &&
            captionExact && accountExact && !editorVisible && afterDispatch
    private val progress=Regex("Sharing(?: to Reels)?(?:[.… •:]+)([0-9]{1,3}(?:[.,][0-9]{1,2})?)[ \\p{Z}]*%")
    fun uploading(labels:List<String>)=labels.any { label ->
        progress.matchEntire(label.trim().replace('\u00a0',' ').replace('\u202f',' '))?.groupValues?.get(1)
            ?.replace(',','.')?.toDoubleOrNull()?.let { it in 0.0..100.0 }==true
    }
}
