package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.sources.WhatsAppFollowUpSource
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class UnfinishedWhatsAppRecoveryTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    @Before fun reset() {
        context.deleteDatabase("amara_work_queue.db")
        context.deleteDatabase("amara_memory.db")
        context.deleteDatabase("amara_client_coverage.db")
    }
    private fun review(q:WorkQueue,key:String="old",scope:String="12:34",created:Long=100,
        reason:String="Reply model preparation failed: TIMEOUT; no send attempted"):JSONObject {
        val p=JSONObject().put("inbound",true).put("shop_scope",scope).put("conversation_identity","wa-origin:synthetic")
            .put("sender","Synthetic buyer").put("message","What is the current price?")
            .put("trusted_whatsapp_notification",true).put("inbound_message_at",created)
            .put("review_reason",reason)
        q.writableDatabase.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,created_at,status) VALUES(?,'WHATSAPP','WA_REPLY_INBOUND',?,300,1,45,?,'NEEDS_REVIEW')",
            arrayOf(key,p.toString(),created))
        return p
    }
    private fun status(q:WorkQueue,key:String)=q.readableDatabase.rawQuery("SELECT status FROM work_items WHERE dedupe_key=?",arrayOf(key)).use { it.moveToFirst();it.getString(0) }
    @Test fun oldReviewIsDiscoveredWithoutANewNotificationAndOriginalIdentitySurvives() {
        WorkQueue(context).use { q ->
            val original=review(q);val desk=UnfinishedWhatsAppRecovery(q);val now=30*86_400_000L
            assertEquals("old",desk.next("12:34",now)!!.key)
            assertTrue(desk.resume("old","12:34",now+60_000,{false},now))
            assertEquals("PENDING",status(q,"old"))
            val p=q.boundPayload("old")!!
            for(k in listOf("sender","message","conversation_identity","shop_scope"))
                assertEquals(original.getString(k),p.getString(k))
            assertEquals(original.getLong("inbound_message_at"),p.getLong("inbound_message_at"))
            assertEquals(now+60_000,p.getLong("owner_takeover_at"))
            assertEquals(1,p.getInt("unfinished_recovery_count"))
            assertEquals(1,q.readableDatabase.rawQuery("SELECT COUNT(*) FROM work_items",null).use { it.moveToFirst();it.getInt(0) })
        }
    }
    @Test fun fairReassessmentAndResponsibilityPersistAcrossReopen() {
        WorkQueue(context).use { q ->
            review(q,"old");review(q,"independent",created=200)
            q.writableDatabase.execSQL("UPDATE work_items SET payload=? WHERE dedupe_key='independent'",
                arrayOf(q.boundPayload("independent")!!.put("conversation_identity","wa-origin:independent").toString()))
            val desk=UnfinishedWhatsAppRecovery(q)
            desk.checked("old","OWNER_REVIEW","Native delivery needs owner review",1_000,6*3_600_000L)
            assertEquals("independent",desk.next("12:34",1_001)!!.key)
        }
        WorkQueue(context).use { q ->
            val desk=UnfinishedWhatsAppRecovery(q)
            desk.checked("independent","AMARA_INSPECTION","Route not yet available",1_001,30*60_000L)
            assertNull(desk.next("12:34",1_002))
            assertEquals("independent",desk.next("12:34",1_001+30*60_000L)!!.key)
        }
    }
    @Test fun manyOldQuestionsInOneChatShareAnInspectionWithoutClosingAnyRequest() {
        WorkQueue(context).use {q ->
            repeat(25) {review(q,"same-$it",created=100+it.toLong())}
            val desk=UnfinishedWhatsAppRecovery(q)
            desk.checked("same-0","AMARA_INSPECTION","Inspecting exact current thread",1000,900000)
            assertNull(desk.next("12:34",1001))
            repeat(25) {assertEquals("NEEDS_REVIEW",status(q,"same-$it"));assertEquals(0,q.boundPayload("same-$it")!!.optInt("unfinished_recovery_count"))}
            assertNotNull(desk.next("12:34",901000))
        }
    }
    @Test fun sharedInspectionDoesNotDelayAnotherShopConversationOrFreshInbound() {
        WorkQueue(context).use {q ->
            review(q,"old");review(q,"same");review(q,"other-shop","56:78")
            review(q,"other-chat")
            q.writableDatabase.execSQL("UPDATE work_items SET payload=? WHERE dedupe_key='other-chat'",
                arrayOf(q.boundPayload("other-chat")!!.put("conversation_identity","wa-origin:other").toString()))
            val desk=UnfinishedWhatsAppRecovery(q);desk.checked("old","OWNER_REVIEW","Original retained",1000,900000)
            assertEquals("other-chat",desk.next("12:34",1001)!!.key)
            assertEquals("other-shop",desk.next("56:78",1001)!!.key)
            val fresh=WorkItem("fresh",Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,
                JSONObject(q.boundPayload("old")!!.toString()).put("inbound_observed_at",1001),300.0,
                urgencyHalfLifeHours=1.0,estimatedScreenSeconds=45)
            q.offer(fresh);assertEquals("fresh",q.peekBest(System.currentTimeMillis())!!.dedupeKey)
        }
    }
    @Test fun sharedCheckNeverShortensAnExistingLongerOwnerReview() {
        WorkQueue(context).use {q ->
            review(q,"old");review(q,"same")
            val desk=UnfinishedWhatsAppRecovery(q)
            desk.checked("same","OWNER_REVIEW","Retain owner review",1000,86400000)
            desk.checked("old","AMARA_INSPECTION","Short read",2000,900000)
            assertEquals(86401000L,q.readableDatabase.rawQuery("SELECT next_at FROM whatsapp_unfinished_checks WHERE work_key='same'",null).use {it.moveToFirst();it.getLong(0)})
            assertEquals("NEEDS_REVIEW",status(q,"same"))
        }
    }
    @Test fun anotherShopIsNeverAdoptedAndUnscopedHistoryCannotResume() {
        WorkQueue(context).use { q ->
            review(q,"other","99:88");review(q,"unbound","")
            val desk=UnfinishedWhatsAppRecovery(q)
            assertEquals("unbound",desk.next("12:34",1_000)!!.key)
            assertNull(desk.current("unbound","12:34"))
            assertFalse(desk.resume("unbound","12:34",2_000,{false},1_000))
            assertFalse(desk.resume("other","12:34",2_000,{false},1_000))
            assertNull(desk.next("",1_000))
        }
    }
    @Test fun ownerClosureBetweenInspectionAndRecoveryWins() {
        WorkQueue(context).use { q ->
            review(q);val desk=UnfinishedWhatsAppRecovery(q)
            assertNotNull(desk.next("12:34",1_000))
            assertTrue(q.closeReview("old","handled_elsewhere"))
            assertFalse(desk.resume("old","12:34",2_000,{false},1_000))
            assertNull(desk.next("12:34",1_000))
            assertEquals("OWNER_CLOSED",status(q,"old"))
        }
    }
    @Test fun legacyPreservedCaseCanBeInspectedButUncertaintyCannotRestartIt() {
        WorkQueue(context).use { q ->
            review(q)
            val cases=CustomerRecoveryCases(q)
            val effect=SideEffectTransaction("12:34:old",CapabilityIds.REPLY_WHATSAPP,"Synthetic buyer","hash",null,SideEffectState.UNCERTAIN,100,100,"unknown")
            assertEquals(1,cases.archive(200,300,listOf(effect)))
            val desk=UnfinishedWhatsAppRecovery(q)
            val c=desk.next("12:34",86_400_000)!!
            assertTrue(c.archived);assertTrue(c.uncertain)
            assertFalse(desk.resume(c.key,"12:34",86_500_000,{false},86_400_000))
            assertEquals("OWNER_CLOSED",status(q,"old"))
            assertEquals("CONTEXT_REQUIRED",cases.snapshot().single()["status"])
        }
    }
    @Test fun explicitlyClosedArchivedWorkIsNeverReopened() {
        WorkQueue(context).use { q ->
            review(q);CustomerRecoveryCases(q).archive(200,300,emptyList())
            val p=q.boundPayload("old")!!.put("owner_disposition","no_longer_needed")
            q.writableDatabase.execSQL("UPDATE work_items SET payload=? WHERE dedupe_key='old'",arrayOf(p.toString()))
            assertNull(UnfinishedWhatsAppRecovery(q).next("12:34",86_400_000))
        }
    }
    @Test fun unknownFailureIsNotPreDispatchProofAndKnownRecoveryIsBounded() {
        WorkQueue(context).use { q ->
            review(q,"unknown",reason="TIMEOUT: TimeoutCancellationException")
            review(q)
            val desk=UnfinishedWhatsAppRecovery(q)
            assertFalse(desk.resume("unknown","12:34",2_000,{false},1_000))
            val item=WorkItem("old",Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,JSONObject(),
                baseValueKes=300.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=45)
            repeat(2) {
                assertTrue(desk.resume("old","12:34",2_000,{false},1_000))
                q.requireReview(item,"Reply model preparation failed: RATE_LIMITED; no send attempted")
            }
            assertFalse(desk.resume("old","12:34",2_000,{false},1_000))
            assertEquals(2,q.boundPayload("old")!!.getInt("unfinished_recovery_count"))
        }
    }
    @Test fun noOriginalTransactionStateCanBeReplayed() {
        WorkQueue(context).use { q ->
            review(q);val c=UnfinishedWhatsAppRecovery(q).next("12:34",1_000)!!
            AmaraMemory(context).use { memory ->
                for(state in SideEffectState.values()) {
                    memory.writableDatabase.execSQL("DELETE FROM side_effect_transactions")
                    val k="human-reply:Synthetic buyer:12:34:old:draft"
                    assertTrue(memory.upsertSideEffectTransaction(SideEffectTransaction(k,CapabilityIds.REPLY_WHATSAPP,"Synthetic buyer","hash",null,state,100,100,"synthetic")))
                    assertTrue("state="+state,UnfinishedWhatsAppRecovery.hasOriginalEffect(memory,c))
                }
            }
        }
    }
    @Test fun renamedBuyerOriginalScopedEffectBlocksEveryState() {
        WorkQueue(context).use { q ->
            review(q); val c=UnfinishedWhatsAppRecovery(q).next("12:34",1_000)!!
            AmaraMemory(context).use { memory ->
                for(state in SideEffectState.values()) {
                    memory.writableDatabase.execSQL("DELETE FROM side_effect_transactions")
                    memory.upsertSideEffectTransaction(SideEffectTransaction(
                        "human-reply:Previous display name:12:34:old:draft",
                        CapabilityIds.REPLY_WHATSAPP,"Previous display name","hash",null,state,100,100,"synthetic"))
                    assertTrue("renamed state="+state,UnfinishedWhatsAppRecovery.hasOriginalEffect(memory,c))
                }
            }
        }
    }
    @Test fun otherScopedInquiryDoesNotBlockRenamedBuyerRecovery() {
        WorkQueue(context).use { q ->
            review(q); val c=UnfinishedWhatsAppRecovery(q).next("12:34",1_000)!!
            AmaraMemory(context).use { memory ->
                for(key in listOf("human-reply:Previous display name:56:78:old:draft",
                    "human-reply:Previous display name:12:34:older:draft")) {
                    memory.upsertSideEffectTransaction(SideEffectTransaction(key,CapabilityIds.REPLY_WHATSAPP,
                        "Previous display name","hash",null,SideEffectState.VERIFIED,100,100,"synthetic"))
                }
                assertFalse(UnfinishedWhatsAppRecovery.hasOriginalEffect(memory,c))
            }
        }
    }
    @Test fun legacyRedactedEffectKeysStillBlockAndAnotherBuyerIsIndependent() {
        WorkQueue(context).use { q ->
            review(q);val c=UnfinishedWhatsAppRecovery(q).next("12:34",1_000)!!
            AmaraMemory(context).use { memory ->
                memory.upsertSideEffectTransaction(SideEffectTransaction("human-reply:Different buyer:12:34:other:draft",CapabilityIds.REPLY_WHATSAPP,"Different buyer","hash",null,SideEffectState.UNCERTAIN,100,100,"synthetic"))
                assertFalse(UnfinishedWhatsAppRecovery.hasOriginalEffect(memory,c))
                memory.upsertSideEffectTransaction(SideEffectTransaction(Redactor.redact("human-reply:Synthetic buyer:12:34:old:draft"),CapabilityIds.REPLY_WHATSAPP,"Synthetic buyer","hash",null,SideEffectState.VERIFIED,100,100,"synthetic"))
                assertTrue(UnfinishedWhatsAppRecovery.hasOriginalEffect(memory,c))
            }
        }
    }
    @Test fun existingHealthAndCoverageProposalsCannotDeleteTheUnfinishedScan() {
        WorkQueue(context).use { q ->
            fun offer(key:String,p:JSONObject)=q.offer(WorkItem(key,Domain.WHATSAPP,WorkKind.INTERNAL_HEALTH_CHECK,p,
                baseValueKes=250.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=20))
            offer("old-scan",JSONObject().put("unfinished_whatsapp_source","old"))
            offer("coverage",JSONObject().put("client_coverage_scan",true))
            offer("health",JSONObject())
            assertNotNull(q.boundPayload("old-scan"));assertNotNull(q.boundPayload("coverage"))
            offer("next-scan",JSONObject().put("unfinished_whatsapp_source","next"))
            assertNull(q.boundPayload("old-scan"));assertNotNull(q.boundPayload("coverage"));assertNotNull(q.boundPayload("health"))
        }
    }
    @Test fun sourceProposesHistoricalInspectionWithFollowUpsOffAndHonorsOwnerActivity() = runBlocking {
        WorkQueue(context).use { q ->
            review(q);val desk=UnfinishedWhatsAppRecovery(q)
            ChatStore(context).use { chats ->
                val source=WhatsAppFollowUpSource(chats,enabled={false},shopScope={"12:34"},coverageEnabled={true},
                    unfinished={scope,now->desk.next(scope,now)})
                val idle=WorldSnapshot(false,true,80,ThermalState.NORMAL,true,12,false,0,0,0)
                val proposal=source.propose(idle).single()
                assertEquals(WorkKind.INTERNAL_HEALTH_CHECK,proposal.kind)
                assertEquals("old",proposal.payload.getString("unfinished_whatsapp_source"))
                assertTrue(source.propose(idle.copy(ownerActive=true)).isEmpty())
                assertTrue(source.propose(idle.copy(networkAvailable=false)).isEmpty())
                assertTrue(source.propose(idle.copy(quietHours=true)).isEmpty())
            }
        }
    }
    @Test fun recoveryReservesRoomForNewInquiries() {
        WorkQueue(context).use { q ->
            review(q)
            repeat(20) { n ->
                q.writableDatabase.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,created_at,status) VALUES(?,'WHATSAPP','WA_FOLLOWUP','{}',1,1,1,100,'PENDING')",arrayOf("pending:"+n))
            }
            assertFalse(UnfinishedWhatsAppRecovery(q).resume("old","12:34",2_000,{false},1_000))
            assertEquals("NEEDS_REVIEW",status(q,"old"))
        }
    }
    @Test fun uncertaintyOnAnotherAttemptInTheSameConversationCannotBeRenamedAway() {
        WorkQueue(context).use { q ->
            review(q);val c=UnfinishedWhatsAppRecovery(q).next("12:34",1_000)!!
            AmaraMemory(context).use { memory ->
                memory.upsertSideEffectTransaction(SideEffectTransaction("human-reply:Synthetic buyer:12:34:previous:draft",CapabilityIds.REPLY_WHATSAPP,"Synthetic buyer","hash",null,SideEffectState.UNCERTAIN,100,100,"synthetic"))
                assertTrue(UnfinishedWhatsAppRecovery.hasOriginalEffect(memory,c))
                assertFalse(UnfinishedWhatsAppRecovery(q).resume("old","12:34",2_000,{UnfinishedWhatsAppRecovery.hasOriginalEffect(memory,it)},1_000))
                assertEquals("NEEDS_REVIEW",status(q,"old"))
            }
        }
    }
    @Test fun freshVerifiedRecoverySurvivesAgeExpiryUntilItsBoundedWindowEnds() {
        WorkQueue(context).use { q ->
            review(q);val now=System.currentTimeMillis()
            val desk=UnfinishedWhatsAppRecovery(q)
            assertTrue(desk.resume("old","12:34",now+30_000,{false},now))
            assertEquals(0,q.expireStale(now+30_001))
            assertEquals("PENDING",status(q,"old"))
            assertEquals("old",q.peekBest(now+30_001)!!.dedupeKey)
            assertEquals(100L,q.allPending().single().createdAt)
            assertEquals(1,q.expireStale(now+630_001))
            assertEquals("NEEDS_REVIEW",status(q,"old"))
            assertNotNull(q.boundPayload("old"))
            assertNull(desk.next("12:34",now+630_001))
        }
    }
    @Test fun expiredInboundIsRetainedWithoutPreservingUnrelatedStaleTasks() {
        WorkQueue(context).use { q ->
            review(q);q.writableDatabase.execSQL("UPDATE work_items SET status='PENDING',deadline=200 WHERE dedupe_key='old'")
            q.offer(WorkItem("unrelated",Domain.INTERNAL,WorkKind.INTERNAL_RECONCILIATION,
                baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1))
            q.writableDatabase.execSQL("UPDATE work_items SET created_at=100 WHERE dedupe_key='unrelated'")
            assertEquals(2,q.expireStale(System.currentTimeMillis()))
            assertEquals("NEEDS_REVIEW",status(q,"old"))
            assertNull(q.boundPayload("unrelated"))
            assertEquals(100L,q.boundPayload("old")!!.getLong("inbound_message_at"))
            assertTrue(q.boundPayload("old")!!.getString("review_reason").contains("without an established completed response"))
        }
    }
    @Test fun originalDeadlineCannotBeExtendedWithAnUnverifiedRecoveryMarker() {
        val p=JSONObject().put("inbound",true).put("shop_scope","12:34").put("conversation_identity","exact")
            .put("unfinished_recovery_count",1).put("unfinished_recovery_at",1_000)
            .put("previous_review_reason","Reply model preparation failed: TIMEOUT; no send attempted")
        assertTrue(UnfinishedWhatsAppRecovery.activePreparationWindow(p,2_000,1_001))
        assertFalse(UnfinishedWhatsAppRecovery.activePreparationWindow(p,4_000_000,1_001))
        assertFalse(UnfinishedWhatsAppRecovery.activePreparationWindow(p,2_000,999))
        assertFalse(UnfinishedWhatsAppRecovery.activePreparationWindow(p,2_000,2_001))
        assertFalse(UnfinishedWhatsAppRecovery.activePreparationWindow(p.put("previous_review_reason","Unknown delivery"),2_000,1_001))
    }
    @Test fun scopedBuyerIsInspectedBeforeUnassignedHistoricalRecords() {
        WorkQueue(context).use { q ->
            review(q,"unassigned","",created=1);review(q,"scoped",created=200)
            assertEquals("scoped",UnfinishedWhatsAppRecovery(q).next("12:34",1_000)!!.key)
        }
    }
    @Test fun recentRecoveryAlsoHonorsTheFullOriginalEffectCheck() {
        WorkQueue(context).use { q ->
            val now=System.currentTimeMillis()
            review(q,created=now,reason="Originating WhatsApp conversation could not be verified: no exact message")
            assertEquals(0,q.recoverRecentInboundReviews({true},{false},now,hasSourceEffect={_,_->true}))
            assertEquals("NEEDS_REVIEW",status(q,"old"))
            assertEquals(1,q.recoverRecentInboundReviews({true},{false},now,hasSourceEffect={_,_->false}))
        }
    }
    @Test fun confirmedOrderAndDormantStageDoNotSilenceAnUnansweredSupportQuestion() {
        for(stage in listOf("CONFIRMED","DORMANT","CLOSING","DISCOVERY"))
            assertFalse(UnfinishedWhatsAppRecovery.reopeningStopped(stage,listOf("Please send the receipt for my confirmed order")))
    }
    @Test fun explicitStopsAndOptOutsRemainAuthoritativeDuringHistoricalReassessment() {
        for(stage in listOf("DECLINED","OPTED_OUT","CLOSED"))
            assertTrue(UnfinishedWhatsAppRecovery.reopeningStopped(stage,listOf("An earlier inquiry")))
        assertTrue(UnfinishedWhatsAppRecovery.reopeningStopped("DISCOVERY",listOf("Stop messaging me")))
    }
    @Test fun verifiedReassessmentCanSettleOnlyItsExactCaseWithoutInventingANewInboundTime() {
        WorkQueue(context).use { q ->
            val p=review(q);review(q,"other",created=200)
            val cases=CustomerRecoveryCases(q);cases.archive(300,400,emptyList())
            cases.observedFreshContext(p,500,verifiedWorkKey="wrong")
            assertFalse(cases.snapshot().isEmpty())
            cases.observedFreshContext(p,600,verifiedWorkKey="other")
            // The caller supplies a key only for a result already checked by settlesCustomerRecovery.
            assertTrue(cases.snapshot().isEmpty())
        }
    }

    @Test fun fourthUnsuccessfulObservationSurvivesReopeningAndDoesNotHideNewWork() {
        WorkQueue(context).use { q ->
            review(q)
            val desk=UnfinishedWhatsAppRecovery(q)
            repeat(3) { desk.checked("old","AMARA_INSPECTION","Unreadable",1000L+it,0) }
            assertEquals(4,q.boundPayload("old")!!.getInt("review_rounds"))
        }
        WorkQueue(context).use { q ->
            val desk=UnfinishedWhatsAppRecovery(q)
            assertNull(desk.next("12:34",2000))
            assertFalse(desk.resume("old","12:34",3000,{false},2000))
            assertEquals("NEEDS_REVIEW",status(q,"old"))
            review(q,"fresh",created=2000)
            assertEquals("fresh",desk.next("12:34",2100)!!.key)
        }
    }

    @Test fun contextAndUnfinishedRecoveryCannotEachSpendFourAttempts() {
        WorkQueue(context).use { q ->
            val now=System.currentTimeMillis()
            val reason="Originating WhatsApp conversation could not be verified: unreadable"
            review(q,created=now,reason=reason)
            q.writableDatabase.execSQL("UPDATE work_items SET attempt=2 WHERE dedupe_key='old'")
            assertEquals(1,q.recoverRecentInboundReviews({true},{false},now))
            val payload=q.boundPayload("old")!!
            assertEquals(3,payload.getInt("rounds_before_resume"))
            val item=WorkItem("old",Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,payload,
                baseValueKes=300.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=45)
            q.requireReview(item,reason)
            assertEquals(4,q.boundPayload("old")!!.getInt("review_rounds"))
            assertFalse(UnfinishedWhatsAppRecovery(q).resume("old","12:34",now+1000,{false},now))
        }
    }
}
