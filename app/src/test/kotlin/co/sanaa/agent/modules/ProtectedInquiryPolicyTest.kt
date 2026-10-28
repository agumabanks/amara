package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.AccessibilityActions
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
class ProtectedInquiryPolicyTest {
    @Test fun recognizedProtectedPhrasesRouteOnlyToCodedOwnerReview() {
        val groups=mapOf("PROTECTED_PRIVATE_FINANCE" to listOf("Private banking please","WEALTH MANAGEMENT","family-office assistance","UHNW family","institutional investor","investment advice","banque privée","gestion de patrimoine"),
            "PROTECTED_REAL_ESTATE" to listOf("real estate tour","land title","Immobilier","titre foncier"),
            "PROTECTED_MEDICAL_ADVICE" to listOf("medication dose","Please diagnose my illness","prescription","CONSEIL MÉDICAL"),
            "PROTECTED_LEGAL_ADVICE" to listOf("legal advice","legal opinion","conseil juridique"))
        for((reason,messages) in groups)for(message in messages) {
            assertEquals(message,reason,ProtectedInquiryPolicy.reason(message));assertTrue(ProtectedInquiryPolicy.isReason(reason))
        }
        assertFalse(ProtectedInquiryPolicy.isReason("OWNER_REVIEW_REQUIRED"));assertFalse(ProtectedInquiryPolicy.isReason("model-invented reason"))
    }
    @Test fun boundariesDoNotMatchInsideWordsAndRoutineRetailCanContinue() {
        for(message in listOf("100 business cards please","What are your opening hours?","How do I pay this invoice?","A tour for five people on Monday","commonwealth booklet","prescriptional","legal opinionsurvey"))
            assertNull(message,ProtectedInquiryPolicy.reason(message))
    }
    @Test fun oversizedAndBlankInputIsHeldWithoutModelClassification() {
        assertEquals("INQUIRY_CONTENT_REQUIRES_HUMAN_REVIEW",ProtectedInquiryPolicy.reason("x".repeat(8001)))
        assertEquals("INQUIRY_CONTENT_REQUIRES_HUMAN_REVIEW",ProtectedInquiryPolicy.reason(" "))
        assertEquals("PROTECTED_PRIVATE_FINANCE",ProtectedInquiryPolicy.reason("ｐｒｉｖａｔｅ　ｂａｎｋｉｎｇ"))
    }
    @Test fun actualInboundPathHoldsBeforeModelNavigationChatStorageDraftAndManagerForwarding()=runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>()
        listOf(AmaraMemory.DATABASE_NAME,"amara_chats.db","amara_reply_drafts.db").forEach(context::deleteDatabase)
        context.getSharedPreferences("sanaa_agent_secrets_test",0).edit().clear().commit()
        val config=SecureConfig(context,useEncryptedPrefs=false).apply { whatsAppAutomationEnabled=true;whatsAppInboundEnabled=true }
        MockWebServer().use { server ->
            server.start();config.groqEndpoint=server.url("/chat").toString();config.groqApiKey="synthetic-key"
            AmaraMemory(context).use { memory -> ChatStore(context).use { chats -> WhatsAppReplyStore(context).use { drafts ->
                var catalogueReads=0;var forwards=0;var opened=0
                val origin=object:WhatsAppReplyOriginSurface {
                    override suspend fun open(identity:String,label:String,message:String):Boolean { opened++;error("No protected chat navigation") }
                    override fun verified(label:String,message:String):Boolean { error("No protected chat verification") }
                    override suspend fun read(label:String,message:String):co.sanaa.agent.actions.WhatsAppChatContext? { error("No protected chat read") }
                }
                val engine=HumanConversationEngine(config,GroqClient(config,memory,allowInsecureTestEndpoint=true,sleeper={}),memory,chats,
                    AccessibilityActions(context),SideEffectRunner(SideEffectLedger.from(memory)),NotificationReporter(context),drafts,
                    shopIdentity={TerminalShopIdentity(12,34,"Synthetic business",Long.MAX_VALUE,"")},
                    catalogue={catalogueReads++;error("No protected catalogue/model path")},managerReport={_,_,_->forwards++;false},originSurface=origin)
                val result=engine.processMessage("synthetic-chat","PRIVATE_NAME","PRIVATE_REQUEST private banking",trustedWhatsAppNotification=true,
                    conversationIdentity="synthetic-origin",inboundWorkKey="synthetic-work",expectedShopScope="12:34")
                assertTrue(result is ReplyResult.Escalate)
                val notices=org.robolectric.Shadows.shadowOf(context.getSystemService(android.app.NotificationManager::class.java)).allNotifications
                assertTrue(notices.isNotEmpty())
                val notice=notices.last().extras.toString();assertFalse(notice.contains("PRIVATE_NAME"));assertFalse(notice.contains("PRIVATE_REQUEST"))
                assertEquals(0,server.requestCount);assertEquals(0,catalogueReads);assertEquals(0,forwards);assertEquals(0,opened)
                assertTrue(memory.allSideEffectTransactions().isEmpty())
                chats.readableDatabase.rawQuery("SELECT COUNT(*) FROM chats",null).use { assertTrue(it.moveToFirst());assertEquals(0,it.getInt(0)) }
                drafts.readableDatabase.rawQuery("SELECT COUNT(*) FROM drafts",null).use { assertTrue(it.moveToFirst());assertEquals(0,it.getInt(0)) }
            } } }
        }
    }
}
