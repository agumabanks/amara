package co.sanaa.agent.core.shorts
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
/** Both receipt-only workers run in the app process. Serialize journal finalization. */
internal object YouTubeReceiptRecoveryLock {
    private val mutex=Mutex()
    suspend fun <T> serialized(block:suspend ()->T):T=mutex.withLock { block() }
}
