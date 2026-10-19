package co.sanaa.agent.actions
/** A dimmed/cached profile is not the newly imported publication editor. */
internal object InstagramImportPolicy {
    fun ready(packageName:String,rootAvailable:Boolean,labels:List<String>,field:String?,caption:String,reel:Boolean):Boolean {
        if(packageName!=InstagramDeviceSurface.PACKAGE || !rootAvailable)return false
        val editor=InstagramEditorPolicy.captionEditor(labels,field,caption)
        if(!editor && labels.any { it in setOf("Edit profile","Share profile","Professional dashboard","Your dashboard") })return false
        return editor || InstagramEditorPolicy.next(labels,reel)!=null ||
            labels.any { it in setOf("New post","New reel","Share to") }
    }
}
