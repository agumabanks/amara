package co.sanaa.agent.actions
/** Destinations come from the installed package's SEND handlers, never coordinates. */
internal object InstagramShareTargetPolicy {
    data class Candidate(val packageName:String,val activity:String,val label:String,val enabled:Boolean,val exported:Boolean)
    fun choose(candidates:List<Candidate>,reel:Boolean):Candidate? {
        val observed=if(reel)"com.instagram.share.handleractivity.ReelShareHandlerActivity"
            else "com.instagram.share.handleractivity.ShareHandlerActivity"
        val label=if(reel)"Reels" else "Feed"
        return candidates.filter { it.packageName==InstagramDeviceSurface.PACKAGE && it.enabled && it.exported &&
            (it.label.trim()==label || it.activity==observed) }
            .distinctBy { it.activity }.singleOrNull()
    }
}
