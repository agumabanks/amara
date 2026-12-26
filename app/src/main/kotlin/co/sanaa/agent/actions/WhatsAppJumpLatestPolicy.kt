package co.sanaa.agent.actions

/** Recognition of a single read-only navigation control, never delivery evidence. */
internal object WhatsAppJumpLatestPolicy {
    data class Control(val id:String,val packageName:String,val description:String,
        val visible:Boolean,val enabled:Boolean,val clickable:Boolean)
    fun allowed(exactThread:Boolean,ownerOn:Boolean,ownerActive:Boolean,controls:List<Control>):Boolean {
        if(!exactThread || !ownerOn || ownerActive || controls.size!=1) return false
        val c=controls.single()
        return c.id=="com.whatsapp:id/scroll_bottom" && c.packageName=="com.whatsapp" &&
            c.description=="Go to most recent message" && c.visible && c.enabled && c.clickable
    }
}
