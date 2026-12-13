package co.sanaa.agent.core.instagram
/** A new preparation episode keeps the original publication idempotency key. */
internal object InstagramPreparationRecoveryPolicy {
    fun publicationKey(base:String)=base
    fun hasPublicationHistory(base:String,receiptKeys:Collection<String>)=
        receiptKeys.any { it==base || it.startsWith("$base:preparation:") }
    fun recoveryKey(base:String,build:Int)="$base:preparation:$build"
    fun proposal(base:String,known:Map<String,String>,hasReceipt:Boolean,build:Int):String? {
        if(hasReceipt)return null
        if(base !in known)return base
        if(known[base]!="COMPLETED")return null
        return recoveryKey(base,build).takeUnless { it in known }
    }
    /** Preparation may renew after cooldown; any publication record forbids renewal. */
    fun renewableProposal(base:String,known:Map<String,String>,hasReceipt:Boolean,build:Int,now:Long,eligibleAt:Long):String? {
        if(hasReceipt)return null
        val episodes=known.filterKeys { it==base || it.startsWith("$base:preparation:") }
        if(episodes.values.any { it!="COMPLETED" })return null
        if(base !in known)return base
        val first=recoveryKey(base,build)
        // Include the original proposal and all prior cooldown renewals for this creative.
        // Another creative can still run. An effect record always overrides preparation recovery.
        if(episodes.size>=4)return null
        if(first !in known)return first
        if(eligibleAt<=0 || now<eligibleAt)return null
        return "$first:retry:$eligibleAt".takeUnless { it in known }
    }
    fun matches(queueKey:String,base:String,build:Int,hasReceipt:Boolean):Boolean =
        queueKey==base || (!hasReceipt && (queueKey==recoveryKey(base,build) ||
            Regex("${Regex.escape(recoveryKey(base,build))}:retry:[0-9]+").matches(queueKey)))
}
