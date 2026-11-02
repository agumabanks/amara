package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import co.sanaa.agent.modules.WhatsAppInbound
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class WhatsAppReplyCaseAuditTest {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val now get()=System.currentTimeMillis()
    @Before fun reset() {listOf("amara_work_queue.db","amara_whatsapp_intake.db",AmaraMemory.DATABASE_NAME).forEach(context::deleteDatabase)}
    private fun event(name:String,at:Long)=WhatsAppInbound(name,"Private synthetic buyer message",name,false,false,at,"synthetic-origin")
    private fun item(id:String,name:String,at:Long)=WorkItem(id,Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,
        JSONObject().put("inbound",true).put("sender",name).put("conversation",name).put("message","Private synthetic buyer message")
            .put("shop_scope","7:8").put("inbound_observed_at",at).put("inbound_message_at",at).put("owner_takeover_at",at+30000),
        300.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=45)
    @Test fun reportMatchesAContactWithoutExportingNamesBodiesPhonesOrRawWorkKeys() {
        WorkQueue(context).use {q -> WhatsAppIntakeStore(context).use {intake ->
            val at=now-60000;val id=intake.received(event("Senior Synthetic",at),"notice",at)
            val work=item(id,"Senior Synthetic",at);q.offer(work)
            q.requireReview(work,"Reply model preparation failed: RATE_LIMITED; no send attempted")
            val report=WhatsAppReplyCaseAudit.read(q,intake,{null})
            val row=report.getJSONArray("cases").getJSONObject(0)
            assertEquals(WhatsAppReplyCaseAudit.contactHash(" SENIOR   SYNTHETIC "),row.getString("contact_hash"))
            assertEquals("PROVIDER_COOLDOWN",row.getString("reason_code"));assertEquals("NEEDS_REVIEW",row.getString("outcome"))
            assertFalse(report.toString().contains("Senior Synthetic"));assertFalse(report.toString().contains("Private synthetic"))
            assertFalse(report.toString().contains(id));assertFalse(report.getBoolean("send_attempted"));assertFalse(report.getBoolean("receipts_changed"))
            assertEquals("NEEDS_REVIEW",q.readableDatabase.rawQuery("SELECT status FROM work_items WHERE dedupe_key=?",arrayOf(id)).use {it.moveToFirst();it.getString(0)})
        }}
    }
    @Test fun completionIsNotAReplyAndOwnerHandlingIsSeparateFromAmaraDelivery() {
        WorkQueue(context).use {q -> WhatsAppIntakeStore(context).use {intake ->
            val at=now-60000;val one=intake.received(event("One synthetic",at),"one",at)
            val two=intake.received(event("Two synthetic",at+1),"two",at+1)
            q.offer(item(one,"One synthetic",at));q.complete(one)
            q.offer(item(two,"Two synthetic",at+1));q.complete(two);intake.disposition(two,"ANSWERED","already answered")
            val rows=WhatsAppReplyCaseAudit.read(q,intake,{null}).getJSONArray("cases")
            val outcomes=(0 until rows.length()).associate {rows.getJSONObject(it).let {r->r.getString("contact_hash") to r.getString("outcome")}}
            assertEquals("COMPLETED_WITHOUT_REPLY_PROOF",outcomes[WhatsAppReplyCaseAudit.contactHash("One synthetic")])
            assertEquals("OWNER_OR_EXISTING_REPLY",outcomes[WhatsAppReplyCaseAudit.contactHash("Two synthetic")])
        }}
    }
    @Test fun uncertainReceiptStaysUnresolvedEvenIfAWorkItemWasCompleted() {
        WorkQueue(context).use {q -> WhatsAppIntakeStore(context).use {intake -> AmaraMemory(context).use {memory ->
            val at=now-60000;val id=intake.received(event("Synthetic buyer",at),"notice",at)
            q.offer(item(id,"Synthetic buyer",at));q.complete(id)
            val effect=SideEffectTransaction("7:8:$id",CapabilityIds.REPLY_WHATSAPP,"Synthetic buyer","hash",null,SideEffectState.UNCERTAIN,at,at+1000,"unproven")
            memory.upsertSideEffectTransaction(effect)
            val row=WhatsAppReplyCaseAudit.read(q,intake,memory::findSideEffectTransaction).getJSONArray("cases").getJSONObject(0)
            assertEquals("DELIVERY_UNRESOLVED",row.getString("outcome"));assertEquals("UNCERTAIN",memory.findSideEffectTransaction(effect.idempotencyKey)!!.state.name)
        }}}
    }
    @Test fun blockedIntakeWithoutQueueAdmissionStillAppearsAndGroupsAreExcluded() {
        WorkQueue(context).use {q -> WhatsAppIntakeStore(context).use {intake ->
            val at=now-60000;val id=intake.received(event("Synthetic blocked",at),"notice",at)
            intake.disposition(id,"HELD_POLICY","contact_permission")
            intake.received(event("Synthetic group",at+1).copy(isGroup=true),"group",at+1)
            val rows=WhatsAppReplyCaseAudit.read(q,intake,{null}).getJSONArray("cases")
            assertEquals(1,rows.length());assertEquals("NOT_ADMITTED",rows.getJSONObject(0).getString("queue_state"))
            assertEquals("CONTACT_PERMISSION",rows.getJSONObject(0).getString("reason_code"));assertTrue(q.allPending().isEmpty())
        }}
    }
}
