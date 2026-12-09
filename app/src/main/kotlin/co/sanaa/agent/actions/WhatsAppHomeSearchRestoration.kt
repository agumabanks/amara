package co.sanaa.agent.actions

/** Restore navigation chrome only on the observed, full-width Chats list. */
internal object WhatsAppHomeSearchRestoration {
    fun ownerMayRestore(ownerOn:Boolean,ownerActive:Boolean,ownerRequested:Boolean):Boolean =
        ownerOn && (ownerRequested || !ownerActive)

    data class Surface(val packageName:String,val window:Int,val viewport:WhatsAppSearchControl.Bounds,
        val newChatButton:Boolean,val composerVisible:Boolean,val sendVisible:Boolean,val selectorVisible:Boolean)
    data class ChatList(val id:String,val className:String,val window:Int,val bounds:WhatsAppSearchControl.Bounds,
        val visible:Boolean,val enabled:Boolean,val scrollable:Boolean,val chatPhoto:Boolean)

    fun target(surface:Surface,lists:List<ChatList>):ChatList? = with(surface) {
        if(packageName!="com.whatsapp" || window<0 || !newChatButton || composerVisible || sendVisible || selectorVisible) return null
        lists.filter { it.id=="android:id/list" && it.className=="androidx.recyclerview.widget.RecyclerView" &&
            it.window==window && it.visible && it.enabled && it.scrollable && it.chatPhoto && viewport.contains(it.bounds) &&
            it.bounds.right-it.bounds.left >= (viewport.right-viewport.left)/2 &&
            it.bounds.bottom-it.bounds.top >= (viewport.bottom-viewport.top)/3
        }.singleOrNull()
    }
}
