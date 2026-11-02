package co.sanaa.agent.api

/** A local preflight, not a provider probe or a reply/delivery claim. */
object ReplyPreparationAvailability {
    data class Blocker(val reason:String,val retryAfterMs:Long?)
    fun blocker(configured:Boolean,rejected:Boolean,waitMs:Long?):Blocker? = when {
        !configured || rejected -> Blocker("No accepted WhatsApp reply credential is available; no chat opened",null)
        waitMs!=null && waitMs>0 -> Blocker("WhatsApp reply credentials are cooling down; no chat opened",waitMs)
        else -> null
    }
}
