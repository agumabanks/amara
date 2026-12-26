package co.sanaa.agent.core.work

import kotlinx.coroutines.*

/** Only for read-only research/navigation. Never wrap a send or publication. */
object IncomingReplyRead {
    sealed class Result<out T> {
        data class Ready<T>(val value:T):Result<T>()
        object Yielded:Result<Nothing>()
        object TimedOut:Result<Nothing>()
    }
    suspend fun <T> await(timeoutMs:Long,replyReady:()->Boolean,read:suspend ()->T):Result<T> {
        require(timeoutMs>0)
        if(replyReady())return Result.Yielded
        return withTimeoutOrNull(timeoutMs) {
            coroutineScope {
                // Enter the read's cleanup scope before a dispatcher queue can
                // consume the timeout. A cancelled parent must still prevent entry.
                val operation=async(start=CoroutineStart.UNDISPATCHED) {
                    ensureActive()
                    read()
                }
                while(!operation.isCompleted) {
                    if(replyReady()) {
                        operation.cancelAndJoin()
                        return@coroutineScope Result.Yielded
                    }
                    // Return as soon as the read completes, even with less than
                    // one polling interval left on the outer deadline.
                    withTimeoutOrNull(200L) { operation.join() }
                }
                Result.Ready(operation.await())
            }
        } ?: Result.TimedOut
    }
}
