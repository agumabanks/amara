package co.sanaa.agent.actions

/** Read-only recovery. This establishes no original-message or send-session proof. */
internal object WhatsAppRoutedInspection {
    data class Frame(val window:Int,val packageName:String,val exactHeader:Boolean,val draftVisible:Boolean,val atLatest:Boolean=true)
    suspend fun <T> read(identity:String,label:String,allowed:()->Boolean,open:suspend ()->Boolean,
        frame:()->Frame?,observe:suspend ()->T?,settle:suspend ()->Unit,
        toLatest:suspend ()->Boolean={false}):T? {
        if(identity.isBlank() || label.isBlank() || !allowed() || !open())return null
        var moved=false
        repeat(30) {
            if(!allowed())return null
            val before=frame()
            if(before!=null && before.packageName!="com.whatsapp") {settle();return@repeat}
            if(before!=null && before.window>=0 && before.exactHeader && !before.draftVisible) {
                if(!before.atLatest) {
                    if(!moved) {
                        if(!toLatest())return null
                        moved=true
                    }
                    settle();return@repeat
                }
                val value=observe()
                val after=frame()
                return value?.takeIf {allowed() && before==after}
            }
            settle()
        }
        return null
    }
}
