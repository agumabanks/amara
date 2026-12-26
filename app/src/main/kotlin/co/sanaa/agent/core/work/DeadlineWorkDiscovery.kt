package co.sanaa.agent.core.work

import kotlinx.coroutines.CancellationException

/** Admission only. Existing source/queue/dispatch guards remain authoritative. */
object DeadlineWorkDiscovery {
    /** Owner handover admission only: deadline sources are local and never open apps.
     * All queued work remains pending while the real owner-active snapshot holds execution. */
    suspend fun refreshForOwnerNotice(queue:WorkQueue,sources:List<WorkSource>,snapshot:WorldSnapshot) {
        if(snapshot.ownerActive) refresh(queue,sources,snapshot.copy(ownerActive=false))
    }

    suspend fun refresh(queue: WorkQueue, sources: List<WorkSource>, snapshot: WorldSnapshot,
        replyReady: () -> Boolean = { queue.hasReadyIncomingReply() }) {
        if (snapshot.ownerActive || snapshot.quietHours) return
        for (source in sources) {
            if (replyReady()) return
            try {
                (AmaraWorkLoop.boundedProposal { source.proposeDeadlineWork(snapshot) }
                    ?: throw IllegalStateException("Deadline source exceeded its proposal budget")).filter { it.kind in setOf(
                    WorkKind.TIKTOK_POST_PUBLISH, WorkKind.YOUTUBE_SHORT_PUBLISH) &&
                    ((it.deadline != null && it.payload.optString("daily_slot").isNotBlank()) ||
                        (it.kind == WorkKind.TIKTOK_POST_PUBLISH && it.dedupeKey.matches(Regex("tiktok-due-[0-9]+")) &&
                            it.payload.optString("posting_account").isNotBlank() && it.payload.optString("posting_shop").isNotBlank()))
                }.forEach(queue::offer)
                queue.sourceRecovered("deadline:${source.domain}:${source.javaClass.simpleName}")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                queue.sourceFailed("deadline:${source.domain}:${source.javaClass.simpleName}", error)
            }
        }
    }
}
