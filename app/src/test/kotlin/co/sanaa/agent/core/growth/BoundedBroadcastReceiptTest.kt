package co.sanaa.agent.core.growth

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

class BoundedBroadcastReceiptTest {
    @Test fun quickCompletionAcknowledgesOnce() = runBlocking {
        val calls = AtomicInteger()
        val receipt = BoundedBroadcastReceipt(this, 10_000) { calls.incrementAndGet() }
        receipt.finish()
        receipt.finish()
        assertEquals(1, calls.get())
    }
    @Test fun deadlineAcknowledgesWhileWorkerIsBlockedAndLateCompletionDoesNotRepeat() = runBlocking {
        val calls = AtomicInteger()
        val acknowledged = CompletableDeferred<Unit>()
        val blocked = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val worker = launch(Dispatchers.IO) { blocked.complete(Unit); release.await() }
        try {
            blocked.await()
            val receipt = BoundedBroadcastReceipt(this, 1) {
                calls.incrementAndGet(); acknowledged.complete(Unit)
            }
            withTimeout(5_000) { acknowledged.await() }
            assertFalse(worker.isCompleted)
            release.countDown(); worker.join()
            receipt.finish()
            assertEquals(1, calls.get())
        } finally { release.countDown() }
    }
    @Test fun cancellationReleasesTheReceiptInFinally() = runBlocking {
        val acknowledged = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val receipt = BoundedBroadcastReceipt(this, 10_000) {
            calls.incrementAndGet(); acknowledged.complete(Unit)
        }
        val worker = launch {
            try { entered.complete(Unit); awaitCancellation() }
            finally { receipt.finish() }
        }
        entered.await(); worker.cancelAndJoin()
        assertTrue(acknowledged.isCompleted)
        assertEquals(1, calls.get())
    }
}
