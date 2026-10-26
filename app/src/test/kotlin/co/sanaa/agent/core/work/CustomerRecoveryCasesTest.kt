package co.sanaa.agent.core.work
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class CustomerRecoveryCasesTest {
 private val context=ApplicationProvider.getApplicationContext<Context>()
 private fun review(q:WorkQueue,key:String,identity:String="exact",scope:String="328:41",created:Long=100) {
  val p=JSONObject().put("inbound",true).put("conversation_identity",identity).put("shop_scope",scope)
   .put("sender","Customer").put("message","Please confirm the price").put("review_reason","Exact route unavailable")
  q.writableDatabase.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,created_at,status) VALUES(?,'WHATSAPP','WA_REPLY_INBOUND',?,1,1,1,?,'NEEDS_REVIEW')",arrayOf(key,p.toString(),created))
 }
 @Test fun archivesAttemptsIdempotentlyAndPreservesTheRequestWithoutDeliveryClaim() {
  WorkQueue(context).use { q ->
   review(q,"one");review(q,"two",created=200)
   val desk=CustomerRecoveryCases(q)
   assertEquals(2,desk.archive(300,400,emptyList()));assertEquals(0,desk.archive(300,400,emptyList()))
   val c=desk.snapshot().single();assertEquals(2,c["attempts"]);assertEquals("Please confirm the price",c["request"])
   assertEquals(0,q.readableDatabase.rawQuery("SELECT COUNT(*) FROM work_items WHERE status='NEEDS_REVIEW'",null).use { it.moveToFirst();it.getInt(0) })
   assertFalse(JSONObject(q.boundPayload("one").toString()).optBoolean("delivery_verified_by_maintenance"))
  }
 }
 @Test fun explicitOwnerRetirementKeepsHistoryAndExcludesFreshCases() {
  WorkQueue(context).use {q->
   review(q,"old",identity="old",created=100);review(q,"fresh",identity="fresh",created=300)
   val desk=CustomerRecoveryCases(q);assertEquals(2,desk.archive(400,500,emptyList()))
   assertEquals(1,desk.retireOwnerBefore(200,600))
   assertEquals(1,desk.snapshot().size)
   assertEquals(0,desk.retireOwnerBefore(200,700))
   q.readableDatabase.rawQuery("SELECT status,latest_payload FROM customer_recovery_cases WHERE latest_work_key='old'",null).use {c->
    assertTrue(c.moveToFirst());assertEquals("OWNER_ARCHIVED",c.getString(0))
    assertEquals("Please confirm the price",JSONObject(c.getString(1)).getString("message"))
   }
   assertTrue(q.isOwnerClosed("old"))
  }
 }
 @Test fun shopsAndUnknownIdentitiesNeverMerge() {
  WorkQueue(context).use { q ->
   review(q,"one");review(q,"two",scope="329:42");review(q,"three",identity="");review(q,"four",identity="")
   val desk=CustomerRecoveryCases(q);assertEquals(4,desk.archive(300,400,emptyList()))
   assertEquals(4,desk.snapshot().size);assertEquals(3,desk.snapshot("328:41").size)
  }
 }
 @Test fun activeEffectsAndRecentReviewsAreNotArchived() {
  WorkQueue(context).use { q ->
   review(q,"active");review(q,"recent",created=500)
   val e=SideEffectTransaction("328:41:active",CapabilityIds.REPLY_WHATSAPP,"customer","hash",null,SideEffectState.ACTING,100,100,"")
   assertEquals(0,CustomerRecoveryCases(q).archive(300,400,listOf(e)))
  }
 }
 @Test fun laterContextCannotSettleUncertainDeliveryOrAnotherShop() {
  WorkQueue(context).use { q ->
   review(q,"uncertain");review(q,"other",identity="other")
   val e=SideEffectTransaction("328:41:uncertain",CapabilityIds.REPLY_WHATSAPP,"customer","hash",null,SideEffectState.UNCERTAIN,100,100,"")
   val desk=CustomerRecoveryCases(q);desk.archive(300,400,listOf(e))
   val fresh=JSONObject().put("shop_scope","328:41").put("conversation_identity","exact").put("inbound_message_at",500)
   desk.observedFreshContext(fresh,600);assertEquals(2,desk.snapshot().size)
   fresh.put("conversation_identity","other");desk.observedFreshContext(fresh,600);assertEquals(1,desk.snapshot().size)
  }
 }
 @Test fun missingShopIdentityIsPreservedSeparatelyAndNeverAssignedToCurrentShop() {
  WorkQueue(context).use { q ->
   review(q,"unbound-one",scope="");review(q,"unbound-two",scope="")
   val desk=CustomerRecoveryCases(q);assertEquals(2,desk.archive(300,400,emptyList()))
   assertEquals(2,desk.unassignedCount());assertTrue(desk.snapshot("328:41").isEmpty())
  }
 }
 @Test fun reviewCannotEraseAShopBoundAfterTheSchedulingSnapshot() {
  WorkQueue(context).use { q ->
   val stale=WorkItem(dedupeKey="fresh-binding",domain=Domain.WHATSAPP,kind=WorkKind.WA_REPLY_INBOUND,
    payload=JSONObject().put("inbound",true).put("conversation_identity","exact"),
    baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
   q.offer(stale)
   assertTrue(q.bindInboundScope(stale.dedupeKey,"708:128"))
   q.requireReview(stale,"Reply model unavailable")
   assertEquals("708:128",q.boundPayload(stale.dedupeKey)!!.getString("shop_scope"))
   assertFalse(q.bindInboundScope(stale.dedupeKey,"999:999"))
   assertEquals(1,CustomerRecoveryCases(q).archive(Long.MAX_VALUE,System.currentTimeMillis(),emptyList()))
   assertEquals(1,CustomerRecoveryCases(q).snapshot("708:128").size)
   assertEquals(0,CustomerRecoveryCases(q).unassignedCount())
  }
 }
}
