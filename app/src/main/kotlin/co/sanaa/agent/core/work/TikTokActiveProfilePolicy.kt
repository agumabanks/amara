package co.sanaa.agent.core.work

/** A fresh native own-profile observation chooses only NEW preparation.
 * Existing content, schedule slots and publication transactions keep their destination. */
internal object TikTokActiveProfilePolicy {
    fun valid(handle:String)=handle.matches(Regex("@[A-Za-z0-9._]{2,40}"))
    fun canObserve(ownerOn:Boolean,enabled:Boolean,userActive:Boolean,shop:String,storedShop:String)=
        ownerOn && enabled && !userActive && shop.isNotBlank() && shop==storedShop
    fun mayBindNewWork(hasTransaction:Boolean,hasContent:Boolean,hasDailyPlan:Boolean)=
        !hasTransaction && !hasContent && !hasDailyPlan
    fun legacyReceiptBlocks(target:String,storedContentHash:String,newContentHash:String,noRetry:Boolean,legacyTarget:String="tiktok")=
        target.equals(legacyTarget,true) && storedContentHash==newContentHash && noRetry
    fun sameProfile(first:String,second:String)=valid(first) && valid(second) && first.equals(second,true)
}
