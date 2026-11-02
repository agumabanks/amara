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
                val operation=async {read()}
                while(!operation.isCompleted) {
                    if(replyReady()) {
                        operation.cancelAndJoin()
                        return@coroutineScope Result.Yielded
                    }
                    delay(200)
                }
                Result.Ready(operation.await())
            }
        } ?: Result.TimedOut
    }
}
