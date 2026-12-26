package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk = [28])
class WhatsAppActionAccountingTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    @Before fun reset() { context.deleteDatabase("amara_safety.db"); context.deleteDatabase("amara_work_queue.db") }
    private fun item(key: String, kind: WorkKind, payload: JSONObject = JSONObject(), value: Double = 100.0, created: Long = 1000) =
        WorkItem(key, Domain.WHATSAPP, kind, payload, value, urgencyHalfLifeHours = 1.0,
            estimatedScreenSeconds = 30, requires = setOf(Capability.CONSENT_TIER_2), createdAt = created)

    @Test fun ownerAnsweredChecksLeaveSessionCapacityButThreeActualActionsStillBlock() {
        SafetyGovernor(context).use { governor ->
            val incoming = item("incoming", WorkKind.WA_REPLY_INBOUND)
            val checks = List(3) { WorkResult(incoming, WorkStatus.DONE, noExternalAction = true) }
            checks.forEach(governor::recordExecution)
            val status = item("status", WorkKind.WA_BROADCAST, JSONObject().put("status_media", true))
            assertTrue(governor.isAllowed(incoming, 0, checks.count { it.consumesExternalAction }).allowed)
            assertTrue(governor.isAllowed(status, 0, checks.count { it.consumesExternalAction }).allowed)
            val sends = List(3) { WorkResult(incoming, WorkStatus.DONE) }
            sends.forEach(governor::recordExecution)
            assertEquals("Session external action limit reached (3)",
                governor.isAllowed(status, 0, (checks + sends).count { it.consumesExternalAction }).reason)
        }
    }

    @Test fun observationsDoNotExhaustDailyMessagesAndRealSendsStillDo() {
        SafetyGovernor(context).use { governor ->
            val incoming = item("incoming", WorkKind.WA_REPLY_INBOUND)
            val followUp = item("follow-up", WorkKind.WA_FOLLOWUP)
            repeat(40) { governor.recordExecution(WorkResult(incoming, WorkStatus.DONE, noExternalAction = true)) }
            assertTrue(governor.isAllowed(followUp, 0, 0).allowed)
            repeat(39) { governor.recordExecution(WorkResult(incoming, WorkStatus.DONE)) }
            assertTrue(governor.isAllowed(followUp, 0, 0).allowed)
            governor.recordExecution(WorkResult(followUp, WorkStatus.DONE))
            assertEquals("Daily message limit reached (40)", governor.isAllowed(followUp, 0, 0).reason)
            val status = item("status", WorkKind.WA_BROADCAST, JSONObject().put("status_media", true))
            assertTrue(governor.isAllowed(status, 0, 0).allowed)
        }
    }

    @Test fun dueStatusPrecedesOptionalResearchButCustomerReplyPrecedesStatus() {
        WorkQueue(context).use { queue ->
            val status = item("status", WorkKind.WA_BROADCAST, JSONObject().put("status_media", true))
            queue.offer(item("research", WorkKind.MARKET_ANALYSIS, value = 1e9))
            queue.offer(item("engagement", WorkKind.TIKTOK_COMMENT_REPLY, value = 1e9))
            queue.offer(status)
            assertEquals(status.dedupeKey, queue.peekBest(System.currentTimeMillis())?.dedupeKey)
            val customer = item("customer", WorkKind.WA_REPLY_INBOUND, JSONObject().put("inbound", true))
            queue.offer(customer)
            assertEquals(customer.dedupeKey, queue.peekBest(System.currentTimeMillis())?.dedupeKey)
            queue.complete(customer.dedupeKey)
            assertEquals(status.dedupeKey, queue.peekBest(System.currentTimeMillis())?.dedupeKey)
        }
    }

    @Test fun statusAndGroupPublicationsKeepAgeOrderWhileReadOnlyStatusDoesNotJumpQueue() {
        WorkQueue(context).use { queue ->
            val group = item("group", WorkKind.WA_BROADCAST, JSONObject().put("group_id", "synthetic-group").put("group_target", "Allowed group"), created = 2000)
            val status = item("status", WorkKind.WA_BROADCAST, JSONObject().put("status_media", true), created = 3000)
            val check = item("status-check", WorkKind.WA_BROADCAST, JSONObject().put("status_media", true).put("read_only", true), value = 1e9, created = 1)
            listOf(check, status, group).forEach(queue::offer)
            // Admission stamps the actual observation time, rather than accepting
            // caller-provided age. Restore explicit historical ages for this case.
            listOf(check, status, group).forEach { row ->
                queue.writableDatabase.execSQL("UPDATE work_items SET created_at=? WHERE dedupe_key=?",
                    arrayOf(row.createdAt.toString(), row.dedupeKey))
            }
            assertEquals(group.dedupeKey, queue.peekBest(System.currentTimeMillis())?.dedupeKey)
            queue.complete(group.dedupeKey)
            assertEquals(status.dedupeKey, queue.peekBest(System.currentTimeMillis())?.dedupeKey)
        }
    }
}
