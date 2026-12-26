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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class InboundAdmissionBacklogTest {
    private lateinit var context: Context
    private val now = System.currentTimeMillis()
    @Before fun setup() { context = ApplicationProvider.getApplicationContext();context.deleteDatabase("amara_work_queue.db") }
    private fun inbound(key: String, at: Long = now, message: String = key) = WorkItem(
        key, Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
        JSONObject().put("inbound",true).put("trusted_whatsapp_notification",true)
            .put("conversation_identity","origin-exact").put("sender_phone","+256700000001")
            .put("message",message).put("inbound_message_at",at).put("inbound_observed_at",at)
            .put("owner_takeover_at",at+30_000L).put("reply_delay_seconds",30),
        100.0, urgencyHalfLifeHours=1.0, estimatedScreenSeconds=45,
        requires=setOf(Capability.SCREEN,Capability.NETWORK,Capability.GROQ,Capability.CONSENT_TIER_2),
        riskTier=RiskTier.MEDIUM, createdAt=at)
    private fun fill(q: WorkQueue) { repeat(25) { assertEquals(WorkQueue.OfferResult.ACCEPTED,q.offer(inbound("occupied-$it"))) } }

    @Test fun duplicateNotificationRequiresTheExactDurableJobOrOverflowEntry() {
        WorkQueue(context).use { q ->
            assertFalse(q.retainsInbound("first"))
            fill(q)
            q.offer(inbound("first"))
        }
        WorkQueue(context).use { q ->
            assertTrue(q.retainsInbound("first"))
            assertTrue(q.retainsInbound("occupied-0"))
            assertFalse(q.retainsInbound("different-message-in-same-chat"))
            q.complete("occupied-0")
            assertEquals(1, q.admitDeferredWhatsApp(now + 1000))
            assertTrue(q.retainsInbound("first"))
            assertTrue(q.retainsInbound("occupied-0"))
        }
    }

    @Test fun fullQueueRetainsExactInputAcrossRestartWithoutResettingItsOwnerWindow() {
        val item=inbound("overflow",message="Correction: Sonde, not Ntinda")
        WorkQueue(context).use { q -> fill(q);assertEquals(WorkQueue.OfferResult.DEFERRED_CAP,q.offer(item));assertEquals(25,q.allPending().size) }
        WorkQueue(context).use { q ->
            assertEquals(WorkQueue.OfferResult.DEFERRED_CAP,q.offer(item.copy(payload=JSONObject().put("message","changed replay"))))
            assertEquals(0,q.admitDeferredWhatsApp(now+1_000L));q.complete("occupied-0")
            assertEquals(1,q.admitDeferredWhatsApp(now+2_000L))
            val restored=q.allPending().single { it.dedupeKey==item.dedupeKey }
            assertEquals(item.payload.toString(),restored.payload.toString());assertEquals(item.createdAt,restored.createdAt)
            assertEquals(item.requires,restored.requires);assertEquals(item.riskTier,restored.riskTier)
            assertEquals(0,q.admitDeferredWhatsApp(now+3_000L));assertEquals(WorkQueue.OfferResult.DEDUPED,q.offer(item))
        }
    }
    @Test fun questionAndCorrectionRemainDistinctAndFifoDuringLimitedAdmission() {
        WorkQueue(context).use { q ->
            fill(q);q.offer(inbound("question",now-2_000L,"Deliver to Ntinda?"));q.offer(inbound("correction",now-1_000L,"Correction: Sonde"))
            q.complete("occupied-0");assertEquals(1,q.admitDeferredWhatsApp(now));assertNotNull(q.boundPayload("question"));assertNull(q.boundPayload("correction"))
            q.complete("occupied-1");assertEquals(1,q.admitDeferredWhatsApp(now));assertEquals("Correction: Sonde",q.boundPayload("correction")!!.getString("message"))
        }
    }
    @Test fun existingClosedAndReviewTombstonesAlwaysWin() {
        WorkQueue(context).use { q ->
            fill(q);val item=inbound("held");q.offer(item)
            q.writableDatabase.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,status,created_at,base_value_kes,urgency_half_life_hours,estimated_screen_seconds) VALUES(?,?,?,?,?,?,100,1,45)",
                arrayOf<Any>(item.dedupeKey,"WHATSAPP","WA_REPLY_INBOUND","{}","OWNER_CLOSED",now))
            assertEquals(0,q.admitDeferredWhatsApp(now));assertEquals(WorkQueue.OfferResult.DEDUPED,q.offer(item))
            assertEquals("OWNER_CLOSED",q.readableDatabase.rawQuery("SELECT status FROM work_items WHERE dedupe_key='held'",null).use { it.moveToFirst();it.getString(0) })
            assertEquals(0,InboundAdmissionBacklog.summary(q.readableDatabase)["waiting"])
        }
    }
    @Test fun oldInputIsKeptForReviewInsteadOfAutoReplyOrSilentExpiry() {
        WorkQueue(context).use { q ->
            fill(q);q.offer(inbound("old",now-49L*3_600_000));q.complete("occupied-0")
            assertEquals(0,q.admitDeferredWhatsApp(now));q.expireStale(now)
            assertNull(q.boundPayload("old"));assertEquals(1,InboundAdmissionBacklog.summary(q.readableDatabase)["needsReview"])
            assertEquals(WorkQueue.OfferResult.DEFERRED_CAP,q.offer(inbound("old")))
        }
    }
    @Test fun outboundPromotionsAndUntrustedInputsCannotUseInboundOverflow() {
        WorkQueue(context).use { q ->
            fill(q)
            assertEquals(WorkQueue.OfferResult.REJECTED_CAP,q.offer(inbound("untrusted").copy(payload=JSONObject().put("inbound",true))))
            assertEquals(WorkQueue.OfferResult.REJECTED_CAP,q.offer(inbound("promotion").copy(kind=WorkKind.WA_BROADCAST)))
            assertEquals(mapOf("waiting" to 0,"needsReview" to 0),InboundAdmissionBacklog.summary(q.readableDatabase))
        }
    }
    @Test fun malformedStoredPayloadIsHeldAndNeverDispatched() {
        WorkQueue(context).use { q ->
            q.writableDatabase.execSQL("INSERT INTO inbound_admission_backlog(dedupe_key,item,observed_at) VALUES('broken','not-json',?)",arrayOf(now))
            assertEquals(0,q.admitDeferredWhatsApp(now));assertEquals(1,InboundAdmissionBacklog.summary(q.readableDatabase)["needsReview"])
            assertTrue(q.allPending().isEmpty())
        }
    }
    @Test fun blockedPromotionsCannotConsumeReservedReplyAdmissionSlots() {
        WorkQueue(context).use { q ->
            repeat(25) { i -> assertEquals(WorkQueue.OfferResult.ACCEPTED,q.offer(inbound("group-$i").copy(
                kind=WorkKind.WA_BROADCAST,payload=JSONObject().put("group_id","group-$i").put("group_target","Group $i")))) }
            repeat(5) { i -> assertEquals(WorkQueue.OfferResult.ACCEPTED,q.offer(inbound("customer-$i"))) }
            assertEquals(30,q.allPending().size)
            assertEquals(WorkQueue.OfferResult.DEFERRED_CAP,q.offer(inbound("sixth-customer")))
            assertEquals(WorkQueue.OfferResult.REJECTED_CAP,q.offer(inbound("untrusted").copy(payload=JSONObject().put("inbound",true))))
            q.complete("customer-0");assertEquals(1,q.admitDeferredWhatsApp(now))
            assertEquals(25,q.allPending().count { it.kind==WorkKind.WA_BROADCAST })
            assertEquals(5,q.allPending().count { it.kind==WorkKind.WA_REPLY_INBOUND })
        }
    }

}
