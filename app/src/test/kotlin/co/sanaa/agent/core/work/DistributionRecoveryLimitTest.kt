package co.sanaa.agent.core.work

import org.junit.Assert.*
import org.junit.Test

class DistributionRecoveryLimitTest {
    private fun item(domain: Domain, kind: WorkKind) = WorkItem("slot", domain, kind,
        baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 1)

    @Test fun fourthFailureStopsEvenWhenProviderSuppliesAnotherRetryTime() {
        for (work in listOf(item(Domain.WHATSAPP, WorkKind.WA_BROADCAST),
            item(Domain.WHATSAPP, WorkKind.WA_FOLLOWUP), item(Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH))) {
            assertFalse(WorkExecutor.recoveryExhausted(work, 3))
            assertTrue(WorkExecutor.recoveryExhausted(work, 4))
        }
        assertTrue(WorkExecutor.recoveryExhausted(item(Domain.SOKO, WorkKind.SOKO_AUDIT), 4))
    }

    @Test fun everyDomainEndsRecoveryByFourthFailedAttempt() {
        for (domain in Domain.values()) for (kind in WorkKind.values()) {
            val task=item(domain,kind)
            assertFalse(WorkExecutor.recoveryExhausted(task,3))
            assertTrue(WorkExecutor.recoveryExhausted(task,4))
            assertTrue(WorkExecutor.recoveryExhausted(task,5))
        }
    }

    @Test fun reopeningInboundContextDoesNotCreateThreeMoreAttempts() {
        val reply = item(Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND)
        assertFalse(WorkExecutor.recoveryExhausted(reply, 1))
        reply.payload.put("context_recovery_count", 1)
        assertTrue(WorkExecutor.recoveryExhausted(reply, 1))
    }
}
