package co.sanaa.agent.actions

/** A contact selector may be searchable while its contact rows are still loading. */
internal object WhatsAppContactPickerReadiness {
    data class Surface(val packageName:String,val window:Int,val searchReady:Boolean,
        val newGroupRow:Boolean,val selectorLayout:Boolean,val selectorTitle:Boolean,
        val composerVisible:Boolean=false,val sendVisible:Boolean=false)
    fun ready(surface:Surface):Boolean = with(surface) {
        packageName=="com.whatsapp" && window>=0 && searchReady && !composerVisible && !sendVisible &&
            (newGroupRow || (selectorLayout && selectorTitle))
    }
}
