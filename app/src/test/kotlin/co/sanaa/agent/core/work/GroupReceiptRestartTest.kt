package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GroupReceiptRestartTest {
    @Test fun pendingGroupAt1259RemainsLockedAt1304AndAfterMidnight(): Unit = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val pendingAt = ZonedDateTime.parse("2026-12-19T12:59:32+03:00").toInstant().toEpochMilli()
        val cutoff = ZonedDateTime.parse("2026-12-20T00:00:00+03:00").toInstant().toEpochMilli()
        val pending = SideEffectTransaction("pending-chat", CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            "Test group", ContentHashing.hash("Test offer"), null, SideEffectState.VERIFICATION_PENDING,
            pendingAt - 18000, pendingAt, "Waiting for proof")
        // Synthetic distribution from the two audit cohorts. No production work references.
        val unknown = mapOf(
            CapabilityIds.POST_WHATSAPP_GROUP_STATUS to 42, CapabilityIds.BROADCAST_GROUP_WHATSAPP to 7,
            CapabilityIds.POST_TIKTOK_STORY to 23, CapabilityIds.POST_TIKTOK to 3,
            CapabilityIds.TIKTOK_PUBLIC_COMMENT to 1, CapabilityIds.POST_INSTAGRAM to 7,
            CapabilityIds.NOTIFY_OWNER_WHATSAPP to 2
        ).flatMap { (capability, count) ->
            List(count) { i -> pending.copy(idempotencyKey = "held-$capability-$i",
                capability = capability, state = SideEffectState.UNCERTAIN, target = "Target $i") }
        }
        var sends = 0
        suspend fun attempt(memory: AmaraMemory, key: String, now: Long) =
            SideEffectRunner(SideEffectLedger.from(memory)) { now }.execute(
                pending.capability, key, pending.target, "Test offer",
                act = { sends++; true }, verify = { error("No verification by replay") })
        AmaraMemory(ctx).use { memory ->
            (unknown + pending).forEach { assertTrue(memory.upsertSideEffectTransaction(it)) }
            assertTrue(attempt(memory, pending.idempotencyKey, pendingAt + 295000) is SideEffectOutcome.Uncertain)
            assertEquals(pending, memory.findSideEffectTransaction(pending.idempotencyKey))
            assertEquals(7, NightlyDoctorCleanup.previousDayUnknownGroupEffects(memory.allSideEffectTransactions(), cutoff).size)
        }
        AmaraMemory(ctx).use { memory ->
            memory.markOrphanedTransactionsUncertain()
            val held = memory.allSideEffectTransactions()
            assertEquals(86, held.size)
            assertTrue(held.all { it.state == SideEffectState.UNCERTAIN })
            assertTrue(held.containsAll(unknown))
            val recovered = held.single { it.idempotencyKey == pending.idempotencyKey }
            assertEquals(pending.evidence, recovered.evidence)
            // Use a later synthetic midnight even on a host with a different wall clock.
            val nextDay = maxOf(cutoff, recovered.updatedAt + 1)
            val archived = NightlyDoctorCleanup.previousDayUnknownGroupEffects(held, nextDay)
            assertEquals(8, OwnerBacklogArchive(ctx).retire(archived, nextDay, nextDay + 1))
            assertTrue(attempt(memory, pending.idempotencyKey, nextDay + 2) is SideEffectOutcome.Uncertain)
            assertTrue(attempt(memory, "new-period", nextDay + 2) is SideEffectOutcome.Rejected)
            assertEquals(held.toSet(), memory.allSideEffectTransactions().toSet())
            assertEquals(0, sends)
            val statuses = GroupStatusSchedule.read(memory, "Target 0")
            assertEquals(1, statuses.attempts.size)
            assertEquals("UNCERTAIN", statuses.attempts.single().state)
            assertTrue(statuses.next(180) > pendingAt)
        }
    }
}
