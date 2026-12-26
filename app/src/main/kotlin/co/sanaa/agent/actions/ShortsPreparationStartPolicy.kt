package co.sanaa.agent.actions

/** A distinct upload may start only from a recognizable idle surface. An old
 * editor, active upload or warning is never ours to overwrite or discard. */
internal object ShortsPreparationStartPolicy {
    private val progress=Regex("""(?i)^(?:Uploading(?:\s+[0-9]{1,3}%|\s+[0-9]+\s+videos?|\.\.\.|…)?|Processing(?:\s+(?:[0-9]{1,3}%|video|HD|SD)(?:\s+version)?)?(?:\.\.\.|…)?|Upload\s+(?:pending|queued)|Retry upload|Waiting (?:for|to) upload|[0-9]{1,3}%)$""")
    fun safe(labels:List<String>,editableFields:Int):Boolean = editableFields==0 &&
        PostingAccountWarning.reason(labels)==null &&
        listOf("Home","Subscriptions","You").all { nav -> labels.any { it.equals(nav,true) } } &&
        labels.none { it in setOf("Add details","Add sound","Next","Exit editor","Delete edits?","Discard","Upload Short","Save draft") ||
            progress.matches(it.trim()) }
}
