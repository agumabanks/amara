package co.sanaa.agent.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** One bounded backup job at a time, independent of the device execution lane. */
class BackgroundSyncRunner(private val scope: CoroutineScope, private val budgetMs: Long = 120_000L) {
    private var active: Job? = null

    @Synchronized fun request(onFailure: (Throwable) -> Unit = {}, block: suspend () -> Unit): Boolean {
        if (active?.isCompleted == false) return false
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try { withTimeoutOrNull(budgetMs) { block() } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { onFailure(error) }
        }
        active = job
        job.start()
        return true
    }
}
