package co.sanaa.agent.core.work

/** Explicit preparation checkpoints only. An existing effect forbids a replay. */
object IncomingReplyCheckpoint {
    internal const val REVIEW_REASON = "Priority handoff lacked proven pre-dispatch ownership; inspect the existing effect before retry"

    private val optionalKinds = setOf(WorkKind.TIKTOK_POST_PUBLISH, WorkKind.TIKTOK_STORY_PUBLISH,
        WorkKind.YOUTUBE_SHORT_PUBLISH, WorkKind.INSTAGRAM_PUBLISH)
    internal fun group(item:WorkItem):Boolean = item.kind==WorkKind.WA_BROADCAST &&
        item.payload.optString("group_id").isNotBlank() && item.payload.optString("group_target").isNotBlank()
    fun promotional(item:WorkItem):Boolean = item.kind in optionalKinds || item.kind==WorkKind.WA_BROADCAST &&
        (item.payload.optString("group_target").isNotBlank() || item.payload.optBoolean("status_media"))

    fun yield(item: WorkItem, queue: WorkQueue, hasEffect: (String) -> Boolean): WorkResult? {
        val ownerFreshStatus = item.kind == WorkKind.WA_BROADCAST && item.payload.optBoolean("status_media") &&
            item.payload.optBoolean("owner_fresh_status") && item.payload.optBoolean("owner_command")
        if (!promotional(item) || hasEffect(item.dedupeKey)) return null
        val waiting = if (group(item)) queue.hasPriorityIncomingReply(excludeKeys = setOf(item.dedupeKey))
            else queue.hasReadyIncomingReply(excludeKeys = setOf(item.dedupeKey),
                afterCreatedAt = item.createdAt.takeIf { ownerFreshStatus })
        if (!waiting) return null
        return handoff(item)
    }
    private fun handoff(item:WorkItem)=WorkResult(item, WorkStatus.SKIPPED, yieldedBeforeDispatch = true,
        outcomeFacts = listOf("Preparation retained for an incoming WhatsApp inquiry; no dispatch attempted"))

    /** Used by the renderer's existing cooperative callback, never inside an editor. */
    fun check(item:WorkItem,queue:WorkQueue,hasEffect:(String)->Boolean) {
        yield(item,queue,hasEffect)?.let {throw PreparationInterrupted(it)}
    }
    /** Rendering may call every frame; one bounded queue read per quarter second. */
    fun monitor(item:WorkItem,queue:WorkQueue,now:()->Long={android.os.SystemClock.elapsedRealtime()},
        hasEffect:(String)->Boolean):()->Unit {
        var last:Long?=null
        return { val at=now();if(last==null || at-last!!>=250L) {last=at;check(item,queue,hasEffect)} }
    }
    class PreparationInterrupted internal constructor(val result:WorkResult):
        kotlinx.coroutines.CancellationException("Preparation yielded to an incoming WhatsApp inquiry")

    fun valid(result: WorkResult): Boolean = result.yieldedBeforeDispatch && promotional(result.item) &&
        result.status == WorkStatus.SKIPPED && result.failure == null
}
