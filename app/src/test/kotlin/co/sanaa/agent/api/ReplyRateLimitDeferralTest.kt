package co.sanaa.agent.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ReplyRateLimitDeferralTest {
    @Test fun replyDefersOnceWithoutSleepingOrLosingProviderWait() = runBlocking {
        val sleeps = mutableListOf<Long>()
        val gateway = ModelGateway(sleeper = { sleeps.add(it) })
        var attempts = 0
        try {
            gateway.execute<String>("sales_reply", "synthetic", false, deferRateLimited = true) {
                attempts++
                ModelGateway.AttemptResult.Failure(
                    ModelResponseException("rate limited", ModelFailureKind.RATE_LIMITED, "sales_reply",
                        validationErrors = listOf("HTTP_429")), 180_000L)
            }
            fail("Expected deferral")
        } catch (e: ModelResponseException) {
            assertEquals(ModelFailureKind.RATE_LIMITED, e.kind)
            assertEquals(180_000L, e.retryAfterMs)
            assertEquals(1, e.attemptCount)
            assertEquals(listOf("HTTP_429"), e.validationErrors)
        }
        assertEquals(1, attempts)
        assertTrue(sleeps.isEmpty())
    }

    @Test fun defaultCallStillUsesItsExistingRetryPath() = runBlocking {
        val sleeps = mutableListOf<Long>()
        val gateway = ModelGateway(sleeper = { sleeps.add(it) })
        var attempts = 0
        val result = gateway.execute<String>("other_stage", "synthetic", false) {
            if (++attempts == 1) ModelGateway.AttemptResult.Failure(
                ModelResponseException("rate limited", ModelFailureKind.RATE_LIMITED), 1000L)
            else ModelGateway.AttemptResult.Success("ok")
        }
        assertEquals("ok", result)
        assertEquals(2, attempts)
        assertEquals(listOf(1000L), sleeps)
    }

    @Test fun missingProviderWaitGetsBoundedQueueDelay() = runBlocking {
        val gateway = ModelGateway(sleeper = { error("Must not sleep") })
        try {
            gateway.execute<String>("sales_reply", "synthetic", false, deferRateLimited = true) {
                ModelGateway.AttemptResult.Failure(ModelResponseException("rate limited", ModelFailureKind.RATE_LIMITED))
            }
            fail("Expected deferral")
        } catch (e: ModelResponseException) {
            assertEquals(60_000L, e.retryAfterMs)
        }
    }
}
