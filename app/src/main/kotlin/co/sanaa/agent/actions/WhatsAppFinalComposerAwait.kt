package co.sanaa.agent.actions

/** Observation only at the final preview boundary. Never advances a picker or taps Send. */
internal object WhatsAppFinalComposerAwait {
    data class Bound<T>(val surface:T,val frame:TikTokSoundSelection.Frame,val composer:WhatsAppMediaStatusFlow.Composer)
    suspend fun <T> read(capture:()->Pair<T,TikTokSoundSelection.Frame>?,permitted:()->Boolean,
        target:String?=null,settle:suspend ()->Unit):Bound<T>? {
        repeat(12) {
            if(!permitted())return null
            val sample=capture()
            if(sample!=null) {
                val frame=sample.second
                if(frame.packageName!="com.whatsapp")return null
                val composer=if(target==null)WhatsAppMediaStatusFlow.composer(frame)
                    else WhatsAppMediaStatusFlow.recipientComposer(frame,target)
                if(composer!=null && permitted())return Bound(sample.first,frame,composer)
                // A readable preview for a different destination is not a transition.
                if(target!=null && WhatsAppMediaStatusFlow.composer(frame)!=null)return null
            }
            settle()
        }
        return null
    }
}
