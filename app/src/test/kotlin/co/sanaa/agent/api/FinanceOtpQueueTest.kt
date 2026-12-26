package co.sanaa.agent.api
import co.sanaa.agent.core.TaskQueue
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class FinanceOtpQueueTest {
    @Test fun busyPhoneRefusesOtpReadinessAndReleasesAfterFailure() = runBlocking {
        val queue=TaskQueue()
        val held=CompletableDeferred<Unit>()
        val release=CompletableDeferred<Unit>()
        val work=launch { queue.withExclusiveDeviceAction { held.complete(Unit);release.await() } }
        held.await()
        assertNull(queue.tryWithExclusiveDeviceAction { error("Busy phone must not claim an OTP") })
        release.complete(Unit);work.join()
        assertEquals(true,queue.tryWithExclusiveDeviceAction { true })
        try { queue.tryWithExclusiveDeviceAction<Boolean> { throw IllegalStateException("test") } } catch(_:IllegalStateException) {}
        assertEquals(true,queue.tryWithExclusiveDeviceAction { true })
    }
}
