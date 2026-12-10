package co.sanaa.agent.core.growth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** A read-only diagnostic may outlive Android's broadcast response window. */
class BoundedBroadcastReceipt(scope: CoroutineScope, timeoutMillis: Long = 8_000, private val acknowledge: () -> Unit) {
    private val acknowledged = AtomicBoolean(false)
    private val deadline = scope.launch { delay(timeoutMillis); acknowledgeOnce() }
    private fun acknowledgeOnce() {
        if (acknowledged.compareAndSet(false, true)) acknowledge()
    }
    fun finish() {
        deadline.cancel()
        acknowledgeOnce()
    }
}
