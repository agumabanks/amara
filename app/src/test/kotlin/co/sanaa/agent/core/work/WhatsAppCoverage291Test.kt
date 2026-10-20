package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.sources.WhatsAppFollowUpSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class WhatsAppCoverage291Test {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private fun world(owner:Boolean=false)=WorldSnapshot(owner,false,80,ThermalState.NORMAL,true,12,false,0,0,0)
    @Test fun missedIncomingChecksDoNotRequirePermissionForOutboundFollowUps()=runBlocking {
        val now=System.currentTimeMillis();val key="291:1:wa-origin:scan"
        ClientInquiryCoverage(context).use { coverage -> ChatStore(context).use { chats ->
            coverage.observed(key,"291:1","incoming",now-60_000,now-60_000)
            val source=WhatsAppFollowUpSource(chats,enabled={false},coverage=coverage,shopScope={"291:1"},coverageEnabled={true})
            val items=source.propose(world())
            assertEquals(1,items.size);assertTrue(items.single().payload.getBoolean("client_coverage_scan"))
            assertFalse(items.any {it.kind==WorkKind.WA_FOLLOWUP})
            assertTrue(source.propose(world(true)).isEmpty())
        } }
    }
    @Test fun pausedInboundDoesNotScanAndPausedFollowUpsNeverCreateCampaignWork()=runBlocking {
        val key="291:2:wa-origin:paused";val then=System.currentTimeMillis()-5*3_600_000L
        ClientInquiryCoverage(context).use { coverage -> ChatStore(context).use { chats ->
            coverage.observed(key,"291:2","incoming",then,then);coverage.answered(key,"Verified reply",then)
            chats.updateSummary(key,"A specific request remains active","DISCOVERY")
            val off=WhatsAppFollowUpSource(chats,enabled={false},coverage=coverage,shopScope={"291:2"},coverageEnabled={false})
            assertTrue(off.propose(world()).isEmpty())
            val campaigns=WhatsAppFollowUpSource(chats,enabled={true},coverage=coverage,shopScope={"291:2"},coverageEnabled={false}).propose(world())
            assertEquals(1,campaigns.size);assertEquals(WorkKind.WA_FOLLOWUP,campaigns.single().kind)
            val scans=WhatsAppFollowUpSource(chats,enabled={false},coverage=coverage,shopScope={"291:2"},coverageEnabled={true}).propose(world())
            assertEquals(1,scans.size);assertEquals(WorkKind.INTERNAL_HEALTH_CHECK,scans.single().kind)
        } }
    }
    @Test fun originalIncomingAndUncertainDispatchCannotBecomeANewCoverageReply() {
        assertNotNull(WhatsAppCoverageRecovery.blocker("Please use green","Please use green!",false))
        assertNotNull(WhatsAppCoverageRecovery.blocker("Old request","New question",true))
        assertNotNull(WhatsAppCoverageRecovery.blocker("","New question",false))
        assertNull(WhatsAppCoverageRecovery.blocker("Original request","A fresh question",false))
    }
    @Test fun verifiedHandoffStaysOpenWithoutMistakingTheAssistantForTheOwner() {
        val key="291:5:wa-origin:handoff"
        ClientInquiryCoverage(context).use {coverage ->
            coverage.observed(key,"291:5","first",1000,1000)
            coverage.awaitOwner(key,"Assistant acknowledgement","first",2000)
            val row=coverage.row(key)!!
            assertEquals("OWNER_REVIEW",row.getString("state"))
            assertEquals("Assistant acknowledgement",row.getString("last_reply"))
            assertEquals(2000+15*60_000L,row.getLong("due_at"))
            assertFalse(coverage.followUpEligible(row,Long.MAX_VALUE))
            assertFalse(co.sanaa.agent.modules.LeadFollowUpPolicy.ownerOrNewMessage(
                "Assistant acknowledgement",true,row.getString("last_reply")))
            coverage.observed(key,"291:5","newer",3000,3000)
            coverage.awaitOwner(key,"Late old acknowledgement","first",4000)
            assertEquals("NEEDS_REPLY",coverage.row(key)!!.getString("state"))
            assertEquals("newer",coverage.row(key)!!.getString("source_key"))
        }
    }
    @Test fun acknowledgementCannotSettleAnOlderUnansweredRecoveryCase() {
        val pending=co.sanaa.agent.modules.ReplyResult.HandedOff(listOf("Assistant acknowledgement"),"Owner answer pending",true)
        assertFalse(WorkExecutor.settlesCustomerRecovery(pending))
        WorkQueue(context).use {queue ->
            val scope="291:6";val identity="wa-origin:pending-owner"
            val item=WorkItem("pending-owner-case",Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,
                payload=org.json.JSONObject().put("inbound",true).put("shop_scope",scope)
                    .put("conversation_identity",identity).put("sender","Synthetic person").put("message","Unresolved request"),
                baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1,createdAt=100)
            queue.offer(item)
            // Admission records the real receipt clock; explicitly age this
            // synthetic request before testing archival of an older case.
            queue.writableDatabase.execSQL("UPDATE work_items SET created_at=? WHERE dedupe_key=?",arrayOf(100,item.dedupeKey))
            queue.requireReview(item,"Owner answer required")
            val cases=CustomerRecoveryCases(queue);assertEquals(1,cases.archive(200,300,emptyList()))
            if(WorkExecutor.settlesCustomerRecovery(pending))cases.observedFreshContext(
                org.json.JSONObject(item.payload.toString()).put("inbound_message_at",500),600)
            assertEquals(1,cases.snapshot(scope).size)
        }
    }
    @Test fun recoveryStillRecognizesAVerifiedAnswerAndRefusesEmptyOrFailedReplies() {
        assertTrue(WorkExecutor.settlesCustomerRecovery(co.sanaa.agent.modules.ReplyResult.SendBurst(listOf("Verified answer"))))
        assertTrue(WorkExecutor.settlesCustomerRecovery(co.sanaa.agent.modules.ReplyResult.AlreadyAnswered("Owner answered")))
        assertFalse(WorkExecutor.settlesCustomerRecovery(co.sanaa.agent.modules.ReplyResult.SendBurst(emptyList())))
        assertFalse(WorkExecutor.settlesCustomerRecovery(co.sanaa.agent.modules.ReplyResult.Failed("No dispatch")))
    }
    private fun routeContact(permissions:Map<Operation,Permission> = ContactDirectoryStore.operationsForLevel(ContactPermission.REPLY)) =
        DirectoryEntry("wa-origin:291-route","Synthetic person",null,emptySet(),false,EntrySource.WHATSAPP,
            1,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,permissions,null,null)
    private fun routePayload()=org.json.JSONObject().put("inbound",true).put("shop_scope","291:7")
        .put("conversation_identity","wa-origin:291-route").put("sender","Synthetic person").put("message","Original inquiry")
        .put("trusted_whatsapp_notification",true)
    @Test fun permittedOriginCanBeVerifiedWithoutInventingAPhoneOrNewNotificationTrust() {
        val contact=routeContact();assertNull(contact.normalizedPhone)
        val origin=WhatsAppCoverageRecovery.origin(routePayload(),"291:7",contact.id,contact)!!
        assertEquals(contact.id,origin.identity);assertEquals("Original inquiry",origin.message)
        val screen=routePayload().put("trusted_whatsapp_notification",false).put("verified_origin_screen",true)
        assertNotNull(WhatsAppCoverageRecovery.origin(screen,"291:7",contact.id,contact))
        assertFalse(screen.getBoolean("trusted_whatsapp_notification"))
        assertFalse(co.sanaa.agent.modules.HumanConversationEngine.shouldEnrollTrustedInbound(true,false,false))
    }
    @Test fun originRecoveryRefusesChangedShopContactPermissionAndGroupRoutes() {
        val contact=routeContact();val payload=routePayload()
        assertNull(WhatsAppCoverageRecovery.origin(payload,"other:shop",contact.id,contact))
        assertNull(WhatsAppCoverageRecovery.origin(payload,"291:7","another-origin",contact))
        assertNull(WhatsAppCoverageRecovery.origin(payload,"291:7",contact.id,null))
        assertNull(WhatsAppCoverageRecovery.origin(payload,"291:7",contact.id,routeContact(emptyMap())))
        assertNull(WhatsAppCoverageRecovery.origin(payload,"291:7",contact.id,contact.copy(isGroup=true)))
        assertNull(WhatsAppCoverageRecovery.origin(payload,"291:7",contact.id,contact.copy(ambiguity=Ambiguity.AMBIGUOUS_NUMBER)))
        for(flag in listOf("is_group","manager_report","manager_command_candidate"))
            assertNull(WhatsAppCoverageRecovery.origin(routePayload().put(flag,true),"291:7",contact.id,contact))
        assertNull(WhatsAppCoverageRecovery.origin(routePayload().put("trusted_whatsapp_notification",false),"291:7",contact.id,contact))
    }
    @Test fun sourceHoldReadsTheOriginalLedgerAndKeepsOtherShopsSeparate() {
        AmaraMemory(context).use { memory ->
            val prefix="human-reply:Synthetic 🌿 contact:291:3:wa-inbound:synthetic:"
            memory.upsertSideEffectTransaction(SideEffectTransaction(prefix+"hash",CapabilityIds.REPLY_WHATSAPP,
                "Synthetic 🌿 contact","hash",null,SideEffectState.UNCERTAIN,1,2,"Delivery unknown"))
            assertTrue(WhatsAppCoverageRecovery.sourceUnresolved(memory,"Synthetic 🌿 contact","291:3:wa-inbound:synthetic"))
            assertFalse(WhatsAppCoverageRecovery.sourceUnresolved(memory,"Synthetic 🌿 contact","291:4:wa-inbound:synthetic"))
            assertFalse(WhatsAppCoverageRecovery.sourceUnresolved(memory,"Another contact","291:3:wa-inbound:synthetic"))
            assertEquals(SideEffectState.UNCERTAIN,memory.findSideEffectTransaction(prefix+"hash")!!.state)
        }
    }
}
