package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.WhatsAppIntakeStore
import co.sanaa.agent.modules.WhatsAppInbound
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk = [28])
class ReplyWaitMonitorTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    @Before fun reset() {
        context.deleteDatabase("amara_whatsapp_intake.db")
        context.deleteDatabase("amara_work_queue.db")
    }
    private fun incoming(at: Long = 1000) = WhatsAppInbound("Synthetic buyer", "Synthetic question", "Synthetic buyer", false,
        messageTimestamp = at, conversationIdentity = "synthetic-origin")
    private fun admit(queue: WorkQueue, intake: WhatsAppIntakeStore, at: Long = 1000): String {
        val id = intake.received(incoming(at), "synthetic-notice", at)
        intake.disposition(id, "QUEUED", "queue_accepted", at)
        queue.offer(WorkItem(id, Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
            JSONObject().put("inbound", true).put("inbound_observed_at", at),
            baseValueKes = 300.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 45))
        return id
    }
    @Test fun overdueAtSixtySecondsPreservesOriginalClockAcrossRescanAndRestart() {
        val alerts = mutableListOf<Pair<Int, Long>>()
        WorkQueue(context).use { q -> WhatsAppIntakeStore(context).use { intake ->
            val id = admit(q, intake)
            ReplyWaitMonitor(context, q, { n, age -> alerts.add(n to age) }, {}).observe("OWNER_ACTIVE", 60_999)
            assertTrue(alerts.isEmpty())
            intake.received(incoming(), "synthetic-notice", 61_000)
            ReplyWaitMonitor(context, q, { n, age -> alerts.add(n to age) }, {}).observe("OWNER_ACTIVE", 61_000)
            assertEquals(listOf(1 to 60_000L), alerts)
            val row = intake.waitEvidence().getJSONObject(0)
            assertEquals(1000L, row.getLong("observed_at"))
            assertEquals("OWNER_ACTIVE", row.getString("state"))
            assertEquals("QUEUED", intake.state(id))
        } }
    }
    @Test fun unreadableNoticesStayReviewableWithoutRunningACustomerClock() {
        WorkQueue(context).use { q -> WhatsAppIntakeStore(context).use { intake ->
            intake.unparsed("unknown",1000,"no_readable_incoming_message",1000)
            val manager=intake.received(incoming(1100),"manager",1100)
            intake.noteManagerCandidate(manager)
            admit(q,intake)
            val result=ReplyWaitMonitor(context,q,{ n,_ -> assertEquals(1,n) },{}).observe("DEVICE_BUSY",62000)
            assertEquals(1,result.getInt("unreadable_notices"))
            assertEquals(1,result.getInt("overdue_inquiries"))
            assertEquals(1,intake.waitEvidence().length())
            assertEquals(3L,android.database.DatabaseUtils.queryNumEntries(intake.readableDatabase,"intake"))
        } }
    }
    @Test fun sampledDurationsDoNotInventAttributionDuringGapsOrTransitions() {
        WorkQueue(context).use { q -> WhatsAppIntakeStore(context).use { intake ->
            admit(q, intake)
            val monitor = ReplyWaitMonitor(context, q, { _, _ -> }, {})
            monitor.observe("OWNER_ACTIVE", 1000)
            monitor.observe("OWNER_ACTIVE", 6000)
            monitor.observe("DEVICE_BUSY", 11_000)
            monitor.observe("DEVICE_BUSY", 41_000)
            val durations = intake.waitEvidence().getJSONObject(0).getJSONObject("sampled_durations_ms")
            assertEquals(5000L, durations.getLong("OWNER_ACTIVE"))
            assertEquals(35_000L, durations.getLong("UNKNOWN"))
            assertFalse(durations.has("DEVICE_BUSY"))
        } }
    }
    @Test fun answeredAndArchivedInquiriesStopAlertingWithoutClaimingAnotherDelivery() {
        var count = 0
        var cleared = false
        WorkQueue(context).use { q -> WhatsAppIntakeStore(context).use { intake ->
            val id = admit(q, intake)
            val monitor = ReplyWaitMonitor(context, q, { n, _ -> count = n }, { cleared = true })
            monitor.observe("ADMISSION_CHECK", 61_000)
            assertEquals(1, count)
            intake.disposition(id, "ANSWERED", "newer_outgoing_seen", 62_000)
            assertEquals(0, monitor.observe("ADMISSION_CHECK", 66_000).getInt("overdue_inquiries"))
            assertTrue(cleared)
            assertEquals("ANSWERED", intake.state(id))
            assertEquals("DISPOSITION_RECORDED", intake.waitEvidence().getJSONObject(0).getString("state"))
        } }
    }
    @Test fun queueReviewAndFutureRetryAreVisibleWithoutRequeueOrSend() {
        WorkQueue(context).use { q -> WhatsAppIntakeStore(context).use { intake ->
            val id = admit(q, intake)
            q.deferPending(id, 100_000)
            val monitor = ReplyWaitMonitor(context, q, { _, _ -> }, {})
            monitor.observe("ADMISSION_CHECK", 61_000)
            assertEquals("RETRY_BACKOFF", intake.waitEvidence().getJSONObject(0).getString("state"))
            q.readableDatabase.execSQL("UPDATE work_items SET status='NEEDS_REVIEW' WHERE dedupe_key=?", arrayOf(id))
            monitor.observe("ADMISSION_CHECK", 66_000)
            assertEquals("OWNER_REVIEW", intake.waitEvidence().getJSONObject(0).getString("state"))
            assertNull(q.peekBest(100_001))
            assertFalse(intake.waitEvidence().toString().contains("Synthetic"))
        } }
    }
    @Test fun groupPermissionAndMissedCallsDoNotBecomeDirectReplyOverdueAlerts() {
        WhatsAppIntakeStore(context).use { intake ->
            intake.received(incoming().copy(isGroup = true), "group", 1000)
            intake.received(incoming().copy(isMissedCall = true), "call", 1000)
            WorkQueue(context).use { q ->
                val result = ReplyWaitMonitor(context, q, { _, _ -> fail("Not direct reply inquiries") }, {}).observe("ADMISSION_CHECK", 61_000)
                assertEquals(0, result.getInt("overdue_inquiries"))
            }
        }
    }
    @Test fun providerCooldownIsExplicitAndJobCompletionAloneDoesNotEraseInquiry() {
        WorkQueue(context).use { q -> WhatsAppIntakeStore(context).use { intake ->
            val id = admit(q, intake)
            q.retainInboundPreparationWait(id, 120_000, 1000)
            val monitor = ReplyWaitMonitor(context, q, { _, _ -> }, {})
            monitor.observe("ADMISSION_CHECK", 61_000)
            assertEquals("PROVIDER_COOLDOWN", intake.waitEvidence().getJSONObject(0).getString("state"))
            q.complete(id)
            assertEquals(1, monitor.observe("ADMISSION_CHECK", 66_000).getInt("overdue_inquiries"))
            assertEquals("OWNER_REVIEW", intake.waitEvidence().getJSONObject(0).getString("state"))
        } }
    }
    @Test fun localOverdueAlertIsThrottledAcrossMonitorRestartAndClearedByDisposition() {
        context.getSharedPreferences("work_blockers", Context.MODE_PRIVATE).edit().clear().commit()
        WorkQueue(context).use { q -> WhatsAppIntakeStore(context).use { intake ->
            val id = admit(q, intake)
            ReplyWaitMonitor(context, q).observe("OWNER_ACTIVE", 61_000)
            ReplyWaitMonitor(context, q).observe("OWNER_ACTIVE", 66_000)
            val blocker = WorkBlockers(context).rows().single()
            assertEquals(1, blocker["alertCount"])
            assertEquals(true, blocker["ownerAction"])
            intake.disposition(id, "NO_REPLY_NEEDED", "acknowledgement", 67_000)
            ReplyWaitMonitor(context, q).observe("ADMISSION_CHECK", 71_000)
            assertTrue(WorkBlockers(context).rows().isEmpty())
        } }
    }
    @Test fun expiredLeaseNeedsRecoveryAndOwnerClosureIsNotDelivery() {
        WorkQueue(context).use { q -> WhatsAppIntakeStore(context).use { intake ->
            val id = admit(q, intake)
            q.writableDatabase.execSQL("UPDATE work_items SET status='IN_FLIGHT',in_flight_until=6000 WHERE dedupe_key=?", arrayOf(id))
            val monitor = ReplyWaitMonitor(context, q, { _, _ -> }, {})
            assertEquals(1, monitor.observe("ADMISSION_CHECK", 61_000).getInt("overdue_inquiries"))
            assertEquals("RECOVERY_REQUIRED", intake.waitEvidence().getJSONObject(0).getString("state"))
            q.writableDatabase.execSQL("UPDATE work_items SET status='NEEDS_REVIEW' WHERE dedupe_key=?", arrayOf(id))
            assertTrue(q.closeReview(id, "handled_elsewhere"))
            assertEquals(0, monitor.observe("ADMISSION_CHECK", 66_000).getInt("overdue_inquiries"))
            assertEquals("OWNER_DISPOSITION", intake.waitEvidence().getJSONObject(0).getString("state"))
            assertEquals("QUEUED", intake.state(id)) // No invented verified-answer disposition.
        } }
    }

    @Test fun pausedSamplingResumesImmediatelyAndNeverInventsWaitTime() {
        val sampling=ReplyWaitMonitor.Sampling()
        assertTrue(sampling.due(false,0))
        repeat(11) { assertFalse(sampling.due(false,5000L*(it+1))) }
        assertTrue(sampling.due(false,60000))
        assertTrue(sampling.due(true,65000))
        assertTrue(sampling.due(true,70000))
        assertTrue(sampling.due(false,75000))
        WorkQueue(context).use { q -> WhatsAppIntakeStore(context).use { intake ->
            admit(q,intake)
            repeat(50) { intake.unparsed("unknown-$it",1000,"no_readable_incoming_message",1000) }
            val monitor=ReplyWaitMonitor(context,q,{_,_->},{})
            monitor.observe("DEVICE_BUSY",1000,60000)
            val snapshot=monitor.observe("DEVICE_BUSY",61000,60000)
            assertEquals(50,snapshot.getInt("unreadable_notices"))
            assertEquals(1,snapshot.getInt("overdue_inquiries"))
            assertEquals(60000L,snapshot.getLong("sample_interval_ms"))
            assertEquals(60000L,intake.waitEvidence().getJSONObject(0)
                .getJSONObject("sampled_durations_ms").getLong("UNKNOWN"))
        } }
    }
}
