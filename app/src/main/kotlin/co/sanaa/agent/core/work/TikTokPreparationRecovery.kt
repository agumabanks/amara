package co.sanaa.agent.core.work

/** Retain only an original, account-bound opportunity proved to have no effect.
 * A changed account, upload attempt or uncertain receipt never gets this retry. */
internal object TikTokPreparationRecovery {
    const val UNREADABLE="TikTok own-profile identity remained unreadable after bounded recovery; no post dispatched"
    fun failure(item:WorkItem,reason:String,hasEffect:Boolean,now:Long=System.currentTimeMillis()):WorkResult {
        val delay=60_000L*(item.attempt+1)
        val retry=item.kind==WorkKind.TIKTOK_POST_PUBLISH && reason==UNREADABLE && !hasEffect &&
            item.attempt<2 && item.payload.optString("posting_account").matches(Regex("@[A-Za-z0-9._]{2,40}")) &&
            item.payload.optString("posting_shop").isNotBlank() && (item.deadline==null || item.deadline>now+delay)
        return WorkResult(item,if(retry)WorkStatus.FAILED else WorkStatus.ESCALATED,
            failure=FailureInfo(if(retry)FailureClass.APP_STATE else FailureClass.PRECONDITION_GONE,
                reason,retry,if(retry)delay else null))
    }
    fun retryable(result:WorkResult)=result.item.kind==WorkKind.TIKTOK_POST_PUBLISH &&
        result.status==WorkStatus.FAILED && result.failure?.summary==UNREADABLE &&
        result.failure.recoverable && result.item.attempt<2
}
