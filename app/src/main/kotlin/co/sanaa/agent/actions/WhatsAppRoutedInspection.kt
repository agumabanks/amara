package co.sanaa.agent.actions

/** Read-only recovery. This establishes no original-message or send-session proof. */
internal object WhatsAppRoutedInspection {
    data class Frame(val window:Int,val packageName:String,val exactHeader:Boolean,val draftVisible:Boolean)
    suspend fun <T> read(identity:String,label:String,allowed:()->Boolean,open:suspend ()->Boolean,
        frame:()->Frame?,observe:suspend ()->T?,settle:suspend ()->Unit):T? {
        if(identity.isBlank() || label.isBlank() || !allowed() || !open())return null
        repeat(30) {
            if(!allowed())return null
            val before=frame()
            if(before!=null && before.packageName!="com.whatsapp") {settle();return@repeat}
            if(before!=null && before.window>=0 && before.exactHeader && !before.draftVisible) {
                val value=observe()
                val after=frame()
                return value?.takeIf {allowed() && before==after}
            }
            settle()
        }
        return null
    }
}
