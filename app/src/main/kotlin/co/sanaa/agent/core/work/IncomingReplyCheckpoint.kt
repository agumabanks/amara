package co.sanaa.agent.core.work

/** Only call before entering any external-effect runner or publication editor.
 * Existing effects, including uncertain/verified ones, forbid a preparation replay. */
object IncomingReplyCheckpoint {
    private val optionalKinds = setOf(WorkKind.TIKTOK_POST_PUBLISH, WorkKind.TIKTOK_STORY_PUBLISH,
        WorkKind.YOUTUBE_SHORT_PUBLISH, WorkKind.INSTAGRAM_PUBLISH)

    fun yield(item: WorkItem, queue: WorkQueue, hasEffect: (String) -> Boolean): WorkResult? {
        if (item.kind !in optionalKinds || item.payload.optBoolean("owner_command") ||
            hasEffect(item.dedupeKey) || !queue.hasReadyIncomingReply(excludeKeys = setOf(item.dedupeKey))) return null
        return WorkResult(item, WorkStatus.SKIPPED, yieldedBeforeDispatch = true,
            outcomeFacts = listOf("Preparation retained for an incoming WhatsApp inquiry; no dispatch attempted"))
    }

    fun valid(result: WorkResult): Boolean = result.yieldedBeforeDispatch &&
        result.item.kind in optionalKinds && !result.item.payload.optBoolean("owner_command") &&
        result.status == WorkStatus.SKIPPED && result.failure == null
}
