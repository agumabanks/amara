package co.sanaa.agent.actions

/** Positional recovery is limited to these two observed read-only navigation controls. */
internal object WhatsAppSearchControl {
    // A tablet rail can also have a second action. Only the exact primary
    // New chat control on a Chats layout can substitute for the phone FAB.
    fun chatsHome(phone: Int, rail: Int, navigationRail: Boolean, chatList: Boolean): Boolean =
        (phone == 1 && rail == 0) || (phone == 0 && rail == 1 && navigationRail && chatList)

    enum class Role { NEW_CHAT, SEARCH }
    data class Bounds(val left:Int,val top:Int,val right:Int,val bottom:Int) {
        fun contains(b:Bounds)=left<=b.left && top<=b.top && right>=b.right && bottom>=b.bottom && b.right>b.left && b.bottom>b.top
    }
    data class Control(val id:String,val label:String,val packageName:String,val window:Int,
        val bounds:Bounds,val visible:Boolean,val enabled:Boolean,val clickable:Boolean)
    fun target(packageName:String,window:Int,viewport:Bounds,composerVisible:Boolean,role:Role,controls:List<Control>):Control? {
        if(packageName!="com.whatsapp" || window<0 || composerVisible) return null
        val id=if(role==Role.NEW_CHAT) "com.whatsapp:id/fab" else "com.whatsapp:id/menuitem_search"
        val label=if(role==Role.NEW_CHAT) "New chat" else "Search"
        return controls.filter { it.id==id && it.label==label && it.packageName==packageName && it.window==window &&
            it.visible && it.enabled && it.clickable && viewport.contains(it.bounds) &&
            (if(role==Role.SEARCH) it.bounds.bottom<=viewport.top+(viewport.bottom-viewport.top)/4
             else it.bounds.left>=viewport.left+(viewport.right-viewport.left)/2 && it.bounds.top>=viewport.top+(viewport.bottom-viewport.top)/2)
        }.singleOrNull()
    }
}
