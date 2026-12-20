package co.sanaa.agent.core.social

import co.sanaa.agent.core.work.IncomingReplyRead

/** A slow read must not become account mismatch evidence or pass newly ready work. */
internal object TikTokCommunityProfileRead {
    // A cold TikTok launch plus the account check can exceed 45s. The cycle
    // still reserves at least 50s for discovery within its original 110s cap.
    const val MAX_READ_MS=60_000L
    sealed class Result<out T> {
        data class Ready<T>(val value:T):Result<T>()
        data object Unreadable:Result<Nothing>()
        data object TimedOut:Result<Nothing>()
        data object Yielded:Result<Nothing>()
    }
    /** Only for optional, read-only navigation. Poll the queue during a cold launch
     * and run the complete schedule check at the boundaries of the observation. */
    suspend fun <T : Any> read(
        priorityReady: () -> Boolean,
        observe: suspend () -> T?,
        budgetMs: Long = MAX_READ_MS,
        queuedPriority: () -> Boolean = priorityReady,
    ): Result<T> {
        require(budgetMs in 1..MAX_READ_MS)
        if (priorityReady()) return Result.Yielded
        return when (val read = IncomingReplyRead.await(budgetMs, queuedPriority, observe)) {
            IncomingReplyRead.Result.Yielded -> Result.Yielded
            IncomingReplyRead.Result.TimedOut -> Result.TimedOut
            is IncomingReplyRead.Result.Ready -> when {
                priorityReady() -> Result.Yielded
                else -> read.value?.let { Result.Ready(it) } ?: Result.Unreadable
            }
        }
    }
}
