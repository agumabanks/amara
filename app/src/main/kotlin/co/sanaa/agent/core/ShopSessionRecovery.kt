package co.sanaa.agent.core

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Called only inside an admitted screen session. Reopening Terminal is a read-only recovery. */
class ShopSessionRecovery<T>(
    private val read: suspend () -> T,
    private val reopen: suspend () -> Boolean,
    private val settle: suspend () -> Unit,
    private val awaitRenewal: (suspend () -> T?)? = null,
) {
    suspend fun ensure(): T {
        // Provider calls can block without suspending. A timeout or owner stop
        // during one must not start a launch or hand a result to the next step.
        val job = currentCoroutineContext()
        job.ensureActive()
        try { return read().also { job.ensureActive() } } catch(cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch(_: Exception) { /* The foreground app can restore its existing authenticated publisher. */ }
        job.ensureActive()
        check(reopen()) { "Terminal session recovery could not open the installed app; no business action attempted" }
        var failure: Exception? = null
        repeat(3) {
            job.ensureActive()
            settle()
            job.ensureActive()
            try { return read().also { job.ensureActive() } } catch(cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch(error: Exception) { failure=error }
        }
        job.ensureActive()
        awaitRenewal?.invoke()?.let { job.ensureActive(); return it }
        throw IllegalStateException("Terminal session still unavailable after reopening; open Terminal and complete sign-in or shop selection. No business action attempted.",failure)
    }
}
