package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.WhatsAppIntakeStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk = [28])
class IncomingReplyCheckpointTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    @Before fun reset() {
        context.deleteDatabase("amara_work_queue.db")
        context.deleteDatabase("amara_whatsapp_intake.db")
    }
    private fun marketing() = WorkItem("prepared-marketing", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
        JSONObject().put("caption", "Synthetic frozen creative").put("creative_variant", 7),
        baseValueKes = 250.0, urgencyHalfLifeHours = 8.0, estimatedScreenSeconds = 120, attempt = 2)
    private fun incoming() = WorkItem("controlled-screen-incoming", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
        JSONObject().put("inbound", true).put("verified_origin_screen", true).put("inbound_observed_at", 1000)
            .put("inbound_message_at", 0).put("message", "Synthetic private body"),
        baseValueKes = 300.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 45)

    @Test fun incomingDuringPreparationRetainsSameOccurrenceAndDoesNotConsumeAttempt() {
        WorkQueue(context).use { q ->
            val item = marketing()
            q.offer(item); assertTrue(q.markInFlight(item.dedupeKey))
            assertNull(IncomingReplyCheckpoint.yield(item, q) { false })
            q.offer(incoming())
            val handoff = requireNotNull(IncomingReplyCheckpoint.yield(item, q) { false })
            assertTrue(q.releaseForIncomingReply(handoff) { false })
            assertEquals(incoming().dedupeKey, q.peekBest(System.currentTimeMillis())?.dedupeKey)
            val retained = q.allPending().single { it.dedupeKey == item.dedupeKey }
            assertEquals(2, retained.attempt)
            assertEquals(item.payload.toString(), retained.payload.toString())
            assertFalse(q.releaseForIncomingReply(handoff) { false })
        }
    }
    @Test fun possibleExistingEffectAndExpiredClaimCannotBeReleasedForReplay() {
        WorkQueue(context).use { q ->
            val item = marketing(); q.offer(item); q.markInFlight(item.dedupeKey); q.offer(incoming())
            assertNull(IncomingReplyCheckpoint.yield(item, q) { true })
            val handoff = requireNotNull(IncomingReplyCheckpoint.yield(item, q) { false })
            assertFalse(q.releaseForIncomingReply(handoff) { true })
            q.writableDatabase.execSQL("UPDATE work_items SET in_flight_until=1 WHERE dedupe_key=?", arrayOf(item.dedupeKey))
            assertFalse(q.releaseForIncomingReply(handoff) { false })
        }
    }
    @Test fun repliesStayPrimaryAndOwnerRequestedAdsAreRetainedWhenSalesInterrupt() {
        WorkQueue(context).use { q ->
            q.offer(incoming())
            assertNull(IncomingReplyCheckpoint.yield(incoming(), q) { false })
            val owner = marketing().copy(payload = JSONObject().put("owner_command", true))
            assertTrue(IncomingReplyCheckpoint.valid(requireNotNull(IncomingReplyCheckpoint.yield(owner,q) {false})))
            assertFalse(IncomingReplyCheckpoint.valid(WorkResult(incoming(), WorkStatus.SKIPPED, yieldedBeforeDispatch = true)))
        }
    }

    @Test fun explicitFreshStatusPassesExistingReplyBacklogAndYieldsToNewReplies() {
        WorkQueue(context).use { q ->
            val now = System.currentTimeMillis()
            val oldReply = incoming().copy(dedupeKey = "old-reply")
            q.offer(oldReply)
            q.writableDatabase.execSQL("UPDATE work_items SET created_at=? WHERE dedupe_key=?",
                arrayOf<Any>(now - 1_000L, oldReply.dedupeKey))
            val status = WorkItem("owner-fresh-status", Domain.WHATSAPP, WorkKind.WA_BROADCAST,
                JSONObject().put("status_media", true).put("owner_command", true).put("owner_fresh_status", true),
                baseValueKes = 500.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 90,
                riskTier = RiskTier.MEDIUM, createdAt = now)
            q.offer(status)
            assertEquals(status.dedupeKey, q.peekBest(now)?.dedupeKey)
            assertNull(IncomingReplyCheckpoint.yield(status, q) { false })

            q.offer(incoming().copy(dedupeKey = "new-reply", createdAt = now + 1_000))
            q.writableDatabase.execSQL("UPDATE work_items SET created_at=? WHERE dedupe_key=?",
                arrayOf<Any>(now + 1_000L, "new-reply"))
            assertEquals("new-reply", q.peekBest(now)?.dedupeKey)
            assertTrue(IncomingReplyCheckpoint.waitingCustomer(status, q))
            val handoff = requireNotNull(IncomingReplyCheckpoint.yield(status, q) { false })
            assertTrue(IncomingReplyCheckpoint.valid(handoff))

            val routine = status.copy(dedupeKey = "routine-status", createdAt = now + 2_000,
                payload = JSONObject().put("status_media", true))
            q.offer(routine)
            assertTrue(IncomingReplyCheckpoint.valid(requireNotNull(IncomingReplyCheckpoint.yield(routine, q) { false })))
        }
    }
    @Test fun groupAndStatusPreparationYieldWithoutChangingTheirBoundCreativeOrAttempt() {
        WorkQueue(context).use {q ->
            for(payload in listOf(JSONObject().put("group_target","Permitted synthetic group"),JSONObject().put("status_media",true))) {
                val ad=marketing().copy(dedupeKey="whatsapp-${payload.keys().next()}",kind=WorkKind.WA_BROADCAST,domain=Domain.WHATSAPP,payload=payload)
                q.offer(ad);assertTrue(q.markInFlight(ad.dedupeKey))
                val bound=JSONObject(payload.toString()).put("message","Frozen synthetic ad").put("listing_id","fixture")
                assertTrue(q.bindGroupPayload(ad.dedupeKey,bound));q.offer(incoming())
                val handoff=requireNotNull(IncomingReplyCheckpoint.yield(ad,q) {false})
                assertTrue(q.releaseForIncomingReply(handoff) {false})
                assertEquals(bound.toString(),q.boundPayload(ad.dedupeKey).toString())
                assertEquals(2,q.allPending().single {it.dedupeKey==ad.dedupeKey}.attempt)
                assertNull(IncomingReplyCheckpoint.yield(ad,q) {true})
            }
        }
    }
    @Test fun rendererCanStopAtACooperativeCheckpointAndResumeTheSameOccurrence() {
        WorkQueue(context).use {q ->
            val ad=marketing();q.offer(ad);q.markInFlight(ad.dedupeKey)
            var at=0L;val check=IncomingReplyCheckpoint.monitor(ad,q,now={at}) {false}
            check();q.offer(incoming());at=250
            val stop=assertThrows(IncomingReplyCheckpoint.PreparationInterrupted::class.java) {check()}
            assertTrue(q.releaseForIncomingReply(stop.result) {false})
            assertEquals(ad.payload.toString(),q.boundPayload(ad.dedupeKey).toString())
        }
    }
    @Test fun customerPreparationStartsDuringGraceButProviderBackoffDoesNotStarveMarketing() {
        WorkQueue(context).use {q ->
            val now=System.currentTimeMillis();q.offer(marketing())
            val live=incoming().copy(payload=JSONObject(incoming().payload.toString()).put("prepare_during_owner_window",true)
                .put("owner_takeover_at",now+30000).put("inbound_observed_at",now))
            q.offer(live);assertTrue(q.hasReadyIncomingReply(now));assertEquals(30000L,WhatsAppReplyTiming.remainingOwnerWindow(live.payload.getLong("owner_takeover_at"),now))
            q.deferPending(live.dedupeKey,now+600000)
            assertFalse(q.hasReadyIncomingReply(now));assertNull(IncomingReplyCheckpoint.yield(marketing(),q) {false})
            assertEquals(marketing().dedupeKey,q.peekBest(now)?.dedupeKey)
        }
    }
    @Test fun managerReportsCannotConsumeTheFiveReservedCustomerSlots() {
        WorkQueue(context).use {q ->
            repeat(25) {i->assertEquals(WorkQueue.OfferResult.ACCEPTED,q.offer(incoming().copy(dedupeKey="manager-$i",
                payload=JSONObject().put("manager_report",true).put("message","Synthetic manager report"))))}
            val trusted=incoming().copy(payload=JSONObject(incoming().payload.toString()).put("trusted_whatsapp_notification",true))
            repeat(5) {i->assertEquals(WorkQueue.OfferResult.ACCEPTED,q.offer(trusted.copy(dedupeKey="customer-$i")))}
            assertTrue(q.hasReadyIncomingReply());assertEquals("customer-0",q.peekBest(System.currentTimeMillis())?.dedupeKey)
            assertEquals(WorkQueue.OfferResult.DEFERRED_CAP,q.offer(trusted.copy(dedupeKey="sixth-customer")))
            assertEquals(30,q.allPending().size)
        }
    }
    @Test fun fiftyRestoredReportsCannotHideAnAlreadyAdmittedCustomerOutsideTheSelectionWindow() {
        WorkQueue(context).use {q ->
            q.offer(incoming())
            q.offer(incoming().copy(dedupeKey="manager-template",payload=JSONObject().put("manager_report",true)))
            // Restored/older queues may exceed today's admission cap. Keep their rows;
            // the selection LIMIT must still find the waiting person first.
            repeat(55) {i->q.writableDatabase.execSQL("""INSERT INTO work_items
                (dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,requires,risk_tier,created_at,status)
                SELECT ?,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,requires,risk_tier,1,'PENDING'
                FROM work_items WHERE dedupe_key='manager-template'""",arrayOf("restored-report-$i"))}
            assertTrue(q.hasReadyIncomingReply());assertEquals(incoming().dedupeKey,q.peekBest(System.currentTimeMillis())?.dedupeKey)
        }
    }
    @Test fun aThirtyMinutePromotionCanWaitForATwoMinuteSalesConversationWithoutCatchUp() {
        val at=System.currentTimeMillis();context.getSharedPreferences("tiktok_cadence",Context.MODE_PRIVATE).edit().clear().commit()
        val cadence=TikTokCadence(context);val due=cadence.dueAt(30,at-30*60000L)
        WorkQueue(context).use {q ->
            val ad=marketing().copy(dedupeKey="tiktok-due-$due");q.offer(ad);q.markInFlight(ad.dedupeKey)
            q.offer(incoming());val yielded=requireNotNull(IncomingReplyCheckpoint.yield(ad,q) {false})
            assertTrue(q.releaseForIncomingReply(yielded) {false});assertEquals(incoming().dedupeKey,q.peekBest(at)?.dedupeKey)
            q.complete(incoming().dedupeKey)
            val afterConversation=due+2*60000L
            assertEquals(ad.dedupeKey,q.peekBest(afterConversation)?.dedupeKey)
            cadence.finishOpportunity(ad.dedupeKey,30,afterConversation)
            assertEquals(afterConversation+30*60000L,cadence.dueAt(30,afterConversation))
            assertEquals(2,q.allPending().single {it.dedupeKey==ad.dedupeKey}.attempt)
        }
    }
    @Test fun screenRecoveredInquiryKeepsItsClockAndHasNoCopiedCustomerBody() {
        val id = incoming().dedupeKey
        WorkQueue(context).use { q ->
            q.offer(incoming()); q.offer(incoming().copy(payload = JSONObject(incoming().payload.toString()).put("inbound_observed_at", 99_000)))
            WhatsAppIntakeStore(context).use { intake ->
                assertEquals("RECEIVED", intake.state(id))
                intake.readableDatabase.rawQuery("SELECT first_seen,message_at,payload FROM intake WHERE id=?", arrayOf(id)).use {
                    assertTrue(it.moveToFirst()); assertEquals(1000L, it.getLong(0)); assertEquals(0L, it.getLong(1))
                    assertFalse(it.getString(2).contains("Synthetic private body"))
                }
            }
            val summary = ReplyWaitMonitor(context, q, { _, _ -> }, {}).observe("DEVICE_BUSY", 61_000)
            assertEquals(1, summary.getInt("overdue_inquiries"))
        }
    }
    @Test fun reviewAuditDistinguishesVerifiedAndUncertainWithoutClosingEitherRequest() {
        WorkQueue(context).use { q ->
            val one = incoming().copy(payload = JSONObject(incoming().payload.toString()).put("shop_scope", "synthetic:shop"))
            val two = one.copy(dedupeKey = "second-synthetic-incoming")
            listOf(one, two).forEach { q.offer(it); q.requireReview(it, "Synthetic review") }
            val audit = q.replyEffectAudit { key ->
                if (!key.startsWith("synthetic:shop:")) null else co.sanaa.agent.core.SideEffectTransaction(key,
                    co.sanaa.agent.core.CapabilityIds.REPLY_WHATSAPP, "Synthetic destination", "synthetic-hash", null,
                    if (key.endsWith(one.dedupeKey)) co.sanaa.agent.core.SideEffectState.VERIFIED else co.sanaa.agent.core.SideEffectState.UNCERTAIN,
                    1000, 2000, "Synthetic evidence")
            }
            assertEquals(2, audit.length())
            val rows = (0 until audit.length()).map(audit::getJSONObject)
            assertEquals(1, rows.count { it.getBoolean("local_reply_verified") })
            assertTrue(rows.all { !it.getBoolean("owner_resolution_inferred") && it.getBoolean("requires_thread_review") })
            assertEquals(2, (q.dashboard()["needsReview"] as List<*>).size)
        }
    }
}
