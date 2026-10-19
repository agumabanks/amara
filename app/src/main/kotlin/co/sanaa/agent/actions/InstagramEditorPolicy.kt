package co.sanaa.agent.actions
/** Observed editor semantics only; caption hints can disappear after Android share prefill. */
internal object InstagramEditorPolicy {
    private val hints=setOf("Write a caption…","Write a caption...","Add a caption…","Add a caption...","Write a caption","Add a caption")
    fun captionEditor(labels:List<String>,field:String?,caption:String):Boolean {
        if(field==null || labels.any { it in setOf("Search","Search accounts","Search music") })return false
        val hint=labels.any { it in hints }
        val finalEditor=labels.any { it in setOf("New post","New reel","Share to","Share") }
        return hint || (finalEditor && caption.isNotBlank() && field==caption)
    }
    fun exactCaption(values:List<String>,caption:String):Boolean = caption.isNotBlank() &&
        values.any { it.replace("\r\n","\n")==caption.replace("\r\n","\n") }
    fun next(labels:List<String>,reel:Boolean):String? = when {
        labels.any { it in setOf("Share","New post","New reel") } -> null
        !reel && "Feed" in labels -> "Feed"
        !reel && "Post" in labels -> "Post"
        reel && "Reel" in labels -> "Reel"
        "Next" in labels -> "Next"
        else -> null
    }
}
