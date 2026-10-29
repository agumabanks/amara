package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.WhatsAppChatContext
import co.sanaa.agent.api.GroqClient
import co.sanaa.agent.core.*
import co.sanaa.agent.notifications.NotificationReporter
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class ProtectedReplyContextTest {
    @Test fun optionalBlankContextAllowedButSplitProtectedPhrasesAndCapacityAreHeld() {
        assertNull(ProtectedInquiryPolicy.contextReason(listOf(null,""," ","Ordinary catalogue")))
        assertEquals("PROTECTED_PRIVATE_FINANCE",ProtectedInquiryPolicy.contextReason(listOf("private","banking")))
        assertEquals("INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW",ProtectedInquiryPolicy.contextReason(listOf("x".repeat(16001))))
        assertEquals("INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW",ProtectedInquiryPolicy.contextReason(List(101) {"hello"}))
        assertEquals("INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW",ProtectedInquiryPolicy.contextReason(List(5) {"x".repeat(16000)}))
    }
    @Test fun largeCatalogueIsFullyScannedWithoutRelaxingContextLimits() {
        val catalogue=List(173) { "Ordinary offering $it — UGX 1000" }
        assertNull(ProtectedInquiryPolicy.contextReasonWithCatalogue(listOf("Hello"),catalogue))
        assertEquals("PROTECTED_PRIVATE_FINANCE",ProtectedInquiryPolicy.contextReasonWithCatalogue(listOf("private"),listOf("banking")))
        assertEquals("PROTECTED_MEDICAL_ADVICE",ProtectedInquiryPolicy.contextReasonWithCatalogue(listOf("Hello"),catalogue+"medical advice"))
        assertEquals("INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW",ProtectedInquiryPolicy.contextReasonWithCatalogue(List(101) { "history" },catalogue))
        assertEquals("INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW",ProtectedInquiryPolicy.contextReasonWithCatalogue(emptyList(),List(1001) { "item" }))
        assertEquals("INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW",ProtectedInquiryPolicy.contextReasonWithCatalogue(emptyList(),listOf("x".repeat(16001))))
        assertEquals("INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW",ProtectedInquiryPolicy.contextReasonWithCatalogue(emptyList(),List(5) { "x".repeat(16000) }))
    }
    private fun check(source:String)=runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>()
        for(name in listOf(AmaraMemory.DATABASE_NAME,"amara_chats.db","amara_reply_drafts.db","amara_conversation_knowledge.db",ContactDirectoryStore.DATABASE_NAME))context.deleteDatabase(name)
        context.getSharedPreferences("sanaa_agent_secrets_test",0).edit().clear().commit()
        OwnerPower(context).setOn(true)
        val config=SecureConfig(context,useEncryptedPrefs=false).apply { whatsAppAutomationEnabled=true;whatsAppInboundEnabled=true }
        val store=ContactDirectoryStore(context);val directory=ContactDirectory(store)
        val entry=directory.upsert(DirectoryEntry("synthetic-origin","Synthetic customer",null,emptySet(),false,EntrySource.OWNER_CREATED,1,
            Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,ContactDirectoryStore.operationsForLevel(ContactPermission.REPLY),null,null))
        ContactDirectoryProvider.instance=directory
        val secret="PRIVATE_OLD_CONTENT private banking"
        val factCodec=TestCustomerFactCodec()
        val customerMemory=ConversationKnowledge(context,factCodec)
        try { MockWebServer().use { server ->
            server.start();config.groqEndpoint=server.url("/chat").toString();config.groqApiKey="synthetic-key"
            AmaraMemory(context).use { memory -> ChatStore(context).use { chats -> WhatsAppReplyStore(context).use { drafts ->
                val scoped="12:34:${entry.id}";val incoming="Can you help with business cards?"
                if(source=="recent")chats.storeMessage(scoped,"Old sender","received",secret,originalAt=1000)
                if(source=="older") {
                    chats.storeMessage(scoped,"Old sender","received","$secret business cards",originalAt=1000)
                    repeat(20) { chats.storeMessage(scoped,"Other sender","received","Business cards discussion $it",originalAt=1100+it.toLong()) }
                }
                if(source=="summary")chats.updateSummary(scoped,secret,"DISCOVERY")
                if(source=="memory_unavailable") {
                    customerMemory.learn(scoped,"Synthetic stored preference",org.json.JSONArray().put(org.json.JSONObject().put("kind","delivery_area").put("evidence","Synthetic stored preference")),ConversationKnowledge.Source("seed",System.currentTimeMillis()))
                    factCodec.loseKeys()
                }
                var commerceCalls=0;var forwards=0;var ownerReads=0
                val surface=object:WhatsAppReplyOriginSurface {
                    override suspend fun open(identity:String,target:String,incoming:String)=true
                    override fun verified(target:String,incoming:String):Boolean { error("No final send permitted") }
                    override suspend fun read(target:String,incoming:String)=WhatsAppChatContext(target,
                        if(source=="visible")listOf(secret,incoming) else listOf(incoming),false,null,
                        latestMessageText=incoming,latestMessageOutgoing=false,latestMessageComplete=true)
                }
                val engine=HumanConversationEngine(config,GroqClient(config,memory,allowInsecureTestEndpoint=true,sleeper={}),memory,chats,
                    AccessibilityActions(context),SideEffectRunner(SideEffectLedger.from(memory)),NotificationReporter(context),drafts,knowledge=customerMemory,
                    shopIdentity={TerminalShopIdentity(12,34,"Synthetic shop",Long.MAX_VALUE,"")},
                    catalogue={if(source=="catalogue")listOf(secret) else if(source=="large_catalogue") List(173) { "Business cards $it; price unknown" } else listOf("Business cards; price unknown")},
                    ownerContext={ownerReads++;if(source=="owner")secret else ""},
                    commerceReply={_,_->commerceCalls++;if(source=="large_catalogue") throw kotlinx.coroutines.CancellationException("synthetic stop before send") else error("No protected context to commerce/model")},managerReport={_,_,_->forwards++;false},originSurface=surface)
                if(source=="large_catalogue") {
                    try {
                        engine.processMessage(entry.displayName,"Synthetic buyer",incoming,originRouteFromScreen=true,
                            conversationIdentity=entry.id,inboundWorkKey="synthetic-work",expectedShopScope="12:34",originalMessageAt=2000)
                        fail("Expected synthetic cancellation before model or send")
                    } catch(_:kotlinx.coroutines.CancellationException) { }
                    assertEquals(1,commerceCalls);assertEquals(0,server.requestCount);assertTrue(memory.allSideEffectTransactions().isEmpty())
                    return@runBlocking
                }
                val result=engine.processMessage(entry.displayName,"Synthetic buyer",incoming,originRouteFromScreen=true,
                    conversationIdentity=entry.id,inboundWorkKey="synthetic-work",expectedShopScope="12:34",originalMessageAt=2000)
                assertTrue("$source: $result",result is ReplyResult.Escalate)
                assertEquals(if(source=="memory_unavailable")"INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW" else "PROTECTED_PRIVATE_FINANCE",(result as ReplyResult.Escalate).reason)
                assertEquals(0,server.requestCount);assertEquals(0,commerceCalls);assertEquals(0,forwards);assertTrue(memory.allSideEffectTransactions().isEmpty())
                drafts.readableDatabase.rawQuery("SELECT COUNT(*) FROM drafts",null).use {assertTrue(it.moveToFirst());assertEquals(0,it.getInt(0))}
                if(source=="recent")assertTrue(chats.getRecentTurns(scoped).any {it.text==secret})
                if(source=="older") {
                    assertFalse(chats.getRecentTurns(scoped,16).any {it.text.contains(secret)})
                    chats.readableDatabase.rawQuery("SELECT COUNT(*) FROM chat_events WHERE message_text=?",arrayOf("$secret business cards")).use {
                        assertTrue(it.moveToFirst());assertEquals(1,it.getInt(0))
                    }
                }
                if(source=="summary")assertEquals(secret,chats.getSummary(scoped))
                if(source=="visible")assertTrue(chats.getRecentTurns(scoped).isEmpty())
                if(source=="owner")assertEquals(1,ownerReads)
            } } }
        } } finally { ContactDirectoryProvider.instance=null;store.close();customerMemory.close() }
    }
    @Test fun largeCatalogueReachesReplyPreparationWithoutSending()=check("large_catalogue")
    @Test fun missingCustomerFactKeyStopsForOwnerReviewInsteadOfRetryableFailure()=check("memory_unavailable")
    @Test fun protectedVisibleThreadStopsBeforeNewChatStorage()=check("visible")
    @Test fun protectedHistoricalSummaryIsRetainedButNeverSentToModel()=check("summary")
    @Test fun protectedRecentTurnIsRetainedButNeverSentToModel()=check("recent")
    @Test fun protectedOlderRetrievedEvidenceCannotReachModel()=check("older")
    @Test fun protectedOwnerContextIsReadOnceAndHeldBeforeCommerceModel()=check("owner")
    @Test fun protectedCatalogueEntryCannotReachDraftOrModel()=check("catalogue")
}
