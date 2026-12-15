package co.sanaa.agent.core.social

import kotlinx.coroutines.withTimeoutOrNull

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
    suspend fun <T:Any> read(priorityReady:()->Boolean, observe:suspend ()->T?, budgetMs:Long=MAX_READ_MS):Result<T> {
        require(budgetMs in 1..MAX_READ_MS)
        if(priorityReady()) return Result.Yielded
        return withTimeoutOrNull(budgetMs) {
            val value=observe()
            if(priorityReady()) Result.Yielded else value?.let { Result.Ready(it) } ?: Result.Unreadable
        } ?: Result.TimedOut
    }
}
