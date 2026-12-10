package co.sanaa.agent.actions
/** Match one complete visible published value, never joined fragments or an editor. */
internal object InstagramPublicationCaptionPolicy {
    data class Node(val text:String?,val description:String?,val visible:Boolean,val editable:Boolean)
    fun exact(nodes:List<Node>,caption:String):Boolean = caption.isNotBlank() && nodes.any {
        it.visible && !it.editable && InstagramEditorPolicy.exactCaption(
            listOfNotNull(it.text,it.description),caption)
    }
}
